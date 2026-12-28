package com.stationly.core.config

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.datetime.Clock

/**
 * Whether a feature is on for this app: `flag.<key>` in home-config.
 *
 * Fails closed. Absent, unread or anything but "true" is off, so an app that has
 * never heard from the backend runs without the feature. The backend decides per
 * platform, and per account for a feature tried on some people first:
 * `stationly-backend/docs/FEATURE_FLAGS.md`.
 */
object FeatureFlags {

    const val STATION_STATUS = "stationStatus.show"

    /** The screensaver designer: many layouts, several stations, your own layout. docs/SCREENSAVER_DESIGNER_PLAN.md */
    const val DREAM_DESIGNER = "dream.designer"

    /**
     * The National Rail master switch (backend `railSwitch.ts`, docs/NATIONAL_RAIL.md).
     * Off: every rail board, on home, widget and screensaver, says live train
     * times are paused, and none is fetched. Saved rail stations are kept.
     * The backend sends it off whenever the server is off too.
     */
    const val NATIONAL_RAIL = "nationalRail.enabled"

    /** The "New on Stationly: National Rail" banner on home and the mode step (backend RailBannerService). Also needs [NATIONAL_RAIL]. */
    const val RAIL_BANNER = "nationalRail.banner"

    /**
     * Station settings' "Time to get here" for a rail station, and the trains it
     * leaves off on home, widget and screensaver (owner, 2026-12-22: behind a
     * flag). Off: the setting is hidden and no train is left off for it. A time
     * someone saved is kept, and applies again when the flag is back on.
     */
    const val RAIL_WALK_TIME = "nationalRail.walkTime"

    private val _on = MutableStateFlow<Set<String>>(emptySet())

    /** The keys that are on, for a surface that must redraw when one changes. */
    val on: StateFlow<Set<String>> = _on.asStateFlow()

    fun isOn(key: String): Boolean = key in _on.value

    /**
     * The account signed in on this phone, set by the app at start
     * (`App.kt`). Null means nobody, or not known in this process (a widget
     * redrawn with no screen open), and then an answer is taken as it is.
     */
    var signedInUid: () -> String? = { null }

    // ── Flags on for this account before everyone (backend `users`) ──
    //
    // The backend works the flags out for the account whose token came with
    // the request, and says so: `flag._for` (who) and `flag._user` (which are
    // on only for them). A signed-in phone whose token did not arrive gets an
    // answer for nobody, which would switch those features off until the next
    // fetch: rail stations paused, the tile gone. So, for up to [CARRY_MS],
    // they are kept for the same account. Only those: everyone's values always
    // apply at once, and so does the kill switch. A flag whose server side is
    // off is off for every account (`flag._off`, backend homeConfigKeys), so it
    // is never kept (code review, 2026-12-25).
    //
    // One value, swapped whole, so two refreshes on different threads can never
    // leave one account's flags paired with another's time (PR #126 review).
    private data class Carried(val uid: String, val flags: Set<String>, val atMs: Long)
    @kotlin.concurrent.Volatile
    private var carried: Carried? = null

    /** Adopt a served config. Called by [SduiConfig] only. */
    fun refresh(strings: Map<String, String>, nowMs: Long = Clock.System.now().toEpochMilliseconds()) {
        val served = strings
            .filter { (k, v) -> k.startsWith(PREFIX) && !k.startsWith(META) && v == "true" }
            .keys.map { it.removePrefix(PREFIX) }.toSet()
        val forUid = strings[FOR]?.takeIf { it.isNotBlank() }
        val userOnly = strings[USER].orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        // Absent from an older backend's answer: nothing is known to be off then.
        val serverOff = strings[OFF].orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        val me = runCatching { signedInUid() }.getOrNull()?.takeIf { it.isNotBlank() }
        // An answer with no flags at all is from a backend from before flags
        // (a rollback): nothing it says about the account, so nothing is kept
        // for it either (PR #126 review).
        val knowsFlags = strings.keys.any { it.startsWith(PREFIX) }
        val kept = carried
        _on.value = when {
            // Worked out for another account: a cached answer from before a
            // sign-in change. Its own flags are not this account's.
            forUid != null && me != null && forUid != me -> served - userOnly
            forUid != null -> {
                carried = Carried(forUid, userOnly, nowMs)
                served
            }
            // For nobody while this account is signed in: its token did not arrive.
            knowsFlags && me != null && kept != null && me == kept.uid && nowMs - kept.atMs in 0 until CARRY_MS ->
                served + (kept.flags - serverOff)
            else -> served
        }
    }

    fun resetForTest() {
        _on.value = emptySet()
        signedInUid = { null }
        carried = null
    }

    private const val PREFIX = "flag."
    /** `flag._…` keys describe the answer; they are never flags. */
    private const val META = "flag._"
    private const val FOR = "flag._for"
    private const val USER = "flag._user"
    private const val OFF = "flag._off"
    /** How long this account's own flags outlast answers that did not count it. */
    const val CARRY_MS = 24 * 60 * 60 * 1000L
}
