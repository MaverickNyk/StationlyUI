package com.stationly.mobile.widget

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Typeface
import android.graphics.Rect
import android.text.SpannableString
import android.text.Spanned
import android.text.style.StrikethroughSpan
import android.text.style.StyleSpan
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import androidx.compose.ui.graphics.asAndroidBitmap
import com.stationly.app.ui.summary.components.RailOperatorLogos
import com.stationly.app.ui.util.RailCopy
import com.stationly.core.model.RailStatus
import com.stationly.core.model.UserSelection
import com.stationly.core.model.user.PlatformNav
import com.stationly.core.repository.RailStation
import com.stationly.core.repository.UserSettings
import com.stationly.core.util.BoardFallbackState
import com.stationly.core.util.MultiLineBoardProcessor.Row
import com.stationly.core.util.RailColumns
import com.stationly.core.util.RailOneLine
import com.stationly.core.util.RailOperators
import com.stationly.core.util.PlatformPages
import com.stationly.core.util.RailPageOrder
import com.stationly.core.util.RailPages
import com.stationly.core.util.RailQuiet
import com.stationly.core.util.RailRow
import com.stationly.mobile.R
import kotlinx.coroutines.runBlocking

/**
 * A National Rail station as its widget draws it.
 *
 * Rail shares the widget's frame with every other board (the station row, the
 * arrows, the flipper, the footer) and none of the TfL pipeline behind it: no
 * platform blocks, no countdowns, no "Good Service". Its rules are core's
 * RailBoard, its pages [RailPages]', its words [RailCopy]'s and
 * [RailOneLine]'s, all shared with the app; this only reads the station from
 * storage and hands the widget the rows.
 */
data class WidgetRail(
    /** Pages or one list, as the widget's setting asks. Empty when there is nothing to show. */
    val boardRows: List<Row>,
    /** What the station itself says (Darwin NRCC messages). */
    val messages: List<String>,
    /** The data is too old for a train to claim a status. */
    val stale: Boolean,
    /** Why there is nothing to show, where the reason is the station's own ([RailCopy.empty]). */
    val empty: BoardFallbackState?,
    /** When the backend last answered for this station; null means never. */
    val syncedAtMs: Long?,
    /** National Rail switched off (RailStation.paused): the footer says "Paused", the strip nothing. */
    val paused: Boolean = false,
) {
    /**
     * What scrolls under [page]; see [RailCopy.strip]. Nothing to say of an
     * empty board: its message does. The NRE credit rides it whenever the
     * board holds their data. [shared]: one line for pages that turn by
     * themselves, about the whole station, so it names where its train goes.
     */
    fun strip(page: List<Row>, shared: Boolean = false): RailCopy.Strip =
        if (paused) RailCopy.Strip("", warns = false)
        else RailCopy.strip(page, messages, stale = stale && boardRows.isNotEmpty(), credit = syncedAtMs != null, named = shared)

    companion object {
        /**
         * This station from storage. Both the render and the arrows call it, so
         * the pages a tap steps through are the pages drawn.
         *
         * `runBlocking` for the reason the render gives where it reads a board's
         * settings: both reads are plain file reads behind a `suspend`.
         */
        fun load(boards: List<UserSelection>, nav: PlatformNav, nowMs: Long, strings: Map<String, String> = emptyMap()): WidgetRail {
            runBlocking {
                UserSettings.ensureLoaded()
                RailOperatorLogos.loadHeld()
            }
            // The widget's rules: a status stands for BoardPolicy.railWidgetStatusMaxAgeMs.
            val station = RailStation.of(boards, com.stationly.core.config.BoardPolicyStore.current.forWidget())
                ?: return of(emptyList(), emptyList(), nav)
            val stationId = boards.firstOrNull()?.groupingId.orEmpty()
            return of(
                station.rows(nowMs), station.picked, nav,
                messages = station.messages, stale = station.isStale(nowMs), syncedAtMs = station.syncedAtMs,
                quiet = station.quiet(nowMs, strings), empty = RailCopy.empty(station, nowMs, strings),
                paused = station.paused,
                order = { keys -> runBlocking { RailPageOrder.kept(stationId, keys) } },
            )
        }

        /** [load] without the storage, for the tests. */
        fun of(
            rows: List<RailRow>, picked: List<String>, nav: PlatformNav,
            messages: List<String> = emptyList(), stale: Boolean = false, syncedAtMs: Long? = null,
            quiet: RailQuiet? = null, empty: BoardFallbackState? = null, paused: Boolean = false,
            /** The pages' keys, busiest first, in the order the station keeps ([RailPageOrder]). */
            order: (List<String>) -> List<String> = { it },
        ): WidgetRail {
            val shown = RailOperators.picked(rows, picked)
            return WidgetRail(
                boardRows = if (nav == PlatformNav.STEP) inOrder(RailPages.paged(shown, quiet = quiet), order) else RailPages.listed(shown, quiet),
                messages = messages, stale = stale, syncedAtMs = syncedAtMs, empty = empty, paused = paused,
            )
        }

        /**
         * [rows] with their pages in the station's kept order, so a page keeps
         * its place while the busiest company changes. The turning flipper
         * turns by position, and the arrows step through the same order.
         */
        private fun inOrder(rows: List<Row>, order: (List<String>) -> List<String>): List<Row> {
            val pages = PlatformPages.split(rows)
            if (pages.size < 2) return rows
            return RailPages.inOrderSeen(pages, order(pages.map(PlatformPages::key))).flatten()
        }

        /**
         * How many trains a page holds: as many as fit and still stand clear of
         * each other, three at the least.
         *
         * Not the TfL rule (three a platform at every size). A platform is a
         * queue, and three deep is enough of it; a rail page is the whole list,
         * so a taller widget shows more of it instead of three very tall rows.
         *
         * @param pager the heading is the bar between the arrows; false when it
         *   is a row above the trains (a station with one page).
         */
        fun trainsPerPage(heightDp: Int, size: WidgetSize, fontScale: Float, pager: Boolean): Int {
            val least = DepartureWidgetProvider.ROWS_PER_PLATFORM
            val line = size.row * fontScale * BoardProportions.LINE
            return (RailPages.MOST_TRAINS downTo least + 1).firstOrNull { rows ->
                val heights = BoardProportions.solve(
                    heightDp, size, fontScale, rows, headers = if (pager) 0 else 1, pager = pager, status = true,
                )
                heights != null && heights.rowDp >= line * ROW_AIR
            } ?: least
        }

        /** [boardRows]: every page's, so that the columns stand still as the arrows turn them. */
        fun columns(context: Context, widthDp: Int, rowSp: Float, boardRows: List<Row>): RailColumns =
            RailColumns.of(widthDp - EDGES_DP, rowSp, boardRows.mapNotNull { (it as? Row.Departure)?.rail }) { text, sp, bold ->
                WidgetText.widthDp(context, text, sp, bold)
            }

        /** The row's side insets, and a launcher's reported width running a little over what it draws. */
        private const val EDGES_DP = 2 * 12f + 12f

        /** The widest a wordmark is drawn in the bar. */
        const val MARK_MAX_DP = 110f

        /** A row's height against its text before another train is worth squeezing in. */
        private const val ROW_AIR = 1.08f

        /**
         * A company's wordmark in the board's amber, its letters the size of a
         * title of [titleSp] (RailLogoArt.heightFor), in the bar between the arrows; null where the app shows the name instead (no logo yet, or
         * one that does not read this small: RailLogoArt.onBoard).
         *
         * Scaled and tinted here, not by the launcher: the picture that crosses
         * to it is then the size it is drawn at, and looks the same on Android 8.
         */
        fun mark(context: Context, code: String?, titleSp: Float, maxWidthDp: Float): Bitmap? {
            val art = RailOperatorLogos.logos.value[code ?: return null]?.takeIf { it.onBoard } ?: return null
            val density = context.resources.displayMetrics.density
            return runCatching {
                val src = art.board.asAndroidBitmap()
                val titlePx = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, titleSp, context.resources.displayMetrics)
                val scale = minOf(art.heightFor(titlePx) / src.height, maxWidthDp * density / src.width)
                if (scale <= 0f) return null
                val w = Math.round(src.width * scale).coerceAtLeast(1)
                val h = Math.round(src.height * scale).coerceAtLeast(1)
                // Halved until close, so thin lettering keeps its weight.
                var step = src
                while (step.width > w * 2) step = Bitmap.createScaledBitmap(step, step.width / 2, (step.height / 2).coerceAtLeast(1), true)
                Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { out ->
                    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                        colorFilter = PorterDuffColorFilter(context.getColor(R.color.tfl_amber), PorterDuff.Mode.SRC_IN)
                    }
                    Canvas(out).drawBitmap(step, null, Rect(0, 0, w, h), paint)
                }
            }.getOrNull()
        }
    }
}

/** Draws one rail departure as a single line. */
internal object WidgetRailRow {

    /**
     * @param fill the row sits in a container that stretches its rows; false for
     *   the scrolling list, whose items cannot take weight.
     */
    fun views(context: Context, row: RailRow, rowSp: Float, columns: RailColumns, fill: Boolean): RemoteViews {
        val sp = TypedValue.COMPLEX_UNIT_SP
        val statusSp = rowSp * RailColumns.STATUS_SCALE
        val density = context.resources.displayMetrics.density
        fun px(dp: Float) = Math.round(dp * density)
        val amber = context.getColor(R.color.tfl_amber)
        val dim = context.getColor(R.color.tfl_amber_dim)
        val cancelled = row.status == RailStatus.CANCELLED
        val ink = if (cancelled) dim else amber
        val late = RailOneLine.isLate(row)
        val note = columns.note(row)
        val inColumns = columns.inColumns(row)

        return RemoteViews(context.packageName, if (fill) R.layout.widget_rail_row_fill else R.layout.widget_rail_row).apply {
            setTextViewTextSize(R.id.rail_time, sp, rowSp)
            setTextViewTextSize(R.id.destination_text, sp, rowSp)
            setTextViewTextSize(R.id.rail_platform, sp, rowSp)
            setTextViewTextSize(R.id.eta_text, sp, statusSp)

            // Minimum widths, not fixed ones: the columns line up, and a wider
            // font than was measured still gets the room it needs.
            setInt(R.id.rail_time, "setMinWidth", px(columns.timeDp))
            setInt(R.id.rail_platform, "setMinWidth", px(columns.platformDp))
            setInt(R.id.eta_text, "setMinWidth", if (inColumns) px(columns.statusDp) else 0)
            // No platform yet, no column: its destination runs on (RailColumns.inColumns).
            setViewVisibility(R.id.rail_platform, if (inColumns) View.VISIBLE else View.GONE)
            setViewVisibility(R.id.eta_text, if (note.isEmpty()) View.GONE else View.VISIBLE)

            setTextViewText(R.id.rail_time, styled(row.scheduled, strike = cancelled))
            setTextViewText(
                R.id.destination_text,
                columns.destination(row, rowSp) { text, size, bold -> WidgetText.widthDp(context, text, size, bold) },
            )
            setTextViewText(R.id.rail_platform, RailOneLine.platform(row))
            // Said quietly when all is well, so the eye lands on the trains
            // that are not on time (as the home board).
            setTextViewText(R.id.eta_text, styled(note, bold = cancelled || late))

            setTextColor(R.id.rail_time, ink)
            setTextColor(R.id.destination_text, ink)
            setTextColor(R.id.rail_platform, ink)
            setTextColor(
                R.id.eta_text,
                when {
                    cancelled -> context.getColor(R.color.rail_cancelled)
                    late || note != row.statusLabel -> amber
                    else -> dim
                },
            )
            setContentDescription(R.id.departure_row_root, RailOneLine.spoken(row))
            // Tapping a train opens the app: see the template on `rows_list`.
            setOnClickFillInIntent(R.id.departure_row_root, Intent())
        }
    }

    private fun styled(text: String, bold: Boolean = false, strike: Boolean = false): CharSequence {
        if (text.isEmpty() || (!bold && !strike)) return text
        return SpannableString(text).apply {
            if (bold) setSpan(StyleSpan(Typeface.BOLD), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            if (strike) setSpan(StrikethroughSpan(), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }
}
