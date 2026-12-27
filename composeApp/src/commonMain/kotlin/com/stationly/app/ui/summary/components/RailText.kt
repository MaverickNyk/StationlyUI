package com.stationly.app.ui.summary.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.sp
import com.stationly.app.ui.common.LocalLedGrid
import kotlin.math.roundToInt

/*
 * Text for the rail boards, which is all names of very different lengths:
 * "Ely" and "Liverpool Lime Street via Wolverhampton & Crewe" share a column.
 * Used by the home board and the screensaver; the Android widget does the same
 * with WidgetText, as a RemoteViews cannot measure.
 */

/**
 * Figures that are all one width, so that a column of times lines up digit
 * under digit: "11:43" is as wide as "20:08".
 */
internal const val LINED_UP_FIGURES = "tnum"

/** How wide a wording is in dp, at a size in sp and bold or not: what `RailColumns` sizes its columns by. */
@Composable
internal fun rememberRowMeasure(): (String, Float, Boolean) -> Float {
    val measurer = rememberTextMeasurer(cacheSize = 32)
    val style = LocalTextStyle.current
    val density = LocalDensity.current
    return remember(measurer, style, density) {
        { text, sp, bold ->
            val weight = if (bold) FontWeight.Bold else FontWeight.Normal
            val px = measurer.measure(text, style.merge(TextStyle(fontSize = sp.sp, fontWeight = weight)), softWrap = false, maxLines = 1).size.width
            with(density) { px.toDp().value }
        }
    }
}

/**
 * One line that says [text] the fullest way that fits. [pick] gets the room,
 * and how wide a wording is, both in px, and returns the wording to draw; that
 * is cut off with an ellipsis where even it is too long.
 *
 * Chosen while measuring, so a name never shows long and then short, and a
 * list of forty rows needs no BoxWithConstraints each. A screen reader always
 * gets the full [text].
 */
@Composable
internal fun FittedText(
    text: String,
    color: Color,
    fontSize: TextUnit,
    modifier: Modifier = Modifier,
    fontWeight: FontWeight = FontWeight.Normal,
    lineHeight: TextUnit = TextUnit.Unspecified,
    pick: (room: Float, width: (String) -> Float) -> String,
) {
    val measurer = rememberTextMeasurer(cacheSize = 16)
    val style = LocalTextStyle.current.merge(TextStyle(fontSize = fontSize, fontWeight = fontWeight, lineHeight = lineHeight))
    var drawn by remember { mutableStateOf<TextLayoutResult?>(null) }
    Layout(
        content = {},
        modifier = modifier
            .semantics { this.text = AnnotatedString(text) }
            .drawBehind { drawn?.let { drawText(it, color = color) } },
    ) { _, constraints ->
        val words = if (!constraints.hasBoundedWidth) text else pick(constraints.maxWidth.toFloat()) {
            measurer.measure(it, style, softWrap = false, maxLines = 1).size.width.toFloat()
        }
        val line = measurer.measure(
            words, style, overflow = TextOverflow.Ellipsis, softWrap = false, maxLines = 1,
            constraints = Constraints(maxWidth = constraints.maxWidth),
        )
        drawn = line
        layout(
            constraints.constrainWidth(line.size.width), constraints.constrainHeight(line.size.height),
            mapOf(FirstBaseline to line.firstBaseline.roundToInt()),
        ) {}
    }
}

/** The first of [variants], fullest first, that fits; the shortest when none does. For [FittedText]. */
internal fun fullestOf(variants: List<String>): (Float, (String) -> Float) -> String =
    { room, width -> variants.firstOrNull { width(it) <= room } ?: variants.last() }

/**
 * Centres [content] on the line; where that would run into what stands in the
 * last [end] of it (the screensaver's page dots), in the space before it. On a
 * board, to the nearest LED.
 */
@Composable
internal fun CentredClearOf(end: Dp, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val dot = LocalLedGrid.current?.dotPx ?: 1
    Layout(content, modifier.fillMaxWidth()) { measurables, constraints ->
        val kept = end.roundToPx()
        val width = constraints.maxWidth
        val child = measurables.first().measure(constraints.copy(minWidth = 0, maxWidth = (width - kept).coerceAtLeast(0)))
        val x = if (child.width + 2 * kept <= width) (width - child.width) / 2 else (width - kept - child.width) / 2
        layout(width, child.height) { child.placeRelative(x.coerceAtLeast(0) / dot * dot, 0) }
    }
}
