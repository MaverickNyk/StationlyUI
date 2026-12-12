package com.stationly.app.ui.summary.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.stationly.app.testing.TestTags
import com.stationly.app.ui.common.hapticClick
import com.stationly.app.ui.theme.LocalThemeTokens
import com.stationly.app.ui.util.RailCopy
import com.stationly.app.ui.util.rememberMinuteTick
import com.stationly.core.config.BoardPolicyStore
import com.stationly.core.model.RailStatus
import com.stationly.core.model.UserSelection
import com.stationly.core.util.RailBoard
import com.stationly.core.util.RailRow

/** The National Rail brand blue the backend tints rail stations with (RAIL_TINT). */
internal val RailBlue = Color(0xFF1D3E89)

/** Elizabeth line purple and Overground orange, for the badge on a TfL service on a rail board. */
private fun hintColor(hint: String?): Color = when (hint) {
    "elizabeth-line" -> Color(0xFF6950A1)
    "overground" -> Color(0xFFEE7C0E)
    else -> RailBlue
}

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
    onOpenSettings: () -> Unit = {},
) {
    val nowMin by rememberMinuteTick()
    val policy = BoardPolicyStore.current
    val selection = sections.first().selection
    val syncedAt = sections.maxOf { it.lastUpdated }.takeIf { it > 0L }
    val predictions = remember(sections) { sections.flatMap { it.predictions } }
    val rows = remember(predictions, nowMin, syncedAt) {
        RailBoard.rows(predictions, nowMin, syncedAt, policy)
    }
    val stale = RailBoard.isStale(nowMin, syncedAt, policy)
    // Fail-open: every row excluded means the filter matched nothing right now,
    // and storage handed back the whole board (SqlStorage.getPredictions).
    val failedOpen = rows.isNotEmpty() && rows.none { it.matchesFilter }
    val messages = remember(sections) { sections.flatMap { it.messages }.map { it.text }.distinct() }
    var detail by remember { mutableStateOf<RailRow?>(null) }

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
                Modifier.fillMaxWidth().height(CARD_RAIL_HEIGHT).background(
                    Brush.horizontalGradient(listOf(RailBlue, RailBlue.copy(alpha = 0.85f), RailBlue.copy(alpha = 0.10f)))
                )
            )
            Column(Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 4.dp, bottom = 10.dp)) {
                RailHeader(
                    stationName = stationName,
                    mode = mode,
                    subtitle = RailCopy.boardSubtitle(selection),
                    asOf = syncedAt?.let { RailCopy.asOf(RailBoard.clock(it)) }.orEmpty(),
                    expanded = expanded,
                    onToggleExpanded = onToggleExpanded,
                    onOpenSettings = onOpenSettings,
                )
                if (!expanded) {
                    rows.firstOrNull { it.status != RailStatus.CANCELLED }?.let { next ->
                        Text(
                            listOf(next.scheduled, next.destination, next.statusLabel).filter { it.isNotBlank() }.joinToString("  "),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(start = 34.dp, bottom = 4.dp),
                        )
                    }
                }
                AnimatedVisibility(expanded, enter = expandVertically(), exit = shrinkVertically()) {
                    Column(Modifier.fillMaxWidth()) {
                        messages.firstOrNull()?.let { StationMessageBanner(it, more = messages.size - 1) }
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            color = PanelBg,
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(1.dp, RailBlue.copy(alpha = 0.30f)),
                        ) {
                            RailPanel(
                                rows = rows,
                                stale = stale,
                                failOpenNote = if (failedOpen) RailCopy.failOpenNote(selection) else null,
                                lastUpdated = syncedAt ?: 0L,
                                onRow = { detail = it },
                            )
                        }
                    }
                }
            }
        }
    }

    detail?.let { row ->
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
    subtitle: String,
    asOf: String,
    expanded: Boolean,
    onToggleExpanded: (() -> Unit)?,
    onOpenSettings: () -> Unit,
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
            Text(
                stationName, color = MaterialTheme.colorScheme.onBackground, fontSize = 17.sp,
                fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag(TestTags.Home.STATION_NAME),
            )
            Text(
                listOf(subtitle, asOf).filter { it.isNotBlank() }.joinToString(" · "),
                color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        if (onToggleExpanded != null) {
            Icon(
                Icons.Rounded.ExpandMore,
                if (expanded) "Collapse $stationName" else "Expand $stationName",
                tint = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.55f),
                modifier = Modifier.size(20.dp).rotate(if (expanded) 180f else 0f),
            )
            Spacer(Modifier.width(2.dp))
        }
        IconButton(
            onClick = hapticClick(onClick = onOpenSettings),
            modifier = Modifier.testTag(TestTags.Home.STATION_SETTINGS).size(34.dp),
        ) {
            Icon(Icons.Rounded.Tune, "$stationName settings",
                tint = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.45f), modifier = Modifier.size(19.dp))
        }
    }
}

/** The station's own message (Darwin NRCC), in the warning colour, above the board. */
@Composable
private fun StationMessageBanner(text: String, more: Int) {
    val t = LocalThemeTokens.current
    var open by remember { mutableStateOf(false) }
    Surface(
        color = t.warning.copy(alpha = 0.12f),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, t.warning.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp).clickable { open = !open },
    ) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.Top) {
            BoardWarning(15.dp, Modifier.padding(top = 2.dp, end = 8.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text, color = MaterialTheme.colorScheme.onSurface, fontSize = 13.sp,
                    maxLines = if (open) Int.MAX_VALUE else 2, overflow = TextOverflow.Ellipsis,
                )
                if (more > 0 && !open) {
                    Text("$more more", color = t.textMuted, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
                }
            }
        }
    }
}

/**
 * Column widths, shared by the heading strip and every row so they line up.
 * TIME fits "00:05" in bold at 15 sp with room for a larger font scale (48 dp
 * wrapped it onto two lines on a Pixel 10 Pro Fold); PLAT fits "10A".
 */
private val TIME_W = 56.dp
private val PLAT_W = 38.dp
private val STATUS_W = 82.dp

@Composable
private fun RailPanel(
    rows: List<RailRow>,
    stale: Boolean,
    failOpenNote: String?,
    lastUpdated: Long,
    onRow: (RailRow) -> Unit,
) {
    Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        ActiveStrip {
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("TIME", color = BoardAmberDim, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(TIME_W))
                Text("TO", color = BoardAmberDim, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Text("PLAT", color = BoardAmberDim, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(PLAT_W))
                Text("STATUS", color = BoardAmberDim, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(STATUS_W))
            }
        }
        val scroll = rememberScrollState()
        Box(Modifier.weight(1f, fill = false).nestedScroll(boardScrollOwnership(scroll))) {
            Column(Modifier.verticalScroll(scroll), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                when {
                    // Never synced: say so, rather than claim there are no trains.
                    rows.isEmpty() && lastUpdated <= 0L -> BoardMessageRow(RailCopy.WAITING_NOTE, bold = false)
                    rows.isEmpty() -> BoardMessageRow("No departures shown right now", bold = false)
                    else -> {
                        if (stale) BoardMessageRow(RailCopy.STALE_NOTE, bold = false)
                        if (failOpenNote != null) BoardMessageRow(failOpenNote, bold = false)
                        rows.forEach { RailRowView(it, onClick = { onRow(it) }) }
                    }
                }
            }
            BoardScrollbar(scroll, Modifier.align(Alignment.CenterEnd))
        }
        BoardFooter(lastUpdated)
    }
}

@Composable
private fun RailRowView(row: RailRow, onClick: () -> Unit) {
    val cancelled = row.status == RailStatus.CANCELLED
    val tint = if (cancelled) BoardAmberDim else BoardAmber
    ActiveStrip {
        Row(
            Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 4.dp)
                .testTag(TestTags.Home.RAIL_ROW),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(row.scheduled, color = tint, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(TIME_W),
                maxLines = 1, softWrap = false, overflow = TextOverflow.Clip,
                textDecoration = if (cancelled) TextDecoration.LineThrough else null)
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                if (row.isBus || row.isFerry) {
                    Text(if (row.isBus) "BUS" else "FERRY", color = PanelBg, fontSize = 10.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.background(tint, RoundedCornerShape(3.dp)).padding(horizontal = 4.dp))
                    Spacer(Modifier.width(6.dp))
                }
                RailCopy.lineHintLabel(row.lineHint)?.let {
                    Box(Modifier.size(8.dp).background(hintColor(row.lineHint), RoundedCornerShape(4.dp)))
                    Spacer(Modifier.width(6.dp))
                }
                Text(row.destination, color = tint, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(RailCopy.platformColumn(row), color = tint, fontSize = 15.sp, modifier = Modifier.width(PLAT_W),
                maxLines = 1, softWrap = false, overflow = TextOverflow.Clip)
            Text(
                row.statusLabel, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                fontWeight = if (cancelled || row.status == RailStatus.DELAYED) FontWeight.Bold else FontWeight.Normal,
                color = if (cancelled) StationlyRed else BoardAmber,
                modifier = Modifier.width(STATUS_W),
            )
        }
    }
}

/**
 * One departure, opened (wireframe `TrainDetail.dc.html`).
 *
 * Everything here is on the row already. The full calling pattern with times
 * needs a service-details call the backend does not serve yet (PROJECT_PLAN
 * Phase 3); until then the sheet names the user's own stops this train calls
 * at, which is the question the board was set up to answer.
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
    val sheetState = rememberModalBottomSheetState()
    val exit = rememberSheetExit(sheetState, onDismiss)
    SheetStateSync(sheetState, onDismiss)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState, containerColor = t.canvas, scrimColor = t.scrim) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding()
                .padding(horizontal = 20.dp).testTag(TestTags.Home.RAIL_DETAIL),
        ) {
            SheetChrome(heading = "From $stationName", onDismiss = { exit(null) })
            Spacer(Modifier.height(14.dp))
            Text("${row.scheduled} to ${row.destination}", color = t.textPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            RailCopy.operatorLine(row).takeIf { it.isNotBlank() }?.let {
                Text(it, color = t.textMuted, fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp))
            }
            Spacer(Modifier.height(16.dp))
            val status = RailCopy.statusLine(row, expectedMs)
            if (status.isNotBlank()) {
                DetailLine("STATUS", status, emphasise = row.status == RailStatus.CANCELLED || row.status == RailStatus.DELAYED)
            } else {
                DetailLine("STATUS", RailCopy.STALE_NOTE)
            }
            if (row.uncertain && !row.statusStale) {
                Text("This estimate may change.", color = t.textMuted, fontSize = 13.sp, modifier = Modifier.padding(bottom = 10.dp))
            }
            DetailLine("PLATFORM", RailCopy.platformLine(row))
            row.reason?.let { DetailLine("WHY", it) }
            RailCopy.lineHintLabel(row.lineHint)?.let { DetailLine("SERVICE", "$it train") }
            val mine = selection.viaStationIds.zip(selection.viaStationNames.ifEmpty { selection.viaStationIds })
                .filter { (id, _) -> id in row.callsAt }.map { it.second }
            if (mine.isNotEmpty()) DetailLine("CALLS AT YOUR STOP", mine.joinToString(", "))
            else if (row.callsAt.isNotEmpty()) DetailLine("CALLING AT", "${row.callsAt.size} more stations")
            if (row.circular) DetailLine("ROUTE", "Runs in a loop and returns here")
            Spacer(Modifier.height(28.dp))
        }
    }
}

@Composable
private fun DetailLine(label: String, value: String, emphasise: Boolean = false) {
    val t = LocalThemeTokens.current
    Column(Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
        Text(label, color = t.textSubtle, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
        Text(value, color = if (emphasise) t.error else t.textPrimary, fontSize = 16.sp,
            fontWeight = if (emphasise) FontWeight.SemiBold else FontWeight.Normal)
    }
}
