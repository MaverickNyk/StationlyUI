package com.stationly.app.ui.dream

import com.stationly.app.platform.DreamPrefsBackend
import com.stationly.app.ui.dream.designer.DreamSetup
import com.stationly.core.model.user.PlatformNav

/**
 * Style of clock the user picked for the dream screen. Stored as a string
 * so it survives across app updates. Port of Android `dream/DreamSettings.kt`.
 */
enum class ClockStyle(val storedAs: String, val displayName: String) {
    DIGITAL("digital", "Digital"),
    ANALOG ("analog",  "Analog");

    companion object {
        // Anyone who had the legacy "none" setting (now removed) gracefully
        // falls back to the digital clock — we always want some clock visible.
        fun fromStored(value: String?): ClockStyle =
            entries.firstOrNull { it.storedAs == value } ?: DIGITAL
    }
}

/**
 * User's theme preference for the dream's canvas + text-on-canvas. The
 * departure board card always renders in its dot-matrix dark style — this
 * only affects what sits around it.
 *
 *   SYSTEM — follow the app's current dark-mode setting (default)
 *   LIGHT  — force light canvas / dark text on canvas
 *   DARK   — force dark canvas / light text on canvas
 *
 * Order in this enum drives the order of the picker tiles — SYSTEM first.
 */
enum class DreamTheme(val storedAs: String, val displayName: String) {
    SYSTEM ("system", "System"),
    LIGHT  ("light",  "Light"),
    DARK   ("dark",   "Dark");

    companion object {
        fun fromStored(value: String?): DreamTheme =
            entries.firstOrNull { it.storedAs == value } ?: SYSTEM
    }
}

/**
 * Which overall layout the dream uses.
 *   CLOCK_AND_BOARD  — clock cluster + departure board side-by-side (or
 *                      stacked in portrait). Default.
 *   FULLSCREEN_BOARD — only the departure board, scaled to fill the screen.
 */
enum class DreamLayout(val storedAs: String, val displayName: String, val description: String) {
    CLOCK_AND_BOARD(
        storedAs    = "clock_and_board",
        displayName = "Clock + Board",
        description = "Big clock with departure board alongside"
    ),
    FULLSCREEN_BOARD(
        storedAs    = "fullscreen_board",
        displayName = "Fullscreen Board",
        description = "Just the departure board, filling the screen"
    );

    companion object {
        fun fromStored(value: String?): DreamLayout =
            entries.firstOrNull { it.storedAs == value } ?: CLOCK_AND_BOARD
    }
}

/**
 * Read/write helper for everything the user can configure on the dream.
 * Backed by [DreamPrefsBackend] — on iOS that's the app-group NSUserDefaults
 * suite, which (like Android's separate "StationlyDreamPrefs" file) survives
 * the logout-time `clearAll()` of the main app prefs.
 */
object DreamSettings {
    private const val KEY_LAYOUT      = "layout"
    private const val KEY_THEME      = "theme"
    private const val KEY_CLOCK_STYLE = "clock_style"
    private const val KEY_PLATFORM_NAV = "platform_nav"
    private const val KEY_STATION_ID  = "station_id"  // optional override
    private const val KEY_SETUP       = "setup_v1"    // the designer's setup, JSON
    private const val KEY_PREVIEW_TURN = "preview_turn" // + ":phone" or ":large"

    /**
     * The account these settings belong to, or null when signed out.
     *
     * ## Why namespacing matters here
     * This store deliberately SURVIVES the logout-time `clearAll()` — that is
     * the whole point of it, so a user's screensaver arrangement is still there
     * when they sign back in. Unscoped, that same durability means the NEXT
     * person to sign in on the device inherits it: their dream opens on a
     * stranger's layout, theme, clock style and pinned station.
     *
     * It only shows up on a device that has had two accounts signed in, which is
     * exactly the case nobody tests, and it looks like a rendering bug rather
     * than a storage one.
     *
     * ## Why a bound scope rather than reading the uid here
     * Every accessor below is SYNCHRONOUS — the dream host reads them on a
     * background thread with no coroutine and no dependency on the network
     * stack. `SessionStore.uid()` is suspend because storage is async on iOS. So
     * the session boundary pushes the scope in rather than each read pulling it.
     *
     * `@Volatile` because the two sides are on different threads: `bindAccount`
     * is called from a coroutine at the session boundary, and every accessor
     * below is read synchronously by the dream host on its own thread. Without
     * it a reader can hold a stale scope and answer from the WRONG account's
     * keys — briefly, silently, and only on a device that has had two people
     * signed in, which is the case nobody tests.
     */
    @kotlin.concurrent.Volatile
    private var accountScope: String? = null

    /**
     * Point the store at an account. Called at every session boundary — login,
     * logout, account switch — by `UserStateSync`.
     *
     * Passing null falls back to the unscoped keys, which is also where every
     * value written before P3 already lives. So an existing user's arrangement
     * survives the upgrade instead of resetting once on the way through.
     */
    fun bindAccount(uid: String?) {
        accountScope = uid?.takeIf { it.isNotBlank() }
    }

    private fun key(base: String): String = accountScope?.let { "$base:$it" } ?: base

    /**
     * An account that has never set this inherits whatever the DEVICE was set to.
     *
     * The scoped key is the answer whenever there is one. When there is not —
     * because this account has never opened the screensaver settings — the
     * unscoped value is read instead, and that is where two different histories
     * live: anything written before P3 scoped these keys, and on Android
     * everything v1 ever wrote, because v1 had no notion of an account here at
     * all.
     *
     * Without this, an Android user who upgrades and is signed in finds their
     * screensaver reset to defaults — a small loss on a surface nobody opens
     * deliberately, so nobody would report it and nobody could explain it.
     *
     * Read-only. A later write goes to the scoped key and takes over from then
     * on, so the device-wide value is a starting point rather than something
     * two accounts share.
     */
    private fun read(base: String): String? =
        DreamPrefsBackend.get(key(base)) ?: accountScope?.let { DreamPrefsBackend.get(base) }

    /**
     * Notification that a setting changed. **Nothing subscribes to it today.**
     *
     * ## What this comment used to claim, and why it was wrong
     * It said the hook was "called after every SYNCED write, so the change
     * reaches the backend", and that "`UserStateSync` sets it at startup,
     * alongside the equivalent hook on `UserSettings`". None of that is true:
     * `UserStateSync.start()` is `= Unit`, there is no `onChanged` on
     * `UserSettings`, and there is no preferences endpoint to reach —
     * `syncProfile`, `syncStations`, `syncBoards`, `getUserProfile`, `logOut`,
     * `deleteAccount` and the two FCM calls are the entire user-sync surface.
     *
     * Screensaver settings are device-local and go nowhere. See
     * `USER_STATE_AND_ACTIVITY.md` §2b, which now states that plainly, and the
     * 2026-08-15 audit for the decision to keep it that way.
     *
     * The hook is left in place because it is the correct seam if that is ever
     * revisited — a callback rather than a direct call, because the sync layer
     * needs an API client and this object is read by the dream host on a
     * background thread with no dependency on the network stack. Delete it
     * rather than let it accumulate more false documentation if the answer
     * stays no.
     *
     * [applyingRemote] suppression is likewise pre-wiring: adopting a setting
     * pushed from elsewhere must not push it straight back. Today its only live
     * use is `UserStateSync.clearDreamSettings`, which resets the four keys at
     * logout without treating the reset as a user edit.
     */
    var onChanged: (() -> Unit)? = null

    private var applyingRemote = false

    /**
     * Every write goes through here.
     *
     * One funnel rather than a notify at each setter, because the failure mode
     * of the alternative is invisible: a setting added later writes the value,
     * the screen shows it, and nothing downstream ever hears about it. Adding a
     * setting here cannot forget to notify.
     *
     * ("Every SYNCED write" is what this said, and nothing here is synced — see
     * [onChanged].)
     */
    private fun write(key: String, value: String?) {
        DreamPrefsBackend.set(key, value)
        if (!applyingRemote) onChanged?.invoke()
    }

    /**
     * Apply a change that is NOT a user edit, without notifying [onChanged].
     *
     * Its one live caller is `UserStateSync.clearDreamSettings`, which resets
     * these four keys at logout — a teardown, not something the user did.
     *
     * (This used to cite `UserSettings.applyRemotePreferences` as precedent for
     * suppressing a cloud-originated echo. No such function exists, and nothing
     * arrives from the cloud — see [onChanged]. The suppression is still the
     * right shape for that seam if preferences are ever synced, which is why it
     * stays.)
     */
    fun applyRemote(block: () -> Unit) {
        applyingRemote = true
        try { block() } finally { applyingRemote = false }
    }

    fun getLayout(): DreamLayout = DreamLayout.fromStored(read(KEY_LAYOUT))
    /**
     * The old screen's layout. It also forgets any designer setup, so a choice
     * made with the designer off is still the user's latest one when it comes
     * back on (getSetup falls back to these keys).
     */
    fun setLayout(layout: DreamLayout) {
        write(key(KEY_LAYOUT), layout.storedAs)
        clearSetup()
    }

    fun getTheme(): DreamTheme = DreamTheme.fromStored(read(KEY_THEME))
    fun setTheme(theme: DreamTheme) = write(key(KEY_THEME), theme.storedAs)

    fun getClockStyle(): ClockStyle = ClockStyle.fromStored(read(KEY_CLOCK_STYLE))
    fun setClockStyle(style: ClockStyle) = write(key(KEY_CLOCK_STYLE), style.storedAs)

    /**
     * How the dream reaches platforms that do not fit on one screen.
     *
     * Device-local, beside the layout and the theme, rather than on the board:
     * the same station is read from a phone on a bedside table and from a
     * tablet on a desk, and how far away the reader is sitting is a fact about
     * the DEVICE. The widget's copy of this question lives on the board because
     * a widget is a fixed box whose size the station's own settings can speak
     * to.
     *
     * Stored by NAME and read through the enum's own fallback, so a value this
     * build has never heard of degrades to scrolling rather than throwing.
     */
    fun getPlatformNav(): PlatformNav =
        PlatformNav.entries.firstOrNull { it.name == read(KEY_PLATFORM_NAV) } ?: PlatformNav.SCROLL

    fun setPlatformNav(nav: PlatformNav) = write(key(KEY_PLATFORM_NAV), nav.name)

    /**
     * Optional override telling the dream WHICH of the user's saved stations
     * to display. Null → use the first selection on the home screen.
     */
    fun getStationId(): String? = read(KEY_STATION_ID)?.ifBlank { null }
    /** The old screen's station; forgets any designer setup, as [setLayout] does. */
    fun setStationId(stationId: String?) {
        // Auto (null) is blanked, not removed, when signed in: see [setSetup].
        write(key(KEY_STATION_ID), stationId ?: if (accountScope != null) "" else null)
        clearSetup()
    }

    /**
     * The way round the designer shows its preview, if the user has turned it,
     * per [sizeKey] ("phone" or "large"); null until then, when the designer
     * picks a sensible way round for the device.
     */
    fun getPreviewTurn(sizeKey: String): String? = read("$KEY_PREVIEW_TURN:$sizeKey")
    fun setPreviewTurn(sizeKey: String, turn: String) = write(key("$KEY_PREVIEW_TURN:$sizeKey"), turn)

    /**
     * Forget the preview's way round, for both sizes. Logout and account
     * deletion: it is the signed-in person's preference like everything else
     * here. Signed in it is set empty, not removed, so [read] does not fall
     * back to a device-wide value (as [clearSetup]).
     */
    fun clearPreviewTurns() {
        for (size in PREVIEW_TURN_SIZES) {
            write(key("$KEY_PREVIEW_TURN:$size"), if (accountScope != null) "" else null)
        }
    }

    private val PREVIEW_TURN_SIZES = listOf("phone", "large")

    /**
     * The screensaver's setup: layout, what each space shows, distance.
     * Plan: docs/SCREENSAVER_DESIGNER_PLAN.md §12.
     *
     * Until one is saved, it is the setup the old keys describe, so an upgrade
     * shows exactly what the user had ([DreamSetup.fromLegacy]). A broken value
     * reads the same way rather than throwing.
     */
    fun getSetup(): DreamSetup =
        DreamSetup.fromJson(read(KEY_SETUP)?.ifBlank { null }) ?: DreamSetup.fromLegacy(getLayout(), getStationId())

    /**
     * Forget the designer setup. Signed in, removing the account's own key
     * would let [read] fall back to the device-wide one (a setup saved while
     * signed out), so it is set empty instead, which reads as "none" (code
     * review, 2026-12-07).
     */
    private fun clearSetup() = write(key(KEY_SETUP), if (accountScope != null) "" else null)

    /**
     * Save a setup, and keep the old keys in step with it.
     *
     * The old keys are still written (for one version, §12.3) so going back to
     * an app that only knows them shows the nearest thing it can: Fullscreen
     * Board for one board, Clock + Board otherwise, at the first station shown.
     *
     * Null clears it, which is what logout does: the old keys then describe the
     * screensaver again.
     *
     * [legacyStationId] is what the old station key gets: a stop's own code,
     * which every older app (and the old screensaver) matches on. The setup
     * itself holds the hub; the caller, which has the user's boards, turns it
     * into that hub's first stop.
     */
    fun setSetup(setup: DreamSetup?, legacyStationId: String? = setup?.normalised()?.legacyStationId()) {
        if (setup == null) {
            clearSetup()
            return
        }
        val clean = setup.normalised()
        write(key(KEY_LAYOUT), clean.legacyLayout().storedAs)
        // Auto (null) is written empty when signed in, not removed: removing
        // the account's key lets [read] fall back to a device-wide station
        // saved while signed out, and the old screensaver would open on it
        // (final PR #111 review; the same trap as [clearSetup]).
        write(key(KEY_STATION_ID), legacyStationId ?: if (accountScope != null) "" else null)
        write(key(KEY_SETUP), clean.toJson())
    }

    // `hasEverStarted()` / `markStarted()` and their `ever_started` key were
    // removed on 2026-08-23 along with the home "Set as Screensaver" promo,
    // which was their only reader and writer. They tracked one thing — has this
    // device ever run the dream — purely so the promo could retire itself.
    //
    // Nothing records that fact now. If it is wanted, it belongs in the activity
    // trail beside `settings.dream_changed`, not in a preferences store: the
    // trail is where "what do people actually use" is answered, and it already
    // crosses devices and reaches the backend. A boolean here could only ever
    // answer it for one phone.
}
