package com.stationly.core.util

import com.stationly.core.config.BoardPolicy
import com.stationly.core.config.BoardPolicyStore
import com.stationly.core.model.FilterMode
import com.stationly.core.model.PredictionDisplay
import com.stationly.core.model.RailInfo
import com.stationly.core.model.RailStatus
import com.stationly.core.model.UserSelection
import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/**
 * The "calling at" filter for a rail row (backend CONTRACT.md §5).
 *
 * Rail does not use TfL's downstream-closure trick (resolving "via Woking" to
 * the set of terminuses beyond it): every rail departure already lists the
 * stations it calls at, so the question is asked of the train directly.
 */
object RailFilter {

    /**
     * The station ids a rail board narrows to. The rail picker stores the chosen
     * stations as via ids AND destination ids (so `BoardFilter.isActive` holds);
     * either list is enough. Ingest and re-apply both call this, so they can
     * never disagree about what a rail board shows.
     */
    fun allowedFor(selection: UserSelection): Set<String> =
        (selection.destinationIds + selection.viaStationIds).filter { it.isNotBlank() }.toSet()

    /**
     * @param allowed the board's chosen station ids (its destination and via ids together).
     * @param mode    VIA ("calling at") matches any later stop or end; DESTINATIONS only an end.
     *
     * FAILS OPEN on a row with nothing to judge by (no destination id and no
     * calling points: a "???" destination, a backend that predates the field),
     * like [com.stationly.core.repository.SqlStorage.matchesFilter] does for TfL.
     *
     * Stops by name are something to judge by. A Eurostar's only stop is "Paris
     * Nord", which has no id of ours, so it has no destination id and no calling
     * points either; it used to fail open onto every filtered board at St Pancras
     * ("Calling at Brighton" showing Paris and Amsterdam, 2026-12-18). The push
     * and the live socket, which drop most trains' stops to save room, keep a
     * train's stops when they are all it can be placed by (Syncer RailFcmTrim,
     * backend railStream.ts).
     */
    fun matches(destId: String?, rail: RailInfo?, allowed: Set<String>, mode: FilterMode): Boolean {
        if (allowed.isEmpty() || mode == FilterMode.ALL) return true
        // A stop's own id counts too: a train placed by its stops alone is no
        // longer let through, so a stop of ours must be able to match (code
        // review, 2026-12-27). Calling at only: a trimmed push can end its stops
        // before the train ends, so the last one listed is not taken as the end.
        val stopIds = rail?.stops.orEmpty().mapNotNull { it.id?.takeIf { id -> id.isNotBlank() } }
        val ends = buildSet {
            if (!destId.isNullOrBlank()) add(destId)
            rail?.destinations?.forEach { add(it.id) }
        }
        val calls = rail?.callsAt.orEmpty()
        if (ends.isEmpty() && calls.isEmpty() && rail?.stops.isNullOrEmpty()) return true
        if (ends.any { it in allowed }) return true
        return mode == FilterMode.VIA && (calls.any { it in allowed } || stopIds.any { it in allowed })
    }

    /**
     * A train with no calling point, no end and no destination of ours, only
     * stops by name: a Eurostar. The push keeps its stops (they are all it can
     * be placed by), so its stops say nothing about whether the payload is a
     * push. Same rule as the Syncer's `RailFcmTrim.placedByStopsAlone`.
     */
    fun placedByStopsAlone(p: com.stationly.core.model.PredictionItem): Boolean =
        p.callsAt.isNullOrEmpty() && p.destId.isBlank() && p.destinations.isNullOrEmpty()
}

/** A place a train ends at: our station id ("" when unknown) and its name without the way there. */
data class RailEnd(val id: String, val place: String)

/**
 * One row of a National Rail board, ready to draw. Built by [RailBoard.rows].
 *
 * A rail row is a CLOCK row, not a countdown row: "07:42 Portsmouth Harbour
 * 3 On time", the way every station display in the country reads. The
 * countdown survives only as the optional [departsInMin] hint.
 */
data class RailRow(
    /** Stable across syncs: Darwin's service id, else time + destination. */
    val key: String,
    val scheduledMs: Long?,
    /** When it is due to leave: the expected time when there is one, else the scheduled. */
    val departsMs: Long? = scheduledMs,
    /** "07:42", UK time. */
    val scheduled: String,
    val destination: String,
    /** "" until announced. Many stations announce minutes before departure. */
    val platform: String,
    val status: RailStatus,
    /** What the status column says: "On time", "Due", "Exp 07:58", "Delayed", "Cancelled", or "". */
    val statusLabel: String,
    /** The data is too old for this row to claim a status; [statusLabel] is blank (except "Cancelled"). */
    val statusStale: Boolean,
    /** "07:58" when Darwin gave a time, even when [statusLabel] is suppressed (the detail sheet shows it, dated). */
    val expected: String?,
    val uncertain: Boolean,
    val reason: String?,
    val operator: String?,
    val operatorCode: String?,
    val coaches: Int?,
    val isBus: Boolean,
    val isFerry: Boolean,
    val lineHint: String?,
    val circular: Boolean,
    /** Whole minutes until it is due to leave; null once due, when cancelled, or when stale. */
    val departsInMin: Int?,
    val callsAt: List<String>,
    val matchesFilter: Boolean,
    /** Every later stop with its times, for "Calling at" and the train sheet. */
    val stops: List<com.stationly.core.model.RailStop> = emptyList(),
    /** Where it ends: one place, or two for a train that divides on the way. */
    val ends: List<RailEnd> = emptyList(),
)

/**
 * National Rail board rules. The TfL pipeline (group by platform → tick → cap)
 * does NOT apply to rail, for reasons measured in the backend's
 * NATIONAL_RAIL_V2_PLAN.md §3.2:
 *
 *  - **One list in scheduled order, never split by platform.** Platforms are
 *    announced late (Paddington: almost never early), so platform blocks make
 *    trains jump between blocks as they are announced.
 *  - **Scheduled order, not expected.** A delayed train keeps its place, as on
 *    the station display; it does not leapfrog the trains around it.
 *  - **The feed decides when a train has gone, while the feed is talking.** A
 *    late train is still at the platform after its time; Darwin drops it once it
 *    leaves. Once nothing has come for [BoardPolicy.railFeedTrustMs] the clock
 *    takes over, since it is then the only witness left. A train "Delayed" with
 *    no new time is kept until its status is withdrawn: the clock knows nothing
 *    about it either.
 *  - **"On time" is a promise about the future.** A train still listed a minute
 *    after its time with nothing said against it is "Due", as on a TfL board.
 *  - **Stale status is withdrawn.** Past [BoardPolicy.railStatusMaxAgeMs] a row
 *    shows its scheduled time only. A stale "On time" is a claim the rider acts
 *    on; a stale countdown merely drifts. "Cancelled" is kept.
 *
 * Pure: no clock, no storage. The Swift widget's twin follows the same rules.
 */
object RailBoard {

    /**
     * National Rail Enquiries' credit, shown wherever their data is (NRE
     * Developer Guidelines: beside the board, or as static or scrolling text on
     * a dot-matrix display). One copy for every surface and both platforms.
     */
    const val CREDIT = "Powered by National Rail Enquiries"

    /** An on-time train a minute or more past its time and still listed. */
    const val DUE = "Due"

    /** What the status column says of a train with nothing wrong. The one status said quietly. */
    const val ON_TIME = "On time"
    private const val DUE_AFTER_MS = 60_000L

    /** The longest "time to get here" offered, and the most a stored one may mean. */
    const val MAX_WALK_MIN = 30

    fun rows(
        predictions: List<PredictionDisplay>,
        nowMs: Long,
        /** When the backend last answered for this board (`SyncStatusEntity`); null means never. */
        syncedAtMs: Long?,
        policy: BoardPolicy = BoardPolicyStore.current,
        zone: TimeZone = LONDON,
    ): List<RailRow> {
        val stale = isStale(nowMs, syncedAtMs, policy)
        val feedDecides = syncedAtMs != null && nowMs - syncedAtMs <= policy.railFeedTrustMs
        return predictions
            .asSequence()
            .map { it to (it.rail ?: RailInfo(stdMs = it.targetEpochMs)) }
            // A train with an actual time at a later stop has left here, whatever
            // the row still says: Darwin can miss the departure report (the
            // Elizabeth line's central stations, Farringdon 2026-12-21) and keep
            // it "On time" with its next stop already "Departed".
            .filterNot { (_, rail) -> hasLeft(rail) }
            .filter { (_, rail) ->
                feedDecides || (!stale && rail.railStatus == RailStatus.DELAYED) ||
                    (rail.departsMs ?: Long.MAX_VALUE) + policy.railStaleDepartedGraceMs >= nowMs
            }
            .sortedWith(compareBy<Pair<PredictionDisplay, RailInfo>>(
                { it.second.stdMs == null }, { it.second.stdMs }, { it.second.serviceId }, { it.first.destination },
            ))
            .take(policy.railRowCap)
            .map { (p, rail) -> row(p, rail, nowMs, stale, zone) }
            .toList()
    }

    /** True when the train has reached a later stop: an actual time on any of them. */
    fun hasLeft(rail: RailInfo): Boolean =
        rail.railStatus != RailStatus.CANCELLED && rail.stops.any { !it.at.isNullOrBlank() && !it.isCancelled }

    /** A train's [RailRow.key]: its service id, else its time and destination. */
    fun keyOf(p: PredictionDisplay, rail: RailInfo = p.rail ?: RailInfo(stdMs = p.targetEpochMs)): String =
        rail.serviceId.ifEmpty { "${rail.stdMs ?: p.targetEpochMs}_${p.destination}" }

    /**
     * The trains someone [walkMin] minutes from the station can still catch
     * ([com.stationly.core.model.user.BoardConfig.railWalkMin]); all of them at 0.
     * A train "Delayed" with no new time is kept: it may well still be there.
     */
    fun reachable(rows: List<RailRow>, nowMs: Long, walkMin: Int): List<RailRow> {
        if (walkMin <= 0) return rows
        val there = nowMs + walkMin.coerceAtMost(MAX_WALK_MIN) * 60_000L
        return rows.filter { it.status == RailStatus.DELAYED || (it.departsMs ?: Long.MAX_VALUE) >= there }
    }

    /**
     * The walk time a station's boards apply: its saved one while the backend
     * offers the setting ([com.stationly.core.config.FeatureFlags.RAIL_WALK_TIME]),
     * else none, so a hidden setting never leaves trains off unseen.
     */
    fun walkMin(
        config: com.stationly.core.model.user.BoardConfig?,
        offered: Boolean = com.stationly.core.config.FeatureFlags.isOn(com.stationly.core.config.FeatureFlags.RAIL_WALK_TIME),
    ): Int = if (offered) (config?.railWalkMin ?: 0).coerceIn(0, MAX_WALK_MIN) else 0

    /** True when the data is older than a rail row may claim a status from. */
    fun isStale(nowMs: Long, syncedAtMs: Long?, policy: BoardPolicy = BoardPolicyStore.current): Boolean =
        syncedAtMs == null || nowMs - syncedAtMs > policy.railStatusMaxAgeMs

    private fun row(p: PredictionDisplay, rail: RailInfo, nowMs: Long, stale: Boolean, zone: TimeZone): RailRow {
        val status = rail.railStatus
        val expected = rail.expectedMs?.let { clock(it, zone) }
        val label = when {
            status == RailStatus.CANCELLED -> "Cancelled"
            stale -> ""
            status == RailStatus.ON_TIME -> if ((rail.departsMs ?: Long.MAX_VALUE) + DUE_AFTER_MS <= nowMs) DUE else ON_TIME
            status == RailStatus.EXPECTED && expected != null -> "Exp $expected"
            status == RailStatus.DELAYED -> "Delayed"
            else -> ""
        }
        val inMin = rail.departsMs
            ?.takeIf { !stale && status != RailStatus.CANCELLED && status != RailStatus.DELAYED }
            ?.let { ((it - nowMs) / 60_000L).toInt() }
            ?.takeIf { it > 0 }
        return RailRow(
            key = keyOf(p, rail),
            scheduledMs = rail.stdMs,
            departsMs = rail.departsMs,
            scheduled = rail.stdMs?.let { clock(it, zone) } ?: "",
            destination = p.destination,
            platform = p.platform,
            status = status,
            statusLabel = label,
            statusStale = stale && status != RailStatus.CANCELLED,
            expected = expected,
            uncertain = rail.uncertain,
            reason = rail.reason,
            operator = rail.operator,
            operatorCode = rail.operatorCode,
            coaches = rail.coaches,
            isBus = rail.isBus,
            isFerry = rail.isFerry,
            lineHint = rail.lineHint,
            circular = rail.circular,
            departsInMin = inMin,
            callsAt = rail.callsAt,
            matchesFilter = p.matchesFilter,
            stops = rail.stops,
            ends = rail.destinations.filter { it.name.isNotBlank() }.map { RailEnd(it.id, it.name.trim()) }
                .ifEmpty { listOf(RailEnd(p.destId, RailOneLine.placeAndRoute(p.destination).first)) },
        )
    }

    /** The railway's time zone, by name: the widget's clock takes a name. */
    const val LONDON_ZONE = "Europe/London"

    /**
     * UK wall-clock "HH:mm". Falls back to the device zone where the time zone
     * database is unavailable (wasm without zone data), which is still right
     * for a phone in the UK.
     */
    val LONDON: TimeZone = runCatching { TimeZone.of(LONDON_ZONE) }.getOrElse { TimeZone.currentSystemDefault() }

    fun clock(epochMs: Long, zone: TimeZone = LONDON): String {
        val t = Instant.fromEpochMilliseconds(epochMs).toLocalDateTime(zone)
        return "${t.hour.toString().padStart(2, '0')}:${t.minute.toString().padStart(2, '0')}"
    }
}
