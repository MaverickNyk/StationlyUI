package com.stationly.app.ui.selection

interface LocationProvider {
    /**
     * Makes sure the app may ask for a location, prompting if it has to.
     * True when it may. Suspends for as long as the user takes over the system
     * dialog, so callers must NOT put a deadline around this.
     *
     * Split out of [getCurrentLocation] (QA 2026-11-23): the station step caps
     * the wait for a FIX at a few seconds, and that cap used to cover the
     * permission dialog too, so someone slower than it to tap "Allow" was told
     * their location could not be found. Default true: a platform whose host
     * asks for permission itself (iOS, via `onRequestLocationPermission`) has
     * nothing to do here.
     */
    suspend fun ensurePermission(): Boolean = true

    suspend fun getCurrentLocation(): Pair<Double, Double>?

    /**
     * Whether a location may be read right now WITHOUT asking: the user has
     * already allowed it. Never prompts, never waits. For surfaces that only
     * use location when it is there (the National Rail banner's nearby
     * stations); false where a platform cannot say.
     */
    fun allowedWithoutAsking(): Boolean = false

    /**
     * A recent fix only where [allowedWithoutAsking]: the one the phone already
     * holds if it is fresh, else one quick fix. Never prompts; null otherwise.
     */
    suspend fun locationIfAllowed(): HeldFix? =
        if (allowedWithoutAsking()) getCurrentLocation()?.let { (lat, lon) -> HeldFix(lat, lon, accuracyM = null) } else null
}

/**
 * Where the phone is, as it already knows it, and how sure it is: [accuracyM]
 * metres (an approximate location is thousands), null where the platform does
 * not say.
 */
data class HeldFix(val lat: Double, val lon: Double, val accuracyM: Double?)

object NoOpLocationProvider : LocationProvider {
    override suspend fun getCurrentLocation(): Pair<Double, Double>? = null
}

// Returns the best available LocationProvider for the current platform
expect fun platformLocationProvider(): LocationProvider
