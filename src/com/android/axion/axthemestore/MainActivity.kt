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

package com.android.axion.axthemestore

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.android.axion.axthemestore.ui.MainScreen
import com.android.axion.axthemestore.ui.components.BackAnimationPicks
import com.android.axion.axthemestore.ui.components.LocalBackAnimationPicks
import com.android.axion.axthemestore.ui.theme.AxThemeStoreTheme
import com.android.axion.axthemestore.viewmodel.ThemeStoreViewModel
import com.android.systemui.backarrow.ArrowLooks

class MainActivity : ComponentActivity() {
    
    private val viewModel: ThemeStoreViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            AxThemeStoreTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    val custom by viewModel.customBackAnimation.collectAsStateWithLifecycle()
                    val looks by viewModel.backAnimationLooks.collectAsStateWithLifecycle()
                    val context = LocalContext.current
                    val wallpaper =
                        remember(context, LocalConfiguration.current) {
                            ArrowLooks.wallpaper(context)
                        }
                    val picks =
                        remember(custom, looks, wallpaper) {
                            BackAnimationPicks(custom, looks, wallpaper)
                        }
                    CompositionLocalProvider(LocalBackAnimationPicks provides picks) {
                        MainScreen(viewModel = viewModel)
                    }
                }
            }
        }
    }
}
