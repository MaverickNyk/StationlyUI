package com.stationly.app.ui.util

import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * Scrolls a single line of text sideways when it does not fit. Use this, NEVER
 * `Modifier.basicMarquee()`.
 *
 * ## Why not basicMarquee (crash, Android 9, 2.0 build 10)
 * Play Console, 2026-12: "IllegalStateException: LayoutNode should be attached
 * to an owner" in `MarqueeModifierNode.draw`, 3 times on a Samsung Galaxy J7
 * Prime2 (Android 9). `basicMarquee` draws its text into a GraphicsLayer. Below
 * Android 10 Compose backs that layer with a View (`ViewLayer`), which records
 * the drawing LATER, in the View's own draw pass. When the text has just left
 * the screen (the home status strip swaps lines every 8 s), that late recording
 * runs on a node that is already detached, and Compose throws. Android 10 and
 * newer record at once (RenderNode), so it never happened there.
 *
 * This draws the text directly in the normal draw pass, twice for the seamless
 * loop, with no layer of its own, so nothing can run after the text is gone.
 *
 * Matches `basicMarquee`'s defaults, so it looks the same: 30 dp a second, a
 * 1.2 s pause before each pass, a gap of a third of the width between the end
 * and the next start, and 3 passes, then it rests at the start.
 *
 * The offset is read only in the draw phase, so scrolling repaints the text and
 * never recomposes or re-lays-out anything.
 *
 * ## On a board
 * Inside a [com.stationly.app.ui.common.LedBoard] the text moves one whole dot
 * at a time, [LED_DOTS_PER_SECOND] of them a second, so that its letters are
 * always on lamps, as a station's scrolling line is. That is also fewer
 * repaints: one per dot rather than one per frame.
 *
 * [onRead] turns it into one of several lines taking turns: called once the
 * text has gone past, or after [holdMillis] where it fits and never moves.
 */
fun Modifier.boardMarquee(
    velocity: Dp = 30.dp,
    delayMillis: Long = 1_200L,
    iterations: Int = 3,
    holdMillis: Long = 7_000L,
    onRead: (() -> Unit)? = null,
): Modifier = composed {
    var containerPx by remember { mutableIntStateOf(0) }
    var contentPx by remember { mutableIntStateOf(0) }
    val offset = remember { Animatable(0f) }
    val dot = com.stationly.app.ui.common.LocalLedGrid.current?.takeUnless { it.classic }?.dotPx ?: 0
    val pxPerSecond = if (dot > 0) dot * LED_DOTS_PER_SECOND else with(LocalDensity.current) { velocity.toPx() }
    val overflows = containerPx in 1 until contentPx
    val gapPx = if (dot > 0) (containerPx / 3 / dot * dot).toFloat() else containerPx / 3f
    val shift = remember(dot) { derivedStateOf { if (dot > 0) (offset.value / dot).toInt() * dot.toFloat() else offset.value } }

    val still = LocalStillFrame.current
    val read by rememberUpdatedState(onRead)
    LaunchedEffect(overflows, contentPx, containerPx, still, onRead != null) {
        offset.snapTo(0f)
        if (still || containerPx == 0) return@LaunchedEffect
        if (!overflows) {
            if (onRead != null) { delay(holdMillis); read?.invoke() }
            return@LaunchedEffect
        }
        val distance = contentPx + gapPx
        val durationMs = (distance / pxPerSecond * 1000f).toInt().coerceAtLeast(1)
        // At real speed even when the phone's animations are turned off
        // (Developer options, or Remove animations in Accessibility): that
        // setting finishes every Compose animation at once, so the text never
        // moved and a long reason was never readable. basicMarquee does the
        // same, for the same reason.
        withContext(FullSpeed) {
            repeat(if (onRead != null) 1 else iterations) {
                delay(delayMillis)
                offset.animateTo(distance, tween(durationMs, easing = LinearEasing))
                offset.snapTo(0f)
            }
        }
        read?.invoke()
    }

    this
        .clipToBounds()
        .layout { measurable, constraints ->
            // Measured at its full width, shown at the width it was given.
            val placeable = measurable.measure(constraints.copy(minWidth = 0, maxWidth = Constraints.Infinity))
            val width = constraints.constrainWidth(placeable.width)
            if (containerPx != width) containerPx = width
            if (contentPx != placeable.width) contentPx = placeable.width
            layout(width, placeable.height) { placeable.place(0, 0) }
        }
        .drawWithContent {
            val x = shift.value
            if (x == 0f || !overflows) {
                drawContent()
            } else {
                translate(left = -x) { this@drawWithContent.drawContent() }
                translate(left = contentPx + gapPx - x) { this@drawWithContent.drawContent() }
            }
        }
}

/** How fast a board's line scrolls: about six letters a second, a station sign's pace. */
private const val LED_DOTS_PER_SECOND = 30f

/** Animation speed 1, whatever the phone's animation setting says. */
private object FullSpeed : MotionDurationScale {
    override val scaleFactor: Float get() = 1f
}

/**
 * True where a board is drawn as a still picture (a preview beside the one in
 * focus): marquees and clocks hold still there, so a row of live previews
 * does not run a dozen animations nobody is looking at.
 */
val LocalStillFrame = staticCompositionLocalOf { false }

/**
 * The camera cutout the screensaver keeps clear of. Null = this window's own
 * (`WindowInsets.displayCutout`). The designer's preview provides zero: the
 * settings phone's notch is not the screensaver's, and `consumeWindowInsets`
 * did not reach the layouts that read the inset directly (final PR #111
 * review, 2026-12-08). Read it through [dreamCutout].
 */
val LocalDreamCutout = staticCompositionLocalOf<androidx.compose.foundation.layout.PaddingValues?> { null }

/** The cutout to keep clear of: [LocalDreamCutout], else this window's own. */
@androidx.compose.runtime.Composable
fun dreamCutout(): androidx.compose.foundation.layout.PaddingValues =
    LocalDreamCutout.current
        ?: androidx.compose.foundation.layout.WindowInsets.displayCutout.asPaddingValues()
