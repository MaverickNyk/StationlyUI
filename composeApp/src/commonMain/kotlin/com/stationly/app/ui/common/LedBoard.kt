package com.stationly.app.ui.common

import androidx.compose.runtime.getValue
import com.stationly.core.config.BoardPolicyStore
import androidx.compose.runtime.collectAsState
import com.stationly.core.repository.UserSettings
import com.stationly.core.model.user.BoardText
import com.stationly.app.ui.summary.components.rememberClassicDots
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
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
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.stationly.app.platform.composeResourcesBundled
import com.stationly.app.resources.Res
import com.stationly.app.resources.board_bold
import com.stationly.app.resources.board_clock
import com.stationly.app.resources.board_regular
import com.stationly.app.ui.summary.components.BoardAmber
import org.jetbrains.compose.resources.Font
import kotlin.math.roundToInt

/**
 * The board's lettering: the LEDs of a platform sign (`tools/boardfont`), and
 * the one typeface on every departure board. Anything around a board (its
 * card, its settings) stays in the phone's own face.
 */
internal val BoardFace: FontFamily
    @Composable get() = if (composeResourcesBundled) FontFamily(
        Font(Res.font.board_regular, FontWeight.Normal),
        Font(Res.font.board_bold, FontWeight.Bold),
    ) else FontFamily.Monospace

/** The tall hours and minutes of a National Rail platform clock. Figures and ":" only. */
internal val BoardClockFace: FontFamily
    @Composable get() = if (composeResourcesBundled) FontFamily(Font(Res.font.board_clock)) else FontFamily.Monospace

/**
 * A departure board measured in LEDs.
 *
 * A station sign is one grid of lamps: its letters, the gaps between its
 * columns and its margins are all whole numbers of dots, and the lamps that are
 * off can still be seen. The app's boards are drawn the same way. The typeface
 * has ten dots to the em and twelve to the line, so one [dotPx] gives the text
 * size, the height of a row and the unlit grid behind it, and all three line up.
 *
 * Always whole pixels. At 4.4 px a dot, every column would be drawn a little
 * differently and the letters would shimmer.
 */
@Immutable
internal class LedGrid(
    val dotPx: Int,
    private val density: Density,
    val lettering: BoardText = BoardText.DOTS,
    /**
     * Below 1 when the board was too narrow for its lamps at the phone's text
     * size and they were made smaller to fit ([fitted]); the phone's lettering
     * shrinks by the same amount so it stays on its rows. 1 at every usual
     * text size, so those boards are drawn exactly as before.
     */
    val shrink: Float = 1f,
) {
    /**
     * The phone's own lettering on this grid, for a user who prefers it: the
     * same rows and columns, with no lamps behind them for a letter to land on.
     */
    val classic: Boolean get() = lettering == BoardText.CLASSIC

    /** [n] dots, for a gap, a margin or a column. */
    fun dots(n: Int): Dp = with(density) { (n * dotPx).toDp() }

    /** The board's one text size: ten dots to the em, seven to a capital. */
    val text: TextUnit = if (classic) (TEXT_SP * shrink).sp else with(density) { (dotPx * EM).toFloat().toSp() }

    /**
     * A line under a train (where it calls): visibly smaller than the train's
     * row in the phone's lettering (owner, 2026-12-22), on the same row height
     * so the board keeps its rows. The lamp lettering keeps its one size: its
     * letters are drawn on the lamps, and smaller ones would fall between them.
     */
    val small: TextUnit = if (classic) (SMALL_SP * shrink).sp else text

    /** One line of it. */
    val line: TextUnit = with(density) { (dotPx * LINE).toFloat().toSp() }

    /** A row with one line on it. */
    val row: Dp = dots(LINE)

    override fun equals(other: Any?) = other is LedGrid && other.dotPx == dotPx && other.density == density &&
        other.lettering == lettering && other.shrink == shrink
    override fun hashCode() = 31 * (31 * (31 * dotPx + density.hashCode()) + lettering.hashCode()) + shrink.hashCode()

    companion object {
        const val EM = 10
        const val LINE = 12

        /** The size the boards were always read at; the dot is this divided by ten, in whole pixels. */
        const val TEXT_SP = 15f

        /** [small] in the phone's lettering: about seven eighths of a row's. */
        const val SMALL_SP = 13f

        /** The fewest dots across a board: under this, a time, a place, a platform and a status do not fit. */
        private const val LEAST_ACROSS = 150

        /** The dot for text of [textPx], on a board as wide as [widthPx]. */
        fun dotFor(textPx: Float, widthPx: Int = Int.MAX_VALUE): Int =
            (textPx / EM).roundToInt().coerceAtMost(widthPx / LEAST_ACROSS).coerceAtLeast(2)

        /**
         * [natural] made small enough that a board [boardPx] wide is at least
         * [across] dots wide: the dot to draw, and how much smaller it is.
         * Only ever smaller, and only when the board would not fit.
         */
        fun fitted(natural: Int, boardPx: Int, across: Int): Pair<Int, Float> {
            if (boardPx <= 0 || across <= 0) return natural to 1f
            val dot = minOf(natural, (boardPx / across).coerceAtLeast(2))
            return dot to dot.toFloat() / natural
        }
    }
}

/** The grid of the board being drawn; null outside one. */
internal val LocalLedGrid = compositionLocalOf<LedGrid?> { null }

/** The grid of the board being drawn, or the home board's own. */
@Composable
internal fun ledGrid(): LedGrid = LocalLedGrid.current ?: homeLedGrid(BoardText.DOTS)

@Composable
private fun homeLedGrid(lettering: BoardText, boardPx: Int = 0, across: Int = 0): LedGrid {
    val density = LocalDensity.current
    val window = LocalWindowInfo.current.containerSize.width
    return remember(density, window, lettering, boardPx, across) {
        with(density) {
            val natural = LedGrid.dotFor(LedGrid.TEXT_SP.sp.toPx(), if (window > 0) window else Int.MAX_VALUE)
            val (dot, shrink) = LedGrid.fitted(natural, boardPx, across)
            LedGrid(dot, density, lettering, shrink)
        }
    }
}

/** Sets every board inside it in one lettering, whatever the user has chosen: for samples. */
internal val LocalBoardText = compositionLocalOf<BoardText?> { null }

/** What the home boards are set in: the user's choice, else the served default. */
@Composable
internal fun boardText(): BoardText {
    val chosen by UserSettings.boardText.collectAsState()
    return LocalBoardText.current ?: chosen ?: BoardPolicyStore.current.text
}

/** A board: everything inside is set in its lettering, on its grid. */
@Composable
internal fun LedBoard(
    lettering: BoardText = BoardText.DOTS,
    /**
     * The board's own width and the fewest dots it needs across, for a board
     * with more columns than the screen-wide rule allows for (National Rail:
     * time, destination, platform, status). At large text sizes its lamps get
     * smaller instead of squeezing the destination to a few letters.
     */
    fitWidth: Dp = Dp.Unspecified,
    leastAcross: Int = 0,
    content: @Composable () -> Unit,
) {
    val boardPx = if (fitWidth == Dp.Unspecified) 0 else with(LocalDensity.current) { fitWidth.roundToPx() }
    val grid = homeLedGrid(lettering, boardPx, leastAcross)
    CompositionLocalProvider(LocalLedGrid provides grid, LocalTextStyle provides ledStyle(grid), content = content)
}

/** The board's text style on [grid]: no tracking, and a line exactly twelve dots high. */
@Composable
internal fun ledStyle(grid: LedGrid, bold: Boolean = false, small: Boolean = false): TextStyle = TextStyle(
    fontFamily = if (grid.classic) null else BoardFace,
    fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
    fontSize = if (small) grid.small else grid.text,
    lineHeight = grid.line,
    // The phone's own face takes its platform spacing; the lamp face is drawn to its grid.
    letterSpacing = if (grid.classic) (com.stationly.app.platform.systemFaceTracking ?: 0.sp) else 0.sp,
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Proportional, LineHeightStyle.Trim.None),
)

/** One line of a board's lettering. */
@Composable
internal fun LedText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = BoardAmber,
    bold: Boolean = false,
    align: TextAlign = TextAlign.Start,
    maxLines: Int = 1,
    overflow: TextOverflow = TextOverflow.Ellipsis,
    small: Boolean = false,
) {
    Text(
        text, modifier = modifier, color = color, style = ledStyle(ledGrid(), bold, small), textAlign = align,
        maxLines = maxLines, softWrap = maxLines > 1, overflow = overflow,
    )
}

/** How many dots wide a wording is, bold or not: what a column is sized by. */
@Composable
internal fun rememberLedMeasure(): (String, Boolean) -> Int {
    val grid = ledGrid()
    val measurer = rememberTextMeasurer(cacheSize = 32)
    val plain = ledStyle(grid)
    val bold = ledStyle(grid, bold = true)
    return remember(measurer, plain, bold, grid) {
        { words, heavy ->
            val px = measurer.measure(words, if (heavy) bold else plain, softWrap = false, maxLines = 1).size.width
            (px + grid.dotPx - 1) / grid.dotPx
        }
    }
}

/**
 * Only as wide as the whole dots that fit, so that what is set from the right
 * (a wait, a status) lands on the grid as what is set from the left does. The
 * odd pixels stay blank at the end, as wide as less than one dot.
 */
internal fun Modifier.wholeLeds(grid: LedGrid): Modifier = layout { measurable, constraints ->
    if (!constraints.hasBoundedWidth) {
        val p = measurable.measure(constraints)
        return@layout layout(p.width, p.height) { p.place(0, 0) }
    }
    val width = constraints.maxWidth / grid.dotPx * grid.dotPx
    val p = measurable.measure(constraints.copy(minWidth = constraints.minWidth.coerceAtMost(width), maxWidth = width))
    layout(constraints.constrainWidthTo(p.width), p.height) { p.place(0, 0) }
}

/** Centred to the nearest dot. */
internal fun Modifier.centredOnLeds(grid: LedGrid): Modifier = layout { measurable, constraints ->
    val p = measurable.measure(constraints.copy(minWidth = 0))
    val width = if (constraints.hasBoundedWidth) constraints.maxWidth else p.width
    layout(width, p.height) { p.place((width - p.width) / 2 / grid.dotPx * grid.dotPx, 0) }
}

private fun androidx.compose.ui.unit.Constraints.constrainWidthTo(width: Int) = width.coerceIn(minWidth, maxWidth)

/** An LED that is off: the colour of its lens, barely there. */
private val Unlit = Color(0x0EFFD980)

/** How much of its cell a lamp fills when off, a touch less than when lit ([LIT_RADIUS]). */
private const val UNLIT_RADIUS = 0.40f

/** Half of `LIT` in the typeface's builder: a lamp drawn by hand is a letter's lamp. */
internal const val LIT_RADIUS = 0.44f

/**
 * The lamps that are off, as a one-dot picture the GPU repeats: a row is one
 * draw however wide it is. (Drawn dot by dot, a phone-width row was some 800
 * draw calls, and that was the board's scroll jank.) It starts at the top left
 * of whatever it fills, which is where the text's own dots start.
 */
@Composable
internal fun rememberUnlitLeds(grid: LedGrid = ledGrid()): ShaderBrush {
    if (grid.classic) return rememberClassicDots()
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    return remember(grid, density) {
        val side = grid.dotPx.coerceAtLeast(1)
        val tile = ImageBitmap(side, side)
        CanvasDrawScope().draw(density, direction, Canvas(tile), Size(side.toFloat(), side.toFloat())) {
            drawCircle(Unlit, radius = side * UNLIT_RADIUS, center = Offset(side / 2f, side / 2f))
        }
        ShaderBrush(ImageShader(tile, TileMode.Repeated, TileMode.Repeated))
    }
}
