package com.stationly.app.ui.review

import platform.StoreKit.SKStoreReviewController
import platform.UIKit.UIApplication
import platform.UIKit.UISceneActivationStateForegroundActive
import platform.UIKit.UIWindowScene

/**
 * StoreKit's review request.
 *
 * Apple shows the card at most three times in 365 days per person and ignores
 * the rest. In a development build it shows every time, and from TestFlight
 * never, so neither tells you what production does.
 *
 * `requestReviewInScene` is the API the deployment target has; Apple's newer
 * `AppStore.requestReview` is Swift-only and not reachable from Kotlin.
 */
actual object StoreReview {

    actual val supported: Boolean = true

    @Suppress("DEPRECATION")
    actual suspend fun request(): Boolean {
        val scene = UIApplication.sharedApplication.connectedScenes
            .filterIsInstance<UIWindowScene>()
            .firstOrNull { it.activationState == UISceneActivationStateForegroundActive }
            ?: return false
        return runCatching { SKStoreReviewController.requestReviewInScene(scene) }.isSuccess
    }
}
