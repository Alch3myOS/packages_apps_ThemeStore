/*
 * Copyright (C) 2026 Alch3myOS
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.axion.axthemestore.ui.components

import android.animation.ValueAnimator
import android.graphics.Canvas
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.res.stringResource
import com.android.axion.axthemestore.R
import com.android.systemui.backarrow.ArrowConfig
import com.android.systemui.backarrow.ArrowGesture
import com.android.systemui.backarrow.ArrowLook
import com.android.systemui.backarrow.ArrowLooks
import com.android.systemui.backarrow.ArrowPainter
import com.android.systemui.backarrow.Styles
import com.android.systemui.backarrow.easeIn
import com.android.systemui.backarrow.smooth
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine

@Immutable
data class BackAnimationPicks(
    val custom: ArrowConfig = ArrowConfig(style = ArrowConfig.CUSTOM),
    val looks: ArrowLooks = ArrowLooks(),
    val wallpaper: Pair<Int, Int> = custom.primary to custom.secondary,
) {
    fun config(id: String, look: ArrowLook = looks[id]): ArrowConfig {
        if (id == ArrowConfig.CUSTOM) return custom.copy(size = look.size)
        val style = Styles.find(id) ?: return ArrowConfig(style = id)
        return ArrowLooks().with(id, look).config(style) { wallpaper }
    }
}

val LocalBackAnimationPicks = compositionLocalOf { BackAnimationPicks() }

private val GROUND = Color(0xFF0B0D18)
private val DAY = Color(0xFFF7F8FC)

private const val FRAME_MS = 33L
private const val EARLY_MS = 5L
private const val SCROLL_MS = 120L
private const val READ_MS = 500L

@Composable
fun BackAnimationPreview(
    style: String,
    modifier: Modifier = Modifier,
    config: ArrowConfig = LocalBackAnimationPicks.current.config(style),
    animate: Boolean = true,
    bothEdges: Boolean = false,
) {
    val left = remember(style) { ArrowPainter() }
    val right = if (bothEdges) remember(style) { ArrowPainter() } else null
    val back = stringResource(R.string.back)
    val motion = rememberMotion(style, animate)
    if (!motion.moves && config.picture.isNotEmpty()) {
        LaunchedEffect(config.picture) {
            delay(READ_MS)
            motion.drawAgain()
        }
    }

    Spacer(
        modifier
            .then(motion.modifier)
            .background(GROUND)
            .drawWithCache {
                val square = size.height > size.width * .8f
                val scale = size.width / density / if (square) 108f else 258f
                val middle = size.width / 2f
                for (painter in listOfNotNull(left, right)) {
                    painter.config = config.copy(size = config.size * scale)
                    painter.state.label = back.uppercase(Locale.getDefault())
                    painter.state.y = size.height / 2f
                    painter.state.trigger = size.width * if (square) .55f else .24f
                }
                right?.state?.let {
                    it.side = -1
                    it.edgeX = size.width
                    it.light = 1f
                }
                onDrawBehind {
                    val now = motion.seconds
                    if (right == null) {
                        drawIntoCanvas { left.swipe(it.nativeCanvas, density, now) }
                        return@onDrawBehind
                    }
                    drawRect(DAY, topLeft = Offset(middle, 0f))
                    clipRect(right = middle) {
                        drawIntoCanvas { left.swipe(it.nativeCanvas, density, now) }
                    }
                    clipRect(left = middle) {
                        drawIntoCanvas {
                            val then = if (motion.moves) now + SWIPE / 2f else now
                            right.swipe(it.nativeCanvas, density, then)
                        }
                    }
                }
            }
    )
}

@Composable
internal fun rememberMotion(key: String, animate: Boolean = true): Motion {
    val motion = remember(key, animate) {
        Motion(key.hashCode().mod(2400), animate && ValueAnimator.areAnimatorsEnabled())
    }
    if (motion.moves && motion.seen) {
        LaunchedEffect(motion) {
            pacedFrames(motion)
        }
    }
    return motion
}

private suspend fun pacedFrames(motion: Motion): Nothing {
    val main = Handler(Looper.getMainLooper())
    while (true) {
        val rest = withFrameMillis {
            motion.onFrame(it)
            motion.restAt(it)
        }
        if (rest <= 0) continue
        suspendCancellableCoroutine { caller ->
            val go = Runnable { caller.resume(Unit) }
            main.postDelayed(go, rest)
            caller.invokeOnCancellation { main.removeCallbacks(go) }
        }
    }
}

internal class Motion(private val offset: Int, val moves: Boolean) {
    var seen by mutableStateOf(false)
        private set

    private var time by mutableLongStateOf(0L)
    private var last = 0L
    private val scroll = Scroll()

    val seconds: Float
        get() {
            val at = (time + offset) % 600_000L
            return if (moves) at / 1000f else STILL
        }

    val modifier =
        Modifier.onGloballyPositioned { place ->
                seen = !place.boundsInWindow().isEmpty
                scroll.to(place.positionInWindow())
            }
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }

    fun onFrame(now: Long) {
        val turn = (now + offset) / FRAME_MS
        if (turn != last && now - scroll.at > SCROLL_MS) {
            last = turn
            time = now
        }
    }

    fun restAt(now: Long): Long =
        maxOf(FRAME_MS - (now + offset) % FRAME_MS, scroll.at + SCROLL_MS - now) - EARLY_MS

    fun drawAgain() {
        time++
    }
}

private class Scroll {
    var at = 0L
        private set

    private var place = Offset.Unspecified

    fun to(next: Offset) {
        if (next == place) return
        if (place != Offset.Unspecified) at = SystemClock.uptimeMillis()
        place = next
    }
}

private const val SWIPE = 2.4f
private const val PULL = .8f
private const val LET_GO = 1.85f
private const val END = .4f
private const val STILL = 1.4f
private const val HALF = PI.toFloat() / 2f
private const val FAR = 1.35f
private val READY = PULL * asin(1f / FAR) / HALF

internal fun swing(seconds: Float) = sin(PI.toFloat() * (seconds % 2.4f) / 2.4f)

private fun ArrowPainter.swipe(canvas: Canvas, density: Float, seconds: Float) {
    val at = seconds % SWIPE
    val end = (at - LET_GO) / END
    if (end >= 1f) return
    state.pull = state.trigger * FAR * sin((at / PULL).coerceAtMost(1f) * HALF)
    state.ready = smooth((at - READY) * 1000f / ArrowGesture.READY_MS)
    state.time = at
    state.quick = (at - READY - ArrowGesture.READY_MS / 2000f).coerceAtLeast(0f)
    state.end = end.coerceAtLeast(0f)
    state.alpha = 1f - easeIn(state.end)
    draw(canvas, density)
}
