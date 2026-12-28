package com.stationly.mobile.widget

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.dp
import com.stationly.app.platform.HapticType
import com.stationly.app.platform.performHaptic
import com.stationly.app.ui.common.PickerTile
import com.stationly.app.ui.common.SettingsCaption
import com.stationly.app.ui.common.SettingsSectionLabel
import com.stationly.core.config.BoardPolicyStore
import com.stationly.core.config.SduiConfig

/**
 * "How it moves": the three ways a widget gets to what does not fit on it, side
 * by side, each drawn doing it.
 *
 * One choice of three, not "pages or a list" with a switch inside "pages". A
 * switch that only means something after another answer is a setting people do
 * not find, and this is the one most of them will want to change.
 *
 * @param pages the names on this station's pages today, so the line underneath
 *   talks about this widget and not about widgets.
 */
@Composable
internal fun WidgetPagingPicker(selected: WidgetPaging, rail: Boolean, pages: List<String>, onSelect: (WidgetPaging) -> Unit) {
    SettingsSectionLabel(SduiConfig.text("widget.paging.title", "How it moves"))
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        WidgetPaging.entries.forEach { paging ->
            PickerTile(
                label = when (paging) {
                    WidgetPaging.ITSELF -> SduiConfig.text("widget.paging.itself", "By itself")
                    WidgetPaging.ARROWS -> SduiConfig.text("widget.paging.arrows", "With arrows")
                    WidgetPaging.LIST -> SduiConfig.text("widget.paging.list", "By scrolling")
                },
                selected = paging == selected,
                onClick = {
                    if (paging != selected) {
                        performHaptic(HapticType.TAP)
                        onSelect(paging)
                    }
                },
                modifier = Modifier.weight(1f),
                contentPadding = 8.dp,
            ) { PagingArt(paging) }
        }
    }
    SettingsCaption(
        variants = WidgetPaging.entries.map { WidgetPagingCopy.caption(it, rail, pages) },
        selected = selected.ordinal,
    )
}

/** What each choice does on this widget. Served, with these words until it is. */
internal object WidgetPagingCopy {
    /** More than this and the pages are counted, not named. */
    private const val MOST_NAMED = 3

    fun caption(paging: WidgetPaging, rail: Boolean, pages: List<String>): String {
        val seconds = (BoardPolicyStore.current.widgetTurnMs / 1000).toString()
        val some = when {
            pages.size > MOST_NAMED || pages.any { it.isBlank() } -> SduiConfig.text("widget.paging.count", "{count} pages", "count" to pages.size.toString())
            else -> named(pages)
        }
        return when (paging) {
            WidgetPaging.LIST ->
                if (rail) SduiConfig.text("widget.paging.list.rail", "Every train in one list, soonest first. Scroll inside the widget for later ones.")
                else SduiConfig.text("widget.paging.list.tfl", "Every platform in one list. Scroll inside the widget for the rest.")
            WidgetPaging.ITSELF ->
                if (pages.size == 1) SduiConfig.text("widget.paging.itself.one", "There is one page here, so it stays still.")
                else if (pages.isEmpty()) SduiConfig.text("widget.paging.itself.any", "One page at a time, {seconds} seconds each. The arrows still work.", "seconds" to seconds)
                else SduiConfig.text("widget.paging.itself.named", "{pages} take turns, {seconds} seconds each. The arrows still work.", "pages" to some, "seconds" to seconds)
            WidgetPaging.ARROWS ->
                if (pages.size == 1) SduiConfig.text("widget.paging.arrows.one", "There is one page here, so it has no arrows.")
                else if (pages.isEmpty()) SduiConfig.text("widget.paging.arrows.any", "One page at a time. Tap an arrow to change it.")
                else SduiConfig.text("widget.paging.arrows.named", "{pages}, one at a time. Tap an arrow to change it.", "pages" to some)
        }
    }

    /** "Thameslink", "Thameslink and Elizabeth line", "A, B and C". */
    fun named(pages: List<String>): String =
        if (pages.size < 2) pages.joinToString() else pages.dropLast(1).joinToString() + " and " + pages.last()
}

private val Ink = Color(0xFF0D0D0D)
private val Strip = Color(0xFF1C1C1C)
private val Amber = Color(0xFFFFC819)
private val AmberDim = Color(0xFF8A6D14)

/** How wide each line of a page is, name and time, as fractions of the board. */
private val PAGE_ONE = listOf(0.50f to 0.16f, 0.36f to 0.20f, 0.58f to 0.18f)
private val PAGE_TWO = listOf(0.40f to 0.20f, 0.56f to 0.16f, 0.30f to 0.22f)

/** One full cycle of the drawn board: two pages, a rest on each. */
private const val CYCLE_MS = 5_200

@Composable
private fun PagingArt(paging: WidgetPaging) {
    // 0 to 1 and round again; each half is a page.
    val t by if (paging == WidgetPaging.ARROWS) rememberStill()
        else rememberInfiniteTransition(label = "paging").animateFloat(
            0f, 1f, infiniteRepeatable(tween(CYCLE_MS, easing = LinearEasing), RepeatMode.Restart), label = "page",
        )
    Canvas(Modifier.fillMaxWidth().aspectRatio(1.45f).clip(RoundedCornerShape(8.dp)).background(Ink)) {
        val gap = 1.5f.dp.toPx()
        val line = (size.height - gap * 5) / 4
        fun top(row: Float) = gap + row * (line + gap)
        when (paging) {
            WidgetPaging.LIST -> {
                // Down by a platform, and back: the same board, moved by a thumb.
                val down = if (t < 0.5f) ease((t - 0.30f) / 0.20f) else 1f - ease((t - 0.80f) / 0.20f)
                val shift = down * (line + gap) * 3
                title(top(0f) - shift, line, 0.44f)
                PAGE_ONE.forEachIndexed { i, (a, b) -> train(top(1f + i) - shift, line, a, b, 1f) }
                title(top(4f) - shift, line, 0.36f)
                PAGE_TWO.forEachIndexed { i, (a, b) -> train(top(5f + i) - shift, line, a, b, 1f) }
                val thumb = size.height * 0.42f
                drawRoundRect(
                    Amber, Offset(size.width - 3.dp.toPx(), gap + down * (size.height - thumb - gap * 2)),
                    Size(2.dp.toPx(), thumb), CornerRadius(1.dp.toPx()),
                )
            }
            else -> {
                // With animations off (a phone set to remove them) the transition
                // rests at its end, 1, which is the dark instant between pages:
                // the tile drew an empty board (Pixel 10 Pro Fold, 2026-12-21).
                // Resting, it shows its first page lit.
                val moving = t > 0f && t < 1f
                val second = moving && paging == WidgetPaging.ITSELF && t >= 0.5f
                // Out, then in, at each half: the widget's own page change.
                val into = (t % 0.5f) * CYCLE_MS
                val left = 0.5f * CYCLE_MS - into
                val lit = if (paging == WidgetPaging.ARROWS || !moving) 1f else minOf(into / 260f, left / 140f, 1f).coerceAtLeast(0f)
                title(top(0f), line, if (second) 0.30f else 0.42f, lit)
                (if (second) PAGE_TWO else PAGE_ONE).forEachIndexed { i, (a, b) -> train(top(1f + i), line, a, b, lit) }
                arrows(top(0f) + line / 2, line, if (paging == WidgetPaging.ARROWS) Amber else AmberDim)
            }
        }
    }
}

@Composable
private fun rememberStill() = androidx.compose.runtime.remember { androidx.compose.runtime.mutableFloatStateOf(0f) }

private fun ease(x: Float): Float = x.coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }

private fun DrawScope.strip(top: Float, line: Float) = drawRect(Strip, Offset(0f, top), Size(size.width, line))

private fun DrawScope.bar(x: Float, top: Float, line: Float, width: Float, color: Color) {
    val tall = line * 0.36f
    drawRoundRect(color, Offset(x, top + (line - tall) / 2), Size(width, tall), CornerRadius(tall / 2))
}

private fun DrawScope.title(top: Float, line: Float, width: Float, lit: Float = 1f) {
    strip(top, line)
    bar(size.width * (1 - width) / 2, top, line, size.width * width, Amber.copy(alpha = lit))
}

private fun DrawScope.train(top: Float, line: Float, place: Float, time: Float, lit: Float) {
    strip(top, line)
    val inset = size.width * 0.07f
    bar(inset, top, line, size.width * place, Amber.copy(alpha = 0.72f * lit))
    bar(size.width - inset - size.width * time, top, line, size.width * time, Amber.copy(alpha = lit))
}

private fun DrawScope.arrows(middle: Float, line: Float, color: Color) {
    val h = line * 0.24f
    val w = h * 0.62f
    val stroke = 1.6f.dp.toPx()
    val inset = size.width * 0.07f
    listOf(inset + w to -1f, size.width - inset - w to 1f).forEach { (x, way) ->
        drawLine(color, Offset(x, middle - h), Offset(x + way * w, middle), stroke, StrokeCap.Round)
        drawLine(color, Offset(x + way * w, middle), Offset(x, middle + h), stroke, StrokeCap.Round)
    }
}
