package com.stationly.app.ui.review

import android.util.Log
import com.google.android.play.core.review.ReviewInfo
import com.google.android.play.core.review.ReviewManager
import com.google.android.play.core.review.ReviewManagerFactory
import com.stationly.app.platform.AndroidAppContext
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * Play In-App Review.
 *
 * ## Why nothing appears on a development phone
 * Play only shows the card for an app installed from Play. A sideloaded staging
 * build runs the whole flow, both tasks succeed, and no card appears. That is
 * Play's behaviour, not a bug. The real card can only be seen from the internal
 * testing track. The log lines below are how to tell the request was made.
 *
 * Tasks are awaited by hand, like [com.stationly.app.ui.update.InAppUpdate],
 * so the shared module does not take on a coroutines-play-services dependency
 * for two calls.
 */
actual object StoreReview {

    private const val TAG = "StoreReview"

    actual val supported: Boolean = true

    private val manager: ReviewManager? by lazy {
        runCatching { ReviewManagerFactory.create(AndroidAppContext.context) }.getOrNull()
    }

    actual suspend fun request(): Boolean {
        val manager = manager ?: return false
        // Play draws its card over an Activity. None resumed = nobody to show it to.
        if (AndroidAppContext.activity == null) return false
        val info = awaitReviewInfo(manager) ?: return false
        // Read again AFTER the async step: if the app went to the background
        // meanwhile, Play would "complete" on a paused Activity without showing
        // anything, and the ask would be spent (third PR #111 review).
        val activity = AndroidAppContext.activity ?: return false
        return suspendCancellableCoroutine { cont ->
            runCatching {
                manager.launchReviewFlow(activity, info)
                    // Completes whether or not a card was shown; Play does not say.
                    .addOnCompleteListener {
                        Log.d(TAG, "review flow finished (Play does not say whether it showed)")
                        if (cont.isActive) cont.resume(true)
                    }
            }.onFailure {
                Log.w(TAG, "could not launch the review flow", it)
                if (cont.isActive) cont.resume(false)
            }
        }
    }

    private suspend fun awaitReviewInfo(manager: ReviewManager): ReviewInfo? =
        suspendCancellableCoroutine { cont ->
            runCatching {
                // Complete, not success + failure: a CANCELLED task fires
                // neither of those, and the caller would wait forever.
                manager.requestReviewFlow()
                    .addOnCompleteListener { task ->
                        val info = if (task.isSuccessful) task.result else null
                        if (info == null) Log.d(TAG, "review flow unavailable: ${task.exception?.message ?: "cancelled"}")
                        if (cont.isActive) cont.resume(info)
                    }
            }.onFailure { if (cont.isActive) cont.resume(null) }
        }
}
