/*
 * Copyright (C) 2026 Alch3myOS
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.axion.axthemestore.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.android.axion.axthemestore.R
import com.android.systemui.backarrow.ArrowConfig
import com.android.systemui.backarrow.ArrowLook

private val COLOURS =
    listOf(
        ArrowLook.OWN to R.string.back_look_own,
        ArrowLook.WALLPAPER to R.string.back_look_wallpaper,
        ArrowLook.PICKED to R.string.back_look_picked,
    )

private val SIZES =
    listOf(
        ArrowLook.SMALL to R.string.back_look_small,
        ArrowLook.NORMAL to R.string.back_look_normal,
        ArrowLook.LARGE to R.string.back_look_large,
    )

@Composable
fun ColumnScope.BackAnimationLook(
    id: String,
    onChange: (ArrowLook) -> Unit,
    onChanged: () -> Unit,
) {
    val picks = LocalBackAnimationPicks.current
    val look = picks.looks[id]
    fun change(next: ArrowLook) {
        onChange(next)
        onChanged()
    }

    @Composable
    fun Choices(names: List<Pair<ArrowLook, Int>>) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((choice, name) in names) {
                val picked = choice == look
                Choice(
                    name = stringResource(name),
                    picked = picked,
                    onClick = { change(choice) },
                    modifier = Modifier.weight(1f),
                ) {
                    BackAnimationPreview(
                        style = id,
                        modifier = Modifier.fillMaxSize(),
                        config = picks.config(id, choice),
                        animate = false,
                    )
                }
            }
        }
    }

    if (id != ArrowConfig.CUSTOM) {
        Title(R.string.back_look_colours)
        Choices(COLOURS.map { (colours, name) -> look.copy(colours = colours) to name })
        if (look.colours == ArrowLook.PICKED) {
            Column(Modifier.padding(top = 16.dp)) {
                TwoColours(
                    primary = look.primary,
                    secondary = look.secondary,
                    onChange = { pulling, ready ->
                        onChange(look.copy(primary = pulling, secondary = ready))
                    },
                    onChanged = onChanged,
                )
            }
        }
        Spacer(Modifier.height(16.dp))
    }

    Title(R.string.back_look_size)
    Choices(SIZES.map { (size, name) -> look.copy(size = size) to name })
    Spacer(Modifier.height(24.dp))
}
