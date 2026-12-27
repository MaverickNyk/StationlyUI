package com.stationly.core.util

import com.stationly.core.model.PredictionItem
import com.stationly.core.model.PredictionsPayload
import com.stationly.core.model.StationMessage

/**
 * What a National Rail push is, and when the board it lands on needs the whole
 * board fetched.
 *
 * A push must fit FCM's 4 KB, so the Syncer sends only the next trains and never
 * their stops (`RailFcmTrim`); the full board, up to 40 trains with their stops,
 * comes from the backend. A push therefore refreshes the head of the board the
 * phone holds, and the trains after its last one are the ones the last full
 * board brought.
 */
object RailPush {

    /**
     * Whether [preds] from [payload] is a cut-down push rather than the whole
     * board. The push says so (`trimmed`). From a Syncer that does not, the
     * guess: trains without stops, and none with them but a train placed by
     * its stops alone (a Eurostar), which keeps them in a push. Without that
     * exception every push at St Pancras replaced the board, and a "calling at
     * Brighton" board lost its later trains (2026-12-19, Pixel Fold).
     */
    fun isPush(payload: PredictionsPayload, preds: List<PredictionItem>): Boolean =
        preds.isNotEmpty() && (payload.trimmed == true || (
            preds.any { it.stops.isNullOrEmpty() } &&
                preds.all { it.stops.isNullOrEmpty() || RailFilter.placedByStopsAlone(it) }))

    /**
     * Fetch the full board once the trains held past a push run out within this
     * much of its last train. A push reaches about 50 minutes at St Pancras, and
     * only a full board brings in the trains that have come into range since, so
     * a phone that only hears pushes (a widget, the app closed) ran down to that
     * reach: "calling at Brighton" showed one train of three (2026-12-19).
     */
    const val MARGIN_MS = 15 * 60_000L

    /** At most one full fetch per station in this long, however busy its pushes. */
    const val COOLDOWN_MS = 10 * 60_000L

    /**
     * After a push that ends at [pushEndMs], on a board whose last held train
     * leaves at [boardEndMs] (null when it holds none): whether to fetch the full
     * board now. [lastTopUpMs] is when this station was last topped up.
     */
    fun topUpDue(pushEndMs: Long?, boardEndMs: Long?, lastTopUpMs: Long?, nowMs: Long): Boolean {
        if (pushEndMs == null) return false
        if (lastTopUpMs != null && nowMs - lastTopUpMs in 0 until COOLDOWN_MS) return false
        val end = boardEndMs ?: return true
        return end - pushEndMs < MARGIN_MS
    }

    /**
     * Whether a held train leaving at [heldMs] (service [heldId]) stays after a
     * push whose last train leaves at [lastNewMs], merged at [syncMs]. Later
     * trains stay. So does one in the push's last minute that the push did not
     * carry: the Syncer drops tail trains one by one, not by the minute, so a
     * second 18:20 can fall off while the first stays, and it must not vanish
     * every 30 seconds until a full fetch (PR #126 review). Not once that minute
     * has gone, nor a row without a service id, which cannot be told apart from
     * the train the push did carry.
     */
    fun keepsHeld(heldMs: Long?, heldId: String?, lastNewMs: Long, syncMs: Long): Boolean {
        val t = heldMs ?: return false
        return t > lastNewMs || (t == lastNewMs && lastNewMs > syncMs && !heldId.isNullOrEmpty())
    }

    /**
     * The station notices to keep after a push carrying [pushed], when the board
     * held [stored]. A push too big for FCM keeps only the first notice, cut to
     * 200 characters with "…" (Syncer RailFcmTrim), so a lone notice that is the
     * start of the stored first one is that cut, and the stored notices stand:
     * otherwise notices 2 to N vanished and the first lost its dates
     * (PR #126 review). Anything else is news and replaces them.
     */
    fun noticesAfterPush(pushed: List<StationMessage>, stored: List<StationMessage>): List<StationMessage> {
        val one = pushed.singleOrNull()?.text ?: return pushed
        val first = stored.firstOrNull()?.text ?: return pushed
        if (stored.size == 1 && first == one) return pushed
        val stem = one.removeSuffix("…").trimEnd()
        return if (stem.isNotEmpty() && first.startsWith(stem)) stored else pushed
    }
}
