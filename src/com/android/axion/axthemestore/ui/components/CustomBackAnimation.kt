/*
 * Copyright (C) 2026 Alch3myOS
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.axion.axthemestore.ui.components

import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.android.axion.axthemestore.R
import com.android.systemui.backarrow.ArrowConfig

private val SHAPES =
    listOf(
        "chevron" to R.string.back_custom_chevron,
        "double" to R.string.back_custom_double,
        "arrow" to R.string.back_custom_arrow,
        "dot" to R.string.back_custom_dot,
    )

/** eddro22's pairs of colours: for pulling and for ready. */
private val PAIRS =
    listOf(
        Triple("Neon", 0xFF00E5FF.toInt(), 0xFFFF2BD6.toInt()),
        Triple("Aurora", 0xFF3DFFA8.toInt(), 0xFF4D7CFF.toInt()),
        Triple("Solar", 0xFFFF8A00.toInt(), 0xFFFFE14D.toInt()),
        Triple("Ice", 0xFFE8F6FF.toInt(), 0xFF5CD6FF.toInt()),
        Triple("Ultraviolet", 0xFF9D5CFF.toInt(), 0xFFFF4DA6.toInt()),
        Triple("Crimson", 0xFFFF2E4D.toInt(), 0xFFFF9E7A.toInt()),
        Triple("Matrix", 0xFF00FF87.toInt(), 0xFF60EFFF.toInt()),
        Triple("Vapor", 0xFFFF6B9D.toInt(), 0xFF7B61FF.toInt()),
    )

private val HUES = List(7) { Color(android.graphics.Color.HSVToColor(floatArrayOf(it * 60f, 1f, 1f))) }

@Composable
fun ColumnScope.CustomBackAnimation(
    look: ArrowConfig,
    onChange: (ArrowConfig) -> Unit,
    onChanged: () -> Unit,
    onPicture: (Uri) -> Unit,
) {
    fun change(next: ArrowConfig) {
        onChange(next)
        onChanged()
    }

    Title(R.string.back_custom_shape)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SHAPES.forEach { (id, name) ->
            Choice(
                name = stringResource(name),
                picked = look.picture.isEmpty() && look.customShape == id,
                onClick = { change(look.copy(customShape = id, picture = "")) },
                modifier = Modifier.weight(1f),
            ) {
                BackAnimationPreview(
                    style = ArrowConfig.CUSTOM,
                    modifier = Modifier.fillMaxSize(),
                    config = look.copy(customShape = id, picture = ""),
                    animate = false,
                )
            }
        }
        PictureChoice(look, onPicture, Modifier.weight(1f))
    }

    Row(
        modifier =
            Modifier.fillMaxWidth()
                .padding(top = 8.dp)
                .toggleable(look.customBlob, role = Role.Switch) {
                    change(look.copy(customBlob = it))
                }
                .heightIn(min = 56.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.back_custom_bulge),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f),
        )
        Switch(checked = look.customBlob, onCheckedChange = null)
    }

    Title(R.string.back_custom_colours)
    TwoColours(
        primary = look.primary,
        secondary = look.secondary,
        onChange = { pulling, ready ->
            onChange(look.copy(primary = pulling, secondary = ready))
        },
        onChanged = onChanged,
    )
    Spacer(Modifier.height(8.dp))
}

/** The colours for pulling and for ready: eddro22's pairs, or any others. */
@Composable
internal fun ColumnScope.TwoColours(
    primary: Int,
    secondary: Int,
    onChange: (Int, Int) -> Unit,
    onChanged: () -> Unit,
) {
    var editing by remember { mutableIntStateOf(0) }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        PAIRS.forEach { (name, pulling, ready) ->
            val picked = primary == pulling && secondary == ready
            Box(
                Modifier.size(36.dp)
                    .border(
                        if (picked) 3.dp else 0.dp,
                        if (picked) MaterialTheme.colorScheme.primary else Color.Transparent,
                        CircleShape,
                    )
                    .padding(5.dp)
                    .clip(CircleShape)
                    .selectable(picked, role = Role.RadioButton) {
                        onChange(pulling, ready)
                        onChanged()
                    }
                    .semantics { contentDescription = name }
                    .drawBehind {
                        drawRect(Color(pulling))
                        drawRect(Color(ready), topLeft = Offset(size.width / 2f, 0f))
                    }
            )
        }
    }
    Spacer(Modifier.height(16.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Swatch(
            stringResource(R.string.back_custom_pulling),
            primary,
            editing == 0,
            { editing = 0 },
            Modifier.weight(1f),
        )
        Swatch(
            stringResource(R.string.back_custom_ready),
            secondary,
            editing == 1,
            { editing = 1 },
            Modifier.weight(1f),
        )
    }
    ColourBars(
        colour = if (editing == 0) primary else secondary,
        onChange = { next ->
            if (editing == 0) onChange(next, secondary) else onChange(primary, next)
        },
        onChanged = onChanged,
    )
}

@Composable
internal fun Title(text: Int) {
    Text(
        text = stringResource(text),
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.Medium,
        modifier = Modifier.padding(top = 8.dp, bottom = 8.dp),
    )
}

@Composable
internal fun Choice(
    name: String,
    picked: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    picture: @Composable () -> Unit,
) {
    val ring = if (picked) MaterialTheme.colorScheme.primary else Color.Transparent
    Column(
        modifier = modifier.selectable(picked, role = Role.RadioButton, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier =
                Modifier.fillMaxWidth()
                    .aspectRatio(1f)
                    .border(3.dp, ring, MaterialTheme.shapes.large)
                    .padding(5.dp)
                    .clip(MaterialTheme.shapes.medium),
            contentAlignment = Alignment.Center,
        ) {
            picture()
        }
        Text(
            text = name,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

@Composable
private fun PictureChoice(look: ArrowConfig, onPicture: (Uri) -> Unit, modifier: Modifier) {
    val pick =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {
            if (it != null) onPicture(it)
        }
    val pickElsewhere =
        rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) {
            if (it != null) onPicture(it)
        }
    Choice(
        name = stringResource(R.string.back_custom_picture),
        picked = look.picture.isNotEmpty(),
        onClick = {
            try {
                pick.launch(arrayOf("image/*"))
            } catch (e: ActivityNotFoundException) {
                try {
                    pickElsewhere.launch("image/*")
                } catch (e: ActivityNotFoundException) {
                }
            }
        },
        modifier = modifier,
    ) {
        if (look.picture.isNotEmpty()) {
            BackAnimationPreview(ArrowConfig.CUSTOM, Modifier.fillMaxSize(), look)
        } else {
            Box(
                Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainerHighest),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Default.AddPhotoAlternate,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun Swatch(
    name: String,
    colour: Int,
    picked: Boolean,
    onClick: () -> Unit,
    modifier: Modifier,
) {
    Row(
        modifier =
            modifier
                .clip(MaterialTheme.shapes.large)
                .background(
                    if (picked) MaterialTheme.colorScheme.secondaryContainer
                    else MaterialTheme.colorScheme.surfaceContainerHighest
                )
                .selectable(picked, role = Role.Tab, onClick = onClick)
                .heightIn(min = 52.dp)
                .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(28.dp).clip(CircleShape).background(Color(colour)))
        Text(text = name, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun ColourBars(colour: Int, onChange: (Int) -> Unit, onChanged: () -> Unit) {
    var hsv by remember { mutableStateOf(toHsv(colour)) }
    val known = remember { intArrayOf(colour) }
    if (known[0] != colour) {
        known[0] = colour
        hsv = toHsv(colour)
    }
    fun at(hue: Float = hsv[0], strength: Float = hsv[1], brightness: Float = hsv[2]) =
        floatArrayOf(hue, strength, brightness)
    fun set(next: FloatArray) {
        hsv = next
        known[0] = android.graphics.Color.HSVToColor(next)
        onChange(known[0])
    }
    fun shade(hsv: FloatArray) = Color(android.graphics.Color.HSVToColor(hsv))

    Bar(R.string.back_custom_hue, hsv[0] / 360f, HUES, { set(at(hue = it * 360f)) }, onChanged)
    Bar(
        R.string.back_custom_strength,
        hsv[1],
        listOf(shade(at(strength = 0f)), shade(at(strength = 1f))),
        { set(at(strength = it)) },
        onChanged,
    )
    Bar(
        R.string.back_custom_brightness,
        hsv[2],
        listOf(Color.Black, shade(at(brightness = 1f))),
        { set(at(brightness = it)) },
        onChanged,
    )
}

private fun toHsv(colour: Int) =
    FloatArray(3).also { android.graphics.Color.colorToHSV(colour, it) }

@Composable
private fun Bar(
    name: Int,
    value: Float,
    colours: List<Color>,
    onChange: (Float) -> Unit,
    onChanged: () -> Unit,
    knob: Dp = 14.dp,
) {
    val title = stringResource(name)
    val change by rememberUpdatedState(onChange)
    val changed by rememberUpdatedState(onChanged)
    Spacer(
        Modifier.fillMaxWidth()
            .height(48.dp)
            .systemGestureExclusion()
            .semantics {
                contentDescription = title
                progressBarRangeInfo = ProgressBarRangeInfo(value, 0f..1f)
                setProgress { next ->
                    change(next.coerceIn(0f, 1f))
                    changed()
                    true
                }
            }
            .pointerInput(Unit) {
                val end = knob.toPx()
                fun move(x: Float) =
                    change(((x - end) / (size.width - 2 * end)).coerceIn(0f, 1f))
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val drag = awaitHorizontalTouchSlopOrCancellation(down.id) { it, _ -> it.consume() }
                    if (drag != null) {
                        move(drag.position.x)
                        horizontalDrag(drag.id) {
                            move(it.position.x)
                            it.consume()
                        }
                        changed()
                    } else if (currentEvent.changes.all { !it.pressed && !it.isConsumed }) {
                        move(down.position.x)
                        changed()
                    }
                }
            }
            .drawBehind {
                val end = knob.toPx()
                val from = Offset(end, center.y)
                val to = Offset(size.width - end, center.y)
                drawLine(
                    Brush.horizontalGradient(colours, from.x, to.x),
                    from,
                    to,
                    strokeWidth = 16.dp.toPx(),
                    cap = StrokeCap.Round,
                )
                val at = Offset(from.x + (to.x - from.x) * value, center.y)
                drawCircle(Color.Black.copy(alpha = .25f), end + 1.dp.toPx(), at)
                drawCircle(Color.White, end, at)
            }
    )
}
