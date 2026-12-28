package com.stationly.app.ui.common

import com.stationly.app.platform.RailLogoDisk
import com.stationly.app.ui.selection.LocationProvider
import com.stationly.core.platform.Platform
import com.stationly.core.service.NetworkModule
import com.stationly.core.util.RailNearbyPlaces
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * The National Rail banner's "near you" stations (look 7), found on the phone:
 * every station's place is downloaded (the same list for everyone, checked
 * weekly) and measured from a fix the phone already has. Home never asks for
 * location and never sends it (UX and product review, 2026-12-26).
 *
 * The same list pairs each station with the TfL stops at it, for "National
 * Rail at Paddington" ([places], `RailNearbyPlaces.twinOf`): that needs no
 * location at all.
 *
 * What was last found is kept with the account's data (signing out clears it,
 * as it says roughly where the phone was), and read as the app starts, with
 * the list, so home decides the look on its first frame.
 */
internal object RailNearby {
    /** The stations last found near the phone: what home is first drawn with. */
    var cached: RailNearbyPlaces.Found? = null
        private set

    private val placesState = kotlinx.coroutines.flow.MutableStateFlow<List<RailNearbyPlaces.Place>?>(null)
    /** Every station's place and its TfL stops; null until read from the phone or downloaded. */
    val places: kotlinx.coroutines.flow.StateFlow<List<RailNearbyPlaces.Place>?> = placesState
    private val placesReadState = kotlinx.coroutines.flow.MutableStateFlow(false)
    /** True once the phone's copy of the list has been read (or found missing): home waits for it to pair boards. */
    val placesRead: kotlinx.coroutines.flow.StateFlow<Boolean> = placesReadState
    private val lock = Mutex()

    /** Reads what was last found, and the list as last downloaded, off the main thread, as the process starts. */
    fun warmStart() {
        @OptIn(kotlinx.coroutines.DelicateCoroutinesApi::class)
        kotlinx.coroutines.GlobalScope.launch(kotlinx.coroutines.Dispatchers.Default) {
            runCatching { read() }
            runCatching { if (placesState.value == null) diskPlaces()?.let { placesState.value = it } }
            placesReadState.value = true
        }
    }

    /**
     * The list, downloaded first when the phone has none or it is over a week
     * old: for "National Rail at Paddington", which needs no location. Run apart
     * from the caller, as [refreshDetached].
     */
    suspend fun ensurePlacesDetached(nowMs: Long): List<RailNearbyPlaces.Place>? =
        scope.async { lock.withLock { placesFor(nowMs) } }.await()

    private fun diskPlaces(): List<RailNearbyPlaces.Place>? =
        RailLogoDisk.read(INDEX_FILE)?.decodeToString()?.let(RailNearbyPlaces::parse)?.takeIf { it.isNotEmpty() }

    /**
     * A session boundary (sign in, sign out, account removed): drops the copy in
     * memory, which says roughly where the last account's phone was, so the
     * next account reads its own (code review, 2026-12-27).
     */
    fun forget() { cached = null }

    suspend fun read(): RailNearbyPlaces.Found? =
        RailNearbyPlaces.decode(runCatching { Platform.storageManager.loadString(FOUND_KEY) }.getOrNull()).also { cached = it }

    /**
     * Finds the stations near the phone again: only where location is already
     * allowed and the fix is precise, and at most every [REFRESH_MS]. Never asks.
     * Returns what is held afterwards (null for nothing usable).
     */
    suspend fun refresh(location: LocationProvider, nowMs: Long): RailNearbyPlaces.Found? {
        lock.withLock { return findAgain(location, nowMs) }
    }

    /**
     * [refresh], run apart from the caller: leaving home (or the visit ending)
     * stops the wait, not the search, so a download half done is not wasted and
     * the next visit has its stations.
     */
    suspend fun refreshDetached(location: LocationProvider, nowMs: Long): RailNearbyPlaces.Found? =
        scope.async { refresh(location, nowMs) }.await()

    private val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Default)

    private suspend fun findAgain(location: LocationProvider, nowMs: Long): RailNearbyPlaces.Found? {
        val held = cached ?: read()
        if (held != null && nowMs - held.atMs in 0..REFRESH_MS) return held
        if (!location.allowedWithoutAsking()) return held
        val fix = runCatching { location.locationIfAllowed() }.getOrNull() ?: return held
        // An approximate location is not "near you": the nearest stations to a
        // place blurred by kilometres are guesses.
        if ((fix.accuracyM ?: 0.0) > RailNearbyPlaces.PRECISE_M) return held
        val all = placesFor(nowMs)?.takeIf { it.isNotEmpty() } ?: return held
        val found = RailNearbyPlaces.Found(nowMs, RailNearbyPlaces.nearest(all, fix.lat, fix.lon))
        runCatching { Platform.storageManager.saveString(FOUND_KEY, RailNearbyPlaces.encode(found)) }
        cached = found
        return found
    }

    /** Every station's place: held, on disk under a week old, or fetched (304 keeps the copy). */
    private suspend fun placesFor(nowMs: Long): List<RailNearbyPlaces.Place>? {
        val storage = Platform.storageManager
        val meta = runCatching { storage.loadDurable(INDEX_META_KEY) }.getOrNull()?.split('\t')
        val etag = meta?.getOrNull(0)?.takeIf { it.isNotBlank() }
        val fetchedAt = meta?.getOrNull(1)?.toLongOrNull()
        val disk = placesState.value ?: diskPlaces()
        // A list without a single pair (fetched while the server was starting, or
        // from a server before pairs) is checked again within the hour, not kept a week.
        val maxAge = if (disk?.any { it.tflIds.isNotEmpty() } == true) INDEX_MAX_AGE_MS else UNPAIRED_MAX_AGE_MS
        val fresh = fetchedAt != null && nowMs - fetchedAt in 0..maxAge
        if (disk != null && fresh) return disk.also { placesState.value = it }
        val fetch = NetworkModule.tflApi.getRailIndex(etag.takeIf { disk != null }) ?: return disk.also { placesState.value = it }
        if (fetch.unchanged) {
            runCatching { storage.saveDurable(INDEX_META_KEY, "${etag.orEmpty()}\t$nowMs") }
            return disk.also { placesState.value = it }
        }
        val body = fetch.body ?: return disk.also { placesState.value = it }
        val parsed = RailNearbyPlaces.parse(body).takeIf { it.isNotEmpty() } ?: return disk.also { placesState.value = it }
        RailLogoDisk.write(INDEX_FILE, body.encodeToByteArray())
        runCatching { storage.saveDurable(INDEX_META_KEY, "${fetch.etag.orEmpty()}\t$nowMs") }
        placesState.value = parsed
        return parsed
    }

    /** With the account's data: roughly where the phone was. */
    private const val FOUND_KEY = "rail_nearby_found"
    // v2 (2026-12-26): the list now pairs stations with their TfL stops; a copy
    // from before has none, so it is fetched again rather than kept for a week.
    private const val INDEX_META_KEY = "rail_index_meta_v2"
    private const val INDEX_FILE = "station_places_v2.json"
    /** A fix this recent is reused; home does not look again sooner. */
    private const val REFRESH_MS = 30 * 60 * 1000L
    private const val INDEX_MAX_AGE_MS = 7 * 24 * 60 * 60 * 1000L
    private const val UNPAIRED_MAX_AGE_MS = 60 * 60 * 1000L
}
