package com.stationly.app.ui.dream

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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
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
    val fallbackState = if (sel == null) null else remember(predictions, lastUpdated, nowMs, lineStatus, notice) {
        if (notice?.hides == true && !snapshot.someOpen) return@remember notice.asFallback()
        val londonTime = Instant.fromEpochMilliseconds(nowMs)
            .toLocalDateTime(TimeZone.of("Europe/London")).time
        computeBoardFallbackState(
            hasPredictions = predictions.isNotEmpty(),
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
    val boardRows: List<MultiLineBoardProcessor.Row> =
        remember(snapshot.feeds, snapshot.rowCap, nowMs, lastUpdated) {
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
                    displayRows = snapshot.rowCap,
                    policy = policy,
                )
                MultiLineBoardProcessor.rowsFrom(ticked, rowCap = snapshot.rowCap, policy = policy)
            }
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

    // Dream-scaled sizes — everything multiplies the uniform row baseline.
    val rowSp    = (ROW_BASE_SP * textScale).sp
    val statusSp = (ROW_BASE_SP * 0.9f * textScale).sp
    val agoSp    = (ROW_BASE_SP * 0.8f * textScale).sp
    val headerSp = (16f * textScale).sp
    val clockSp  = (19f * textScale).sp
    val rowGap   = if (fullscreen) 6.dp else 2.dp

    val cornerRadius = if (fullscreen) 28.dp else 20.dp
    val borderAlpha  = if (fullscreen) 0.32f else 0.18f
    val borderWidth  = if (fullscreen) 2.dp  else 1.dp
    val innerPad     = if (fullscreen) 14.dp else 6.dp

    Surface(
        modifier = modifier.fillMaxWidth(),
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
                DreamActiveStrip {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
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
                                modifier = Modifier.size((22f * textScale).dp)
                            )
                        } else {
                            DreamTflRoundel(BoardAmber, (22f * textScale).dp)
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(
                            sel?.stationName ?: "Stationly",
                            color = BoardAmber, fontSize = headerSp, fontWeight = FontWeight.Bold,
                            maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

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
    val pageCount = PlatformPages.count(boardRows)
    val stepping = platformNav == PlatformNav.STEP && pageCount > 1
    var page by remember(pageCount) { mutableStateOf(0) }
    val pagedRows = remember(boardRows, page, stepping) {
        if (stepping) PlatformPages.page(boardRows, page) else boardRows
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
    // steadily, and nobody operates it. The chevrons stay for the case where
    // somebody IS standing there and wants the next one now, and pressing one
    // restarts the dwell rather than fighting it — [page] is a key of this
    // effect, so a manual step cancels the pending advance and begins a fresh
    // full turn on the platform just chosen.
    //
    // Keyed on the page and the count only. A prediction push rewrites
    // `boardRows` every thirty seconds and must NOT reset the rotation, or a
    // busy station would sit on platform one indefinitely.
    if (stepping) {
        LaunchedEffect(pageCount, page) {
            delay(DREAM_PAGE_DWELL_MS)
            page = PlatformPages.step(page, 1, pageCount)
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
            Column(
                modifier = Modifier
                    .weight(1f, fill = fullscreen)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(rowGap, Alignment.Top),
            ) {
                if (fallbackCopy != null) BoxWithConstraints(Modifier.fillMaxWidth()) {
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
                                val warn = bold && fallbackState?.message != null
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
                    (if (stepping) PlatformPages.body(pagedRows) else pagedRows).forEach { row ->
                        when (row) {
                            is MultiLineBoardProcessor.Row.PlatformHeader -> DreamActiveStrip {
                                Text(
                                    row.title,
                                    color = BoardAmber, fontSize = rowSp, fontWeight = FontWeight.Bold,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
                                )
                            }
                            is MultiLineBoardProcessor.Row.Departure -> DreamActiveStrip {
                                Row(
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
                            is LegacyRow.Header -> DreamActiveStrip {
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
                                Text(
                                    row.text, color = BoardAmber, fontSize = rowSp,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp)
                                )
                            }
                        }
                    }
                }
            }

            // ── Status strip: severity : reason ──
            val lineSeverity = lineStatus?.statusSeverityDescription?.takeIf { it.isNotBlank() } ?: "Good Service"
            val (severity, reason) = notice?.stripWith((lineSeverity to lineStatus?.reason.orEmpty()).takeIf { snapshot.someOpen }) ?: (lineSeverity to lineStatus?.reason.orEmpty())
            DreamActiveStrip {
                Row(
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
                    }
                }
            }

            // ── Footer: brand mark + optional clock + "X ago" chronometer ──
            Box(modifier = Modifier.fillMaxWidth().padding(top = 2.dp)) {
                // The REAL brand mark, the same one in the same place as the
                // home board's footer and the widget's (`stationly_logo`). It
                // was a drawn red disc with a white "S" here, so the screensaver
                // was the one surface wearing a different logo (owner,
                // 2026-11-23: "we have a consistent icon on the bottom left").
                // [StationlyLogo] is the single source; it carries its own
                // fallback for a build without bundled resources.
                StationlyLogo(
                    size = (22f * textScale).dp,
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
                val agoColor = Color(if (lastUpdated > 0L) StaleColor.colorForAge(ageMs) else StaleColor.AMBER)
                val agoSecs = ((nowMs - lastUpdated) / 1000).coerceAtLeast(0L)
                Text(
                    "${agoSecs / 60}:${(agoSecs % 60).toString().padStart(2, '0')} ago",
                    color = agoColor, fontSize = agoSp, fontStyle = FontStyle.Italic,
                    modifier = Modifier.align(Alignment.CenterEnd).padding(end = 6.dp)
                )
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
private fun DreamActiveStrip(content: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(ActiveRowBg)
            .drawBehind {
                val pitch = 3.dp.toPx()
                val r = 0.6.dp.toPx()
                val dot = Color.White.copy(alpha = 0.030f)
                var y = pitch / 2f
                while (y < size.height) {
                    var x = pitch / 2f
                    while (x < size.width) {
                        drawCircle(dot, radius = r, center = Offset(x, y))
                        x += pitch
                    }
                    y += pitch
                }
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
