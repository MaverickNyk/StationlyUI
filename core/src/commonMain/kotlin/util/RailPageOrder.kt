package com.stationly.core.util

import com.stationly.core.platform.Platform
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.coroutines.cancellation.CancellationException

/**
 * The order a widget shows a busy National Rail station's pages in, kept per
 * station.
 *
 * [RailPages.paged] puts the busiest company first, and which company is
 * busiest changes as trains leave. A widget's pages turn by position (the
 * launcher's flipper on Android, the timeline's turn count on iPhone), so a new
 * order puts another company up halfway through a turn, or skips one (code
 * review, 2026-12-22). Each station keeps the order its pages were first seen
 * in, as the screensaver does for as long as it is open
 * ([RailPages.inOrderSeen]).
 *
 * A page seen for the first time goes last and a page that has gone is
 * forgotten: on a flipper, adding at the end moves no page already turning.
 *
 * Kept in the app's own storage, so a widget drawn by a fresh process (a push
 * woke it) still turns in the order it had. Read and written only when the
 * pages change, which is a few times a day.
 */
object RailPageOrder {
    private const val KEY = "rail_page_order::"
    private val lock = Mutex()
    private val held = mutableMapOf<String, List<String>>()

    /** [keys] (a board's pages, busiest first) in [station]'s kept order. Remembers the result. */
    suspend fun kept(station: String, keys: List<String>): List<String> {
        if (keys.size < 2 || station.isBlank()) return keys
        return lock.withLock {
            val before = held[station] ?: stored(station)
            val after = next(before, keys)
            held[station] = after
            if (after != before) store(station, after)
            after
        }
    }

    /** Pure: [before] without the pages that have gone, then the new ones in the order [keys] gives them. */
    fun next(before: List<String>, keys: List<String>): List<String> =
        before.filter { it in keys } + keys.filter { it !in before }

    private suspend fun stored(station: String): List<String> = try {
        Platform.storageManager.loadString(KEY + station)?.split('\n')?.filter { it.isNotBlank() }.orEmpty()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        emptyList()
    }

    private suspend fun store(station: String, keys: List<String>) {
        try {
            Platform.storageManager.saveString(KEY + station, keys.joinToString("\n"))
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Held in memory for this process; the next change tries again.
        }
    }
}
