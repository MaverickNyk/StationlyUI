package com.stationly.app.ui.summary.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.stationly.app.ui.util.boardMarquee
import com.stationly.core.util.BOARD_FALLBACK_ROW_COUNT
import com.stationly.core.util.BoardFallbackState
import com.stationly.core.util.MultiLineBoardProcessor
import com.stationly.core.util.resolveBoardFallbackCopy
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/*
 * The board in the phone's own lettering: `BoardText.CLASSIC`, which every TfL
 * board is until its user chooses otherwise.
 *
 * Its look is fixed. People know these boards, and one that changed on them
 * with an update would read as broken (owner, 2026-12-21). So nothing here is
 * measured in lamps or shares a size with the dot matrix board: the two are
 * drawn separately, and a change to one cannot move the other.
 */

/** A row with nothing on it. */
internal val ClassicRowBg = Color(0xFF161616)

/** Between one row and the next. */
internal val ClassicRowGap = 2.dp

private val CLASSIC_TEXT = 15.sp

/** Unlit-dot grid geometry: a dot in the middle of every 3 dp. */
private val DOT_PITCH = 3.dp
private val DOT_RADIUS = 0.6.dp
private val DOT_COLOR = Color.White.copy(alpha = 0.030f)

/**
 * The faint dot grid behind every row, as a ONE-CELL picture the GPU repeats.
 *
 * Drawn dot by dot it was some 800 `drawCircle` calls for a phone-width row,
 * and that, not layout, was the board's scroll jank. Remembered against the
 * density, since the cell is in device pixels.
 */
@Composable
internal fun rememberClassicDots(): ShaderBrush {
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    return remember(density) {
        // At least 1 px, or a very low density would round the pitch to nothing.
        val side = with(density) { DOT_PITCH.toPx() }.roundToInt().coerceAtLeast(1)
        val tile = ImageBitmap(side, side)
        CanvasDrawScope().draw(density, direction, Canvas(tile), Size(side.toFloat(), side.toFloat())) {
            drawCircle(DOT_COLOR, radius = DOT_RADIUS.toPx(), center = Offset(side / 2f, side / 2f))
        }
        ShaderBrush(ImageShader(tile, TileMode.Repeated, TileMode.Repeated))
    }
}

/** Line or route in bold where the block mixes them, where it goes, and how long in bold. */
@Composable
internal fun ClassicDeparture(row: MultiLineBoardProcessor.Row.Departure) {
    // A train that has already left, held to keep the block from collapsing
    // (BoardTicker). Dimmed rather than removed, exactly as the widget dims it.
    val tint = if (row.departed) BoardAmberDim else BoardAmber
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        if (row.linePrefix.isNotBlank()) {
            Text(row.linePrefix, color = tint, fontSize = CLASSIC_TEXT, fontWeight = FontWeight.Bold, maxLines = 1)
            Spacer(Modifier.width(6.dp))
        }
        Text(
            row.destination, color = tint, fontSize = CLASSIC_TEXT, fontWeight = FontWeight.Normal,
            modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        if (row.eta.isNotBlank()) {
            Spacer(Modifier.width(8.dp))
            Text(row.eta, color = tint, fontSize = CLASSIC_TEXT, fontWeight = FontWeight.Bold)
        }
    }
}

/** A platform's header, in the longest of its wordings that fits. See [PlatformHeaderText]. */
@Composable
internal fun ClassicPlatformHeader(title: String) {
    val measurer = rememberTextMeasurer()
    val style = TextStyle(fontSize = CLASSIC_TEXT, fontWeight = FontWeight.Bold)
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 2.dp)) {
        val widthPx = with(LocalDensity.current) { maxWidth.toPx() }
        val text = remember(title, widthPx) {
            val variants = MultiLineBoardProcessor.headerVariants(title)
            variants.firstOrNull { measurer.measure(it, style, maxLines = 1).size.width <= widthPx } ?: variants.last()
        }
        Text(
            text, color = BoardAmber, fontSize = CLASSIC_TEXT, fontWeight = FontWeight.Bold,
            maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** Why the board is empty: its title in bold, then the detail, on as many rows as a board has. */
@Composable
internal fun ClassicFallbackRows(state: BoardFallbackState, homeConfig: Map<String, String>) {
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val roomPx = with(LocalDensity.current) { (maxWidth - 8.dp).toPx() }
        val style = LocalTextStyle.current.copy(fontSize = CLASSIC_TEXT)
        val rows: List<Pair<String, Boolean>> = remember(state, homeConfig, roomPx, style) {
            val copy = resolveBoardFallbackCopy(state, homeConfig)
            buildList {
                add(copy.title to true)
                copy.rows { measurer.measure(it, style, maxLines = 1).size.width <= roomPx }.forEach { add(it to false) }
                while (size < BOARD_FALLBACK_ROW_COUNT) add("" to false)
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(ClassicRowGap)) {
            rows.forEach { (text, bold) -> ClassicMessageRow(text, bold, warn = bold && state.message != null && state.warns) }
        }
    }
}

@Composable
internal fun ClassicMessageRow(text: String, bold: Boolean, warn: Boolean) {
    ActiveStrip {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
        ) {
            if (warn) BoardWarning(15.dp, Modifier.padding(end = 8.dp))
            Text(
                text, color = BoardAmber, fontSize = CLASSIC_TEXT,
                fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
                textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (warn) BoardWarning(15.dp, Modifier.padding(start = 8.dp))
        }
    }
}

/** The status, still and in bold, with its reason scrolling after it. [turn] and [onRead] as in [BoardTicker]. */
@Composable
internal fun ClassicStatusLine(label: String, reason: String, turn: Int, warn: Boolean, onRead: (() -> Unit)?) {
    val read by rememberUpdatedState(onRead)
    // Nothing to scroll, so nothing to be read to the end of.
    if (reason.isBlank() && onRead != null) LaunchedEffect(turn) { delay(STATUS_HOLD_MS); read?.invoke() }
    ActiveStrip {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            if (warn) BoardWarning(13.dp, Modifier.padding(end = 4.dp))
            Text(label, color = BoardAmber, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (reason.isNotBlank()) {
                Text(" : ", color = BoardAmber, fontSize = 12.sp)
                key(turn, reason) {
                    Text(
                        reason, color = BoardAmber, fontSize = 12.sp, maxLines = 1,
                        modifier = Modifier.weight(1f).boardMarquee(onRead = onRead),
                    )
                }
            }
        }
    }
}

/**
 * The rail board's scrolling line in Classic: the size of the TfL board's
 * status line (12 sp, under the rows' size), one entry at a time, each read to
 * its end. [turn] and [onRead] as in [BoardTicker]. Owner, 2026-12-24: the
 * line at the foot of the board a bit smaller, as on TfL boards.
 */
@Composable
internal fun ClassicTicker(text: String, turn: Int, modifier: Modifier = Modifier, warn: Boolean = false, onRead: (() -> Unit)? = null) {
    ActiveStrip {
        Row(modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            if (warn) BoardWarning(13.dp, Modifier.padding(end = 4.dp))
            key(turn, text) {
                Text(
                    text, color = BoardAmber, fontSize = CLASSIC_TICKER_TEXT, maxLines = 1,
                    modifier = Modifier.weight(1f).boardMarquee(iterations = Int.MAX_VALUE, onRead = onRead),
                )
            }
        }
    }
}

/** The foot line's size in Classic, as the TfL status line's. */
internal val CLASSIC_TICKER_TEXT = 12.sp

/** How long a status with no reason holds before the next takes its place. */
private const val STATUS_HOLD_MS = 8_000L

/** The board's clock on its own lit strip. */
@Composable
internal fun ClassicClock(clock: String) {
    Box(Modifier.background(ClassicRowBg).padding(horizontal = 6.dp)) {
        Text(clock, color = BoardAmber, fontSize = 19.sp, fontWeight = FontWeight.Bold)
    }
}
