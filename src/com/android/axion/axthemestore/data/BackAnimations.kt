/*
 * Copyright (C) 2026 Alch3myOS
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.axion.axthemestore.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import android.util.Log
import com.android.axion.axthemestore.data.model.StandardComponents
import com.android.axion.axthemestore.data.model.Theme
import com.android.systemui.backarrow.Styles
import java.io.File
import java.io.IOException

/**
 * eddro22's animations for the back gesture, as themes next to the ones that can be
 * downloaded. They are a part of the ROM: System UI draws them, so there's nothing to install.
 */
object BackAnimations {
    private const val TAG = "BackAnimations"
    private const val AUTHOR = "eddro22"

    private const val PICTURES = "/sdcard/Alch3myOS/back_animation"
    private const val MAX_SIDE = 512
    private const val MAX_BYTES = 16L * 1024 * 1024

    val themes: List<Theme> by lazy {
        Styles.all.map { style ->
            Theme(
                id = "back_animation_${style.id}",
                name = style.name,
                description = style.blurb,
                author = AUTHOR,
                version = "1.0.0",
                versionCode = 1,
                category = StandardComponents.BACK_GESTURE,
                tags = listOf(StandardComponents.BACK_GESTURE, "gesture", style.id),
                backAnimation = style.id,
            )
        }
    }

    fun savePicture(context: Context, uri: Uri): String? =
        try {
            val folder = File(PICTURES)
            if (!folder.isDirectory && !folder.mkdirs()) throw IOException("No folder $folder")
            var moves = false
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            val picture =
                ImageDecoder.decodeDrawable(source) { decoder, info, _ ->
                    moves = info.isAnimated
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val scale =
                        MAX_SIDE / maxOf(info.size.width, info.size.height).toFloat()
                    if (scale < 1f) {
                        decoder.setTargetSize(
                            (info.size.width * scale).toInt().coerceAtLeast(1),
                            (info.size.height * scale).toInt().coerceAtLeast(1),
                        )
                    }
                }
            val file = File(folder, "picture_${System.currentTimeMillis()}")
            if (moves) {
                copy(context, uri, file)
            } else {
                val bitmap = (picture as BitmapDrawable).bitmap
                file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
            folder.listFiles()?.forEach { if (it != file) it.delete() }
            file.path
        } catch (e: IOException) {
            Log.w(TAG, "Couldn't use the picture", e)
            null
        } catch (e: RuntimeException) {
            Log.w(TAG, "Couldn't use the picture", e)
            null
        }

    private fun copy(context: Context, uri: Uri, file: File) {
        val input = context.contentResolver.openInputStream(uri) ?: throw IOException("Gone: $uri")
        var fits = true
        input.use { from ->
            file.outputStream().use { to ->
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                var copied = 0L
                while (fits) {
                    val read = from.read(buffer)
                    if (read < 0) break
                    to.write(buffer, 0, read)
                    copied += read
                    fits = copied <= MAX_BYTES
                }
            }
        }
        if (!fits) {
            file.delete()
            throw IOException("More than $MAX_BYTES bytes")
        }
    }
}
