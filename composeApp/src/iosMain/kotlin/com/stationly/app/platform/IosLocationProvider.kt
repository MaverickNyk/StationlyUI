package com.stationly.app.ui.selection

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.useContents
import kotlinx.coroutines.suspendCancellableCoroutine
import platform.CoreLocation.*
import platform.Foundation.NSError
import platform.Foundation.timeIntervalSinceNow
import platform.darwin.NSObject
import kotlin.coroutines.resume

actual fun platformLocationProvider(): LocationProvider = IosLocationProvider()

/**
 * iOS CLLocationManager-based LocationProvider.
 * Uses requestLocation() (one-shot) with kCLLocationAccuracyHundredMeters.
 * Requires NSLocationWhenInUseUsageDescription in Info.plist.
 */
class IosLocationProvider : LocationProvider {

    /**
     * On the main thread, whoever asks: Core Location answers a manager's delegate
     * on the run loop of the thread that created it, and a background thread has
     * none, so a fix asked for from `Dispatchers.Default` (the home screen's
     * "National Rail near you") never came (2026-12-27). Given up after
     * [FIX_TIMEOUT_MS], as a phone that cannot get a fix says nothing either.
     */
    override suspend fun getCurrentLocation(): Pair<Double, Double>? =
        kotlinx.coroutines.withTimeoutOrNull(FIX_TIMEOUT_MS) {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { fix() }
        }

    private suspend fun fix(): Pair<Double, Double>? =
        suspendCancellableCoroutine { cont ->
            val fetcher = LocationFetcher { result -> cont.resume(result) }
            // Keep a strong reference — CLLocationManager holds its delegate weakly,
            // and the KN GC could collect the delegate before the callback fires.
            activeRequest = fetcher
            cont.invokeOnCancellation {
                fetcher.cancel()
                activeRequest = null
            }
            fetcher.start()
        }

    override fun allowedWithoutAsking(): Boolean = when (CLLocationManager().authorizationStatus) {
        kCLAuthorizationStatusAuthorizedWhenInUse, kCLAuthorizationStatusAuthorizedAlways -> true
        else -> false
    }

    /**
     * The fix the phone already holds when it is under [FRESH_S] old, else one
     * quick fix; never asks (see [allowedWithoutAsking]).
     */
    @OptIn(ExperimentalForeignApi::class)
    override suspend fun locationIfAllowed(): com.stationly.app.ui.selection.HeldFix? {
        if (!allowedWithoutAsking()) return null
        val held = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { CLLocationManager().location }
        if (held == null || -held.timestamp.timeIntervalSinceNow !in 0.0..FRESH_S) getCurrentLocation() ?: return null
        // After a fresh fix the manager holds it, with how sure it is: "Precise
        // Location" off gives thousands of metres. A negative accuracy is no fix.
        val now = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { CLLocationManager().location } ?: return null
        val accuracy = now.horizontalAccuracy.takeIf { it >= 0.0 } ?: return null
        return now.coordinate.useContents { com.stationly.app.ui.selection.HeldFix(latitude, longitude, accuracy) }
    }

    companion object {
        private var activeRequest: LocationFetcher? = null
        private const val FRESH_S = 30 * 60.0
        private const val FIX_TIMEOUT_MS = 20_000L
    }
}

private class LocationFetcher(
    private val onResult: (Pair<Double, Double>?) -> Unit
) : NSObject(), CLLocationManagerDelegateProtocol {

    private val manager = CLLocationManager()
    private var settled = false

    fun start() {
        manager.delegate = this
        manager.desiredAccuracy = kCLLocationAccuracyHundredMeters
        when (manager.authorizationStatus) {
            kCLAuthorizationStatusAuthorizedWhenInUse,
            kCLAuthorizationStatusAuthorizedAlways -> manager.requestLocation()
            kCLAuthorizationStatusNotDetermined    -> manager.requestWhenInUseAuthorization()
            else                                   -> deliver(null)
        }
    }

    fun cancel() {
        manager.stopUpdatingLocation()
        manager.delegate = null
    }

    @OptIn(ExperimentalForeignApi::class)
    override fun locationManager(manager: CLLocationManager, didUpdateLocations: List<*>) {
        val loc = didUpdateLocations.lastOrNull() as? CLLocation
        deliver(loc?.coordinate?.useContents { Pair(latitude, longitude) })
    }

    override fun locationManager(manager: CLLocationManager, didFailWithError: NSError) {
        deliver(null)
    }

    override fun locationManagerDidChangeAuthorization(manager: CLLocationManager) {
        when (manager.authorizationStatus) {
            kCLAuthorizationStatusAuthorizedWhenInUse,
            kCLAuthorizationStatusAuthorizedAlways -> manager.requestLocation()
            kCLAuthorizationStatusDenied,
            kCLAuthorizationStatusRestricted       -> deliver(null)
            else                                   -> {}
        }
    }

    private fun deliver(result: Pair<Double, Double>?) {
        if (settled) return
        settled = true
        manager.delegate = null
        onResult(result)
    }
}
