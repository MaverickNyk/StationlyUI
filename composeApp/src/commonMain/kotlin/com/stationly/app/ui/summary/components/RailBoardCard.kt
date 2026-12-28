package com.stationly.app.ui.summary.components

import com.stationly.app.ui.common.boardText
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.material.icons.rounded.DirectionsBus
import androidx.compose.material.icons.rounded.DirectionsBoat
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Train
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import com.stationly.core.util.RailPages
import com.stationly.core.util.RailOneLine
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextStyle
import androidx.compose.material3.LocalTextStyle
import androidx.compose.ui.unit.sp
import com.stationly.app.testing.TestTags
import com.stationly.app.ui.common.LedBoard
import com.stationly.app.ui.common.LIT_RADIUS
import com.stationly.app.ui.common.LedGrid
import com.stationly.app.ui.common.LedText
import com.stationly.app.ui.common.centredOnLeds
import com.stationly.app.ui.common.hapticClick
import com.stationly.app.ui.common.ledGrid
import com.stationly.app.ui.common.rememberLedMeasure
import com.stationly.app.ui.common.rememberUnlitLeds
import com.stationly.app.ui.common.wholeLeds
import com.stationly.app.ui.theme.LocalThemeTokens
import com.stationly.app.ui.util.RailCopy
import com.stationly.app.ui.util.rememberMinuteTick
import com.stationly.core.config.BoardPolicyStore
import com.stationly.core.model.RailStatus
import com.stationly.core.model.UserSelection
import com.stationly.core.repository.RailStation
import com.stationly.core.util.BoardFallbackCopy
import com.stationly.core.util.RailBoard
import com.stationly.core.util.RailQuiet
import com.stationly.core.util.resolveBoardFallbackCopy
import kotlinx.datetime.Instant
import kotlinx.datetime.toLocalDateTime
import kotlin.math.roundToInt
import com.stationly.core.util.RailGrouping
import com.stationly.core.util.RailGroup
import com.stationly.app.ui.util.boardMarquee
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.delay
import com.stationly.core.util.RailOperatorBadge
import com.stationly.core.util.RailOperators
import com.stationly.core.util.RailRow
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.stationly.app.ui.util.RouteFold

/** The National Rail brand blue the backend tints rail stations with (RAIL_TINT). */
internal val RailBlue = Color(0xFF1D3E89)

/**
 * A National Rail station card (wireframe `Board.dc.html`).
 *
 * Shares the card, panel and footer look of [StationBoard] and nothing of its
 * pipeline: no platform blocks, no countdown hero, no line pills or status
 * strip. One list in timetable order, clock times, station messages above it.
 * The rules live in [RailBoard]; this only draws its rows.
 *
 * A rail station holds ONE board (one line, direction `all`), so [sections]
 * has one entry; more are merged defensively, never dropped.
 */
@Composable
internal fun RailStationBoard(
    stationName: String,
    mode: String,
    sections: List<BoardSection>,
    modifier: Modifier = Modifier,
    maxHeight: Dp = Dp.Unspecified,
    maxWidth: Dp = Dp.Unspecified,
    expanded: Boolean = true,
    onToggleExpanded: (() -> Unit)? = null,
    /** "How this station opens" is Expanded: the chevron wears the disc a TfL card's does. */
    startsExpanded: Boolean = false,
    onOpenSettings: () -> Unit = {},
    /** The served wording and thresholds, as on every other board. */
    homeConfig: Map<String, String> = emptyMap(),
    isOnline: Boolean = true,
    /** How this board is shown, where it is not a saved station's (the debug gallery). */
    config: com.stationly.core.model.user.BoardConfig? = null,
    /** National Rail switched off; null reads the switch. */
    paused: Boolean? = null,
    /** The settings button in the header; off where this IS the settings (its live preview). */
    showSettings: Boolean = true,
    /**
     * Whether a drag on the rows scrolls them. Off where the board is a picture
     * of itself on a page that scrolls (station settings' preview): a drag that
     * starts on it moves the page, as anywhere else on it (owner, 2026-12-25).
     */
    rowsScroll: Boolean = true,
) {
    // Both callers check, but a board with no sections has nothing to draw,
    // and `first()` below would end the app rather than the card.
    if (sections.isEmpty()) return
    val nowMin by rememberMinuteTick()
    val policy = BoardPolicyStore.current
    val selection = sections.first().selection
    val syncedAt = sections.maxOf { it.lastUpdated }.takeIf { it > 0L }
    val predictions = remember(sections) { sections.flatMap { it.predictions } }
    var detail by remember { mutableStateOf<RailRow?>(null) }
    LoadRailOperatorLogos()
    val configs by com.stationly.core.repository.UserSettings.configs.collectAsState()
    @Suppress("NAME_SHADOWING")
    val config = config ?: configs[selection.groupingId] ?: configs[selection.station]
    // Through the defaults, never off the map: a station nobody has set up has
    // no entry, and `config?.railLead == true` read the default (Large, since
    // 2026-12-22) as off for exactly those stations.
    val settings = config ?: com.stationly.core.model.user.BoardConfig()
    val lead = settings.railLead
    val pages = settings.railCompanyPages
    // Station settings, "Trains to show": only these companies' trains.
    val pickedCodes = config?.railCompanies.orEmpty()
    // National Rail switched off from the backend: a calm paused board, same shape.
    val flags by com.stationly.core.config.FeatureFlags.on.collectAsState()
    // Station settings, "Time to get here": trains you could not catch are left
    // off, while the backend offers the setting (RailBoard.walkMin).
    val walkMin = RailBoard.walkMin(config, com.stationly.core.config.FeatureFlags.RAIL_WALK_TIME in flags)
    @Suppress("NAME_SHADOWING")
    val paused = paused ?: (com.stationly.core.config.FeatureFlags.NATIONAL_RAIL !in flags)
    // The station as the widget and the screensaver hold it, so that all three
    // ask one thing which trains it has and what to say when it has none.
    val station = remember(sections, pickedCodes, walkMin, paused) {
        RailStation(
            predictions = predictions,
            picked = pickedCodes,
            // Paused: the station's messages are as old as its trains.
            messages = if (paused) emptyList() else sections.flatMap { it.messages }.map { it.text }.distinct(),
            syncedAtMs = syncedAt,
            coversUntilMs = sections.map { it.coversUntil }.let { all -> if (null in all) null else all.filterNotNull().minOrNull() },
            paused = paused,
            walkMin = walkMin,
        )
    }
    val rows = remember(station, nowMin, policy) { station.allRows(nowMin) }
    val shown = remember(station, nowMin, policy) { station.rows(nowMin) }
    val stale = station.isStale(nowMin)
    // Fail-open: every row excluded means the filter matched nothing right now,
    // and storage handed back the whole board (SqlStorage.getPredictions).
    val failedOpen = rows.isNotEmpty() && rows.none { it.matchesFilter }
    val quiet = remember(station, nowMin, homeConfig) { station.quiet(nowMin, homeConfig) }
    val empty = remember(station, nowMin, homeConfig, isOnline) {
        val state = RailCopy.empty(station, nowMin, homeConfig) ?: servedFallbackState(
            homeConfig, hasPredictions = shown.isNotEmpty(), isOnline = isOnline, lastUpdatedMs = syncedAt ?: 0L, nowMs = nowMin,
            londonTime = Instant.fromEpochMilliseconds(nowMin).toLocalDateTime(RailBoard.LONDON).time,
        )
        state?.let { resolveBoardFallbackCopy(it, homeConfig) }
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .then(if (maxWidth != Dp.Unspecified) Modifier.widthIn(max = maxWidth) else Modifier)
            .then(if (maxHeight != Dp.Unspecified) Modifier.heightIn(max = maxHeight) else Modifier)
            .testTag(TestTags.Home.RAIL_BOARD),
        shape = RoundedCornerShape(CARD_CORNER),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, RailBlue.copy(alpha = 0.25f)),
    ) {
        Column(Modifier.fillMaxWidth()) {
            Box(
                Modifier.fillMaxWidth().height(CARD_RAIL_HEIGHT).background(RailBlue)
            )
            Column(Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 4.dp, bottom = 10.dp)) {
                RailHeader(
                    stationName = stationName,
                    mode = mode,
                    selection = selection,
                    picked = pickedCodes,
                    walkMin = walkMin,
                    sole = remember(shown) { RailOperators.soleOperator(shown) },
                    asOf = if (paused) "" else syncedAt?.let { RailCopy.asOf(RailBoard.clock(it)) }.orEmpty(),
                    expanded = expanded,
                    onToggleExpanded = onToggleExpanded,
                    startsExpanded = startsExpanded,
                    onOpenSettings = onOpenSettings.takeIf { showSettings },
                )
                AnimatedVisibility(!expanded, enter = expandVertically(), exit = shrinkVertically()) {
                    // Collapsed: a few of the next trains, one short line each,
                    // as a collapsed TfL card lists its legs (owner,
                    // 2026-12-22): the next one each way where the board splits
                    // by direction, else the next three. With none to show, or
                    // a long wait first, it says why.
                    val picks = remember(shown) { RailCopy.collapsedRows(RailGrouping.groups(shown)) }
                    val wait = remember(picks, quiet) { picks.firstOrNull()?.let { quiet.firstWait(listOf(it))?.second } }
                    Column(Modifier.fillMaxWidth().padding(bottom = 2.dp).testTag(TestTags.Home.RAIL_COLLAPSED)) {
                        (wait ?: empty?.title?.takeIf { picks.isEmpty() || paused })?.let { line ->
                            Text(
                                line,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(start = 6.dp, bottom = 4.dp),
                            )
                        }
                        if (!paused) picks.forEach { row -> RailLeg(row, onClick = { detail = row }) }
                    }
                }
                AnimatedVisibility(expanded, enter = expandVertically(), exit = shrinkVertically()) {
                    Column(Modifier.fillMaxWidth()) {
                        // Station messages ride the scrolling strip (RailMarquee), which
                        // opens the full text on tap; a banner here repeated it and took
                        // the space above the board.
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            color = PanelBg,
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(1.dp, RailBlue.copy(alpha = 0.30f)),
                        ) {
                            RailPanel(
                                rows = shown,
                                empty = empty,
                                quiet = quiet,
                                messages = station.messages,
                                lead = lead,
                                pages = pages,
                                stale = stale,
                                failOpenNotes = if (failedOpen) RailCopy.failOpenNotes(selection) else emptyList(),
                                lastUpdated = syncedAt ?: 0L,
                                paused = paused,
                                rowsEachWay = settings.railEachWayCap,
                                rowsScroll = rowsScroll,
                                onRow = { detail = it },
                            )
                        }
                    }
                }
            }
        }
    }

    detail?.takeIf { !paused }?.let { row ->
        TrainDetailSheet(
            row = row,
            stationName = stationName,
            selection = selection,
            expectedMs = predictions.firstOrNull { (it.rail?.serviceId ?: "") == row.key }?.rail?.expectedMs,
            onDismiss = { detail = null },
        )
    }
}

@Composable
private fun RailHeader(
    stationName: String,
    mode: String,
    selection: UserSelection,
    /** "Trains to show"; empty for every company. */
    picked: List<String>,
    /** "Time to get here"; 0 for none. */
    walkMin: Int,
    /** The one company that runs every train here, if one does. */
    sole: RailOperatorBadge?,
    asOf: String,
    expanded: Boolean,
    onToggleExpanded: (() -> Unit)?,
    startsExpanded: Boolean,
    onOpenSettings: (() -> Unit)?,
) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = HEADER_HEIGHT)
            .then(if (onToggleExpanded != null) Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onToggleExpanded) else Modifier)
            .padding(start = 4.dp, end = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val modeIcon = remember(mode) { com.stationly.app.platform.ModeIconStore.cachedIconBitmap(mode) }
        if (modeIcon != null) Image(bitmap = modeIcon, contentDescription = null, modifier = Modifier.size(22.dp))
        else TflRoundel(RailBlue, 22.dp)
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            // The fullest way that fits: "St Pancras International" on a narrow
            // phone, where "London St Pancras Int..." was all that showed.
            val nameVariants = remember(stationName) { RailOneLine.placeVariants(stationName) }
            FittedText(
                text = stationName, color = MaterialTheme.colorScheme.onBackground, fontSize = 17.sp, lineHeight = 20.sp,
                fontWeight = FontWeight.Bold, modifier = Modifier.testTag(TestTags.Home.STATION_NAME),
                pick = fullestOf(nameVariants),
            )
            // As tall with a logo as with words, or the board under it starts
            // higher at one station than the next as the carousel turns.
            val line = with(androidx.compose.ui.platform.LocalDensity.current) { SUBTITLE_LINE.toDp() }
            Row(Modifier.height(maxOf(line, SUBTITLE_LOGO)), verticalAlignment = Alignment.CenterVertically) {
                // The one company on this board, by its logo, or by name where
                // we hold none that reads this small (South Western Railway's
                // is two lines). Never a code like "SW".
                val company = RailCopy.headerCompany(picked, sole)
                val headerLogos by RailOperatorLogos.logos.collectAsState()
                val drawn = company != null && headerLogos[company.code]?.compact == true
                // "as of" only while the card is shut: open, the board's own
                // footer says how old it is.
                val wordVariants = RailCopy.headerWordVariants(
                    selection, picked, company, drawn, walkMin, stamp = asOf.takeUnless { expanded },
                )
                val words = wordVariants.first()
                if (company != null && drawn) {
                    // The plate is for dark cards: on a white one it cannot be
                    // seen, and only pushed the logo out of line with the name above.
                    OperatorMark(company, height = SUBTITLE_LOGO, maxWidth = 96.dp, plate = MaterialTheme.colorScheme.surface.luminance() < 0.5f)
                    if (words.isNotEmpty()) Spacer(Modifier.width(8.dp))
                }
                // "Calling at Marylebone, Oxford or 1 more" before it is ever cut off.
                if (words.isNotEmpty()) FittedText(
                    text = words,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp, lineHeight = SUBTITLE_LINE,
                    pick = fullestOf(wordVariants),
                )
            }
        }
        if (onToggleExpanded != null) {
            // The amber disc a TfL card's chevron wears when the station opens
            // expanded, and the sentence that says it aloud (Board.kt; UX review
            // round 2: one meaning, one mark on every card).
            val marked by androidx.compose.animation.core.animateFloatAsState(
                targetValue = if (startsExpanded) 1f else 0f,
                animationSpec = androidx.compose.animation.core.tween(260, easing = androidx.compose.animation.core.EaseInOut),
                label = "starts_expanded_mark",
            )
            val primary = MaterialTheme.colorScheme.primary
            val plain = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.55f)
            Box(
                Modifier.size(26.dp).drawBehind { if (marked > 0.01f) drawCircle(color = primary.copy(alpha = 0.16f * marked)) },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Rounded.ExpandMore,
                    buildString {
                        append(if (expanded) "Collapse $stationName" else "Expand $stationName")
                        if (startsExpanded) append(". Opens expanded by default")
                    },
                    tint = androidx.compose.ui.graphics.lerp(plain, primary, marked),
                    modifier = Modifier.size(20.dp).rotate(if (expanded) 180f else 0f),
                )
            }
            Spacer(Modifier.width(2.dp))
        }
        if (onOpenSettings != null) IconButton(
            onClick = hapticClick(onClick = onOpenSettings),
            modifier = Modifier.testTag(TestTags.Home.STATION_SETTINGS).size(34.dp),
        ) {
            Icon(Icons.Rounded.Tune, "$stationName settings",
                tint = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.45f), modifier = Modifier.size(19.dp))
        }
    }
}

/** Kept close to the name, so the pair has air above the board and not only between its lines. */
private val SUBTITLE_LINE = 15.sp
private val SUBTITLE_LOGO = 16.dp

/**
 * The fewest lines a rail board has under its headings, whatever is on them: a
 * message, the night's last two trains, or ten. The rest stay blank, as a TfL
 * board's do, so a station going quiet never shrinks to a sliver (owner,
 * 2026-12-17). More than a TfL board's four: this is a whole station's list
 * rather than one platform's next three.
 */
private const val LEAST_LINES = 6

/**
 * The columns the headings and every train share, in dots, each as wide as its
 * widest words. A platform sign's own four: when, where to, which platform and
 * when it is expected.
 */
private data class BoardColumns(val time: Int, val platform: Int, val expected: Int) {
    companion object {
        private const val GAP = 4
        const val TIME = "Time"
        const val DESTINATION = "Destination"
        const val PLATFORM = "Plat"
        const val EXPECTED = "Expected"

        /** [lead]: the next train is set in bold, whose figures are wider. */
        fun of(rows: List<RailRow>, lead: Boolean, width: (String, Boolean) -> Int): BoardColumns = BoardColumns(
            time = maxOf(width("00:00", lead), width(TIME, false)) + GAP,
            platform = (rows.map { RailCopy.platformColumn(it) }.distinct().map { width(it, false) } + width(PLATFORM, false)).max() + GAP + 2,
            // Every wording it can have, not the ones on it now: a column must
            // not move when one train is cancelled.
            expected = listOf("Cancelled", "Delayed", "On time", EXPECTED).maxOf { width(it, false) },
        )
    }
}

@Composable
private fun RailPanel(
    rows: List<RailRow>,
    /** Why there are no [rows]; null when there are. */
    empty: BoardFallbackCopy?,
    quiet: RailQuiet,
    messages: List<String>,
    lead: Boolean,
    pages: Boolean,
    stale: Boolean,
    failOpenNotes: List<String>,
    lastUpdated: Long,
    /** National Rail switched off: the footer says so instead of counting up. */
    paused: Boolean = false,
    /** Trains each direction shows, the lead included (station settings). */
    rowsEachWay: Int = com.stationly.core.model.user.BoardConfig.DEFAULT_RAIL_ROWS_EACH_WAY,
    /** [RailStationBoard]'s: false and a drag on the rows goes to the page. */
    rowsScroll: Boolean = true,
    onRow: (RailRow) -> Unit,
) {
    // Busy boards (three or more companies: St Pancras, King's Cross,
    // Edinburgh) get a chip per company across the top. A VIEW, not a setting:
    // it is forgotten when the card goes, and the saved "calling at" filter
    // is the permanent answer.
    // In the order first shown, while the card is: a tab never moves under the finger.
    val seenCompanies = remember { mutableListOf<String>() }
    val companies = remember(rows) {
        RailOperators.inOrderSeen(RailOperators.companies(rows), seenCompanies)
            .also { now -> now.forEach { if (it.code !in seenCompanies) seenCompanies += it.code } }
    }
    var company by remember { mutableStateOf<String?>(null) }
    if (company != null && companies.none { it.code == company }) company = null
    val visible = remember(rows, company) { if (company == null) rows else rows.filter { it.operatorCode?.uppercase() == company } }
    val groups = remember(visible) { RailGrouping.groups(visible) }
    // One company runs the whole board (Bicester: all Chiltern): the header
    // names it once and the rows stay clean. Several: a badge on each row.
    val sole = remember(rows) { RailOperators.soleOperator(rows) }
    val logos by RailOperatorLogos.logos.collectAsState()
    val phoneText = LocalTextStyle.current
    // Its own width, inside the panel's 8 dp each side: at large text sizes the
    // lamps shrink to fit instead of cutting the destination to a few letters.
    BoxWithConstraints(Modifier.fillMaxWidth()) {
    LedBoard(boardText(), fitWidth = (maxWidth - 16.dp).coerceAtLeast(0.dp), leastAcross = LEAST_ACROSS) {
    val grid = ledGrid()
    // Of the whole board, not the company on show: a tab must not move them.
    val width = rememberLedMeasure()
    val columns = remember(rows, lead, width) { BoardColumns.of(rows, lead, width) }
    val gapPx = grid.dotPx * ROW_GAP_DOTS
    Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(grid.dots(ROW_GAP_DOTS))) {
        // Pages: the board turns itself through All and each company, like a
        // concourse display. A tap takes over for a while, then it resumes.
        val order = remember(companies) { listOf<String?>(null) + companies.map { it.code } }
        val turning = pages && companies.size >= 2
        if (companies.size >= 2) {
            var pausedAt by remember { mutableStateOf(0L) }
            if (pages) {
                LaunchedEffect(companies.map { it.code }, pausedAt) {
                    if (pausedAt > 0L) delay(PAGE_PAUSE_MS)
                    while (true) {
                        delay(PAGE_MS)
                        company = order[(order.indexOf(company) + 1) % order.size]
                    }
                }
            }
            // Controls, not signage: in the phone's own face, beside the companies' own lettering.
            CompositionLocalProvider(LocalTextStyle provides phoneText) { CompanyChips(
                companies,
                counts = remember(rows) { rows.groupingBy { it.operatorCode?.uppercase().orEmpty() }.eachCount() },
                total = rows.size,
                selected = company,
                onSelect = {
                    company = it
                    if (pages) pausedAt = kotlinx.datetime.Clock.System.now().toEpochMilliseconds()
                },
            ) }
        }
        ActiveStrip {
            Row(Modifier.fillMaxWidth().wholeLeds(grid).padding(horizontal = grid.dots(BOARD_MARGIN))) {
                LedText(BoardColumns.TIME, Modifier.width(grid.dots(columns.time)), BoardAmberDim)
                // While it turns itself, which page is on, as the screensaver and
                // the widgets show it: in the heading line's free room after
                // "Destination", never a row of its own (owner, 2026-12-25:
                // "our rows are quite expensive").
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    LedText(BoardColumns.DESTINATION, Modifier.weight(1f), BoardAmberDim)
                    if (turning) com.stationly.app.ui.common.BoardPageDots(
                        page = order.indexOf(company).coerceAtLeast(0), count = order.size, size = 5.dp,
                        modifier = Modifier.padding(end = 8.dp),
                    )
                }
                LedText(BoardColumns.PLATFORM, Modifier.width(grid.dots(columns.platform)), BoardAmberDim)
                LedText(BoardColumns.EXPECTED, Modifier.width(grid.dots(columns.expected)), BoardAmberDim, align = TextAlign.End)
            }
        }
        val scroll = rememberScrollState()
        // The tallest this board has been, kept: switching company must not make
        // the card jump. What a shorter list leaves is blank rows, as on every
        // other board: the display is still there, with nothing on its lower lines.
        val density = androidx.compose.ui.platform.LocalDensity.current
        var tallestPx by remember { mutableStateOf(0) }
        var contentPx by remember { mutableStateOf(0) }
        val least = grid.dots(LedGrid.LINE * LEAST_LINES + ROW_GAP_DOTS * (LEAST_LINES - 1))
        val unlit = rememberUnlitLeds()
        val rowBg = rowBackground()
        val rowEnds = remember { RowEnds() }
        Box(
            Modifier.weight(1f, fill = false)
                .heightIn(min = maxOf(least, with(density) { tallestPx.toDp() }))
                .onSizeChanged { if (it.height > tallestPx) tallestPx = it.height }
                .drawBehind { blankRows(from = contentPx + gapPx, line = grid.dotPx * LedGrid.LINE, gap = gapPx, rowBg = rowBg, unlit = unlit) }
                .nestedScroll(boardScrollOwnership(scroll))
        ) {
            BoardRows(
                gapPx = gapPx, ends = rowEnds,
                modifier = Modifier.fillMaxWidth()
                    .wholeRows(rowEnds, fill = { maxOf(with(density) { least.roundToPx() }, tallestPx) })
                    .verticalScroll(scroll, enabled = rowsScroll).onSizeChanged { contentPx = it.height },
            ) {
                when {
                    empty != null -> {
                        RailNote(listOf(empty.title), bold = true)
                        RailNoteRows(empty)
                    }
                    else -> {
                        if (stale) RailNote(RailCopy.STALE_NOTES)
                        if (failOpenNotes.isNotEmpty()) RailNote(failOpenNotes)
                        // Nothing runs any way yet: said once, above the sections.
                        // A lead train says how far off it is itself.
                        val wait = quiet.firstWait(visible)?.takeIf { groups.size > 1 && !lead }
                        if (wait != null) RailNote(listOf(wait.second), aside = quiet.away(wait.first))
                        groups.forEachIndexed { i, group ->
                            val title = group.title
                            if (title != null) {
                                // Kept with its first train when the board is held to a height.
                                Box(Modifier.layoutId(KEEP_WITH_NEXT)) { RailSectionHeader(title) }
                            }
                            // The next train leads, with "Calling at" scrolling under it:
                            // the line every UK platform sign is known for. The rest
                            // ("Other trains") is a list of one-offs and gets no lead.
                            val leadRow = group.rows.firstOrNull { it.status != RailStatus.CANCELLED }
                                ?.takeIf { lead && !group.rest }
                            if (leadRow != null) {
                                // Its company only where the rows say theirs: not under a company's own tab.
                                val company_ = if (sole == null && company == null) RailOperators.badge(leadRow.operatorCode, leadRow.operator) else null
                                RailLead(leadRow, columns, company = company_, onClick = { onRow(leadRow) })
                            }
                            val rest = group.rows.filter { it.key != leadRow?.key }
                            // Each way shows as many as the station's settings say, the
                            // lead included. No "7 more" row: the slider is the answer
                            // (owner, 2026-12-22). One list shows them all.
                            val capped = title != null && groups.size > 1
                            val most = (if (leadRow != null) rowsEachWay - 1 else rowsEachWay).coerceAtLeast(1)
                            val shown = if (capped) rest.take(most) else rest
                            // This way's own silences: none yet, or the night between its last train and its first.
                            val first = group.rows.firstOrNull { it.status != RailStatus.CANCELLED }
                            val waits = quiet.waits(group.rows).let { w -> if (wait != null && first != null) w - first.key else w }
                            shown.forEach { r ->
                                val words = waits[r.key]
                                if (words != null) RailNote(listOf(words), aside = quiet.away(r))
                                val mark = if (sole == null && company == null) RailOperators.badge(r.operatorCode, r.operator) else null
                                RailRowView(r, columns, company = mark, onClick = { onRow(r) })
                            }
                            val hidden = rest.size - shown.size
                            // The rest is odds and ends: its last is the last one only where the whole board's is.
                            if (hidden == 0) quiet.closing(if (group.rest) visible else group.rows)?.let { RailNote(listOf(it), dim = true) }
                        }
                    }
                }
            }
            BoardScrollbar(scroll, Modifier.align(Alignment.CenterEnd))
        }
        // Outside the rows' scroller, like the TfL strip: nothing that animates
        // every frame may sit inside it (Board.kt, STATUS_MARQUEE).
        RailMarquee(rows = rows, groups = groups, messages = messages, lead = lead, credit = !paused && lastUpdated > 0L)
        BoardFooter(lastUpdated, zone = RailBoard.LONDON, status = if (paused) RailCopy.PAUSED_FOOTER else null, rail = true)
    }
    }
    }
}

/**
 * The fewest dots across a National Rail board: a time, a platform, a status
 * and a destination of about ten letters ("Marylebone"). At usual text sizes
 * every phone's board is wider than this, so it only ever bites at large ones
 * (owner's Fold at 160%: "Maryleb..." before, 2026-12-26).
 */
private const val LEAST_ACROSS = 180

/**
 * Blank rows from [from] to the bottom, the same strips the trains have
 * ([ActiveStrip]) with nothing lit: a sign's lower lines are still there when
 * it has little to say.
 */
private fun DrawScope.blankRows(from: Int, line: Int, gap: Int, rowBg: Color, unlit: androidx.compose.ui.graphics.Brush) {
    var y = from
    while (y < size.height - 1) {
        // The last one ends where the board does, however little of it is left.
        val strip = Size(size.width, minOf(line.toFloat(), size.height - y))
        // Drawn from its own corner, or its lamps would not line up with its edges.
        translate(top = y.toFloat()) {
            drawRect(rowBg, size = strip)
            drawRect(unlit, size = strip)
        }
        y += line + gap
    }
}

/**
 * The rows under an empty board's title: the station's notice about its trains
 * where every word of it fits in the rows there are ("There is no service
 * across the National Rail network today"), else the plain detail lines.
 */
@Composable
private fun RailNoteRows(copy: BoardFallbackCopy) {
    if (copy.notice == null) { copy.detailLines.forEach { RailNote(listOf(it)) }; return }
    val grid = ledGrid()
    val width = rememberLedMeasure()
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        // RailNote's own room: the width, less its margins, less a dot for
        // rounding to whole lamps.
        val room = with(androidx.compose.ui.platform.LocalDensity.current) { maxWidth.toPx() } / grid.dotPx - 2 * BOARD_MARGIN - 1
        val lines = remember(copy, room, width) { copy.rows { width(it, false) <= room } }
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(grid.dots(ROW_GAP_DOTS))) {
            lines.forEach { RailNote(listOf(it)) }
        }
    }
}

/**
 * A line of the board's own words: why it is empty, a long wait, the end of
 * service. The first of [variants] that fits, with [aside] quietly after it
 * where there is room for that too.
 */
@Composable
private fun RailNote(variants: List<String>, aside: String? = null, bold: Boolean = false, dim: Boolean = false) {
    val grid = ledGrid()
    val width = rememberLedMeasure()
    ActiveStrip {
        BoxWithConstraints(
            Modifier.fillMaxWidth().wholeLeds(grid).padding(horizontal = grid.dots(BOARD_MARGIN)).testTag(TestTags.Home.RAIL_NOTE),
        ) {
            val room = with(androidx.compose.ui.platform.LocalDensity.current) { maxWidth.toPx() } / grid.dotPx
            // Bold where a wording fits in it; plain before a shorter one.
            val heavy = bold && width(variants.first(), true) <= room
            val words = if (heavy) variants.first() else variants.firstOrNull { width(it, false) <= room } ?: variants.last()
            val beside = aside?.let { "  $it" }?.takeIf { width(words, heavy) + width(it, false) <= room }
            Row(Modifier.fillMaxWidth().centredOnLeds(grid)) {
                LedText(words, bold = heavy, color = if (dim) BoardAmberDim else BoardAmber)
                if (beside != null) LedText(beside, color = BoardAmberDim)
            }
        }
    }
}

/**
 * The scrolling strip above the clock: Stationly's signature, and the line a
 * UK station display scrolls under its first train. Station messages first,
 * then the next train each way as its announcement, rotating like the TfL
 * strip's line statuses.
 */
@Composable
private fun RailMarquee(rows: List<RailRow>, groups: List<RailGroup>, messages: List<String>, lead: Boolean, credit: Boolean = false) {
    val entries = remember(rows, groups, messages, lead, credit) {
        // The leads already scroll their own "Calling at"; the strip carries the
        // station's messages, then announces the train after each lead.
        // With the lead block off, the strip IS the "Calling at" line: it
        // announces the next train each way with its stops, as a station
        // display scrolls under its first train.
        val following = groups.mapNotNull { g ->
            val upcoming = g.rows.filter { it.status != RailStatus.CANCELLED }
            if (g.rest || !lead) upcoming.firstOrNull() else upcoming.getOrNull(1)
        }
        // Then the NRE credit, as their licence asks of a board showing their
        // data: on a dot-matrix display, scrolling text will do.
        messages + following.map { RailCopy.announcement(it, withStops = !lead) } + listOfNotNull(RailCopy.CREDIT.takeIf { credit })
    }
    val grid = ledGrid()
    // Nothing to say: the strip stays, blank, so the board keeps its shape.
    if (entries.isEmpty()) {
        if (grid.classic) ActiveStrip { Text(" ", fontSize = CLASSIC_TICKER_TEXT) } else ActiveStrip { LedText(" ") }
        return
    }
    var index by remember(entries) { mutableStateOf(0) }
    val text = entries[index.coerceIn(entries.indices)]
    var open by remember { mutableStateOf(false) }
    if (open && messages.isNotEmpty()) {
        ActiveStrip {
            Column(
                Modifier.fillMaxWidth().wholeLeds(grid).clickable { open = false }.padding(horizontal = grid.dots(BOARD_MARGIN)),
            ) {
                messages.forEach { m -> LedText(m, maxLines = Int.MAX_VALUE) }
            }
        }
    }
    val tickerModifier = Modifier.clickable(enabled = messages.isNotEmpty()) { open = !open }.testTag(TestTags.Home.RAIL_MARQUEE)
    val next: (() -> Unit)? = if (entries.size > 1) ({ index = (index + 1) % entries.size }) else null
    // In Classic, smaller than the rows, as the TfL board's status line is; the
    // lamp lettering keeps its one size, its letters sitting on the lamps.
    if (grid.classic) ClassicTicker(text = text, turn = index, modifier = tickerModifier, warn = index < messages.size, onRead = next)
    else BoardTicker(text = text, turn = index, warn = index < messages.size, modifier = tickerModifier, onRead = next)
}

/**
 * The next train as a platform sign writes it: its line, in the columns the
 * rest use and in bold, then "Calling at" with every stop and its time scrolling
 * under it, then who runs it and how long it is.
 */
/**
 * One train on a closed card, the way a closed TfL card draws a leg: a dot in
 * the company's colour, where it leaves from and where it goes, then its time.
 * A train that is not on time says so in words beside it; a cancelled one is
 * red. In the phone's own face on the card, not the board's lamps: a closed
 * card is a glance, and the board is one tap away.
 */
@Composable
private fun RailLeg(row: RailRow, onClick: () -> Unit) {
    val cancelled = row.status == RailStatus.CANCELLED
    val color = RailOperators.badge(row.operatorCode, row.operator)?.argb?.let { Color(it) } ?: RailBlue
    val where = RailCopy.platformColumn(row).let { p -> if (p.isBlank() || row.isBus || row.isFerry) p else "Plat $p" }
    // How it is running, in the board's own words: "On time" (said quietly,
    // as the board says it), "Due", "Exp 14:52", "Delayed", "Cancelled". The
    // board's label, not the raw status: it is blank once the data is too old
    // to claim anything, where reading the status here kept a stale "Exp" or
    // "Delayed" on a closed card that the open board had withdrawn.
    val note = row.statusLabel
    val onTime = note == RailBoard.ON_TIME
    Row(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp))
            .clickable(onClickLabel = "Train details", onClick = onClick)
            .heightIn(min = 24.dp).padding(start = 6.dp, end = 8.dp)
            .clearAndSetSemantics { contentDescription = RailCopy.spoken(row, row.operator) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(6.dp).background(color, CircleShape))
        Spacer(Modifier.width(8.dp))
        Text(
            listOf(where, row.destination).filter { it.isNotBlank() }.joinToString(" · "),
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = if (cancelled) 0.42f else 0.62f),
            fontSize = 12.sp, fontWeight = FontWeight.Medium,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (note.isNotEmpty()) {
            Spacer(Modifier.width(6.dp))
            Text(
                note, fontSize = 12.sp, maxLines = 1,
                fontWeight = if (onTime) FontWeight.Medium else FontWeight.SemiBold,
                color = when {
                    cancelled -> RailLegRed
                    onTime -> MaterialTheme.colorScheme.onBackground.copy(alpha = 0.55f)
                    else -> MaterialTheme.colorScheme.onBackground.copy(alpha = 0.85f)
                },
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(
            row.scheduled,
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = if (cancelled) 0.42f else 0.85f),
            fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1,
            textDecoration = if (cancelled) androidx.compose.ui.text.style.TextDecoration.LineThrough else null,
        )
    }
}

/** A cancelled train on a closed card: the red of a cancelled note, readable on the card in both themes. */
private val RailLegRed = Color(0xFFD32F2F)

@Composable
private fun RailLead(row: RailRow, columns: BoardColumns, company: RailOperatorBadge?, onClick: () -> Unit) {
    val grid = ledGrid()
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).testTag(TestTags.Home.RAIL_HERO)) {
        ActiveStrip {
            Column(Modifier.fillMaxWidth().wholeLeds(grid).padding(horizontal = grid.dots(BOARD_MARGIN))) {
                RailLine(row, columns, bold = true)
                RailCopy.callingAt(row)?.let { calling ->
                    // A little smaller than the train above it (owner,
                    // 2026-12-22): the train is the news, its stops the detail.
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        LedText("Calling at:", small = true)
                        // A gap in whole dots, not a trailing space: a space at
                        // the end of a line is not measured the same on every
                        // platform, and on iOS the scrolling stops were clipped
                        // right against the colon (2026-12-22).
                        Spacer(Modifier.width(grid.dots(4)))
                        LedText(calling, Modifier.weight(1f).boardMarquee(iterations = Int.MAX_VALUE), overflow = TextOverflow.Clip, small = true)
                    }
                }
                // Who runs it in its own lettering, as under every other train,
                // and where every other train has it: in line with the
                // destination, not under the time (owner, 2026-12-22). Not its
                // coaches: the train's sheet has those (owner, 2026-12-22).
                val logos by RailOperatorLogos.logos.collectAsState()
                val art = company?.code?.let { logos[it] }?.takeIf { it.onBoard }
                val underDestination = Modifier.padding(start = grid.dots(columns.time))
                if (art != null) {
                    Box(underDestination, contentAlignment = Alignment.CenterStart) {
                        LedText(" ", color = BoardAmberDim)
                        BoardMark(art, company.name, type = grid.text, maxWidth = UNDER_MARK_MOST, tint = BoardAmberDim)
                    }
                } else {
                    val about = company?.name ?: row.operator.takeIf { company != null }
                    if (!about.isNullOrBlank()) LedText(about, underDestination, color = BoardAmberDim)
                }
            }
        }
    }
}

private const val PAGE_MS = 10_000L
private const val PAGE_PAUSE_MS = 30_000L

/**
 * The company selector at a busy station. Every company is drawn the way the
 * board draws everything, in amber: its own logo as an amber outline (or its
 * name, where the logo cannot be outlined), with how many trains it has here.
 * The chosen one lights up, black on amber (owner, 2026-12-15), slides to the
 * middle so its neighbours are one short reach either side, and in pages mode
 * an amber line under it fills over the page's ten seconds. The strip fades at
 * an edge that has more to scroll to.
 */
@Composable
private fun CompanyChips(
    companies: List<RailOperatorBadge>,
    counts: Map<String, Int>,
    total: Int,
    selected: String?,
    onSelect: (String?) -> Unit,
) {
    val logos by RailOperatorLogos.logos.collectAsState()
    val state = androidx.compose.foundation.lazy.rememberLazyListState()
    val index = if (selected == null) 0 else companies.indexOfFirst { it.code == selected } + 1
    LaunchedEffect(index) {
        val info = state.layoutInfo
        val item = info.visibleItemsInfo.firstOrNull { it.index == index }
        if (item != null) {
            val viewportCentre = (info.viewportStartOffset + info.viewportEndOffset) / 2
            state.animateScrollBy(
                (item.offset + item.size / 2 - viewportCentre).toFloat(),
                androidx.compose.animation.core.tween(420, easing = androidx.compose.animation.core.FastOutSlowInEasing),
            )
        } else {
            state.animateScrollToItem(index)
        }
    }
    androidx.compose.foundation.lazy.LazyRow(
        state = state,
        // A flick along the plates stays in the plates (rowScrollOwnership).
        modifier = Modifier.fillMaxWidth().nestedScroll(rowScrollOwnership(state)).padding(top = 2.dp, bottom = 4.dp)
            .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                val f = 22.dp.toPx()
                if (state.canScrollBackward) drawRect(
                    androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(Color.Transparent, Color.Black), startX = 0f, endX = f),
                    size = androidx.compose.ui.geometry.Size(f, size.height), blendMode = androidx.compose.ui.graphics.BlendMode.DstIn,
                )
                if (state.canScrollForward) drawRect(
                    androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(Color.Black, Color.Transparent), startX = size.width - f, endX = size.width),
                    topLeft = androidx.compose.ui.geometry.Offset(size.width - f, 0f),
                    size = androidx.compose.ui.geometry.Size(f, size.height), blendMode = androidx.compose.ui.graphics.BlendMode.DstIn,
                )
            }
            .testTag(TestTags.Home.RAIL_COMPANIES),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        item(key = "all") {
            val on = selected == null
            CompanyChip(on = on, spoken = chipSpoken(com.stationly.core.config.SduiConfig.text("rail.board.tab.all", "All operators"), total), onClick = { onSelect(null) }) {
                Text("All", color = if (on) PanelBg else BoardAmber, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            }
        }
        items(companies.size, key = { companies[it].code }) { i ->
            val c = companies[i]
            val on = selected == c.code
            val art = logos[c.code]
            // The company's own lettering in the board's colours: amber on
            // black, and black on amber when lit, like "All". Where the mark
            // does not outline or read small, its name in the same colours.
            val ink = if (on) PanelBg else BoardAmber
            CompanyChip(on = on, spoken = chipSpoken(c.name, counts[c.code] ?: 0), onClick = { onSelect(if (on) null else c.code) }) {
                if (art != null && art.onBoard) {
                    BoardMark(art, c.name, type = 12.5.sp, maxWidth = 100.dp, tint = ink)
                } else {
                    Text(c.name, color = ink, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

private val CHIP_H = 32.dp

/**
 * What VoiceOver and TalkBack say for a company plate: "Thameslink, 27 trains".
 * Served as `rail.board.tab.spoken` / `.spoken_one` ({name}, {count}).
 */
private fun chipSpoken(name: String, n: Int): String = when {
    n <= 0 -> name
    n == 1 -> com.stationly.core.config.SduiConfig.text("rail.board.tab.spoken_one", "{name}, 1 train", "name" to name)
    else -> com.stationly.core.config.SduiConfig.text("rail.board.tab.spoken", "{name}, {count} trains", "name" to name, "count" to n.toString())
}

@Composable
private fun CompanyChip(
    on: Boolean,
    spoken: String,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    val scale by androidx.compose.animation.core.animateFloatAsState(if (on) 1f else 0.94f, label = "chipScale")
    val shape = RoundedCornerShape(9.dp)
    val bg = if (on) BoardAmber else ActiveRowBg
    // No timer under the lit plate any more: real boards just turn, and the
    // lit plate already says which company is showing (owner, 2026-12-24).
    Row(
        Modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .height(CHIP_H)
            .clip(shape)
            .background(bg, shape)
            .border(if (on) 2.dp else 1.dp, if (on) BoardAmber else BoardAmber.copy(alpha = 0.22f), shape)
            .clickable(onClick = hapticClick(onClick = onClick))
            // One label for the plate, its state and what it is: the
            // lettering and the bare count once read as "Thameslink, 27"
            // with no word for either, and nothing said which was lit.
            // After `clickable`, as on the rows, so its action stays.
            .clearAndSetSemantics {
                contentDescription = spoken
                role = Role.Tab
                selected = on
            }
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) { content() }
}

/**
 * "To London Marylebone": where a direction starts, said so it does not read
 * as one more train. It was the size and weight of the first train under it
 * (owner, 2026-12-22), so it now stands a step larger in the phone's lettering,
 * on a strip two dots taller, with a dim rule either side. The lamp lettering
 * keeps its one size, as its letters sit on the lamps; the taller strip and
 * the rules, drawn as lit lamps, set it apart there.
 */
@Composable
private fun RailSectionHeader(title: String) {
    val grid = ledGrid()
    // Where the title sits, measured at layout and read when the rules are drawn.
    val ruleEnd = remember { androidx.compose.runtime.mutableIntStateOf(0) }
    val ruleStart = remember { androidx.compose.runtime.mutableIntStateOf(0) }
    ActiveStrip {
        androidx.compose.ui.layout.Layout(
            content = {
                FittedText(
                    title, color = BoardAmber, fontSize = if (grid.classic) HEADING_SP.sp else grid.text, fontWeight = FontWeight.Bold,
                    modifier = Modifier.testTag(TestTags.Home.RAIL_SECTION).semantics { heading() },
                    pick = fullestOf(RailPages.headingVariants(title)),
                )
            },
            modifier = Modifier.fillMaxWidth().wholeLeds(grid).padding(horizontal = grid.dots(BOARD_MARGIN))
                .drawBehind { drawHeadingRules(grid, ruleEnd.intValue, ruleStart.intValue) },
        ) { measurables, constraints ->
            val dot = grid.dotPx
            val height = HEADING_DOTS * dot
            val title = measurables.single().measure(constraints.copy(minWidth = 0, minHeight = 0, maxHeight = height))
            val width = constraints.maxWidth
            // Centred to the nearest dot, across and down, so the lamp letters
            // land on the lamps behind them.
            val x = ((width - title.width) / 2 / dot).coerceAtLeast(0) * dot
            val y = ((height - title.height) / 2 / dot).coerceAtLeast(0) * dot
            ruleEnd.intValue = x - HEADING_GAP_DOTS * dot
            ruleStart.intValue = x + title.width + HEADING_GAP_DOTS * dot
            layout(width, height) { title.place(x, y) }
        }
    }
}

/** A heading's strip, in dots: two more than a train's row, for the larger heading and its rules. */
private const val HEADING_DOTS = LedGrid.LINE + 2

/** A heading in the phone's lettering: a step above a train's [LedGrid.TEXT_SP]. */
private const val HEADING_SP = 17f

/** Black between a rule and the heading, in dots. */
private const val HEADING_GAP_DOTS = 5

/**
 * The shortest rule worth drawing, in dots. Both rules or neither: a long
 * heading ("Towards Brighton and Sutton (London)") once kept a stub on one
 * side only, as the title is centred to whole dots (Fold, 2026-12-26).
 */
private const val HEADING_RULE_LEAST_DOTS = 8

/**
 * The rules either side of a heading, on the strip's middle row: a hairline in
 * the phone's lettering, a row of lit lamps on the lamp board. Dim, so the
 * heading's words stay the brightest thing on the strip.
 */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawHeadingRules(grid: LedGrid, leftEnd: Int, rightStart: Int) {
    val dot = grid.dotPx
    val least = HEADING_RULE_LEAST_DOTS * dot
    val width = size.width.toInt()
    val color = BoardAmberDim.copy(alpha = 0.75f)
    val y = (HEADING_DOTS / 2) * dot + dot / 2f
    // Both or neither, so a heading is always framed evenly.
    val spans = if (leftEnd >= least && width - rightStart >= least) listOf(0 to leftEnd, rightStart to width) else emptyList()
    for ((from, to) in spans) {
        if (grid.classic) {
            drawLine(color, androidx.compose.ui.geometry.Offset(from.toFloat(), y), androidx.compose.ui.geometry.Offset(to.toFloat(), y), strokeWidth = 1.dp.toPx().coerceAtLeast(1f))
        } else {
            // Whole lamps only, on the same columns as the unlit ones behind.
            var x = (from + dot - 1) / dot * dot
            while (x + dot <= to) {
                drawCircle(color, radius = dot * LIT_RADIUS, center = androidx.compose.ui.geometry.Offset(x + dot / 2f, y))
                x += dot
            }
        }
    }
}

/** A train on the board: its line, and under it who runs it and which way it goes, dimmer. */
@Composable
private fun RailRowView(row: RailRow, columns: BoardColumns, company: RailOperatorBadge?, onClick: () -> Unit) {
    val grid = ledGrid()
    val via = remember(row.destination) { RailOneLine.placeAndRoute(row.destination).second }
    ActiveStrip {
        Column(
            Modifier.fillMaxWidth().clickable(onClickLabel = "Train details", onClick = onClick).wholeLeds(grid)
                .padding(horizontal = grid.dots(BOARD_MARGIN)).testTag(TestTags.Home.RAIL_ROW)
                // One sentence for a screen reader, not five loose texts.
                .clearAndSetSemantics { contentDescription = RailCopy.spoken(row, company?.name ?: row.operator) },
        ) {
            RailLine(row, columns)
            // On the home board only. The widget and the screensaver keep one
            // line a train, and say the company by page instead.
            //
            // The company in its own lettering where it reads this small, as
            // on the company tabs above (owner, 2026-12-22: the company should
            // be seen at a glance), and its name where it does not.
            val dim = if (row.status == RailStatus.CANCELLED) BoardAmberDim.copy(alpha = 0.7f) else BoardAmberDim
            val logos by RailOperatorLogos.logos.collectAsState()
            val art = company?.code?.let { logos[it] }?.takeIf { it.onBoard }
            if (art != null) {
                Row(Modifier.padding(start = grid.dots(columns.time)), verticalAlignment = Alignment.CenterVertically) {
                    Box(contentAlignment = Alignment.CenterStart) {
                        // Blank, for the line's own height: the mark leaves it as it was.
                        LedText(" ", color = dim)
                        BoardMark(art, company.name, type = grid.text, maxWidth = UNDER_MARK_MOST, tint = dim)
                    }
                    via?.let { LedText(" via $it", color = dim) }
                }
            } else {
                val under = listOfNotNull(company?.name, via?.let { "via $it" }).joinToString(" ")
                if (under.isNotEmpty()) LedText(under, Modifier.padding(start = grid.dots(columns.time)), color = dim)
            }
        }
    }
}

/** The widest a company's lettering is drawn under a train. */
private val UNDER_MARK_MOST = 96.dp

/**
 * A train's own line, in the board's columns. "On time" is said quietly, so the
 * trains that are not on time are the ones the eye lands on; "Cancelled" is
 * red, as on a sign with red lamps.
 */
@Composable
private fun RailLine(row: RailRow, columns: BoardColumns, bold: Boolean = false) {
    val grid = ledGrid()
    val width = rememberLedMeasure()
    val cancelled = row.status == RailStatus.CANCELLED
    val ink = if (cancelled) BoardAmberDim else BoardAmber
    val place = remember(row.destination) { RailOneLine.placeAndRoute(row.destination).first }
    Row(Modifier.fillMaxWidth()) {
        LedText(row.scheduled, Modifier.width(grid.dots(columns.time)), ink, bold = bold, overflow = TextOverflow.Clip)
        BoxWithConstraints(Modifier.weight(1f).padding(end = grid.dots(3))) {
            val room = with(androidx.compose.ui.platform.LocalDensity.current) { maxWidth.toPx() }
            FittedText(
                place, color = ink, fontSize = grid.text,
                fontWeight = if (bold && width(place, true) * grid.dotPx <= room) FontWeight.Bold else FontWeight.Normal,
            ) { most, wide -> RailOneLine.fitted(place, most, wide) }
        }
        LedText(RailCopy.platformColumn(row), Modifier.width(grid.dots(columns.platform)), ink, overflow = TextOverflow.Clip)
        LedText(
            RailCopy.expectedColumn(row), Modifier.width(grid.dots(columns.expected)), align = TextAlign.End, overflow = TextOverflow.Clip,
            color = when {
                cancelled -> StationlyRed
                row.statusLabel == RailBoard.ON_TIME -> BoardAmber.copy(alpha = 0.7f)
                else -> BoardAmber
            },
        )
    }
}

/**
 * One departure, opened. Quiet on purpose (owner, 2026-12-19: the old ticket,
 * pill and tiles were "huge and not very subtle"): the company, the time and
 * where it goes, how it is running, one strip of facts with the formation, why
 * it is late, then its calling points on a thin line.
 *
 * The company's colour marks only the line and the coaches, lifted where it
 * would vanish against the sheet ([readableOn]). Long routes fold their middle
 * stops into one row ([RouteFold]); the ends, the user's own stops and a stop
 * the train no longer makes always show. National Rail Enquiries is credited at
 * the foot, as its developer guidelines ask of anything showing its data.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TrainDetailSheet(
    row: RailRow,
    stationName: String,
    selection: UserSelection,
    expectedMs: Long?,
    onDismiss: () -> Unit,
) {
    val t = LocalThemeTokens.current
    // Opens to its own height, all of it: the sheet is short now, and a sheet
    // with a half-way stop snaps back to it whenever its content grows
    // ("10 more stops" opening dropped it to half height, 2026-12-19).
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val exit = rememberSheetExit(sheetState, onDismiss)
    SheetStateSync(sheetState, onDismiss)
    val badge = remember(row) { RailOperators.badge(row.operatorCode, row.operator) }
    val brand = remember(badge, t.canvas) { readableOn(badge?.let { Color(it.argb) } ?: RailBlue, t.canvas) }
    val cancelled = row.status == RailStatus.CANCELLED
    val (place, via) = remember(row.destination) { RailOneLine.placeAndRoute(row.destination) }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState, containerColor = t.canvas, scrimColor = t.scrim) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding()
                .padding(horizontal = 20.dp).testTag(TestTags.Home.RAIL_DETAIL),
        ) {
            SheetChrome(heading = sheetText("from", "From {station}", "station" to stationName), onDismiss = { exit(null) })
            Spacer(Modifier.height(16.dp))

            // ── Who runs it ──
            TrainCompany(row, badge, brand)
            Spacer(Modifier.height(10.dp))

            // ── When and where: one line, as a departure board writes it ──
            Row(verticalAlignment = Alignment.Top) {
                Text(
                    row.scheduled, style = TabularNumbers,
                    color = if (cancelled) t.textSubtle else t.textPrimary,
                    fontSize = 28.sp, lineHeight = 32.sp, fontWeight = FontWeight.Bold,
                    textDecoration = if (cancelled) TextDecoration.LineThrough else null,
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f).padding(top = 3.dp)) {
                    Text(
                        place, color = if (cancelled) t.textMuted else t.textPrimary,
                        fontSize = 20.sp, lineHeight = 25.sp, fontWeight = FontWeight.SemiBold,
                    )
                    val under = listOfNotNull(
                        via?.let { sheetText("via", "via {route}", "route" to it) },
                        RailCopy.lineHintLabel(row.lineHint)?.let { sheetText("line_train", "{line} train", "line" to it) },
                    )
                    if (under.isNotEmpty()) {
                        Text(under.joinToString("  ·  "), color = t.textMuted, fontSize = 13.sp, modifier = Modifier.padding(top = 2.dp))
                    }
                }
            }
            Spacer(Modifier.height(12.dp))

            // ── How it is running ──
            TrainStatus(row, RailCopy.statusLine(row, expectedMs).ifBlank { sheetText("stale", RailCopy.STALE_NOTE) })
            if (row.uncertain && !row.statusStale) {
                Text(sheetText("uncertain", "This estimate may change."), color = t.textSubtle, fontSize = 12.sp, modifier = Modifier.padding(start = 16.dp, top = 2.dp))
            }
            Spacer(Modifier.height(16.dp))

            // ── Platform, when it leaves, coaches ──
            // Not for a cancelled train: the strip said "Leaves: Cancelled"
            // under the status line that had just said it, and the platform
            // and coaches of a train that is not running are nothing to act
            // on. The struck time, the red line and the reason carry it
            // (Fold, Clapham Junction, 2026-12-26).
            val factsSay = row.status != RailStatus.CANCELLED
            if (factsSay) TrainFacts(row, brand)
            row.reason?.takeIf { it.isNotBlank() }?.let { reason ->
                if (factsSay) Spacer(Modifier.height(10.dp))
                TrainReason(reason)
            }

            // ── Calling points ──
            val mine = selection.viaStationNames.toSet()
            val route: List<RouteStop> = if (row.stops.isNotEmpty()) {
                listOf(
                    RouteStop(stationName, row.expected ?: row.scheduled, late = row.expected != null && row.expected != row.scheduled,
                        planned = row.scheduled, cancelled = cancelled, note = if (cancelled) null else sheetText("departs_here", "Departs here")),
                ) + row.stops.map { st ->
                    RouteStop(
                        name = st.name, time = st.shownTime, late = st.isLate, planned = st.st,
                        cancelled = st.isCancelled || cancelled, mine = st.name in mine,
                        note = when {
                            st.isCancelled && !cancelled -> sheetText("no_longer_stops", "No longer stops here")
                            st.name in mine -> sheetText("your_stop", "Your stop")
                            st.at != null -> sheetText("departed", "Departed")
                            else -> null
                        },
                    )
                }
            } else {
                // No stop list yet (a push arrived before the full board): the
                // shape of the journey from what the row knows.
                buildList {
                    add(RouteStop(stationName, row.scheduled, cancelled = cancelled, note = if (cancelled) null else sheetText("departs_here", "Departs here")))
                    selection.viaStationIds.zip(selection.viaStationNames.ifEmpty { selection.viaStationIds })
                        .filter { (id, _) -> id in row.callsAt }
                        .forEach { (_, n) -> add(RouteStop(n, "", mine = true, note = sheetText("your_stop", "Your stop"))) }
                    add(RouteStop(row.destination, "", note = (row.callsAt.size - 1).takeIf { it > 0 }?.let { sheetText("on_the_way", "{count} stops on the way", "count" to "$it") }))
                }
            }
            Spacer(Modifier.height(24.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (row.stops.isNotEmpty()) sheetText("calling_at", "Calling at") else sheetText("journey", "Journey"), color = t.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.weight(1f))
                if (row.stops.isNotEmpty()) {
                    Text(if (row.stops.size == 1) sheetText("stops_one", "1 stop") else sheetText("stops", "{count} stops", "count" to "${row.stops.size}"), color = t.textSubtle, fontSize = 12.sp)
                }
            }
            Spacer(Modifier.height(10.dp))
            TrainRoute(route, brand)
            if (row.circular) {
                Text(sheetText("loop", "Runs in a loop and returns here"), color = t.textMuted, fontSize = 13.sp, modifier = Modifier.padding(start = 66.dp, top = 2.dp))
            }

            Spacer(Modifier.height(24.dp))
            Text(
                RailCopy.CREDIT, color = t.textSubtle, fontSize = 11.sp, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().semantics { contentDescription = RailCopy.CREDIT },
            )
            Spacer(Modifier.height(16.dp))
        }
    }
}

/**
 * The train sheet's words, served under `rail.sheet.*` (backend sduiService),
 * with these compiled defaults. Only the named `{placeholders}` are filled.
 */
private fun sheetText(key: String, fallback: String, vararg pairs: Pair<String, String>): String =
    com.stationly.core.config.SduiConfig.text("rail.sheet.$key", fallback, *pairs)

/** Figures that line up in columns, for clock times. */
private val TabularNumbers = TextStyle(fontFeatureSettings = "tnum")

/** The company: its mark where we hold one, else its name after a dot of its colour. */
@Composable
private fun TrainCompany(row: RailRow, badge: RailOperatorBadge?, brand: Color) {
    val t = LocalThemeTokens.current
    val logos by RailOperatorLogos.logos.collectAsState()
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        if (badge != null && badge.code in logos) {
            OperatorMark(badge, height = 24.dp, maxWidth = 132.dp)
        } else {
            Box(Modifier.size(8.dp).background(brand, CircleShape))
            Spacer(Modifier.width(8.dp))
            Text(
                badge?.name ?: row.operator ?: "National Rail", color = t.textPrimary, fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
        }
        Spacer(Modifier.weight(1f))
        val kind = when {
            row.isBus -> sheetText("bus", "Replacement bus")
            row.isFerry -> sheetText("ferry", "Ferry")
            else -> null
        }
        // Only when it is not a train: on every train a train icon said nothing
        // (2026-12-21), and a ferry wore one too.
        if (kind != null) {
            Text(kind, color = t.textMuted, fontSize = 12.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(end = 6.dp))
            Icon(if (row.isBus) Icons.Rounded.DirectionsBus else Icons.Rounded.DirectionsBoat, null, tint = t.textSubtle, modifier = Modifier.size(18.dp))
        }
    }
}

/** A dot and the words, in the colour a station display uses: green on time, amber late, red cancelled, grey unknown. */
@Composable
private fun TrainStatus(row: RailRow, text: String) {
    val t = LocalThemeTokens.current
    val color = when {
        row.status == RailStatus.CANCELLED -> t.error
        row.statusStale -> t.textMuted
        row.status == RailStatus.ON_TIME -> t.success
        row.status == RailStatus.EXPECTED || row.status == RailStatus.DELAYED -> t.warning
        else -> t.textMuted
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).background(color, CircleShape))
        Spacer(Modifier.width(8.dp))
        Text(text, color = color, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    }
}

/**
 * One strip: platform, when it leaves, coaches, with the train's formation under it.
 * Only for a train that is running: a cancelled one has no strip (see the sheet).
 */
@Composable
private fun TrainFacts(row: RailRow, brand: Color) {
    val t = LocalThemeTokens.current
    Surface(color = t.card, shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, t.borderSubtle), modifier = Modifier.fillMaxWidth()) {
        Column {
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                TrainFact(sheetText("platform", "Platform"), row.platform.ifBlank { sheetText("tbc", "TBC") }, dim = row.platform.isBlank(), modifier = Modifier.weight(1f))
                FactDivider()
                TrainFact(departsLabel(row), departsValue(row), dim = false, modifier = Modifier.weight(1.2f))
                if (row.coaches != null) {
                    FactDivider()
                    TrainFact(sheetText("coaches", "Coaches"), row.coaches.toString(), dim = false, modifier = Modifier.weight(1f))
                }
            }
            row.coaches?.takeIf { it in 1..16 }?.let { Formation(it, brand) }
        }
    }
    if (row.platform.isBlank()) {
        Text(RailCopy.platformLine(row), color = t.textSubtle, fontSize = 12.sp, modifier = Modifier.padding(start = 4.dp, top = 6.dp))
    }
}

@Composable
private fun TrainFact(label: String, value: String, dim: Boolean, modifier: Modifier) {
    val t = LocalThemeTokens.current
    Column(modifier.padding(horizontal = 14.dp, vertical = 11.dp)) {
        Text(label, color = t.textSubtle, fontSize = 11.sp, fontWeight = FontWeight.Medium, maxLines = 1)
        Spacer(Modifier.height(2.dp))
        Text(
            value, style = TabularNumbers, color = if (dim) t.textMuted else t.textPrimary,
            fontSize = 18.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun FactDivider() {
    val t = LocalThemeTokens.current
    Box(Modifier.fillMaxHeight().padding(vertical = 12.dp).width(1.dp).background(t.borderSubtle))
}

/** The coaches as a platform sign draws them, small: a rounded nose at each end. */
@Composable
private fun Formation(n: Int, brand: Color) {
    Row(
        Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, bottom = 12.dp)
            .semantics { contentDescription = if (n == 1) sheetText("coach_one_spoken", "1 coach") else sheetText("coaches_spoken", "{count} coaches", "count" to "$n") },
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        repeat(n) { i ->
            val shape = when {
                n == 1 -> RoundedCornerShape(4.dp)
                i == 0 -> RoundedCornerShape(topStart = 6.dp, bottomStart = 3.dp, topEnd = 2.dp, bottomEnd = 2.dp)
                i == n - 1 -> RoundedCornerShape(topEnd = 6.dp, bottomEnd = 3.dp, topStart = 2.dp, bottomStart = 2.dp)
                else -> RoundedCornerShape(2.dp)
            }
            Box(Modifier.weight(1f).height(8.dp).background(brand.copy(alpha = 0.8f), shape))
        }
    }
}

/** Why it is late or cancelled: one quiet line, never a banner. */
@Composable
private fun TrainReason(reason: String) {
    val t = LocalThemeTokens.current
    Row(
        Modifier.fillMaxWidth().background(t.warning.copy(alpha = 0.08f), RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(Icons.Rounded.Info, null, tint = t.warning, modifier = Modifier.padding(top = 1.dp).size(16.dp))
        Spacer(Modifier.width(8.dp))
        Text(reason, color = t.textMuted, fontSize = 13.sp, lineHeight = 18.sp)
    }
}

/**
 * A delayed train with no new time has only its timetabled one: called that,
 * not "Leaves", which the status line above says is unknown (UX review,
 * 2026-12-25: "Running late, no time yet" over "Leaves 13:33").
 */
private fun delayedNoTime(row: RailRow): Boolean =
    row.status == RailStatus.DELAYED && row.expected == null && row.departsInMin == null

private fun departsLabel(row: RailRow): String =
    if (delayedNoTime(row)) sheetText("timetabled", "Timetabled") else sheetText("leaves", "Leaves")

private fun departsValue(row: RailRow): String = when {
    row.departsInMin != null -> sheetText("leaves_in", "in {span}", "span" to RailQuiet.span(row.departsInMin!!))
    !row.statusStale && (row.status == RailStatus.ON_TIME || row.status == RailStatus.EXPECTED) -> sheetText("leaves_due", "Due now")
    row.expected != null -> row.expected!!
    else -> row.scheduled
}

/** [color], lifted towards white on a dark sheet (or black on a light one) until it reads as a line against [background]. */
internal fun readableOn(color: Color, background: Color, min: Float = 3f): Color {
    val toward = if (background.luminance() < 0.5f) Color.White else Color.Black
    var out = color
    var f = 0f
    while (contrast(out, background) < min && f < 0.8f) {
        f += 0.1f
        out = lerp(color, toward, f)
    }
    return out
}

private fun contrast(a: Color, b: Color): Float {
    val la = a.luminance() + 0.05f
    val lb = b.luminance() + 0.05f
    return maxOf(la, lb) / minOf(la, lb)
}

/** One stop on the train sheet's route. [time] is the live time, [planned] the timetabled one when they differ. */
private data class RouteStop(
    val name: String,
    val time: String,
    val late: Boolean = false,
    val planned: String = "",
    val cancelled: Boolean = false,
    val mine: Boolean = false,
    val note: String? = null,
)

/** Where the dot sits from the top of a stop's row, level with the first line of its name. */
private val DotY = 10.dp

/**
 * Stops on a thin line, a time beside each. The ends are filled dots, the
 * user's own stops amber ones, the rest rings. A late stop shows its new time in
 * amber over the timetabled one, struck through; a dropped stop is struck
 * through and dimmed. A long middle folds into "N more stops" until tapped.
 */
@Composable
private fun TrainRoute(stops: List<RouteStop>, brand: Color) {
    val t = LocalThemeTokens.current
    var all by remember(stops) { mutableStateOf(false) }
    val parts = remember(stops, all) {
        if (all) stops.indices.map { RouteFold.Part.Shown(it) }
        else RouteFold.plan(stops.size) { i -> stops[i].mine || stops[i].cancelled && !stops.first().cancelled }
    }
    Column(Modifier.animateContentSize()) {
        parts.forEachIndexed { k, part ->
            when (part) {
                is RouteFold.Part.Shown -> {
                    val i = part.index
                    RouteStopRow(
                        stop = stops[i], brand = brand,
                        lineAbove = i > 0, lineBelow = i < stops.lastIndex,
                        end = i == 0 || i == stops.lastIndex,
                    )
                }
                is RouteFold.Part.Folded -> RouteFoldRow(part.count, brand) { all = true }
            }
        }
    }
}

@Composable
private fun RouteStopRow(stop: RouteStop, brand: Color, lineAbove: Boolean, lineBelow: Boolean, end: Boolean) {
    val t = LocalThemeTokens.current
    val dot = when {
        stop.cancelled -> brand.copy(alpha = 0.35f)
        stop.mine -> t.primary
        else -> brand
    }
    val filled = end || stop.mine
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
        Column(Modifier.width(46.dp).padding(top = 1.dp), horizontalAlignment = Alignment.End) {
            if (stop.time.isNotBlank()) {
                Text(
                    stop.time, style = TabularNumbers, fontSize = 13.sp, lineHeight = 18.sp, maxLines = 1, softWrap = false,
                    fontWeight = if (end || stop.mine || stop.late) FontWeight.SemiBold else FontWeight.Normal,
                    color = when {
                        stop.cancelled -> t.textSubtle
                        stop.late -> t.warning
                        else -> t.textMuted
                    },
                    textDecoration = if (stop.cancelled) TextDecoration.LineThrough else null,
                )
            }
            if (stop.late && stop.planned.isNotBlank() && !stop.cancelled) {
                Text(stop.planned, style = TabularNumbers, fontSize = 10.sp, lineHeight = 13.sp, color = t.textSubtle, textDecoration = TextDecoration.LineThrough, maxLines = 1)
            }
        }
        Box(
            Modifier.width(20.dp).fillMaxHeight().drawBehind {
                val cx = size.width / 2f
                val cy = DotY.toPx()
                val w = 2.dp.toPx()
                val line = brand.copy(alpha = 0.45f)
                if (lineAbove) drawLine(line, Offset(cx, 0f), Offset(cx, cy), w)
                if (lineBelow) drawLine(line, Offset(cx, cy), Offset(cx, size.height), w)
                val r = (if (filled) 5.dp else 4.dp).toPx()
                if (filled) {
                    drawCircle(dot, r, Offset(cx, cy))
                } else {
                    drawCircle(t.canvas, r, Offset(cx, cy))
                    drawCircle(dot, r - w / 2f, Offset(cx, cy), style = Stroke(w))
                }
            },
        )
        Column(Modifier.weight(1f).padding(start = 4.dp, bottom = 12.dp)) {
            Text(
                stop.name, fontSize = if (end) 15.sp else 14.sp, lineHeight = 20.sp,
                fontWeight = if (end || stop.mine) FontWeight.SemiBold else FontWeight.Normal,
                color = when {
                    stop.cancelled -> t.textSubtle
                    end || stop.mine -> t.textPrimary
                    else -> t.textPrimary.copy(alpha = 0.88f)
                },
                textDecoration = if (stop.cancelled) TextDecoration.LineThrough else null,
            )
            stop.note?.let {
                Text(
                    it, fontSize = 12.sp, lineHeight = 16.sp,
                    color = if (stop.mine) t.primary else t.textSubtle,
                    fontWeight = if (stop.mine) FontWeight.SemiBold else FontWeight.Normal,
                )
            }
        }
    }
}

/** The folded middle of a long route: a dashed stretch of line and "N more stops". */
@Composable
private fun RouteFoldRow(count: Int, brand: Color, onOpen: () -> Unit) {
    val t = LocalThemeTokens.current
    Row(
        Modifier.fillMaxWidth().height(IntrinsicSize.Min).clip(RoundedCornerShape(8.dp))
            .clickable(role = Role.Button, onClickLabel = sheetText("show_every_stop", "Show every stop"), onClick = onOpen),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Spacer(Modifier.width(46.dp))
        Box(
            Modifier.width(20.dp).fillMaxHeight().drawBehind {
                val cx = size.width / 2f
                drawLine(
                    brand.copy(alpha = 0.45f), Offset(cx, 0f), Offset(cx, size.height), 2.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 4.dp.toPx())),
                )
            },
        )
        Row(Modifier.padding(start = 4.dp, top = 2.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(if (count == 1) sheetText("more_stop_one", "1 more stop") else sheetText("more_stops", "{count} more stops", "count" to "$count"), color = t.textMuted, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            Icon(Icons.Rounded.ExpandMore, null, tint = t.textSubtle, modifier = Modifier.size(18.dp))
        }
    }
}

/**
 * Where each line of a board's rows ends, from the top. Held to a height (the
 * settings preview, several boards open at home), the rows stop at the end of
 * a whole one, never through a train (UX review round 2: the preview opened on
 * "14:42 Bristol Temple Meads" cut through its letters). What is left goes
 * below the board, as its margin; the scrollbar still says there is more.
 */
private class RowEnds {
    var ends by mutableStateOf(IntArray(0))
    /**
     * Whether the board may end after each row: never after a direction
     * heading, whose trains would be below the edge (UX review round 3:
     * "To Oxford" alone at the foot of Bicester's preview).
     */
    var cuttable by mutableStateOf(BooleanArray(0))
}

/** A row the board never ends on: it belongs with the one under it ([RowEnds.cuttable]). */
private const val KEEP_WITH_NEXT = "keepWithNext"

/** The board's rows, one under the other [gapPx] apart, as a Column spaced by it, telling [ends] where each ends. */
@Composable
private fun BoardRows(gapPx: Int, ends: RowEnds, modifier: Modifier, content: @Composable () -> Unit) {
    androidx.compose.ui.layout.Layout(content, modifier) { measurables, constraints ->
        val placeables = measurables.map { it.measure(constraints.copy(minWidth = 0, minHeight = 0)) }
        val can = BooleanArray(measurables.size) { measurables[it].layoutId != KEEP_WITH_NEXT }
        if (!can.contentEquals(ends.cuttable)) ends.cuttable = can
        val out = IntArray(placeables.size)
        var y = 0
        placeables.forEachIndexed { i, p ->
            if (i > 0) y += gapPx
            y += p.height
            out[i] = y
        }
        // Only on a change: the viewport reads it, and its rows never depend on the viewport.
        if (!out.contentEquals(ends.ends)) ends.ends = out
        val width = maxOf(constraints.minWidth, placeables.maxOfOrNull { it.width } ?: 0)
        layout(width, maxOf(y, constraints.minHeight)) {
            var top = 0
            placeables.forEachIndexed { i, p ->
                if (i > 0) top += gapPx
                p.place(0, top)
                top += p.height
            }
        }
    }
}

/**
 * A viewport over [BoardRows] that ends on a whole row when it cannot show them all.
 *
 * Never shorter than [fill], the height the board keeps so switching company
 * does not make it jump. A company's own page has one-line rows (no company
 * lettering under each), so the board grows to fit more of them; back on All,
 * each train takes two lines, the last whole one ended higher, and the kept
 * height under it was left empty: a blank strip under the trains while the
 * scrollbar said there were more (owner, 2026-12-27, Edinburgh). With more
 * trains than fit, the next one now shows part way in at the foot, as in any
 * list that scrolls. On a board that has never been taller, [fill] is the
 * whole-row end itself, so it still ends on a whole train.
 */
private fun Modifier.wholeRows(ends: RowEnds, fill: () -> Int): Modifier = this.then(
    Modifier.layout { measurable, constraints ->
        val e = ends.ends
        val max = constraints.maxHeight
        val can = ends.cuttable
        val cut = when {
            !constraints.hasBoundedHeight || e.isEmpty() || e.last() <= max -> max
            // The last whole row that is not a heading; failing that, the last whole row.
            else -> e.indices.lastOrNull { e[it] in 1..max && can.getOrElse(it) { true } }?.let { e[it] }
                ?: e.lastOrNull { it in 1..max } ?: max
        }.let { whole -> if (e.isNotEmpty() && e.last() > whole) maxOf(whole, minOf(fill(), max)) else whole }
        val p = measurable.measure(constraints.copy(minHeight = minOf(constraints.minHeight, cut), maxHeight = cut))
        layout(p.width, p.height) { p.place(0, 0) }
    }
)
