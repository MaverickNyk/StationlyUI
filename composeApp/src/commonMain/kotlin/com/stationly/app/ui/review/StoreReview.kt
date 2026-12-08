package com.stationly.app.ui.review

/**
 * The store's own "rate this app" card, shown over Stationly.
 *
 * Android: Play In-App Review. iOS: StoreKit's review request.
 *
 * ## The store decides, not us
 * Both platforms treat a request as a hint. Google applies a hidden quota and
 * Apple shows it at most three times a year, and neither tells the app whether
 * the card appeared or what the person did. So [request] returning true means
 * "the store was asked", never "a card was shown" or "a review was left".
 *
 * That is also why no button calls this: a button that does nothing half the
 * time looks broken. "Rate Stationly" on Profile keeps its store link.
 *
 * When to call it is [ReviewPrompter]'s job; this only knows how.
 */
expect object StoreReview {

    /** Whether this platform has an in-app review request at all. */
    val supported: Boolean

    /**
     * Ask the store to show its review card. Returns whether the request was
     * made. False when there is no foreground screen, no store, or the store
     * refused; never throws.
     */
    suspend fun request(): Boolean
}
