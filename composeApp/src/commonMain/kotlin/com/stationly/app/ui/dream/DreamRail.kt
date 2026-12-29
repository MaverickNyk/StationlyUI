package com.stationly.app.ui.dream

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import com.stationly.app.ui.summary.components.BoardAmber
import com.stationly.app.ui.summary.components.BoardAmberDim
import com.stationly.app.ui.summary.components.CentredClearOf
import com.stationly.app.ui.summary.components.FittedText
import com.stationly.app.ui.summary.components.LINED_UP_FIGURES
import com.stationly.app.ui.summary.components.BoardMark
import com.stationly.app.ui.summary.components.RailOperatorLogos
import com.stationly.app.ui.summary.components.StationlyRed
import com.stationly.app.ui.summary.components.fullestOf
import com.stationly.core.model.RailStatus
import com.stationly.core.util.MultiLineBoardProcessor
import com.stationly.core.util.RailColumns
import com.stationly.core.util.RailOneLine
import com.stationly.core.util.RailPages
import com.stationly.core.util.RailRow

/*
 * A National Rail station on the screensaver: the lines of its board.
 *
 * It keeps the board's frame, its pages that turn by themselves and its
 * split-flap lines, and takes none of the TfL rules for what goes on them: no
 * platform blocks, no countdowns, no "Good Service". The rules are core's,
 * shared with the Android widget, so the two never tell one train two ways:
 * RailBoard (which trains), RailPages (a page a company), RailColumns and
 * RailOneLine (a train on one line).
 */

/** The status as drawn, so that a flap turning over shows the old one in its own colour. */
private data class NoteFace(val text: String, val color: Color, val bold: Boolean)

/**
 * One train on one line, in the columns of every other line on its board.
 * [flapDelayMs] turns the platform and the status over on their own when only
 * they change; null swaps them still (the old screensaver).
 */
@Composable
internal fun RailTrainLine(
    row: RailRow,
    columns: RailColumns,
    rowSp: TextUnit,
    measure: (String, Float, Boolean) -> Float,
    flapDelayMs: Int?,
) {
    val cancelled = row.status == RailStatus.CANCELLED
    val late = RailOneLine.isLate(row)
    val ink = if (cancelled) BoardAmberDim else BoardAmber
    val gap = RailColumns.GAP_DP.dp
    val note = columns.note(row)
    val platform = RailOneLine.platform(row)
    val inColumns = columns.inColumns(row)
    val face = NoteFace(
        note,
        color = when {
            cancelled -> StationlyRed
            late || note != row.statusLabel -> BoardAmber
            // Said quietly when all is well, so the eye lands on the trains
            // that are not on time (as the home board and the widget).
            else -> BoardAmber.copy(alpha = 0.55f)
        },
        bold = cancelled || late,
    )

    @Composable
    fun <T> Changing(value: T, content: @Composable (T?) -> Unit) {
        if (flapDelayMs == null) content(value) else Flap(value = value, delayMs = flapDelayMs, content = content)
    }

    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp)
            .clearAndSetSemantics { contentDescription = RailOneLine.spoken(row) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            row.scheduled, color = ink, fontSize = rowSp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false,
            textDecoration = if (cancelled) TextDecoration.LineThrough else null,
            style = LocalTextStyle.current.copy(fontFeatureSettings = LINED_UP_FIGURES),
            modifier = Modifier.widthIn(min = columns.timeDp.dp),
        )
        Spacer(Modifier.width(gap))
        Text(
            remember(row.destination, note, platform, columns, rowSp, measure) { columns.destination(row, rowSp.value, measure) },
            color = ink, fontSize = rowSp, fontWeight = FontWeight.Normal,
            modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        // No column for a platform not announced yet: RailColumns.inColumns.
        if (columns.split) Changing(platform) { at ->
            if (!at.isNullOrEmpty()) Text(
                at, color = ink, fontSize = rowSp, maxLines = 1, softWrap = false,
                modifier = Modifier.widthIn(min = columns.platformDp.dp).padding(start = gap),
            )
        }
        Changing(face) { f ->
            if (f != null && f.text.isNotEmpty()) Text(
                f.text, color = f.color, fontSize = rowSp * RailColumns.STATUS_SCALE, maxLines = 1, softWrap = false,
                fontWeight = if (f.bold) FontWeight.Bold else FontWeight.Normal, textAlign = TextAlign.End,
                modifier = Modifier.widthIn(min = if (inColumns) columns.statusDp.dp else 0.dp).padding(start = gap),
            )
        }
    }
}

/**
 * A line of the board's own words among the trains (RailQuiet): "No trains
 * until 04:52". In the middle, like its messages, so it is never read as a
 * train; [dim] for the end of service, where there is nothing to catch.
 */
@Composable
internal fun RailNoteLine(text: String, dim: Boolean, rowSp: TextUnit) {
    Text(
        text, color = if (dim) BoardAmberDim else BoardAmber, fontSize = rowSp, textAlign = TextAlign.Center,
        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
    )
}

/**
 * A rail page's heading: its train company's wordmark in the board's amber, as
 * on the home board's tabs, or the words where it has none. [dots] is the room
 * the page dots take at its end: they stand here, beside the page they count
 * (as the widget's "2/5" does), not up beside the station's name, which a busy
 * station's five or six dots ran into (St Pancras, seen 2026-12-16).
 */
@Composable
internal fun RailHeading(header: MultiLineBoardProcessor.Row.PlatformHeader, rowSp: TextUnit, dots: Dp = 0.dp) {
    val logos by RailOperatorLogos.logos.collectAsState()
    val art = RailPages.companyOf(header.key)?.let { logos[it] }?.takeIf { it.onBoard }
    CentredClearOf(dots, Modifier.padding(horizontal = 2.dp)) {
        if (art != null) Box(contentAlignment = Alignment.Center) {
            // Blank, for the line's own height: a mark of any shape leaves it as it was.
            Text(" ", fontSize = rowSp, maxLines = 1)
            BoardMark(art, header.title, type = rowSp, maxWidth = with(LocalDensity.current) { rowSp.toDp() } * MARK_MOST, tint = BoardAmber)
        } else {
            FittedText(
                header.title, color = BoardAmber, fontSize = rowSp, fontWeight = FontWeight.Bold,
                pick = fullestOf(RailPages.headingVariants(header.title)),
            )
        }
    }
}

/** A wordmark's most width against the line's type. */
private const val MARK_MOST = 7f
