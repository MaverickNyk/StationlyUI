package com.stationly.app.ui.review

import com.stationly.core.activity.ActivityEvents
import com.stationly.core.activity.ActivityLog
import com.stationly.core.platform.Platform
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.coroutines.withContext
import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.json.Json

/**
 * When to ask for a store rating.
 *
 * ## The moment
 * The home screen, a few seconds after a board has shown FRESH live times. That
 * is the app at its best, and asking anywhere else (an error, offline, an empty
 * board) asks people to rate the worst moment they have had.
 *
 * ## Who
 * Someone who has opened the app on [ReviewConfig.minDays] separate days and
 * has a board. Someone who has just paid in support skips the days rule, but
 * is still asked on a LATER day, never straight after paying (see below).
 *
 * ## One ask per day, support or rating
 * The owner's rule: the support ask and the rating ask must never collide. So
 * neither may be raised on a day (a London calendar day) the other was, and the rating never appears
 * while any support surface or What's new is on screen. Both sides check:
 * - here, against the support banner's `lastAskedMs` and visible surfaces
 *   ([OtherAsks]);
 * - in `SupportViewModel.evaluateBanner`, against [lastRequestedMs]
 *   (`askTriggerAt(..., reviewAskedMs)`).
 * [lastRequestedMs] is set in memory BEFORE the store is asked, so a support
 * decision that lands a moment later in the same visit already sees it.
 * Whichever is judged first that day wins; the other waits for tomorrow.
 *
 * ## Never blocks anything
 * Nothing here is on a path the board waits for. The only waits are the 4
 * second settle delay (inside a LaunchedEffect, cancelled if the screen
 * leaves) and Play's own tasks, which are asynchronous. Storage is one small
 * key in durable prefs, like the support record. Every failure answers "no".
 *
 * ## What we never do
 * No "Do you like Stationly?" question first. Google and Apple both forbid
 * filtering people by mood before the store card, and offering anything in
 * return. The card is the store's own and the store limits how often it shows.
 *
 * ## Control from the backend
 * Read from the home-config map (`/sdui/app/home-config`), the same map that
 * carries `home.promo.support_money.*`. All optional; a key that is missing
 * or unreadable falls back to [ReviewConfig]'s default:
 * - `home.promo.review.show`: `false` turns the ask off (kill switch).
 * - `home.promo.review.min_days`: separate days of use first (4).
 * - `home.promo.review.min_boards`: boards needed (1, never below 1).
 * - `home.promo.review.every_days`: least days between asks (60).
 * Changes apply on the next home-config fetch; no app release needed.
 * Served by the backend's `ReviewAskService` from env (`REVIEW_ASK_*`), which
 * sends `show=false` to every platform not listed, so a build that learns to
 * read these keys (iOS 1.2) stays quiet until the operator adds it. A backend
 * that does not serve them leaves the defaults running.
 */
object ReviewPrompter {

    private const val KEY = "store_review_state_v1"
    private const val MAX_ACTIVE_DAYS = 999

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val mutex = Mutex()

    private var state: ReviewState? = null

    /** Once per app run at most, whatever the rules say. */
    private var triedThisRun = false

    /**
     * When the rating was last asked for, in memory. Read without suspending by
     * the support ask, which is why it is kept apart from [state].
     */
    var lastRequestedMs: Long = 0L
        private set

    /**
     * Load the record, so [lastRequestedMs] is right before the support ask is
     * first judged. Cheap and idempotent.
     */
    suspend fun warmUp() {
        mutex.withLock { loadLocked() }
    }

    /** The home screen is showing. Counts today as a day of use. */
    suspend fun onHomeShown(nowMs: Long) {
        mutex.withLock {
            val current = loadLocked()
            // A London calendar day, like every other day rule here: in BST a
            // UTC day turns at 01:00, so one late night counted as two days.
            // Same numbering as the UTC days stored before (days since
            // 1970-01-01), so an existing record carries on.
            val today = londonDate(nowMs).toEpochDays().toLong()
            if (current.lastActiveDay == today) return
            saveLocked(
                current.copy(
                    lastActiveDay = today,
                    activeDays = (current.activeDays + 1).coerceAtMost(MAX_ACTIVE_DAYS),
                ),
            )
        }
    }

    /** They paid in support. They skip the days rule, from a later day. */
    suspend fun onSupported(nowMs: Long) {
        mutex.withLock {
            val current = loadLocked()
            saveLocked(current.copy(supportedAtMs = nowMs))
        }
    }

    /**
     * The home screen has shown fresh times for a few seconds. Ask, if the rules
     * allow. Returns whether the store was asked.
     */
    suspend fun considerHome(
        nowMs: Long,
        strings: Map<String, String>,
        boardCount: Int,
        boardHealthy: Boolean,
        other: OtherAsks,
    ): Boolean {
        // A device UI test run: never over a test, never stamped (see UiTestMode).
        if (com.stationly.app.testing.UiTestMode.quietPrompts) return false
        if (!StoreReview.supported || triedThisRun) return false
        val before: ReviewState
        val trigger = mutex.withLock {
            // Again under the lock: a second call can pass the check above while
            // the first is still running, and a "could not ask" from the first
            // gives its claim back (final PR #111 review).
            if (triedThisRun) return false
            val current = loadLocked()
            val trigger = reviewTriggerAt(
                nowMs = nowMs,
                config = ReviewConfig.from(strings),
                state = current,
                boardCount = boardCount,
                boardHealthy = boardHealthy,
                other = other,
            ) ?: return false
            before = current
            // Claimed before the store is asked, so a support decision made
            // while the store is answering already sees it.
            triedThisRun = true
            lastRequestedMs = nowMs
            saveLocked(current.copy(lastRequestedMs = nowMs, requestCount = current.requestCount + 1))
            trigger
        }
        // Uncancellable from here. Once the store is asked its card may be on
        // screen, and the home screen's effect can be cancelled under it (the
        // board goes stale, config reloads). Giving the claim back then would
        // ask again next launch after a card the user saw; so the request runs
        // to its end and its own answer decides (second PR #111 review,
        // 2026-12-08). A backgrounded app answers "no" inside request().
        return withContext(NonCancellable) { finish(before, trigger) }
    }

    private suspend fun finish(before: ReviewState, trigger: String): Boolean {
        val made = StoreReview.request()
        if (!made) {
            // Nothing could have been shown: the app went to the background
            // during the settle delay, or there is no store. Give the claim
            // back, so this does not cost 60 days and does not hold today's
            // support ask. [triedThisRun] stays set: next launch, not now.
            giveBack(before)
        }
        ActivityLog.record(
            ActivityEvents.REVIEW_REQUESTED,
            mapOf("trigger" to trigger, "result" to if (made) "requested" else "unavailable"),
        )
        return made
    }

    /** Undo a claim: only the ask fields, so a day of use counted meanwhile is kept. */
    private suspend fun giveBack(before: ReviewState) {
        mutex.withLock {
            lastRequestedMs = before.lastRequestedMs
            val now = loadLocked()
            saveLocked(now.copy(lastRequestedMs = before.lastRequestedMs, requestCount = before.requestCount))
        }
    }

    private suspend fun loadLocked(): ReviewState {
        state?.let { return it }
        val raw = runCatching { Platform.storageManager.loadDurable(KEY) }.getOrNull()
        val loaded = raw?.let { runCatching { json.decodeFromString<ReviewState>(it) }.getOrNull() }
            ?: ReviewState()
        state = loaded
        lastRequestedMs = maxOf(lastRequestedMs, loaded.lastRequestedMs)
        return loaded
    }

    private suspend fun saveLocked(next: ReviewState) {
        state = next
        runCatching {
            Platform.storageManager.saveDurable(KEY, json.encodeToString(ReviewState.serializer(), next))
        }
    }
}

/**
 * What this device remembers about asking for a rating.
 *
 * Device-wide, not per account: a store rating belongs to the person's store
 * account, not their Stationly one, and signing out should not make us ask
 * again. Survives sign-out (durable storage).
 */
@Serializable
data class ReviewState(
    /** Separate days the home screen was reached, capped. */
    val activeDays: Int = 0,
    /** The last day counted: a London calendar day, as days since 1970-01-01. */
    val lastActiveDay: Long = 0L,
    /** When the store was last asked. 0 = never. */
    val lastRequestedMs: Long = 0L,
    /** How many times the store has been asked from this device. */
    val requestCount: Int = 0,
    /** When they last paid in support from this device. 0 = never. */
    val supportedAtMs: Long = 0L,
)

/** The served knobs, with the defaults that apply until the backend serves them. */
data class ReviewConfig(
    val enabled: Boolean = true,
    val minDays: Int = 4,
    val minBoards: Int = 1,
    val everyDays: Int = 60,
) {
    companion object {
        fun from(strings: Map<String, String>): ReviewConfig {
            val d = ReviewConfig()
            return ReviewConfig(
                enabled = strings["home.promo.review.show"]?.let { it.equals("true", ignoreCase = true) } ?: d.enabled,
                // Floors, so a mistyped value can never turn the ask into one
                // on every launch: at least 1 day of use, 1 board, 1 day apart.
                minDays = (strings["home.promo.review.min_days"]?.toIntOrNull() ?: d.minDays).coerceAtLeast(1),
                minBoards = (strings["home.promo.review.min_boards"]?.toIntOrNull() ?: d.minBoards).coerceAtLeast(1),
                everyDays = (strings["home.promo.review.every_days"]?.toIntOrNull() ?: d.everyDays).coerceAtLeast(1),
            )
        }
    }
}

/**
 * Everything else that might be asking the person something right now. The
 * rating waits for all of it.
 */
data class OtherAsks(
    /** When the support banner was last raised. 0 = never. */
    val supportAskedMs: Long = 0L,
    /** Support banner, amounts sheet or thank-you on screen. */
    val supportShowing: Boolean = false,
    /** What's new on screen. */
    val whatsNewShowing: Boolean = false,
)

/** Why the rating was asked for. Logged with `review.requested`. */
internal object ReviewTrigger {
    const val HOME = "home"
    /** Asked on a later day than a support payment, before the days rule was met. */
    const val AFTER_SUPPORT = "after_support"
}

/**
 * Should the rating be asked for now? Null = no; otherwise the trigger.
 *
 * The whole rule, pure, so it is tested as the rule the app runs.
 */
internal fun reviewTriggerAt(
    nowMs: Long,
    config: ReviewConfig,
    state: ReviewState,
    boardCount: Int,
    boardHealthy: Boolean,
    other: OtherAsks,
): String? {
    if (!config.enabled) return null
    if (!boardHealthy) return null
    if (boardCount < maxOf(1, config.minBoards)) return null

    // Never collide with the support ask: not while anything is on screen, and
    // not on a day it was raised.
    if (other.supportShowing || other.whatsNewShowing) return null
    if (sameLondonDay(other.supportAskedMs, nowMs)) return null
    // Never on the day they paid, whoever they are: a tip from Profile or
    // What's new raises no banner, so the rule above does not see it (third
    // PR #111 review, 2026-12-08).
    if (sameLondonDay(state.supportedAtMs, nowMs)) return null

    // Spacing. A clock that went backwards counts as long enough ago.
    val last = state.lastRequestedMs
    if (last > 0L && last <= nowMs && nowMs - last < config.everyDays * 86_400_000L) return null

    if (state.activeDays >= config.minDays) return ReviewTrigger.HOME

    // Paid in support, on an EARLIER day: their mind is made up about the app.
    val paid = state.supportedAtMs
    if (paid > 0L && paid <= nowMs && !sameLondonDay(paid, nowMs)) return ReviewTrigger.AFTER_SUPPORT
    return null
}

/**
 * Same calendar day in London. 0 is "never" and is never the same day as anything.
 *
 * London, not UTC: the one-ask-a-day rule is about the person's evening, and
 * in British Summer Time a UTC day turns at 01:00, so a support ask at 00:30
 * and a rating ask at 01:30 were "different days" on the same night (PR #111
 * review, 2026-12-08). Falls back to UTC if the zone cannot be loaded.
 */
internal fun sameLondonDay(aMs: Long, bMs: Long): Boolean =
    aMs > 0L && bMs > 0L && londonDate(aMs) == londonDate(bMs)

private val londonZone: TimeZone by lazy { runCatching { TimeZone.of("Europe/London") }.getOrElse { TimeZone.UTC } }

private fun londonDate(ms: Long) = Instant.fromEpochMilliseconds(ms).toLocalDateTime(londonZone).date

/**
 * Is the board showing fresh live times right now?
 *
 * Online, the backend answering, data updated in the last [maxAgeMs], and at
 * least one real departure on screen. Fresh data can still be an empty board
 * ("Service starting soon" before first trains), which is not a moment to ask
 * anyone to rate the app. The rating is only ever asked for when this is true.
 */
internal fun boardIsHealthy(
    nowMs: Long,
    isOnline: Boolean,
    isBackendOffline: Boolean,
    lastUpdatedMs: Long,
    hasDepartures: Boolean,
    maxAgeMs: Long = 180_000L,
): Boolean =
    isOnline && !isBackendOffline && hasDepartures && lastUpdatedMs > 0L &&
        nowMs - lastUpdatedMs in 0..maxAgeMs
