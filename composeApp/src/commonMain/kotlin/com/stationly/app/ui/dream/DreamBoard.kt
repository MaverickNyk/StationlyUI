package com.stationly.app.ui.dream

import com.stationly.app.ui.common.BoardFace
import com.stationly.app.ui.common.boardText
import com.stationly.core.model.user.BoardText
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.CompositionLocalProvider
import kotlin.math.roundToInt
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.FastOutLinearInEasing
import com.stationly.app.ui.dream.designer.shortStationName
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.layout.Layout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.text.TextStyle
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import com.stationly.app.ui.util.LocalStillFrame
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.stationly.app.ui.util.boardMarquee
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.stationly.app.ui.summary.components.BoardWarning
import com.stationly.app.ui.summary.components.FittedText
import com.stationly.app.ui.summary.components.fullestOf
import com.stationly.app.ui.summary.components.rememberRowMeasure
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.material3.LocalTextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.foundation.layout.BoxWithConstraints
import com.stationly.app.platform.ModeIconStore
import kotlinx.coroutines.delay
import com.stationly.core.util.BOARD_FALLBACK_ROW_COUNT
import com.stationly.core.util.asFallback
import com.stationly.core.util.computeBoardFallbackState
import com.stationly.app.ui.util.rememberMinuteTick
import com.stationly.app.ui.util.rememberTickedPredictions
import com.stationly.core.util.resolveBoardFallbackCopy
import com.stationly.core.util.GlobalBoardProcessor
import com.stationly.core.util.LegacyRow
import com.stationly.core.util.LineShortNames
import com.stationly.core.util.MultiLineBoardProcessor
import com.stationly.core.util.StaleColor
import com.stationly.core.util.StationlyFormatters
import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import com.stationly.core.model.user.PlatformNav
import com.stationly.core.util.PlatformPages
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import com.stationly.core.util.BoardTicker
import com.stationly.core.config.BoardPolicyStore
import com.stationly.core.model.RailStatus
import com.stationly.core.util.RailColumns
import com.stationly.core.util.RailOneLine
import com.stationly.core.util.RailPages
import com.stationly.app.ui.summary.components.LoadRailOperatorLogos
import com.stationly.app.ui.util.RailCopy
import com.stationly.app.ui.common.StationlyLogo
import com.stationly.app.ui.common.pressScale
import com.stationly.app.platform.HapticType

/**
 * The dream's departure board — pure-Compose port of Android
 * `dream/DreamBoard.kt`.
 *
 * Android inflates the SAME `widget_departure_board.xml` the home widget
 * uses; on iOS the pixel-verified Compose recreation of that XML lives in
 * `ui/summary/components/Board.kt` (DotMatrixPanel). This panel renders the
 * identical row model (`GlobalBoardProcessor.prepareLegacyRows`), the same
 * uniform ROW_BASE 14sp baseline × [textScale], the same fallback rows, the
 * same status strip and the same "X ago" staleness palette (`StaleColor`) —
 * wrapped in the dream's rounded amber-bordered signage card.
 */

// Dot-matrix signage palette — locked dark regardless of dream theme (the
// board IS the signage, not chrome). Same values as Board.kt.
private val BoardAmber  = Color(0xFFFFC819)
/** A retained already-departed row. Same as Board.kt's `BoardAmberDim` and the widget's `tfl_amber_dim`. */
private val BoardAmberDim = Color(0xFFB88F1A)
private val ActiveRowBg = Color(0xFF161616)
private val CardBg      = Color(0xFF050505)

/**
 * Uniform baseline for every row on the dream board. The widget XML's tiered
 * 13sp/15sp hierarchy looks uneven at dream scale, so every row is forced to
 * this baseline before [textScale] multiplies (Android `ROW_BASE_SP`).
 */
private const val ROW_BASE_SP = 14f

/** The most departures a platform grows to when a board has room to spare. */
private const val MAX_GROWN_ROWS_PER_PLATFORM = 8

private const val FIT_HEADER = "fit_header"

/**
 * A board's rows in [lines] slots of one [slot] height each: the board is
 * the same size whatever its rows say, so turning a page changes what is on
 * it and never its size (owner, 2026-12-05). Fewer slots when the height is
 * short of [lines], decided by the height alone. A row marked [FIT_BLOCK]
 * (a closed station's message) takes [block] slots. A row that will not fit
 * is left out, and so is a platform's header left with none of its trains.
 */
@Composable
private fun FixedLines(
    lines: Int, block: Int, slot: Dp, gap: Dp, modifier: Modifier,
    /** The lines it fits and one line's height with its gap, in px, as laid out. */
    onMeasured: ((Int, Int) -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    Layout(content, modifier) { rows, c ->
        val s = slot.roundToPx().coerceAtLeast(1)
        val g = gap.roundToPx()
        // The slot is the taller of the measured line and the rows' own
        // height, so a row never spills into the next.
        val sz = maxOf(s, rows.filter { it.layoutId != FIT_BLOCK }.maxOfOrNull { it.maxIntrinsicHeight(c.maxWidth) } ?: 0)
        val fitN = if (!c.hasBoundedHeight) lines.coerceAtLeast(1)
            else ((c.maxHeight + g) / (sz + g)).coerceIn(1, lines.coerceAtLeast(1))
        val placed = ArrayList<Placeable>()
        val tops = ArrayList<Int>()
        val ids = ArrayList<Any?>()
        var used = 0
        for (m in rows) {
            // A message block (no trains: why, and when to look again) takes
            // what lines are left if it has fewer than it likes: never dropped.
            val k = if (m.layoutId == FIT_BLOCK) minOf(block.coerceAtLeast(1), fitN - used).coerceAtLeast(1) else 1
            if (used + k > fitN) break
            val h = sz * k + g * (k - 1)
            placed += m.measure(Constraints(minWidth = c.maxWidth, maxWidth = c.maxWidth, minHeight = h, maxHeight = h))
            tops += used * (sz + g); ids += m.layoutId
            used += k
        }
        if (placed.size < rows.size) {
            while (placed.size > 1 && ids.last() == FIT_HEADER) {
                placed.removeAt(placed.lastIndex); tops.removeAt(tops.lastIndex); ids.removeAt(ids.lastIndex)
            }
        }
        onMeasured?.invoke(fitN, sz + g)
        layout(c.maxWidth, fitN * sz + (fitN - 1) * g) { placed.forEachIndexed { i, p -> p.place(0, tops[i]) } }
    }
}

private const val FIT_BLOCK = "fit_block"

/** Rows' worth of height the station strip, status line and footer take, with room to spare. */
private const val CHROME_ROWS = 4.2f
private const val CHROME_ROWS_NO_FOOTER = 2.6f

@Composable
fun DreamBoard(
    snapshot: DreamSnapshot,
    modifier: Modifier = Modifier,
    /** Multiplier applied to every text size — the widget metrics are sized
     *  for a tiny home-screen tile; at dream scale text must read from
     *  across the room. */
    textScale: Float = 1.75f,
    /** Show the station-name header strip (hidden when a Compose station
     *  header is drawn above the board instead). */
    showHeader: Boolean = false,
    /** Show the built-in ticking clock at the bottom — fullscreen layout
     *  turns this on; the cluster layout has its own larger clock. */
    showClock: Boolean = false,
    /** SDUI string map (`board.fallback.*`, mode labels); hardcoded
     *  fallbacks keep the board functional when empty. */
    sduiStrings: Map<String, String> = emptyMap(),
    /**
     * Fullscreen-board styling: rows centred vertically in the viewport,
     * stronger amber border + larger radius, small inter-row margin.
     */
    fullscreen: Boolean = false,
    /** How this screensaver reaches platforms that do not fit — see [PlatformNav]. */
    platformNav: PlatformNav = PlatformNav.SCROLL,
    /**
     * Fill the height it is given, with the rows starting at the top, rather
     * than wrapping its rows. A space in a screensaver layout: neighbouring
     * boards of different lengths still line up as panels of one size.
     */
    fillHeight: Boolean = false,
    /**
     * Use room the board has to spare: show more departures per platform
     * (and so more of the station's platforms down the page) until the rows
     * fill the panel, never fewer than the station's own setting (owner,
     * 2026-12-05: "if we see more space than normal we try to fit more than
     * 3 departures"). Designer screensavers only, so the old one is unchanged.
     */
    growToFit: Boolean = false,
    /** The most height this board will be given, in dp; how [growToFit] knows its room. */
    fitHeightDp: Float = 0f,
) {
    val sel = snapshot.selection
    // Self-tick row ETAs once per minute — shared contract with home/widget.
    val predictions = rememberTickedPredictions(snapshot.predictions)
    val lineStatus = snapshot.lineStatus
    val notice = snapshot.notice
    val lastUpdated = snapshot.lastUpdatedMs
    // Same wall-clock minute tick drives the ago-colour (amber → grey → red)
    // in lockstep with the home Board and the widget.
    val nowMs by rememberMinuteTick()
    // A National Rail station keeps this board's frame, pages and split-flap
    // lines, and takes none of the TfL rules for what goes on them. DreamRail.kt.
    val rail = snapshot.rail
    val railRows = remember(rail, nowMs) { rail?.rows(nowMs).orEmpty() }
    if (rail != null) LoadRailOperatorLogos()

    // Both labels are pure functions of the selection, and the dream board
    // recomposes on every minute tick behind a screensaver that runs all night —
    // so they are keyed to the selection rather than rebuilt on each pass.
    val linePrefix = remember(sel?.mode, sel?.line, sduiStrings) {
        if (sel != null) {
            StationlyFormatters.formatLinePrefix(sel.mode, sel.line, sduiStrings)
        } else ""
    }

    // The route number in front of every bus departure — "39 Putney Bridge" —
    // the way a TfL stop sign prints it, shaped by the same function the home
    // board and the widget use so the three cannot disagree.
    //
    // Read off the SELECTION rather than the row because this is the legacy
    // single-selection path: a dream board is one (station, line, direction), so
    // every row on it is that route by construction. Blank on rail, where the
    // header names the line once and repeating it per row is noise.
    val busRoute = remember(sel?.mode, sel?.line) {
        val s = sel
        if (s == null || !MultiLineBoardProcessor.isBus(s.mode)) ""
        else MultiLineBoardProcessor.linePrefixText(
            LineShortNames.shortName(s.line), isBus = true,
        )
    }

    // Same fallback rules as home + widget so the three surfaces never
    // disagree about why the board is empty.
    val fallbackState = if (sel == null) null else remember(predictions, lastUpdated, nowMs, lineStatus, notice, rail, sduiStrings) {
        if (notice?.hides == true && !snapshot.someOpen) return@remember notice.asFallback()
        rail?.let { RailCopy.empty(it, nowMs, sduiStrings) }?.let { return@remember it }
        val londonTime = Instant.fromEpochMilliseconds(nowMs)
            .toLocalDateTime(TimeZone.of("Europe/London")).time
        computeBoardFallbackState(
            hasPredictions = if (rail != null) railRows.isNotEmpty() else predictions.isNotEmpty(),
            isOnline = true,   // dream reads SQL only; age-based SIGNAL_LOST covers drops
            lastUpdatedMs = lastUpdated,
            nowMs = nowMs,
            londonTime = londonTime,
            lineStatusSeverity = lineStatus?.statusSeverityDescription,
            lineStatusReason = lineStatus?.reason,
        )
    }

    // ── The station's platforms, rebuilt each minute ────────────────────────
    //
    // The same steps as the home board (`Board.kt`) and the widget
    // (`tickedGroupsFor`): group the RAW feeds with the full reserve, tick the
    // blocks with [BoardTicker.tick] under the served [BoardPolicy] (departed
    // grace, retained "Gone" rows, the departed label), then cap to the
    // station's depth. It used to tick each feed first and group after, which
    // honoured the served grace but never retained a departed train, so the
    // screensaver could empty a platform the home board was still holding
    // (2026-11-23). Rebuilt here rather than carried on the snapshot because a
    // screensaver runs all night between pushes.
    //
    // Empty when the snapshot carries no feeds, which is every caller that
    // still builds a DreamSnapshot by hand (the settings preview). Those fall
    // through to the legacy single-board rows below, unchanged.
    fun rowsAt(cap: Int): List<MultiLineBoardProcessor.Row> =
            if (snapshot.feeds.isEmpty()) emptyList() else {
                val policy = BoardPolicyStore.current
                val ticked = BoardTicker.tick(
                    groups = MultiLineBoardProcessor.buildGroups(
                        feeds = snapshot.feeds,
                        isBus = MultiLineBoardProcessor.isBus(sel?.mode),
                        rowCap = MultiLineBoardProcessor.rowReserve,
                        nowMs = nowMs,
                        policy = policy,
                    ),
                    nowMs = nowMs,
                    payloadAgeMs = if (lastUpdated <= 0L) 0L else (nowMs - lastUpdated).coerceAtLeast(0L),
                    displayRows = cap,
                    policy = policy,
                )
                MultiLineBoardProcessor.rowsFrom(ticked, rowCap = cap, policy = policy)
            }

    // How many rows the panel holds, worked out rather than measured: the
    // height the caller gives it, less the strips that are always there
    // (station, status, footer) and the padding, over one row's height (the
    // row's text line plus a gap). Measuring the rows on screen and feeding
    // that back into how many to show made a loop that pinned the CPU.
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val growSp = ROW_BASE_SP * textScale
    // Growing (the designer), a board has no footer at all: no clock and no
    // "X ago" (owner, 2026-12-08: remove the bottom-centre clock and the
    // ago timer completely). That row goes to departures. The old
    // screensaver (flag off) keeps its footer as it shipped.
    val footer = !growToFit
    // Lines as tall as their own text: the app's body style carries a fixed
    // 24 sp line height, which made every small line twice its text and cost
    // a board half its lines (owner, 2026-12-05: a name and no train).
    // The board text setting reaches the screensaver too (owner, 2026-12-27:
    // "selecting any will change the board fonts everywhere"): Dot matrix sets
    // its rows in the lamp face, Classic keeps the phone's own, as shipped.
    // Measured below in this same style, so a board still fits its space.
    val dots = boardText() == BoardText.DOTS
    val lampFace = BoardFace
    val baseStyle = LocalTextStyle.current
    val rowStyle = remember(baseStyle, growToFit, dots, lampFace) {
        val lettered = if (dots) baseStyle.copy(fontFamily = lampFace, letterSpacing = 0.sp) else baseStyle
        if (growToFit) lettered.copy(lineHeight = TextUnit.Unspecified) else lettered
    }
    // A line and the board's own strips, in dp: a board of L lines is
    // `chromeDp + L * lineDp` tall (the gap after the last line not counted).
    val metrics = remember(growToFit, growSp, fullscreen, density, footer, rowStyle) {
        if (!growToFit) null else with(density) {
            // The style the rows are drawn in, so the count matches the slots.
            val line = measurer.measure("Ag", rowStyle.merge(TextStyle(fontSize = growSp.sp))).size.height.toFloat()
            val gap = (if (fullscreen) 6.dp else 2.dp).toPx()
            val pad = (if (fullscreen) 14.dp else 6.dp).toPx() * 2
            // Without the footer: the station line (a size up) and the
            // status line (a size down), with their gaps.
            val chrome = line * (if (footer) CHROME_ROWS else CHROME_ROWS_NO_FOOTER) + pad
            (line + gap).toDp().value to (chrome - gap).toDp().value
        }
    }
    val roomForRows = remember(metrics, fitHeightDp) {
        if (metrics == null || fitHeightDp <= 0f) 0
        else ((fitHeightDp - metrics.second) / metrics.first + 0.001f).toInt().coerceAtLeast(0)
    }
    // Growing (the designer's screensaver), the board is a sign of a fixed
    // number of lines and [BoardLinePlan] decides how to spend them: which
    // platforms share a page, how many trains each shows, and how many pages
    // the board turns through. Nobody touches a screensaver, so the board
    // never asks to be scrolled or tapped (owner, 2026-12-05).
    val lineBudget = LocalBoardLines.current
    val stationKey = sel?.groupingId
    // A rail station's pages (RailPages), each kept in the place it first had.
    val seenPages = remember(stationKey) { mutableListOf<String>() }
    val railPages = remember(railRows, seenPages, rail, nowMs, sduiStrings) {
        val pages = PlatformPages.split(
            RailPages.paged(railRows, perPage = BoardLinePlan.MOST_LINES_LARGE, quiet = rail?.quiet(nowMs, sduiStrings)),
        )
        pages.forEach { p -> PlatformPages.key(p).let { if (it !in seenPages) seenPages += it } }
        RailPages.inOrderSeen(pages, seenPages)
    }
    // Each platform's header and real trains; the processor's blank padding
    // rows are the plan's to add, not the feed's.
    val grownPlatforms = remember(snapshot.feeds, nowMs, lastUpdated, growToFit, railPages) {
        if (!growToFit) emptyList() else if (rail != null) railPages else PlatformPages.split(rowsAt(MAX_GROWN_ROWS_PER_PLATFORM)).map { p ->
            p.filterNot { it is MultiLineBoardProcessor.Row.Departure && it.destination.isBlank() && it.eta.isBlank() }
        }
    }
    val planShape = grownPlatforms.map { p ->
        BoardLinePlan.Platform(
            named = p.firstOrNull() is MultiLineBoardProcessor.Row.PlatformHeader,
            trains = p.count { it is MultiLineBoardProcessor.Row.Departure },
        )
    }
    // The board's size is settled once, from the station as it first shows,
    // and holds while its trains come and go: only a new screen, layout or
    // station changes it (owner, 2026-12-05: "it should look stable").
    // A first read with no trains (before service starts, or before the
    // data lands) is not the station's shape: the size is taken again, once,
    // when its first trains show, rather than holding it at its smallest all day.
    var seenTrains by remember(stationKey, growToFit) { mutableStateOf(false) }
    val hasTrains = BoardLinePlan.hasTrains(planShape)
    if (hasTrains && !seenTrains) SideEffect { seenTrains = true }
    val firstShape = remember(stationKey, growToFit, seenTrains) { planShape }
    val ownLines = remember(firstShape, roomForRows, lineBudget, growToFit) {
        if (!growToFit) lineBudget
        else if (rail != null) BoardLinePlan.listLines(firstShape, lineBudget, roomForRows)
        else BoardLinePlan.budget(firstShape, lineBudget, roomForRows, BoardLinePlan.mostFor(lineBudget))
    }
    // In a layout of several boards, the layout shares the lines out.
    val rowLines = LocalRowLines.current?.takeIf { growToFit }
    // What a line and the board's strips really take, measured once the
    // board is on screen: the worked-out sizes were a line short on small
    // boards (owner, 2026-12-05: a platform's name with no train under it).
    // The layout waits for these before it shows anything.
    var boardPx by remember { mutableStateOf(0) }
    var linesPx by remember { mutableStateOf<Pair<Int, Int>?>(null) } // lines shown, slot + gap
    if (rowLines != null && metrics != null) {
        val lp = linesPx
        if (boardPx > 0 && lp != null && lp.first > 0) {
            val line = with(density) { lp.second.toDp().value }
            val chrome = with(density) { (boardPx - lp.first * lp.second).toDp().value }
            val demand = BoardDemand(
                if (rail != null) BoardLinePlan.listNeed(firstShape, lineBudget) else BoardLinePlan.need(firstShape),
                (line * 2f).roundToInt() / 2f, (chrome * 2f).roundToInt() / 2f,
                BoardLinePlan.mostFor(lineBudget),
            )
            LaunchedEffect(demand, rowLines.epoch) { rowLines.report(demand) }
        }
    }
    // Lines the board found it could not fit when laid out (its strips
    // came out taller than worked out): never plan more than fit, or the
    // last line is dropped and leaves a hole (owner, 2026-12-05). Forgotten
    // when the space or the lines it was given change.
    var fitCap by remember(fitHeightDp, rowLines?.lines, ownLines) { mutableStateOf<Int?>(null) }
    val boardLines = (rowLines?.lines
        ?.let { if (roomForRows > 0) minOf(it, roomForRows) else it }
        ?.coerceAtLeast(1)
        ?: ownLines).let { n -> fitCap?.let { minOf(n, it) } ?: n }
    // A page's lines in order: each platform's name, its trains, then its
    // share of the page's unlit lines (null).
    val planSlots: List<List<MultiLineBoardProcessor.Row?>> =
        remember(grownPlatforms, boardLines, growToFit) {
            if (!growToFit) emptyList() else {
                val platforms = grownPlatforms
                val plan = if (rail != null) BoardLinePlan.listPages(planShape, boardLines) else BoardLinePlan.plan(planShape, boardLines)
                plan.map { page ->
                    page.flatMap { slot ->
                        val p = platforms[slot.platform]
                        // No name on a one-line board, as BoardLinePlan.plan plans it.
                        p.filterIsInstance<MultiLineBoardProcessor.Row.PlatformHeader>().take(if (boardLines > 1) 1 else 0) +
                            p.filterIsInstance<MultiLineBoardProcessor.Row.Departure>().take(slot.trains) +
                            List(slot.blanks) { null }
                    }
                }
            }
        }
    val planPages: List<List<MultiLineBoardProcessor.Row>> = remember(planSlots) { planSlots.map { it.filterNotNull() } }
    val boardRows: List<MultiLineBoardProcessor.Row> =
        remember(snapshot.feeds, snapshot.rowCap, nowMs, lastUpdated, growToFit, railPages) {
            if (growToFit) emptyList() else if (rail != null) railPages.flatten() else rowsAt(snapshot.rowCap)
        }

    val legacyRows: List<LegacyRow> = remember(sel, predictions, lineStatus, nowMs) {
        if (sel == null) {
            listOf(LegacyRow.Header("Add a board on the home screen"))
        } else {
            GlobalBoardProcessor.prepareLegacyRows(
                predictions = predictions,
                lineName = sel.line,
                hasSelection = true,
                lineStatusSeverity = lineStatus?.statusSeverityDescription,
                lineStatusReason = lineStatus?.reason?.takeIf { it.isNotBlank() },
                currentHour = Instant.fromEpochMilliseconds(nowMs)
                    .toLocalDateTime(TimeZone.currentSystemDefault()).hour,
            )
        }
    }

    // Fallback copy rows (bold title + detail lines padded to the shared row
    // count) — override the legacy rows when active, exactly like Android's
    // applyBoardFallbackToRows.
    val fallbackCopy = remember(fallbackState, sduiStrings) { fallbackState?.let { resolveBoardFallbackCopy(it, sduiStrings) } }

    // A board keeps its own text size: it is a sign of a few lines, sat in
    // the middle of its space, not stretched to the edges (owner, 2026-12-05).
    val fitScale = textScale

    // Dream-scaled sizes — everything multiplies the uniform row baseline.
    val rowSp    = (ROW_BASE_SP * fitScale).sp
    val statusSp = (ROW_BASE_SP * 0.9f * fitScale).sp
    val agoSp    = (ROW_BASE_SP * 0.8f * fitScale).sp
    val headerSp = (16f * fitScale).sp
    val clockSp  = (19f * fitScale).sp
    val rowGap   = if (fullscreen) 6.dp else 2.dp

    val cornerRadius = if (fullscreen) 28.dp else 20.dp
    val borderAlpha  = if (fullscreen) 0.32f else 0.18f
    val borderWidth  = if (fullscreen) 2.dp  else 1.dp
    val innerPad     = if (fullscreen) 14.dp else 6.dp

    // ── One platform at a time, when the screensaver is set to step ─────────
    //
    // The dream is `isInteractive = true`, so touches reach the views and the
    // chevrons are real controls rather than decoration. Without that they
    // would dismiss the dream instead, which is why this is a setting the
    // SCREENSAVER owns rather than one inherited from the board.
    //
    // The index is remembered across recompositions but not across sessions: a
    // screensaver that resumes on "the third platform" from last night is
    // answering a question nobody asked. It resets whenever the platform count
    // changes, which is what a board reshuffling under it looks like.
    val pageCount = if (growToFit) planPages.size else PlatformPages.count(boardRows)
    // The old screensaver (designer off) is exactly what it was: it steps
    // only when set to, with its chevrons. The designer's board turns its own
    // pages (below) whatever the setting, and so does a rail station on either:
    // its pages are how it names the train company (owner, 2026-12-15).
    val stepping = !growToFit && (platformNav == PlatformNav.STEP || rail != null) && pageCount > 1
    val reportPages = LocalBoardPages.current
    if (growToFit && reportPages != null) {
        val station = sel?.stationName.orEmpty()
        // Rail's pages are companies, which no bigger space would show at once.
        val pagesForSpace = if (rail != null) 1 else pageCount
        LaunchedEffect(station, pagesForSpace) { reportPages(station, pagesForSpace) }
    }
    // Growing, the board turns its pages by itself whatever the setting:
    // nobody taps a screensaver. A preview not in view holds still.
    val turning = growToFit && pageCount > 1
    // The page dots, and the room they need at the end of a line.
    val dotSize = (5f * fitScale).dp
    val dotsRoom = com.stationly.app.ui.common.pageDotsWidth(pageCount, dotSize) + DOTS_END + 6.dp
    val still = LocalStillFrame.current
    // The designer's page count follows the live trains (a platform going
    // quiet can drop a page), so it is not a reset: the rotation carries on
    // from where it is, clamped (code review, 2026-12-07). The old
    // screensaver resets on a new count, as it always has.
    var page by remember(if (growToFit) stationKey else pageCount) { mutableStateOf(0) }
    val livePages by rememberUpdatedState(pageCount)
    val pagedRows = remember(boardRows, planPages, page, stepping) {
        when {
            growToFit -> planPages.getOrElse(PlatformPages.clamp(page, planPages.size)) { emptyList() }
            stepping -> PlatformPages.page(boardRows, page)
            else -> boardRows
        }
    }

    // ── And it turns the page by itself ─────────────────────────────────────
    //
    // This is the answer to the open question the owner left on the screensaver:
    // does it get the same arrows as the widget? It gets them AND it does not
    // wait for them.
    //
    // A screensaver is the one surface nobody is holding. It is on a desk, a
    // dock or a bedside table, being read from across a room, and every other
    // surface in the app is a thing you hold and press. A page control that only
    // moves when tapped therefore shows one platform of four to somebody who is
    // never going to walk over and tap it — which is the widget's behaviour
    // transplanted into a place where the gesture it assumes does not happen.
    //
    // The referent is the departure board hanging over a concourse: it cycles,
    // steadily, and nobody operates it. On the old screensaver (designer off)
    // the chevrons stay for the case where somebody IS standing there and
    // wants the next one now; the designer's boards have none. Pressing one
    // restarts the dwell rather than fighting it — [page] is a key of this
    // effect, so a manual step cancels the pending advance and begins a fresh
    // full turn on the platform just chosen.
    //
    // Keyed on the page and the count only. A prediction push rewrites
    // `boardRows` every thirty seconds and must NOT reset the rotation, or a
    // busy station would sit on platform one indefinitely.
    if (stepping || (turning && !still)) {
        LaunchedEffect(if (growToFit) Unit else pageCount, page) {
            delay(if (growToFit) DREAM_PAGE_DWELL_MS else DREAM_PAGE_DWELL_LEGACY_MS)
            page = BoardLinePlan.nextPage(page, livePages)
        }
    }

    CompositionLocalProvider(LocalTextStyle provides rowStyle) {
    Surface(
        modifier = modifier.fillMaxWidth().then(
            if (rowLines != null) Modifier.onSizeChanged { if (it.height != boardPx) boardPx = it.height } else Modifier,
        ),
        shape = RoundedCornerShape(cornerRadius),
        color = CardBg,
        border = BorderStroke(borderWidth, BoardAmber.copy(alpha = borderAlpha)),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(innerPad),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            // ── Station strip (widget header row) ──
            if (showHeader) {
                // Growing, the board wears no Stationly mark: the screen has
                // one, quiet, at the bottom (DreamMark; owner, 2026-12-05: "the
                // icon is repeating on every board"). The name stays in the
                // middle, clear of the page dots on both sides.
                val markDp = (18f * fitScale).dp
                DreamActiveStrip {
                    // Which page is showing, at the end of the station line
                    // (owner, 2026-12-05). A rail board's stand with the
                    // page's own name below: RailHeading.
                    if (turning && rail == null) com.stationly.app.ui.common.BoardPageDots(
                        page = PlatformPages.clamp(page, pageCount), count = pageCount, size = dotSize,
                        modifier = Modifier.align(Alignment.CenterEnd).padding(end = DOTS_END),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)
                            .padding(horizontal = when {
                                !growToFit -> 0.dp
                                rail != null -> DOTS_END
                                // Four pages and more need more than the mark did.
                                else -> maxOf(markDp + 12.dp, if (turning) dotsRoom else 0.dp)
                            }),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val modeIcon = remember(sel?.mode) {
                            sel?.mode?.let { ModeIconStore.cachedIconBitmap(it) }
                        }
                        if (modeIcon != null) {
                            Image(
                                bitmap = modeIcon,
                                contentDescription = sel?.mode?.let {
                                    StationlyFormatters.formatModeName(it, sduiStrings)
                                },
                                modifier = Modifier.size((22f * fitScale).dp)
                            )
                        } else {
                            DreamTflRoundel(BoardAmber, (22f * fitScale).dp)
                        }
                        Spacer(Modifier.width(8.dp))
                        // Growing, the name people say ("Earl's Court"), so a
                        // narrow board does not cut it off; a rail station's as
                        // full as fits ("St Pancras International").
                        val name = sel?.stationName?.let { if (growToFit) shortStationName(it) else it } ?: "Stationly"
                        if (rail != null) FittedText(
                            name, color = BoardAmber, fontSize = headerSp, fontWeight = FontWeight.Bold,
                            pick = fullestOf(RailOneLine.placeVariants(name)),
                        ) else Text(
                            name, color = BoardAmber, fontSize = headerSp, fontWeight = FontWeight.Bold,
                            maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // ── Rows — scroll independently, and always fill from the TOP ──
            //
            // Fullscreen used to centre them vertically, a port of v1 Android's
            // `fillViewport` + centre gravity. Seen on a phone for the first
            // time on 2026-09-12 (the dream had never been rendered), that is
            // plainly wrong in portrait: three departures floated in the middle
            // of the panel with a hand's width of black between them and the
            // station name above, and the same again below. It reads as a board
            // that failed to load rather than one with three trains on it.
            //
            // Top is also the only arrangement with a referent. Every departure
            // board in the network fills downward from the first row, and the
            // empty space sits at the BOTTOM where its blank rows would be —
            // which is what the space below now is. Centring only ever looked
            // right on a wide short panel, and the layout does not know it is
            // on one.
            // Filling a panel, the rows are chosen to fit (growToFit) and the
            // lines they leave are drawn as the board's own unlit lines: a
            // real sign is a fixed number of lines, the empty ones dark at the
            // bottom, never a black hole under the last train.
            val blankLines = growToFit
            val measureRow = rememberRowMeasure()
            // The columns a rail board's trains line up in; null on every other board.
            val rowsContent: @Composable (RailColumns?) -> Unit = { columns ->
                if (fallbackCopy != null) BoxWithConstraints(Modifier.fillMaxWidth().then(if (blankLines) Modifier.layoutId(FIT_BLOCK) else Modifier)) {
                    val roomPx = with(LocalDensity.current) { (maxWidth - 8.dp).toPx() }
                    val measurer = rememberTextMeasurer()
                    val style = LocalTextStyle.current.copy(fontSize = rowSp)
                    val fallbackRows = remember(fallbackCopy, roomPx, style) {
                        buildList {
                            add(fallbackCopy.title to true)
                            fallbackCopy.rows { measurer.measure(it, style, maxLines = 1).size.width <= roomPx }.forEach { add(it to false) }
                            while (size < BOARD_FALLBACK_ROW_COUNT) add("" to false)
                        }
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(rowGap)) {
                    fallbackRows.forEach { (text, bold) ->
                        DreamActiveStrip {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                                horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
                            ) {
                                val warn = bold && fallbackState?.message != null && fallbackState.warns
                                val sign = with(LocalDensity.current) { rowSp.toDp() }
                                if (warn) BoardWarning(sign, Modifier.padding(end = 8.dp))
                                Text(
                                    text, color = BoardAmber, fontSize = rowSp,
                                    fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
                                    textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                                if (warn) BoardWarning(sign, Modifier.padding(start = 8.dp))
                            }
                        }
                    }
                    }
                } else if (pagedRows.isNotEmpty()) {
                    // The bar between the chevrons names the platform, so the
                    // page's own header would draw it twice — same rule the
                    // widget follows. See PlatformPages.body.
                    if (stepping) {
                        DreamPlatformPager(
                            title = PlatformPages.title(pagedRows),
                            position = page + 1,
                            count = pageCount,
                            rowSp = rowSp,
                            fullscreen = fullscreen,
                            onStep = { delta -> page = PlatformPages.step(page, delta, pageCount) },
                        )
                    }
                    // The whole station: a header per platform, its departures
                    // under it. `row.title` is already complete — the processor
                    // built it from the block's own lines and direction — so it
                    // is NOT passed through `platformHeaderText`, which would
                    // prefix the single selection's line onto a header that may
                    // belong to a different one.
                    if (blankLines) {
                        // Growing: one slot per line, each turning over like a
                        // sign's line when what is on it changes (owner,
                        // 2026-12-05: "like TfL does"), top to bottom.
                        val onPage = planSlots.getOrElse(PlatformPages.clamp(page, planSlots.size)) { emptyList() }
                        val slots = onPage.take(boardLines) + List((boardLines - onPage.size).coerceAtLeast(0)) { null }
                        // A board settling its lines (as the screensaver
                        // starts, or the screen turns) shows them still: only
                        // a change on a settled board rolls.
                        key(boardLines) {
                            slots.forEachIndexed { i, row ->
                                val id = if (row is MultiLineBoardProcessor.Row.PlatformHeader) Modifier.layoutId(FIT_HEADER) else Modifier
                                // Over the line, not on it: the line turns, the dots do not.
                                val dotted = rail != null && turning && row is MultiLineBoardProcessor.Row.PlatformHeader
                                if (dotted) Box(id) {
                                    FlipLine(row, i, rowSp, Modifier, columns, measureRow, dots = dotsRoom)
                                    com.stationly.app.ui.common.BoardPageDots(
                                        page = PlatformPages.clamp(page, pageCount), count = pageCount, size = dotSize,
                                        modifier = Modifier.align(Alignment.CenterEnd).padding(end = DOTS_END),
                                    )
                                } else FlipLine(row, i, rowSp, id, columns, measureRow)
                            }
                        }
                    } else when {
                        // As tall on every page: a company with two trains must
                        // not shrink the board (owner, 2026-12-15).
                        stepping && rail != null -> PlatformPages.bodyPadded(pagedRows, railPages.maxOf { it.size - 1 }.coerceAtLeast(BOARD_FALLBACK_ROW_COUNT - 1))
                        stepping -> PlatformPages.body(pagedRows)
                        rail != null -> RailPages.filled(pagedRows, BOARD_FALLBACK_ROW_COUNT)
                        else -> pagedRows
                    }.forEach { row ->
                        when (row) {
                            is MultiLineBoardProcessor.Row.PlatformHeader -> DreamActiveStrip(Modifier.layoutId(FIT_HEADER)) {
                                if (columns != null) RailHeading(row, rowSp)
                                else Text(
                                    row.title,
                                    color = BoardAmber, fontSize = rowSp, fontWeight = FontWeight.Bold,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
                                )
                            }
                            is MultiLineBoardProcessor.Row.Departure -> DreamActiveStrip {
                                val train = row.rail
                                if (train != null && columns != null) RailTrainLine(train, columns, rowSp, measureRow, flapDelayMs = null)
                                else if (columns != null && row.destination.isNotBlank()) RailNoteLine(row.destination, row.departed, rowSp)
                                else Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    // A retained departed train ("Gone") in dim
                                    // amber, as the home board and the widget
                                    // draw it: one fact, one shade.
                                    val ink = if (row.departed) BoardAmberDim else BoardAmber
                                    // Per ROW, not per selection: the processor
                                    // decides block by block whether a prefix
                                    // helps — a single-line block does not need
                                    // one, a mixed block does.
                                    if (row.linePrefix.isNotBlank()) {
                                        Text(
                                            row.linePrefix, color = ink, fontSize = rowSp,
                                            fontWeight = FontWeight.Bold, maxLines = 1,
                                        )
                                        Spacer(Modifier.width(8.dp))
                                    }
                                    Text(
                                        row.destination, color = ink, fontSize = rowSp,
                                        fontWeight = FontWeight.Normal,
                                        modifier = Modifier.weight(1f), maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (row.eta.isNotBlank()) {
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            row.eta, color = ink, fontSize = rowSp,
                                            fontWeight = FontWeight.Bold,
                                        )
                                    }
                                }
                            }
                        }
                    }
                } else {
                    legacyRows.forEach { row ->
                        when (row) {
                            is LegacyRow.Header -> DreamActiveStrip(Modifier.layoutId(FIT_HEADER)) {
                                Text(
                                    StationlyFormatters.platformHeaderText(linePrefix, row.title),
                                    color = BoardAmber, fontSize = rowSp, fontWeight = FontWeight.Bold,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp)
                                )
                            }
                            is LegacyRow.Departure -> DreamActiveStrip {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (busRoute.isNotEmpty()) {
                                        Text(
                                            busRoute, color = BoardAmber, fontSize = rowSp,
                                            fontWeight = FontWeight.Bold, maxLines = 1
                                        )
                                        Spacer(Modifier.width(8.dp))
                                    }
                                    Text(
                                        row.destination, color = BoardAmber, fontSize = rowSp,
                                        fontWeight = FontWeight.Normal,
                                        modifier = Modifier.weight(1f), maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (row.eta.isNotBlank()) {
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            row.eta, color = BoardAmber, fontSize = rowSp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                            is LegacyRow.Message -> DreamActiveStrip {
                                // One line: every slot is as tall as the tallest
                                // row, so a message wrapping to three made every
                                // line three tall and the board lost trains
                                // (third PR #111 review).
                                Text(
                                    row.text, color = BoardAmber, fontSize = rowSp,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp)
                                )
                            }
                        }
                    }
                }
                // Up to the board's lines with unlit ones, as a sign with
                // fewer trains than lines shows them: boards side by side
                // come out the same height, whatever their stations have.
                if (blankLines) {
                    val shown = when {
                        fallbackCopy != null -> BOARD_FALLBACK_ROW_COUNT
                        pagedRows.isNotEmpty() -> boardLines
                        else -> legacyRows.size
                    }
                    repeat((boardLines - shown).coerceAtLeast(0)) { BlankLine(rowSp) }
                }
            }
            // Growing: the board's lines (whole rows only, when the space is
            // short of them), as tall as they are, centred by whoever holds
            // the board. Otherwise the rows wrap, and scroll if they must.
            val lines: @Composable (Modifier, RailColumns?) -> Unit = { space, columns -> if (blankLines) {
                val slot = with(LocalDensity.current) {
                    val style = LocalTextStyle.current
                    remember(rowSp, style) { measurer.measure("Ag", style.merge(TextStyle(fontSize = rowSp))).size.height }.toDp()
                }
                FixedLines(
                    lines = boardLines, block = BOARD_FALLBACK_ROW_COUNT, slot = slot, gap = rowGap,
                    modifier = space.clipToBounds(),
                    onMeasured = { n, step ->
                        if (n < boardLines && n != fitCap) fitCap = n
                        if (rowLines != null) (n to step).let { if (it != linesPx) linesPx = it }
                    },
                    content = { rowsContent(columns) },
                )
            }
            else Column(
                modifier = space.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(rowGap, Alignment.Top),
            ) { rowsContent(columns) } }
            val space = Modifier.weight(1f, fill = !blankLines && (fullscreen || fillHeight))
            if (rail == null) lines(space, null)
            else BoxWithConstraints(space) {
                // A rail row's parts depend on the width it has: RailColumns.
                val width = maxWidth.value - 2 * 4f
                val trains = remember(railPages) { railPages.flatten().mapNotNull { (it as? MultiLineBoardProcessor.Row.Departure)?.rail } }
                lines(Modifier, remember(width, rowSp, trains, measureRow) { RailColumns.of(width, rowSp.value, trains, measureRow) })
            }

            // ── Status strip: severity : reason ──
            val lineSeverity = lineStatus?.statusSeverityDescription?.takeIf { it.isNotBlank() } ?: "Good Service"
            val (severity, reason) = notice?.stripWith((lineSeverity to lineStatus?.reason.orEmpty()).takeIf { snapshot.someOpen }) ?: (lineSeverity to lineStatus?.reason.orEmpty())
            // Rail has no line status. Its first page carries what the station
            // says, and each page after it where its own next train calls.
            val railStrip = rail?.let {
                if (it.paused) RailCopy.Strip("", warns = false)
                else RailCopy.strip(
                    pagedRows, it.messages.takeIf { PlatformPages.clamp(page, pageCount) == 0 }.orEmpty(),
                    stale = railRows.isNotEmpty() && it.isStale(nowMs),
                    // The NRE credit, with their data (RailCopy.withCredit).
                    credit = it.syncedAtMs != null,
                )
            }
            DreamActiveStrip {
                if (railStrip != null) Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (railStrip.warns) BoardWarning(with(LocalDensity.current) { statusSp.toDp() }, Modifier.padding(end = 4.dp))
                    // Keyed, so each page's line scrolls from its start.
                    key(railStrip.text) {
                        Text(
                            railStrip.text.ifBlank { " " }, color = BoardAmber, fontSize = statusSp, maxLines = 1,
                            modifier = Modifier.weight(1f).boardMarquee(),
                        )
                    }
                } else Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (notice != null) BoardWarning(with(LocalDensity.current) { statusSp.toDp() }, Modifier.padding(end = 4.dp))
                    Text(severity, color = BoardAmber, fontSize = statusSp, fontWeight = FontWeight.Bold, maxLines = if (notice != null) 1 else Int.MAX_VALUE)
                    if (reason.isNotBlank()) {
                        Text(" : ", color = BoardAmber, fontSize = statusSp)
                        Text(
                            reason, color = BoardAmber, fontSize = statusSp, maxLines = 1,
                            // boardMarquee, never basicMarquee: crashes on Android 9 (see BoardMarquee.kt).
                            modifier = Modifier.weight(1f).boardMarquee()
                        )
                    } else if (growToFit) Spacer(Modifier.weight(1f))
                    // Growing: no "N min ago" here either (owner, 2026-12-08).
                    // Old times still fall back to the board's own
                    // stale/signal-lost message, so nobody reads them as live.
                }
            }

            // ── Footer: brand mark + optional clock + "X ago" chronometer ──
            // Growing, the footer is only One board's clock: the logo and the
            // timer were a row of chrome on a sign read from across the room.
            if (footer) Box(modifier = Modifier.fillMaxWidth().padding(top = 2.dp)) {
                // The REAL brand mark, the same one in the same place as the
                // home board's footer and the widget's (`stationly_logo`). It
                // was a drawn red disc with a white "S" here, so the screensaver
                // was the one surface wearing a different logo (owner,
                // 2026-11-23: "we have a consistent icon on the bottom left").
                // [StationlyLogo] is the single source; it carries its own
                // fallback for a build without bundled resources.
                if (!growToFit) StationlyLogo(
                    size = (22f * fitScale).dp,
                    modifier = Modifier.align(Alignment.CenterStart).padding(start = 6.dp),
                )
                if (showClock) {
                    Box(
                        modifier = Modifier.align(Alignment.Center)
                            .background(ActiveRowBg).padding(horizontal = 6.dp)
                    ) {
                        val now by rememberClockNow()
                        Text(
                            "${now.hour.pad2()}:${now.minute.pad2()}:${now.second.pad2()}",
                            color = BoardAmber, fontSize = clockSp, fontWeight = FontWeight.Bold
                        )
                    }
                }
                // "X ago" — StaleColor palette anchored to the SQL row's true
                // age (amber < 60s, grey < 180s, red beyond), shared with
                // home + widget.
                val ageMs = (nowMs - lastUpdated).coerceAtLeast(0L)
                // National Rail switched off: nothing is being updated, so no count.
                val railPaused = rail?.paused == true
                val agoColor = Color(if (railPaused) StaleColor.GREY else if (lastUpdated > 0L) StaleColor.colorForAge(ageMs, rail = rail != null) else StaleColor.AMBER)
                if (!growToFit) Text(
                    // Never synced: no count, not "490,000h ago" from 1970
                    // (code review, 2026-12-25).
                    when {
                        railPaused -> RailCopy.PAUSED_FOOTER
                        lastUpdated <= 0L -> ""
                        else -> com.stationly.core.util.StationlyFormatters.formatAgo(nowMs - lastUpdated)
                    },
                    color = agoColor, fontSize = agoSp, fontStyle = FontStyle.Italic,
                    modifier = Modifier.align(Alignment.CenterEnd).padding(end = 6.dp)
                )
            }
        }
    }
    }
}

/** The page dots' distance from the end of their line. */
private val DOTS_END = 8.dp

/**
 * A split-flap line, like the old airport and station boards (owner,
 * 2026-12-05: "slow, like they roll on to the new one"). How long one flap
 * takes, and how far behind the line above each line starts.
 */
private const val FLAP_MS = 1100
internal const val FLAP_STAGGER_MS = 240

/** A face with nothing on it, which a line rolls through on its way to a new train. */
/**
 * What a split-flap line does when its value changes, apart from drawing it:
 * pure, so the rules are unit tests (`FlapPlanTest`).
 */
internal object FlapPlan {
    /** Left mid-roll (half turned, or on the blank face): must go back to [settled] first. */
    fun cutShort(shown: Any?, next: Any?, settled: Any?): Boolean = next != null || shown != settled

    /**
     * The faces to roll through from [settled] to [value]: null when there is
     * nothing to do, empty when it shows at once ([instant]: a still picture,
     * or only the time changed), else through [blank] first when [roll].
     */
    fun faces(settled: Any?, value: Any?, roll: Boolean, instant: Boolean, blank: Any): List<Any?>? = when {
        value == settled -> null
        instant -> emptyList()
        roll -> listOf(blank, value)
        else -> listOf(value)
    }
}

private object BlankFace

private val TopHalf = GenericShape { size, _ -> addRect(Rect(0f, 0f, size.width, size.height / 2f)) }
private val BottomHalf = GenericShape { size, _ -> addRect(Rect(0f, size.height / 2f, size.width, size.height)) }

/**
 * Shows [value]; when it changes, flaps over to it the way a split-flap sign
 * does: the old face's top half falls forward about the middle, showing the
 * new top behind it, and the new bottom half swings down over the old one.
 * With [roll], it passes a blank face on the way, so the line rolls rather
 * than snaps. [same] says when a change is small enough to swap without a
 * flap. At rest it draws one face; never moves in a still preview.
 */
@Composable
internal fun <T> Flap(
    value: T,
    delayMs: Int,
    modifier: Modifier = Modifier,
    roll: Boolean = false,
    same: (T, T) -> Boolean = { _, _ -> false },
    content: @Composable (T) -> Unit,
) {
    val still = LocalStillFrame.current
    var shown by remember { mutableStateOf<Any?>(value) }
    var next by remember { mutableStateOf<Any?>(null) }
    var settled by remember { mutableStateOf(value) }
    val p = remember { Animatable(0f) }
    LaunchedEffect(value) {
        // A roll cut short (the value changed mid-flip) leaves the line half
        // turned or on its blank face: put it back on what it last settled
        // on before anything else, or it could stay that way all night.
        if (FlapPlan.cutShort(shown, next, settled)) { next = null; shown = settled; p.snapTo(0f) }
        val faces = FlapPlan.faces(settled, value, roll, instant = still || same(settled, value), blank = BlankFace)
            ?: return@LaunchedEffect
        if (faces.isEmpty()) {
            settled = value; shown = value; next = null; p.snapTo(0f); return@LaunchedEffect
        }
        delay(delayMs.toLong())
        for (face in faces) {
            next = face
            p.snapTo(0f)
            // Falls faster as it goes, then settles: a flap has weight.
            p.animateTo(0.5f, tween(FLAP_MS / 2, easing = FastOutLinearInEasing))
            p.animateTo(1f, tween(FLAP_MS / 2, easing = LinearOutSlowInEasing))
            shown = face
            next = null
        }
        settled = value
    }

    @Composable
    fun face(f: Any?, layer: Modifier) {
        @Suppress("UNCHECKED_CAST")
        // As wide as its content: a line's strip fills the line itself, and
        // a time must leave the destination its room.
        Box(layer) { if (f !== BlankFace) content(f as T) else content(null as T) }
    }

    val incoming = next
    if (incoming == null) {
        Box(modifier) { face(shown, Modifier) }
    } else {
        Box(modifier) {
            // Behind: the new top, the old bottom.
            face(incoming, Modifier.graphicsLayer { clip = true; shape = TopHalf })
            face(shown, Modifier.graphicsLayer { clip = true; shape = BottomHalf })
            // The flap: the old top falling, then the new bottom landing.
            val v = p.value
            if (v < 0.5f) face(shown, Modifier.graphicsLayer {
                clip = true; shape = TopHalf
                rotationX = -v * 180f
                cameraDistance = 16f * density
                alpha = 1f - v * 0.6f
            }) else face(incoming, Modifier.graphicsLayer {
                clip = true; shape = BottomHalf
                rotationX = (1f - v) * 180f
                cameraDistance = 16f * density
                alpha = 0.4f + (v - 0.5f) * 1.2f
            })
        }
    }
}

/**
 * The train a line shows, without its time: what makes a line turn over. On a
 * rail row that is everything but the platform and the status, which turn over
 * on their own.
 */
private fun lineIdentity(row: MultiLineBoardProcessor.Row?): Any? = when (row) {
    is MultiLineBoardProcessor.Row.Departure ->
        row.rail?.let { listOf(it.key, it.scheduled, it.destination, it.status == RailStatus.CANCELLED) }
            ?: Triple(row.linePrefix, row.destination, row.departed)
    else -> row
}

/**
 * One line of a growing board: a platform's name, a train, or unlit. Turns
 * over when its train changes; when only the time changes, only the time does.
 */
@Composable
private fun FlipLine(
    row: MultiLineBoardProcessor.Row?, index: Int, rowSp: TextUnit, modifier: Modifier,
    columns: RailColumns?, measure: (String, Float, Boolean) -> Float, dots: Dp = 0.dp,
) {
    Flap(
        value = row,
        delayMs = index * FLAP_STAGGER_MS,
        modifier = modifier.fillMaxWidth(),
        roll = true,
        same = { a, b -> lineIdentity(a) == lineIdentity(b) },
    ) { r ->
        DreamActiveStrip {
            when (r) {
                is MultiLineBoardProcessor.Row.PlatformHeader -> if (columns != null) RailHeading(r, rowSp, dots) else Text(
                    r.title,
                    color = BoardAmber, fontSize = rowSp, fontWeight = FontWeight.Bold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
                )
                is MultiLineBoardProcessor.Row.Departure -> if (r.rail != null && columns != null) {
                    RailTrainLine(r.rail!!, columns, rowSp, measure, flapDelayMs = index * FLAP_STAGGER_MS)
                } else if (columns != null && r.destination.isNotBlank()) {
                    RailNoteLine(r.destination, r.departed, rowSp)
                } else Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val ink = if (r.departed) BoardAmberDim else BoardAmber
                    if (r.linePrefix.isNotBlank()) {
                        Text(r.linePrefix, color = ink, fontSize = rowSp, fontWeight = FontWeight.Bold, maxLines = 1)
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(
                        r.destination, color = ink, fontSize = rowSp, fontWeight = FontWeight.Normal,
                        modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    // Only the time changed: only the time flaps.
                    Flap(value = r.eta, delayMs = index * FLAP_STAGGER_MS) { eta ->
                        if (!eta.isNullOrBlank()) Row {
                            Spacer(Modifier.width(8.dp))
                            Text(eta, color = ink, fontSize = rowSp, fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                    }
                }
                null -> Text(" ", fontSize = rowSp, maxLines = 1)
            }
        }
    }
}

private fun Int.pad2(): String = toString().padStart(2, '0')

/**
 * A "lit cell" strip — same square-cornered `0xFF161616` strip + faint
 * unlit-dot lattice as the home board's ActiveStrip, so dream rows read as
 * LED matrix cells.
 */
@Composable
private fun BlankLine(rowSp: TextUnit) {
    DreamActiveStrip { Text(" ", fontSize = rowSp, maxLines = 1) }
}

private val StripDot = Color.White.copy(alpha = 0.030f)

@Composable
private fun DreamActiveStrip(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            // Its own layer, and the dots worked out once per size and drawn
            // in one call: a board is dozens of strips, and redrawing every
            // dot as a circle each time the status line scrolled cost tens of
            // thousands of draws a frame.
            .graphicsLayer()
            .background(ActiveRowBg)
            .drawWithCache {
                // One 3 dp tile with one dot, repeated by the GPU: a strip is a
                // single textured rectangle however wide it is.
                val pitch = 3.dp.roundToPx().coerceAtLeast(2)
                val tile = ImageBitmap(pitch, pitch)
                androidx.compose.ui.graphics.Canvas(tile).drawCircle(
                    Offset(pitch / 2f, pitch / 2f), 0.6.dp.toPx(),
                    Paint().apply { color = StripDot; isAntiAlias = true },
                )
                val dots = ShaderBrush(ImageShader(tile, TileMode.Repeated, TileMode.Repeated))
                onDrawBehind { drawRect(dots) }
            }
    ) { content() }
}

/** TfL roundel: a coloured ring with a horizontal bar (drawn fallback). */
@Composable
private fun DreamTflRoundel(color: Color, size: androidx.compose.ui.unit.Dp) {
    Canvas(modifier = Modifier.size(size)) {
        val r = this.size.minDimension / 2f
        drawCircle(color = color, radius = r * 0.92f, style = Stroke(width = r * 0.34f))
        drawRect(
            color = color,
            topLeft = Offset(0f, r - r * 0.17f),
            size = Size(this.size.width, r * 0.34f)
        )
    }
}

/**
 * The screensaver's platform stepper: a chevron either side of the name.
 *
 * ## Why a screensaver has buttons at all
 * `StationlyDreamService` sets `isInteractive = true`, so touches reach the
 * views rather than dismissing the dream. Without that these would be a picture
 * of a control — the first tap would end the screensaver, which is the opposite
 * of what the arrow says it does.
 *
 * Sized off the board's own row scale so it belongs to the panel rather than
 * sitting on it: at fullscreen the rows are large enough to read across a room,
 * and a fixed-size control beside them would look like a dialog.
 *
 * The targets are deliberately larger than the glyphs. This is tapped on a
 * phone propped on a bedside table, at arm's length, usually in the dark.
 */
@Composable
private fun DreamPlatformPager(
    title: String,
    position: Int,
    count: Int,
    rowSp: androidx.compose.ui.unit.TextUnit,
    fullscreen: Boolean,
    onStep: (Int) -> Unit,
) {
    DreamActiveStrip {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DreamPagerChevron("\u2039", rowSp, fullscreen) { onStep(-1) }
            Text(
                title,
                color = BoardAmber,
                fontSize = rowSp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f),
            )
            Text(
                "$position/$count",
                color = BoardAmber.copy(alpha = 0.65f),
                fontSize = rowSp * 0.7f,
                maxLines = 1,
            )
            DreamPagerChevron("\u203a", rowSp, fullscreen) { onStep(1) }
        }
    }
}

@Composable
private fun DreamPagerChevron(
    glyph: String,
    rowSp: androidx.compose.ui.unit.TextUnit,
    fullscreen: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            // ── Sized for the distance it is read from ──────────────────────
            //
            // 44dp is the minimum for a control on a phone in the hand, and a
            // fullscreen screensaver is not that: it is on a dock or a bedside
            // table and reached for at arm's length, often in the dark, by
            // somebody who is not looking closely. The board rotates on its own
            // (see DREAM_PAGE_DWELL_MS), so this is the shortcut rather than the
            // only way through — but a shortcut you miss is worse than none,
            // because on a dream a miss lands on the board behind it.
            .size(if (fullscreen) 60.dp else 44.dp)
            .pressScale(onClick = onClick, haptic = HapticType.SELECTION),
        contentAlignment = Alignment.Center,
    ) {
        Text(glyph, color = BoardAmber, fontSize = rowSp * 1.3f, fontWeight = FontWeight.Bold)
    }
}

