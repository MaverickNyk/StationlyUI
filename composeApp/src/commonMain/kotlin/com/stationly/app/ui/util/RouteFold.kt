package com.stationly.app.ui.util

/**
 * Which stops of a long route the train sheet shows, and which it folds into
 * one "N more stops" row until tapped. A short route shows whole.
 *
 * Always shown: this station, the next stop, the last stop and any stop the
 * caller keeps (the user's own stops, a stop the train no longer makes). A
 * lone hidden stop is shown rather than folded: "1 more stop" saves nothing.
 */
object RouteFold {
    sealed interface Part {
        data class Shown(val index: Int) : Part
        data class Folded(val first: Int, val count: Int) : Part
    }

    /** Routes of this many stops or fewer show every one. */
    const val SHOW_ALL_UP_TO = 7

    fun plan(size: Int, keep: (Int) -> Boolean): List<Part> {
        if (size <= SHOW_ALL_UP_TO) return (0 until size).map { Part.Shown(it) }
        val shown = BooleanArray(size) { i -> i <= 1 || i == size - 1 || keep(i) }
        val out = mutableListOf<Part>()
        var i = 0
        while (i < size) {
            if (shown[i]) {
                out += Part.Shown(i)
                i++
                continue
            }
            var j = i
            while (j < size && !shown[j]) j++
            out += if (j - i == 1) Part.Shown(i) else Part.Folded(i, j - i)
            i = j
        }
        return out
    }
}
