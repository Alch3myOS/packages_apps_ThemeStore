/*
 * Copyright (C) 2025 AxionOS Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
*/

package com.android.axion.axthemestore.viewmodel

import android.app.Application
import android.content.Context
import android.net.Uri
import android.util.Log
import android.widget.Toast
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.android.axion.axthemestore.R
import com.android.axion.axthemestore.data.BackAnimations
import com.android.axion.axthemestore.data.model.IconPack
import com.android.axion.axthemestore.data.model.Theme
import com.android.axion.axthemestore.data.model.ThemeCategory
import com.android.axion.axthemestore.data.model.ThemeInstallState
import com.android.axion.axthemestore.data.model.ThemeOverlay
import com.android.axion.axthemestore.data.model.ThemesResponse
import com.android.axion.axthemestore.data.ThumbnailPreloader
import com.android.axion.axthemestore.data.repository.ThemeRepository
import com.android.axion.axthemestore.download.ThemeDownloadManager
import com.android.axion.axthemestore.engine.ThemeEngineProxy
import com.android.axion.axthemestore.install.ThemeInstaller
import com.android.systemui.backarrow.ArrowConfig
import com.android.systemui.backarrow.ArrowLook
import com.android.systemui.backarrow.ArrowLooks
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.*
import org.json.JSONArray

class ThemeStoreViewModel(application: Application) : AndroidViewModel(application) {
    
    companion object {
        private const val TAG = "ThemeStoreViewModel"
        private const val PREFS_NAME = "theme_store_prefs"
        private const val KEY_SEARCH_HISTORY = "search_history"
        private const val MAX_SEARCH_HISTORY = 10
        private const val FEATURED = 6
        private const val LOCAL = "local"
    }
    
    private val repository = ThemeRepository(application)
    private val downloadManager = ThemeDownloadManager(application)
    private val installer = ThemeInstaller(application)
    private val themeEngineProxy = ThemeEngineProxy(application)
    private val sharedPrefs = application.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    
    private val _uiState = MutableStateFlow(ThemeStoreUiState())
    val uiState: StateFlow<ThemeStoreUiState> = _uiState.asStateFlow()
    
    private val _themeStates = MutableStateFlow<Map<String, ThemeInstallState>>(emptyMap())
    val themeStates: StateFlow<Map<String, ThemeInstallState>> = _themeStates.asStateFlow()
    
    private val _enabledComponents = MutableStateFlow<Set<String>>(emptySet())
    val enabledComponents: StateFlow<Set<String>> = _enabledComponents.asStateFlow()
    
    private val _categoryThemes = MutableStateFlow<Map<String, String>>(emptyMap())
    val categoryThemesState: StateFlow<Map<String, String>> = _categoryThemes.asStateFlow()
    
    private val _pendingComponentChanges = MutableStateFlow<Map<String, Set<String>>>(emptyMap())
    val pendingComponentChanges: StateFlow<Map<String, Set<String>>> = _pendingComponentChanges.asStateFlow()
    
    private val _initialComponentStates = MutableStateFlow<Map<String, Set<String>>>(emptyMap())
    val initialComponentStates: StateFlow<Map<String, Set<String>>> = _initialComponentStates.asStateFlow()
    
    private val _searchHistory = MutableStateFlow<List<String>>(emptyList())
    val searchHistory: StateFlow<List<String>> = _searchHistory.asStateFlow()
    
    private var catalog: ThemesResponse? = null
    private var loading: Job? = null

    private val _customBackAnimation = MutableStateFlow(ArrowConfig(style = ArrowConfig.CUSTOM))
    val customBackAnimation: StateFlow<ArrowConfig> = _customBackAnimation.asStateFlow()

    private val _backAnimationLooks = MutableStateFlow(ArrowLooks())
    val backAnimationLooks: StateFlow<ArrowLooks> = _backAnimationLooks.asStateFlow()

    init {
        loadThemes()
        loadBackAnimationPicks()
        loadIconPacks()
        loadThemedIconStyle()
        viewModelScope.launch { refreshComponentStates() }
        loadSearchHistory()
    }
    
    private suspend fun refreshComponentStates() {
        val (targets, cats) = withContext(Dispatchers.IO) {
            themeEngineProxy.getIconThemeTargets().toSet() to themeEngineProxy.getCategoryThemes()
        }
        _enabledComponents.value = targets
        _categoryThemes.value = cats
    }

    fun loadThemes(asked: Boolean = false) {
        loading?.cancel()
        loading = viewModelScope.launch {
            _uiState.update { it.copy(isRefreshing = true) }
            if (catalog == null) {
                catalog = withContext(Dispatchers.IO) { repository.cachedThemes() }
                showThemes()
            }

            val fetched = withContext(Dispatchers.IO) { repository.fetchThemes() }
            fetched.onSuccess { catalog = it }
            showThemes()
            _uiState.update { it.copy(isRefreshing = false, isOffline = fetched.isFailure) }
            if (asked && fetched.isFailure) toast(R.string.refresh_failed)
        }
    }

    fun onPackagesChanged() {
        viewModelScope.launch { showThemes() }
        loadIconPacks()
    }

    private suspend fun showThemes() {
        val store = catalog
        val storeThemes = store?.themes.orEmpty()
        val local = withContext(Dispatchers.IO) {
            BackAnimations.themes + repository.getInstalledThirdPartyThemes(
                storeThemes.flatMap { it.overlays }.map { it.packageName }.toSet()
            )
        }
        val themes = storeThemes + local

        val known = store?.categories.orEmpty()
        val others = local.map { it.category }.distinct()
            .filter { cat -> cat != LOCAL && known.none { it.id == cat } }
            .map { cat ->
                ThemeCategory(
                    id = cat,
                    name = cat.split('_').joinToString(" ") { part ->
                        part.replaceFirstChar { c -> c.uppercase() }
                    },
                    icon = "palette"
                )
            }
        val installed = if (local.any { it.category == LOCAL }) {
            listOf(ThemeCategory(id = LOCAL, name = "Installed", icon = "category"))
        } else emptyList()

        _uiState.update { state ->
            state.copy(
                isLoading = false,
                themes = themes,
                categories = known + others + installed,
                featured = if (store == null) emptyList() else featured(state.featured, themes),
                hasStoreThemes = store != null
            )
        }
        updateInstallStates(themes)
        refreshComponentStates()
        ThumbnailPreloader.preload(getApplication(), themes)
    }

    private fun featured(shown: List<Theme>, themes: List<Theme>): List<Theme> {
        val byId = themes.associateBy { it.id }
        val kept = shown.mapNotNull { byId[it.id] }
        return kept + (themes - kept.toSet()).shuffled().take(FEATURED - kept.size)
    }

    private fun toast(text: Int) {
        Toast.makeText(getApplication(), text, Toast.LENGTH_LONG).show()
    }

    fun checkInstallStates() {
        viewModelScope.launch {
            refreshComponentStates()
            val themes = _uiState.value.themes
            if (themes.isNotEmpty()) {
                updateInstallStates(themes)
            }
        }
    }
    
    private inner class InUse {
        val enabledThemes = themeEngineProxy.getEnabledThemes()
        val categoryThemes = themeEngineProxy.getCategoryThemes()
        val backAnimation = themeEngineProxy.getBackAnimation()
    }

    private fun stateOf(theme: Theme, inUse: InUse): ThemeInstallState {
        if (theme.backAnimation != null) {
            return if (theme.backAnimation == inUse.backAnimation) {
                ThemeInstallState.Installed(theme.versionCode)
            } else {
                ThemeInstallState.NotInstalled
            }
        }

        val overlays = if (theme.isUnified) theme.overlays.take(1) else theme.overlays
        val versions = overlays.associateWith { repository.getInstalledVersionCode(it.packageName) }
        val installed = versions.filterValues { it != null }.keys
        val isActive = overlays.any { overlay ->
            if (theme.isUnified) {
                overlay.targets.any { inUse.categoryThemes[it] == overlay.packageName }
            } else {
                inUse.enabledThemes[overlay.componentId] == overlay.packageName ||
                    inUse.categoryThemes[overlay.componentId] == overlay.packageName
            }
        }
        val version = overlays.firstOrNull()?.let(versions::get) ?: theme.versionCode
        return when {
            installed.isEmpty() -> ThemeInstallState.NotInstalled
            installed.size < overlays.size -> ThemeInstallState.PartiallyInstalled(
                installed.map { it.componentId }.toSet(), overlays.size
            )
            isActive -> ThemeInstallState.Installed(version)
            else -> ThemeInstallState.InstalledInactive(version)
        }
    }

    private suspend fun updateInstallStates(themes: List<Theme>) {
        val states = withContext(Dispatchers.IO) {
            val inUse = InUse()
            themes.associate { it.id to stateOf(it, inUse) }
        }
        _themeStates.update { shown ->
            states.mapValues { (id, state) -> shown[id]?.takeIf { it.isBusy } ?: state }
        }
    }

    private suspend fun showState(theme: Theme) {
        val state = withContext(Dispatchers.IO) { stateOf(theme, InUse()) }
        _themeStates.update { it + (theme.id to state) }
    }

    fun filterByCategory(categoryId: String?) {
        _uiState.update { it.copy(selectedCategory = categoryId) }
    }
    
    fun searchThemes(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun rememberSearch() {
        val query = _uiState.value.searchQuery.trim()
        if (query.length >= 2) saveSearchQuery(query)
    }
    
    fun getFilteredThemes(ignoreSearchQuery: Boolean = false): List<Theme> {
        val state = _uiState.value
        var themes = state.themes
        
        state.selectedCategory?.let { category ->
            themes = themes.filter { it.category == category }
        }
        
        if (!ignoreSearchQuery && state.searchQuery.isNotBlank()) {
            val words = state.searchQuery.lowercase().split(' ', '_').filter { it.isNotEmpty() }
            val categories = state.categories.associate { it.id to it.name }
            themes = themes.filter { theme ->
                val text = buildString {
                    append(theme.name).append(' ').append(theme.description).append(' ')
                    append(theme.author).append(' ').append(categories[theme.category])
                    theme.tags.forEach { append(' ').append(it) }
                }.lowercase()
                words.all { text.contains(it) }
            }
        }
        
        return themes
    }
    
    fun downloadTheme(theme: Theme) {
        if (theme.overlays.isEmpty()) {
            _themeStates.update { 
                it + (theme.id to ThemeInstallState.Error("No overlays available")) 
            }
            return
        }
        
        viewModelScope.launch {
            val overlaysToDownload = if (theme.isUnified) {
                listOf(theme.overlays.first())
            } else {
                theme.overlays.filter { it.enabled }
            }
            
            val downloadedFiles = mutableMapOf<String, java.io.File>()
            
            for ((index, overlay) in overlaysToDownload.withIndex()) {
                val file = downloadOverlay(theme.id, overlay) { done ->
                    val progress = (index + done) / overlaysToDownload.size
                    _themeStates.update {
                        it + (theme.id to ThemeInstallState.Downloading(progress, theme.name))
                    }
                }
                if (file == null) {
                    _themeStates.update { 
                        it + (theme.id to ThemeInstallState.Error("Failed to download ${overlay.componentId}")) 
                    }
                    return@launch
                }
                downloadedFiles[overlay.componentId] = file
            }
            
            _themeStates.update { 
                it + (theme.id to ThemeInstallState.Downloaded(downloadedFiles)) 
            }
            Log.d(TAG, "Successfully downloaded theme ${theme.name}")
            installTheme(theme)
        }
    }

    fun installTheme(theme: Theme) {
        val currentState = _themeStates.value[theme.id]
        if (currentState !is ThemeInstallState.Downloaded) {
            _themeStates.update { 
                it + (theme.id to ThemeInstallState.Error("Theme files not found. Please download again.")) 
            }
            return
        }

        val filesToInstall = currentState.files
        
        viewModelScope.launch {
            _themeStates.update { it + (theme.id to ThemeInstallState.Installing) }
            
            var installedCount = 0
            val overlays = if (theme.isUnified) {
                listOf(theme.overlays.first())
            } else {
                 theme.overlays.filter { it.enabled }
            }
            
            for (overlay in overlays) {
                val apkFile = filesToInstall[overlay.componentId]
                if (apkFile == null || !apkFile.exists()) {
                     _themeStates.update { 
                        it + (theme.id to ThemeInstallState.Error("File missing for ${overlay.componentId}")) 
                    }
                    return@launch
                }
                
                val installSuccess = installOverlay(overlay.packageName, apkFile)
                if (!installSuccess) {
                     _themeStates.update { 
                        it + (theme.id to ThemeInstallState.Error("Failed to install ${overlay.componentId}")) 
                    }
                    return@launch
                }
                
                apkFile.delete()
                installedCount++
            }
            
            if (theme.isUnified && theme.overlays.isNotEmpty()) {
                val packageName = theme.overlays.first().packageName
                val actualTargets = readTargetsFromInstalledApk(packageName)
                
                if (actualTargets.isNotEmpty()) {
                    val updatedOverlays = theme.overlays.map { overlay ->
                        overlay.copy(targets = actualTargets)
                    }
                    
                    _uiState.update { state ->
                        val updatedThemes = state.themes.map { t ->
                            if (t.id == theme.id) {
                                t.copy(overlays = updatedOverlays)
                            } else t
                        }
                        state.copy(themes = updatedThemes)
                    }
                    
                    Log.d(TAG, "Updated ${theme.name} targets from APK: $actualTargets")
                }
            }
            
            showState(_uiState.value.themes.find { it.id == theme.id } ?: theme)
            checkInstallStates()
            Log.d(TAG, "Successfully installed theme ${theme.name} - Ready to apply")
        }
    }

    private fun readTargetsFromInstalledApk(packageName: String): List<String> {
        val targets = mutableListOf<String>()
        
        try {
            val pm = getApplication<Application>().packageManager
            val resources = pm.getResourcesForApplication(packageName)
            
            val arrayToCategoryMap = mapOf(
                "target_android" to "android",
                "target_systemui" to "systemui",
                "target_wifi" to "wifi",
                "target_signal" to "signal"
            )
            
            arrayToCategoryMap.forEach { (arrayName, category) ->
                try {
                    val resId = resources.getIdentifier(arrayName, "array", packageName)
                    if (resId != 0) {
                        val array = resources.getStringArray(resId)
                        if (array.isNotEmpty()) {
                            targets.add(category)
                        }
                    }
                } catch (e: Exception) {
                }
            }
            
        } catch (e: Exception) {
            Log.e(TAG, "Failed to read targets from $packageName", e)
        }
    
        val targetOrder = listOf("android", "systemui", "wifi", "signal")
        return targetOrder.filter { it in targets }
    }

    private suspend fun downloadOverlay(
        themeId: String,
        overlay: ThemeOverlay,
        onProgress: (Float) -> Unit
    ): java.io.File? {
        var resultFile: java.io.File? = null
        onProgress(0f)

        downloadManager.downloadTheme(
            "${themeId}_${overlay.componentId}", 
            overlay.downloadUrl
        ).collect { state ->
            when (state) {
                is ThemeDownloadManager.DownloadState.Success -> {
                    resultFile = state.file
                }
                is ThemeDownloadManager.DownloadState.Progress -> {
                    val total = maxOf(state.totalBytes, overlay.fileSize)
                    if (total > 0) onProgress((state.bytesDownloaded.toFloat() / total).coerceAtMost(1f))
                }
                is ThemeDownloadManager.DownloadState.Error -> {
                    Log.e(TAG, "Download failed for ${overlay.componentId}", state.exception)
                }
                else -> {}
            }
        }
        
        return resultFile
    }
        
    private suspend fun installOverlay(packageName: String, apkFile: java.io.File): Boolean {
        var success = false
        
        installer.installTheme(apkFile, packageName).collect { result ->
            success = result is ThemeInstaller.InstallResult.Success
        }
        
        return success
    }
        
    fun disableTheme(theme: Theme) {
        if (theme.backAnimation != null) {
            useBackAnimation(theme, null)
            return
        }

        viewModelScope.launch {
            if (theme.isUnified) {
                val packageName = theme.overlays.first().packageName
                themeEngineProxy.clearIconTheme()
                themeEngineProxy.clearCategoryThemesForPackage(packageName)
                clearPendingChanges(theme.id)
            } else {
                for (overlay in theme.overlays) {
                    themeEngineProxy.clearCategoryTheme(overlay.componentId)
                }
                themeEngineProxy.notifyThemeChanged()
            }

            refreshComponentStates()
            updateInstallStates(_uiState.value.themes)
            Log.d(TAG, "Disabled theme: ${theme.name}")
        }
    }
        
    fun uninstallTheme(theme: Theme, onComplete: (() -> Unit)? = null) {
        viewModelScope.launch {
            val overlaysToUninstall = if (theme.isUnified) {
                listOf(theme.overlays.first())
            } else {
                theme.overlays
            }

            for (overlay in overlaysToUninstall) {
                if (repository.isThemeInstalled(overlay.packageName)) {
                    installer.uninstallTheme(overlay.packageName).collect { result ->
                        if (result is ThemeInstaller.InstallResult.Failure) {
                            Log.e(TAG, "Failed to uninstall ${overlay.componentId}")
                        }
                    }
                }
            }
            
            if (theme.isUnified) {
                val packageName = theme.overlays.first().packageName
                themeEngineProxy.clearIconTheme()
                themeEngineProxy.clearCategoryThemesForPackage(packageName)
            } else {
                val categories = theme.overlays.map { it.componentId }
                themeEngineProxy.disableThemeOverlays(categories)
            }
            
            refreshComponentStates()
            
            delay(500)
            updateInstallStates(_uiState.value.themes)
            
            onComplete?.invoke()
        }
    }

    private fun useBackAnimation(theme: Theme, id: String?) {
        viewModelScope.launch {
            val done = withContext(Dispatchers.IO) { themeEngineProxy.setBackAnimation(id) }
            if (done) {
                refreshComponentStates()
                updateInstallStates(_uiState.value.themes)
            } else {
                _themeStates.update {
                    it + (theme.id to ThemeInstallState.Error("Failed to apply theme"))
                }
            }
        }
    }

    private fun loadBackAnimationPicks() {
        viewModelScope.launch {
            val (custom, looks) = withContext(Dispatchers.IO) {
                themeEngineProxy.getCustomBackAnimation() to
                    themeEngineProxy.getBackAnimationLooks()
            }
            _customBackAnimation.value = custom
            _backAnimationLooks.value = looks
        }
    }

    fun showBackAnimationLook(id: String, look: ArrowLook) {
        _backAnimationLooks.update { it.with(id, look) }
    }

    fun saveBackAnimationLooks() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                themeEngineProxy.setBackAnimationLooks(_backAnimationLooks.value)
            }
        }
    }

    fun showCustomBackAnimation(look: ArrowConfig) {
        _customBackAnimation.value = look
    }

    fun saveCustomBackAnimation() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                themeEngineProxy.setCustomBackAnimation(_customBackAnimation.value)
            }
        }
    }

    fun pickBackAnimationPicture(uri: Uri) {
        viewModelScope.launch {
            val app = getApplication<Application>()
            val file = withContext(Dispatchers.IO) { BackAnimations.savePicture(app, uri) }
            if (file == null) {
                toast(R.string.back_custom_picture_failed)
                return@launch
            }
            showCustomBackAnimation(_customBackAnimation.value.copy(picture = file))
            saveCustomBackAnimation()
        }
    }

    fun applyTheme(theme: Theme) {
        if (theme.backAnimation != null) {
            useBackAnimation(theme, theme.backAnimation)
            return
        }

        if (theme.overlays.isEmpty()) {
            _themeStates.update { 
                it + (theme.id to ThemeInstallState.Error("No overlays available")) 
            }
            return
        }
        
        viewModelScope.launch {
            if (theme.isUnified) {
                val overlay = theme.overlays.first()

                val targetsToApply = _pendingComponentChanges.value[theme.id]
                    ?: overlay.targets.toSet()

                if (targetsToApply.isNotEmpty()) {
                    if (themeEngineProxy.applyThemeComponents(overlay.packageName, targetsToApply.toList())) {
                        clearPendingChanges(theme.id)
                        refreshComponentStates()
                        updateInstallStates(_uiState.value.themes)
                        Log.d(TAG, "Applied unified theme components: ${theme.name}")
                    } else {
                        _themeStates.update { 
                            it + (theme.id to ThemeInstallState.Error("Failed to apply theme")) 
                        }
                    }
                } else {
                     Log.w(TAG, "Attempted to apply theme ${theme.name} with no targets selected")
                }
            } else {
                var success = true
                for (overlay in theme.overlays) {
                    val category = overlay.componentId
                    if (!themeEngineProxy.setCategoryTheme(category, overlay.packageName)) {
                        success = false
                    }
                }
                if (success) {
                    themeEngineProxy.notifyThemeChanged()
                    refreshComponentStates()
                    updateInstallStates(_uiState.value.themes)
                    Log.d(TAG, "Applied overlay theme: ${theme.name}")
                } else {
                    _themeStates.update {
                        it + (theme.id to ThemeInstallState.Error("Failed to apply theme"))
                    }
                }
            }
        }
    }
        
    fun toggleComponent(theme: Theme, componentId: String, enabled: Boolean) {
        if (!theme.isUnified) return
        
        val themeId = theme.id
        
        val isThemeActive = _themeStates.value[themeId] is ThemeInstallState.Installed
        
        val initialState = _initialComponentStates.value[themeId] ?: if (isThemeActive) {
            val themePackage = theme.overlays.firstOrNull()?.packageName
            val currentCategoryThemes = _categoryThemes.value
            
            _enabledComponents.value.filter { componentId ->
                currentCategoryThemes[componentId] == themePackage
            }.intersect(theme.overlays.firstOrNull()?.targets?.toSet() ?: emptySet())
        } else {
            theme.overlays.firstOrNull()?.targets?.toSet() ?: emptySet()
        }.also { initial ->
            _initialComponentStates.update { it + (themeId to initial) }
        }
        
        val currentPending = _pendingComponentChanges.value[themeId] ?: initialState
        
        val newPending = if (enabled) {
            currentPending + componentId
        } else {
            currentPending - componentId
        }
        
        if (newPending == initialState) {
            _pendingComponentChanges.update { it - themeId }
            _initialComponentStates.update { it - themeId }
        } else {
            _pendingComponentChanges.update { it + (themeId to newPending) }
        }
        
        Log.d(TAG, "Pending component toggle: $componentId -> $enabled for ${theme.name}, has actual changes: ${newPending != initialState}")
    }
        
    fun hasPendingChanges(themeId: String): Boolean {
        return _pendingComponentChanges.value.containsKey(themeId)
    }
        
    fun getPendingComponents(themeId: String): Set<String> {
        return _pendingComponentChanges.value[themeId] ?: _enabledComponents.value
    }

    fun applyPendingChanges(theme: Theme) {
        if (!theme.isUnified) return
        
        val themeId = theme.id
        val pending = _pendingComponentChanges.value[themeId] ?: return

        if (pending.isEmpty()) {
            disableTheme(theme)
            return
        }

        viewModelScope.launch {
                val overlay = theme.overlays.firstOrNull() ?: return@launch
                val success = themeEngineProxy.applyThemeComponents(overlay.packageName, pending.toList())
                
                if (success) {
                    _pendingComponentChanges.update { it - themeId }
                    _initialComponentStates.update { it - themeId }
                    refreshComponentStates()
                    updateInstallStates(_uiState.value.themes)
                    Log.d(TAG, "Applied pending changes for ${theme.name}: $pending")
                } else {
                    Log.e(TAG, "Failed to apply pending changes for ${theme.name}")
                }
        }
    }
        
    fun clearPendingChanges(themeId: String) {
        _pendingComponentChanges.update { it - themeId }
        _initialComponentStates.update { it - themeId }
    }
        
    fun isComponentEnabled(componentId: String): Boolean {
        return _enabledComponents.value.contains(componentId)
    }
        
    fun getEnabledComponents(): List<String> {
        return themeEngineProxy.getIconThemeTargets()
    }
        
    fun applyThemeComponents(theme: Theme, selectedCategories: List<String>) {
        if (!theme.isUnified || theme.overlays.isEmpty()) return
        
        viewModelScope.launch {
            val packageName = theme.overlays.first().packageName
            
            val success = themeEngineProxy.applyThemeComponents(packageName, selectedCategories)
            if (success) {
                Log.d(TAG, "Applied ${selectedCategories.size} categories from ${theme.name}")
                refreshComponentStates()
                updateInstallStates(_uiState.value.themes)
            } else {
                Log.e(TAG, "Failed to apply theme components from ${theme.name}")
            }
        }
    }
        
    fun getCategoryThemes(): Map<String, String> {
        return _categoryThemes.value
    }
        
    fun isCategoryFromTheme(category: String, packageName: String): Boolean {
        return themeEngineProxy.getCategoryTheme(category) == packageName
    }

    fun getCategoryThemePackage(category: String): String? {
        return themeEngineProxy.getCategoryTheme(category)
    }
    
    fun clearCategoryTheme(category: String) {
        viewModelScope.launch {
            themeEngineProxy.clearCategoryTheme(category)
            refreshComponentStates()
            updateInstallStates(_uiState.value.themes)
        }
    }
    
    fun clearError(themeId: String) {
        val theme = _uiState.value.themes.find { it.id == themeId } ?: return
        if (_themeStates.value[themeId] !is ThemeInstallState.Error) return
        viewModelScope.launch { showState(theme) }
    }

    fun loadIconPacks() {
        viewModelScope.launch {
            val (packs, currentPack) = withContext(Dispatchers.IO) {
                repository.getInstalledIconPacks() to themeEngineProxy.getIconPack()
            }
            _uiState.update {
                it.copy(
                    iconPacks = packs,
                    currentIconPack = currentPack
                )
            }
        }
    }

    fun applyIconPack(packageName: String) {
        viewModelScope.launch {
            val success = withContext(Dispatchers.IO) {
                if (packageName.isEmpty()) themeEngineProxy.clearIconPack()
                else themeEngineProxy.setIconPack(packageName)
            }
            if (success) {
                _uiState.update { it.copy(currentIconPack = if (packageName.isEmpty()) null else packageName) }
            }
        }
    }

    fun loadThemedIconStyle() {
        viewModelScope.launch {
            val (style, enabled) = withContext(Dispatchers.IO) {
                themeEngineProxy.getThemedIconStyle() to themeEngineProxy.isThemedIconsEnabled()
            }
            _uiState.update {
                it.copy(
                    themedIconStyle = style,
                    themedIconsEnabled = enabled
                )
            }
        }
    }

    fun setThemedIconStyle(style: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { themeEngineProxy.setThemedIconStyle(style) }
            _uiState.update { it.copy(themedIconStyle = style) }
        }
    }

    fun setThemedIconsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                themeEngineProxy.setThemedIconsEnabled(enabled)
                if (enabled) themeEngineProxy.setIconPack("")
            }
            _uiState.update { it.copy(themedIconsEnabled = enabled) }
            if (enabled) {
                _uiState.update { it.copy(currentIconPack = null) }
            }
        }
    }
    
    private fun loadSearchHistory() {
        viewModelScope.launch {
            val history = withContext(Dispatchers.IO) {
                val historyJson = sharedPrefs.getString(KEY_SEARCH_HISTORY, null)
                    ?: return@withContext null
                runCatching {
                    val jsonArray = JSONArray(historyJson)
                    val list = mutableListOf<String>()
                    for (i in 0 until jsonArray.length()) {
                        list.add(jsonArray.getString(i))
                    }
                    list
                }.onFailure { Log.e(TAG, "Failed to load search history", it) }
                    .getOrDefault(emptyList())
            }
            if (history != null) _searchHistory.value = history
        }
    }
    
    private fun saveSearchQuery(query: String) {
        val currentHistory = _searchHistory.value.toMutableList()
        
        currentHistory.remove(query)
        
        currentHistory.add(0, query)
        
        if (currentHistory.size > MAX_SEARCH_HISTORY) {
            currentHistory.removeAt(currentHistory.size - 1)
        }
        
        _searchHistory.value = currentHistory
        
        try {
            val jsonArray = org.json.JSONArray(currentHistory)
            sharedPrefs.edit()
                .putString(KEY_SEARCH_HISTORY, jsonArray.toString())
                .apply()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to save search history", e)
        }
    }
    
    fun removeSearchHistoryItem(query: String) {
        val currentHistory = _searchHistory.value.toMutableList()
        currentHistory.remove(query)
        _searchHistory.value = currentHistory
        
        try {
            val jsonArray = org.json.JSONArray(currentHistory)
            sharedPrefs.edit()
                .putString(KEY_SEARCH_HISTORY, jsonArray.toString())
                .apply()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to update search history", e)
        }
    }
    
    fun getThemeEngineProxy(): ThemeEngineProxy = themeEngineProxy

    fun clearSearchHistory() {
        _searchHistory.value = emptyList()
        sharedPrefs.edit()
            .remove(KEY_SEARCH_HISTORY)
            .apply()
    }
}

data class ThemeStoreUiState(
    val isLoading: Boolean = true,
    val themes: List<Theme> = emptyList(),
    val categories: List<ThemeCategory> = emptyList(),
    val selectedCategory: String? = null,
    val searchQuery: String = "",
    val isRefreshing: Boolean = false,
    val isOffline: Boolean = false,
    val hasStoreThemes: Boolean = false,
    val featured: List<Theme> = emptyList(),
    val iconPacks: List<IconPack> = emptyList(),
    val currentIconPack: String? = null,
    val themedIconStyle: String = ThemeEngineProxy.Companion.ThemedIconStyle.AXION,
    val themedIconsEnabled: Boolean = false
)
