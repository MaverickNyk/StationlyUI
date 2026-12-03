package com.stationly.app.ui.review

/**
 * The Swift seam for StoreKit's rating prompt (I12-09). Swift sets [handler] at
 * launch (AppDelegate) to `AppStore.requestReview(in:)` on the active scene.
 */
object StoreReviewBridge {
    var handler: (() -> Unit)? = null
}

actual fun requestStoreReview(): Boolean {
    val h = StoreReviewBridge.handler ?: return false
    h()
    return true
}
