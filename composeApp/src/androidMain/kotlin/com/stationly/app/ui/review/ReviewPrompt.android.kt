package com.stationly.app.ui.review

/**
 * Not yet on Android (I12-09 is the iPhone's). Play's in-app review would go
 * here; until then the backend serves `review.ask.enabled` false for Android,
 * and this never asks.
 */
actual fun requestStoreReview(): Boolean = false
