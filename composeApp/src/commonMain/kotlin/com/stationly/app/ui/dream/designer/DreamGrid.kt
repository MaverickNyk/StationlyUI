package com.stationly.app.ui.dream.designer

import com.stationly.app.ui.util.LocalStillFrame
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import com.stationly.app.ui.dream.BoardDemand
import com.stationly.app.ui.dream.RowLines
import com.stationly.app.ui.dream.LocalRowLines
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.ui.platform.LocalLayoutDirection
import kotlin.math.roundToInt
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.Layout
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.stationly.app.ui.dream.AnalogClock
import com.stationly.app.ui.dream.ClockStyle
import com.stationly.app.ui.dream.DateAndWeatherStrip
import com.stationly.app.ui.dream.DigitalClock
import com.stationly.app.ui.dream.DreamBoard
import com.stationly.app.ui.dream.DreamDims
import com.stationly.app.ui.dream.DreamSnapshot
import com.stationly.core.model.user.PlatformNav

/**
 * Draws a setup whose layout has several spaces (plan §4 to §6).
 *
 * The two classic layouts do not come here: `DreamHost` keeps drawing them with
 * their own renderers, so nobody who upgrades sees their screensaver change.
 *
 * Every space is placed from [DreamFit.rects] for the screen's current shape,
 * so a foldable opening or a tablet turning moves the spaces at once, keeping
 * what is in each. [boards] holds one snapshot per BOARD space, in order; null
 * where the user has no station left for it, and that space shows the clock.
 * [boards] itself is null until the first read, and board spaces stay blank
 * until then rather than flashing a clock.
 */
@Composable
fun DreamGrid(
    setup: DreamSetup,
    boards: List<DreamSnapshot?>?,
    clockStyle: ClockStyle,
    sduiStrings: Map<String, String>,
    platformNav: PlatformNav,
    config: FitConfig,
    modifier: Modifier = Modifier,
    /** Where each space ended up, in dp from this grid's top left; for the designer's outlines. */
    onPlaced: ((List<SpaceRect>) -> Unit)? = null,
) {
    val distance = setup.readingDistance
    val fontScale = LocalDensity.current.fontScale
    // Clear of the camera by the same amount on both sides, so the group
    // sits in the middle of the screen rather than nudged off it.
    val ld = LocalLayoutDirection.current
    val cut = com.stationly.app.ui.util.dreamCutout()
    val side = maxOf(cut.calculateLeftPadding(ld), cut.calculateRightPadding(ld))
    val tb = maxOf(cut.calculateTopPadding(), cut.calculateBottomPadding())
    BoxWithConstraints(modifier.fillMaxSize().padding(horizontal = side, vertical = tb)) {
        // Breathing room at the screen's edges; the boards themselves sit
        // close, a small gap apart, as one group (owner, 2026-12-05).
        val ex = DreamFit.edgeDp(maxWidth.value)
        val ey = DreamFit.edgeYDp(maxHeight.value)
        val w = maxWidth.value - 2 * ex
        val h = maxHeight.value - 2 * ey
        val form = setup.layout.formFor(ScreenShape.of(w, h))
        val gap = DreamFit.gapDp(distance)
        val rects = DreamFit.rects(form, w, h, gap)
        val boardSlot = boardSlots(setup.spaces)
        val n = minOf(rects.size, setup.spaces.size)
        // One text size for every board in the layout, the one the smallest
        // board space takes: a bigger space shows more lines, never bigger
        // words (owner, 2026-12-05).
        val textScale = (0 until n).filter { setup.spaces[it].spaceKind == SpaceKind.BOARD }
            .minOfOrNull { DreamFit.boardTextScale(rects[it], distance, fontScale, config) }
        // Which spaces are boards with a station: they have a height of their
        // own; everything else takes the room it is given.
        val sized = List(n) { i ->
            setup.spaces[i].spaceKind == SpaceKind.BOARD && boardSlot[i]?.let { boards?.getOrNull(it) } != null
        }
        // Each board's size, decided once for this screen from what every
        // board asks for (owner, 2026-12-05): boards side by side are the same
        // size, boards stacked share the height by what their stations need.
        // Until every board has asked, each sizes itself from its space.
        // Asked afresh for each screen shape, layout and set of stations.
        val epoch = listOf(form, w.roundToInt(), h.roundToInt(), setup.spaces, boards?.map { it?.selection?.groupingId }).hashCode()
        val demands = remember(epoch) { mutableStateMapOf<Int, BoardDemand>() }
        val rowOf = List(n) { i -> rects[i].let { (it.y * 10).roundToInt() to (it.h * 10).roundToInt() } }
        val boardIdx = (0 until n).filter { sized[it] }
        val alloc: Map<Int, Pair<Int, Float>> =
            if (boardIdx.isEmpty() || !boardIdx.all { it in demands }) emptyMap()
            else DreamFit.shareLines(boardIdx.associateWith { rowOf[it] }, boardIdx.associateWith { demands.getValue(it) })
        // Nothing shows until the boards have their settled size, then the
        // whole group fades in once: no first layout that jumps to another
        // as the screensaver starts or the screen turns (owner, 2026-12-05).
        // A still preview shows at once.
        val still = LocalStillFrame.current
        // Boards not read yet count as not ready: with none read, boardIdx is
        // empty and the clock showed at once, then faded out as the boards
        // arrived and back in when they had sized (final PR #111 review).
        val waitingForBoards = boards == null && setup.spaces.any { it.spaceKind == SpaceKind.BOARD }
        val ready = still || (boardIdx.isEmpty() && !waitingForBoards) || alloc.isNotEmpty()
        val shown by animateFloatAsState(if (ready) 1f else 0f, if (ready && !still) tween(450) else snap(), label = "dreamGridIn")

        Layout(
            content = {
                for (i in 0 until n) {
                    val space = setup.spaces[i]
                    val rect = rects[i]
                    val snapshot = boardSlot[i]?.let { boards?.getOrNull(it) }
                    val kind = space.spaceKind
                    key(i) {
                        Box(
                            modifier = Modifier.semantics {
                                contentDescription = spaceLabel(i, setup.spaces.size, kind, snapshot)
                            },
                            contentAlignment = Alignment.Center,
                        ) {
                            when {
                                kind == SpaceKind.BOARD && boards == null -> Unit
                                kind == SpaceKind.BOARD && snapshot != null -> CompositionLocalProvider(
                                    LocalRowLines provides RowLines(
                                        report = { demands[i] = it },
                                        lines = alloc[i]?.first,
                                        epoch = epoch,
                                    ),
                                ) { DreamBoard(
                                    snapshot = snapshot,
                                    platformNav = platformNav,
                                    // A board of a few lines, as wide as its
                                    // space and as tall as its lines; boards
                                    // side by side show the same number of
                                    // lines, so they line up (growToFit).
                                    modifier = Modifier.fillMaxWidth(),
                                    textScale = textScale ?: DreamFit.boardTextScale(rect, distance, fontScale, config),
                                    showHeader = true,
                                    sduiStrings = sduiStrings,
                                    growToFit = true,
                                    fitHeightDp = alloc[i]?.second ?: rect.h,
                                ) }
                                // A board with no station left to show: the clock, never an empty panel.
                                kind == SpaceKind.BOARD || kind == SpaceKind.CLOCK -> BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    ClockSpace(clockStyle, SpaceRect(0f, 0f, maxWidth.value, maxHeight.value), distance)
                                }
                                else -> Unit
                            }
                        }
                    }
                }
            },
            modifier = Modifier.fillMaxSize().graphicsLayer { alpha = shown },
        ) { ms, c ->
            val px = density
            // Boards first, at their space's width and up to its height.
            val placed = arrayOfNulls<Placeable>(ms.size)
            val natural = MutableList<Float?>(n) { null }
            ms.forEachIndexed { i, m ->
                if (i < n && sized[i]) {
                    val r = rects[i]
                    val tall = alloc[i]?.second ?: r.h
                    val p = m.measure(Constraints(minWidth = (r.w * px).roundToInt(), maxWidth = (r.w * px).roundToInt(), maxHeight = (tall * px).roundToInt()))
                    placed[i] = p
                    natural[i] = p.height / px
                }
            }
            val packed = DreamFit.pack(form, rects.take(n), natural, h, gap)
            ms.forEachIndexed { i, m ->
                if (i < n && placed[i] == null) {
                    val r = packed[i]
                    placed[i] = m.measure(Constraints.fixed((r.w * px).roundToInt(), (r.h * px).roundToInt()))
                }
            }
            // Where each space really is: a board shorter than its row sits
            // in the middle of it, so its outline follows the board, not the
            // row (owner, 2026-12-05: the ring sat off the board).
            onPlaced?.invoke(packed.mapIndexed { i, r ->
                val p = placed.getOrNull(i)
                val hDp = p?.let { it.height / px } ?: r.h
                val dyDp = ((r.h - hDp) / 2f).coerceAtLeast(0f)
                SpaceRect(side.value + ex + r.x, tb.value + ey + r.y + dyDp, p?.let { it.width / px } ?: r.w, hDp)
            })
            layout(c.maxWidth, c.maxHeight) {
                placed.forEachIndexed { i, p ->
                    p ?: return@forEachIndexed
                    val r = packed[i]
                    // A board shorter than its row sits in the middle of it.
                    val dy = ((r.h * px - p.height) / 2f).coerceAtLeast(0f)
                    p.place(((ex + r.x) * px).roundToInt(), ((ey + r.y) * px + dy).roundToInt())
                }
            }
        }
    }
}

/** Space index to board index, for the spaces that are boards. */
internal fun boardSlots(spaces: List<DreamSpace>): Map<Int, Int> {
    var n = 0
    return buildMap {
        spaces.forEachIndexed { i, s -> if (s.spaceKind == SpaceKind.BOARD) put(i, n++) }
    }
}

/** "Space 2 of 4, Station board, King's Cross", for TalkBack and VoiceOver (§8). */
private fun spaceLabel(index: Int, count: Int, kind: SpaceKind, snapshot: DreamSnapshot?): String {
    val what = when {
        kind == SpaceKind.BOARD && snapshot?.selection != null -> "Station board, ${snapshot.selection.stationName}"
        kind == SpaceKind.BOARD || kind == SpaceKind.CLOCK -> "Clock"
        else -> "Empty"
    }
    return "Space ${index + 1} of $count, $what"
}

/**
 * The clock, sized to its space rather than to the screen: across the top of a
 * tablet it is short and wide, in a corner of a phone it is small.
 */
@Composable
internal fun ClockSpace(style: ClockStyle, rect: SpaceRect, distance: Distance) {
    val fontScale = LocalDensity.current.fontScale.coerceAtLeast(0.5f)
    val short = minOf(rect.w, rect.h)
    val dims = DreamDims.fromScreen((short / 400f).coerceIn(0.85f, 1.5f) * distance.factor.coerceAtMost(1.3f), short)
    // The date and weather always go with the clock (owner, 2026-12-05); only a
    // space too short for both drops them.
    val withDate = rect.h >= 110f * fontScale
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        when (style) {
            ClockStyle.DIGITAL -> {
                // "HH:mm" in the monospace face is about 3 times its size wide.
                val byWidth = rect.w * 0.88f / 3.0f
                val byHeight = rect.h * (if (withDate) 0.50f else 0.78f)
                DigitalClock(timeSize = (minOf(byWidth, byHeight) / fontScale).coerceIn(18f, 220f).sp)
            }
            ClockStyle.ANALOG -> {
                val dial = minOf(rect.w * 0.85f, rect.h * (if (withDate) 0.68f else 0.88f))
                AnalogClock(size = dial.coerceAtLeast(40f).dp)
            }
        }
        if (withDate) {
            Spacer(Modifier.height(10.dp))
            DateAndWeatherStrip(dims)
        }
    }
}
