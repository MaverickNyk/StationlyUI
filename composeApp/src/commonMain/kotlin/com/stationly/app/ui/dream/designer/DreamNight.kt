package com.stationly.app.ui.dream.designer

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The burn-in shift (plan §7): the whole screen moves a few dp to the next of
 * eight points on a small circle, once per period, all the time. Small enough
 * not to read as motion; enough that no pixel of an OLED shows the same thing
 * for hours.
 */
data class BurnIn(val shiftDp: Float = 6f, val periodMs: Long = 120_000L) {

    /** The offset in dp at [nowMs]. Stepped from the clock, so it needs no timer of its own. */
    fun offsetAt(nowMs: Long): Pair<Float, Float> {
        if (shiftDp <= 0f || periodMs <= 0L) return 0f to 0f
        val step = ((nowMs / periodMs) % 8).toInt()
        val angle = step * PI / 4
        return (cos(angle) * shiftDp).toFloat() to (sin(angle) * shiftDp).toFloat()
    }

    /** The offset in whole pixels, for `Modifier.offset { }`. */
    fun pixelsAt(nowMs: Long, density: Float): Pair<Int, Int> {
        val (x, y) = offsetAt(nowMs)
        return (x * density).roundToInt() to (y * density).roundToInt()
    }

    companion object {
        /** Served as `dream.burnin.shift_dp` (0 to 12) and `dream.burnin.period_s` (60 to 1800: the shift moves on the minute tick, so a shorter period would skip points). */
        fun from(strings: Map<String, String>): BurnIn {
            val d = BurnIn()
            val shift = strings["dream.burnin.shift_dp"]?.toFloatOrNull()?.takeIf { it.isFinite() }?.coerceIn(0f, 12f)
            val period = strings["dream.burnin.period_s"]?.toLongOrNull()?.coerceIn(60L, 1800L)
            return BurnIn(shift ?: d.shiftDp, period?.let { it * 1000L } ?: d.periodMs)
        }
    }
}
