package com.stationly.mobile.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import com.stationly.core.model.user.BoardPin
import com.stationly.core.model.user.PlatformNav

/**
 * How a widget gets to the departures that do not fit on it: the three choices
 * its settings offer.
 *
 * One choice for the user, two facts for the drawing: whether the board is cut
 * into pages ([nav]), and whether the pages also turn without being asked.
 */
enum class WidgetPaging(val nav: PlatformNav, val turnsItself: Boolean) {
    /** Pages that turn by themselves, as the screensaver's do. The arrows still work. */
    ITSELF(PlatformNav.STEP, true),

    /** Pages that wait for an arrow to be pressed. */
    ARROWS(PlatformNav.STEP, false),

    /** Everything in one list, to be scrolled. */
    LIST(PlatformNav.SCROLL, false),
}

/**
 * How one widget looks, owned by that widget.
 *
 * ## What this replaces
 * The configure screen used to write through `UserSettings.update(groupingId)`
 * — the same `BoardConfig` the station's settings screen edits and the home
 * screen renders from. So changing a widget silently changed the card inside
 * the app, and the two could never be set differently even though they are
 * different shapes answering different questions: a card sits in a scrolling
 * page, a widget sits in a fixed cell on somebody's home screen.
 *
 * The owner's rule, 2026-09-12: widget settings are the widget's alone.
 *
 * ## Two settings, and the one that is deliberately absent
 * [WidgetPaging] and [BoardPin]. There is no depth: a control that changes the
 * HEIGHT of a home-screen widget is a control for moving everything around it,
 * and stepping between a two-train platform and a three-train one made that
 * visible. The widget is always three per platform, padded — see
 * `PlatformPages.bodyPadded`.
 *
 * ## Keyed per widget
 * Two widgets showing one station are two things somebody placed for two
 * reasons, and one must not re-point the other. The binding and the page index
 * key the same way, and all three live in the same prefs file, because all
 * three answer "what is this widget doing".
 *
 * ## Why the pin is a string and not JSON
 * It is two fields that will never be three: `BoardPin` is a kind and an id,
 * and the kind is a closed enum. A serializer would pull kotlinx.serialization
 * into a class the widget renderer touches on every draw for no gain, and a
 * malformed blob would need a policy this does not.
 */
object WidgetSettings {

    /** `wpin_<appWidgetId>` — the pin, `KIND|id`, or absent. */
    internal fun pinKeyFor(appWidgetId: Int) = "wpin_$appWidgetId"

    /** `wnav_<appWidgetId>` — [PlatformNav] by name, or absent. */
    internal fun navKeyFor(appWidgetId: Int) = "wnav_$appWidgetId"

    /** `wturn_<appWidgetId>` — "1" when the pages turn by themselves, "0" when not, or absent. */
    internal fun turnKeyFor(appWidgetId: Int) = "wturn_$appWidgetId"

    private const val SEP = '|'

    private fun prefs(context: Context) =
        context.getSharedPreferences(WidgetBindingStore.PREFS, Context.MODE_PRIVATE)

    // ── the pure halves, which is where the decisions are ───────────────────

    /**
     * Absent, blank or unrecognised all mean SCROLL.
     *
     * Scrolling is what every widget did before this setting existed, so an
     * absent value has to keep meaning "behave as it already does" — and a
     * value written by a future build with a third mode must degrade rather
     * than throw.
     *
     * Except on a National Rail station, where it means pages (owner,
     * 2026-12-15): its page names the train company, which a rail row on a
     * widget has no room to say.
     */
    fun navFrom(stored: String?, rail: Boolean = false): PlatformNav =
        PlatformNav.entries.firstOrNull { it.name == stored } ?: defaultNav(rail)

    /** What a widget starts on: every platform in one list, or a rail station's pages. */
    fun defaultNav(rail: Boolean): PlatformNav = if (rail) PlatformNav.STEP else PlatformNav.SCROLL

    /** What a widget starts on, as its settings name it. */
    fun defaultPaging(rail: Boolean): WidgetPaging = pagingFrom(null, null, rail)

    /**
     * Pages turn by themselves unless somebody has said otherwise (owner,
     * 2026-12-21).
     *
     * The one that has: a TfL widget holding "pages" and nothing about turning
     * was set to its arrows by hand, in a version where arrows were all a page
     * had. An update does not set somebody's home screen moving, so it stays on
     * arrows until they choose. No National Rail widget is that old.
     */
    fun pagingFrom(storedNav: String?, storedTurn: String?, rail: Boolean): WidgetPaging = when {
        navFrom(storedNav, rail) == PlatformNav.SCROLL -> WidgetPaging.LIST
        storedTurn == "0" || (storedTurn == null && !rail) -> WidgetPaging.ARROWS
        else -> WidgetPaging.ITSELF
    }

    /**
     * `KIND|id`, split on the FIRST separator only.
     *
     * A platform id is whatever TfL prints on the sign, and "Platform 9
     * (Eastbound)" is the ordinary case rather than the awkward one. Splitting
     * on every separator would truncate any id that happened to contain it.
     */
    fun pinFrom(stored: String?): BoardPin? {
        val raw = stored?.takeIf { it.isNotBlank() } ?: return null
        val cut = raw.indexOf(SEP)
        if (cut <= 0 || cut == raw.lastIndex) return null
        val kind = BoardPin.Kind.entries.firstOrNull { it.name == raw.substring(0, cut) }
            ?: return null
        return BoardPin(kind, raw.substring(cut + 1))
    }

    /** Blank for "no pin", so clearing writes nothing a reader has to decode. */
    fun pinToStored(pin: BoardPin?): String =
        pin?.let { "${it.kind.name}$SEP${it.id}" } ?: ""

    // ── the store ───────────────────────────────────────────────────────────

    fun pinOf(context: Context, appWidgetId: Int): BoardPin? =
        pinFrom(prefs(context).getString(pinKeyFor(appWidgetId), null))

    fun pagingOf(context: Context, appWidgetId: Int, rail: Boolean): WidgetPaging = prefs(context).let {
        pagingFrom(it.getString(navKeyFor(appWidgetId), null), it.getString(turnKeyFor(appWidgetId), null), rail)
    }

    fun setPaging(context: Context, appWidgetId: Int, paging: WidgetPaging) {
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return
        prefs(context).edit()
            .putString(navKeyFor(appWidgetId), paging.nav.name)
            .putString(turnKeyFor(appWidgetId), if (paging.turnsItself) "1" else "0")
            .apply()
    }

    fun setPin(context: Context, appWidgetId: Int, pin: BoardPin?) {
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return
        prefs(context).edit().putString(pinKeyFor(appWidgetId), pinToStored(pin)).apply()
    }

    /**
     * Forget a widget's settings, beside the binding and the page they belong
     * with. Called from `onDeleted`.
     */
    fun forget(context: Context, appWidgetIds: IntArray) {
        if (appWidgetIds.isEmpty()) return
        prefs(context).edit().apply {
            appWidgetIds.forEach { remove(pinKeyFor(it)); remove(navKeyFor(it)); remove(turnKeyFor(it)) }
        }.apply()
    }

    /**
     * Point a widget at another station and its pin stops meaning anything —
     * "Platform 9" is a sentence about the station it used to show. The paging
     * is about the WIDGET rather than the station, so it stays, unless
     * [toOtherKind]: moving between a TfL and a National Rail station takes the
     * new kind's default, because the two start on different ones.
     */
    fun resetForRebind(context: Context, appWidgetId: Int, toOtherKind: Boolean = false) {
        setPin(context, appWidgetId, null)
        if (toOtherKind && appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
            prefs(context).edit().remove(navKeyFor(appWidgetId)).remove(turnKeyFor(appWidgetId)).apply()
        }
    }
}
