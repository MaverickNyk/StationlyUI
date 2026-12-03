package com.stationly.app.ui.review

import com.stationly.core.activity.ActivityEvents
import com.stationly.core.activity.ActivityLog
import com.stationly.core.platform.Platform
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Ask the store for a rating at a good moment (I12-09).
 *
 * Ratings drive App Store ranking, which drives installs, and neither app has
 * ever asked. The ask is the platform's own prompt ([requestStoreReview]); the
 * platform then decides whether to show it at all (Apple: at most three times a
 * year), so this only chooses WHEN it is worth offering:
 *
 *  - **after the app has been useful**: on a day the home screen has live
 *    times on a board, once the app has been opened on [ReviewRule.minDays]
 *    separate days. So never on first launch.
 *  - **never beside a support ask**: not on a day the support banner was
 *    raised, and not while it is up. One ask a visit.
 *  - **spaced**: at least [ReviewRule.everyDays] between asks, and once a process.
 *
 * Every threshold is served (`review.ask.*`, home-config) with these defaults
 * under it, so it can be tuned or switched off per platform without a release.
 * Android's actual is a no-op today; the backend serves it off there too.
 */
object ReviewPrompt {

    const val KEY_ENABLED = "review.ask.enabled"
    const val KEY_MIN_DAYS = "review.ask.min_days"
    const val KEY_EVERY_DAYS = "review.ask.every_days"

    /** Device-wide, not per account: the store's own limit is per device. */
    private const val STORE_KEY = "review_prompt_last_asked_ms"

    private val lock = Mutex()
    private var askedThisProcess = false

    /**
     * Ask if now is a good moment. Call from the home screen once its boards
     * show live times. Never throws.
     *
     * @param activeDays distinct days the app has been opened (`SupportState.activeDays`).
     * @param supportAskedMs when the support banner last asked (`SupportState.lastAskedMs`).
     * @param supportBannerUp the support banner is on screen now.
     */
    suspend fun consider(
        homeConfig: Map<String, String>,
        hasLiveTimes: Boolean,
        activeDays: Int,
        supportAskedMs: Long,
        supportBannerUp: Boolean,
        nowMs: Long,
    ) {
        // A device UI test run: never over a test, never stamped (see UiTestMode).
        if (com.stationly.app.testing.UiTestMode.quietPrompts) return
        runCatching {
            lock.withLock {
                if (askedThisProcess) return@withLock
                val lastAsked = Platform.storageManager.loadDurable(STORE_KEY)?.toLongOrNull() ?: 0L
                val ask = ReviewRule.from(homeConfig).shouldAsk(
                    hasLiveTimes = hasLiveTimes,
                    activeDays = activeDays,
                    lastAskedMs = lastAsked,
                    supportAskedMs = supportAskedMs,
                    supportBannerUp = supportBannerUp,
                    nowMs = nowMs,
                )
                if (!ask) return@withLock
                askedThisProcess = true
                Platform.storageManager.saveDurable(STORE_KEY, nowMs.toString())
                val shown = requestStoreReview()
                ActivityLog.record(ActivityEvents.REVIEW_ASKED, "requested", shown.toString())
            }
        }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
    }

    /** Tests only. */
    internal fun resetForTest() {
        askedThisProcess = false
    }
}

/** The served rule, pure, so it is tested without a store or a clock. */
data class ReviewRule(
    val enabled: Boolean,
    val minDays: Int,
    val everyDays: Int,
) {
    fun shouldAsk(
        hasLiveTimes: Boolean,
        activeDays: Int,
        lastAskedMs: Long,
        supportAskedMs: Long,
        supportBannerUp: Boolean,
        nowMs: Long,
    ): Boolean {
        if (!enabled || !hasLiveTimes || supportBannerUp) return false
        if (activeDays < minDays) return false
        val today = nowMs / DAY_MS
        if (supportAskedMs > 0 && supportAskedMs / DAY_MS == today) return false
        if (lastAskedMs in 1..nowMs && nowMs - lastAskedMs < everyDays * DAY_MS) return false
        return true
    }

    companion object {
        private const val DAY_MS = 86_400_000L
        const val DEFAULT_MIN_DAYS = 3
        const val DEFAULT_EVERY_DAYS = 120

        /** Off unless served `true`: a platform the backend says nothing for never asks. */
        fun from(strings: Map<String, String>) = ReviewRule(
            enabled = strings[ReviewPrompt.KEY_ENABLED]?.trim()?.equals("true", ignoreCase = true) == true,
            minDays = strings[ReviewPrompt.KEY_MIN_DAYS]?.trim()?.toIntOrNull()?.coerceIn(1, 60) ?: DEFAULT_MIN_DAYS,
            everyDays = strings[ReviewPrompt.KEY_EVERY_DAYS]?.trim()?.toIntOrNull()?.coerceIn(7, 365) ?: DEFAULT_EVERY_DAYS,
        )
    }
}

/**
 * Ask the platform's store for its rating prompt. Returns whether the request
 * was made (the store may still decide not to show anything).
 * iOS: StoreKit `requestReview`, through Swift. Android: not yet (false).
 */
expect fun requestStoreReview(): Boolean
