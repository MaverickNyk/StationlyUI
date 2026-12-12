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
     * @param allowed the board's chosen station ids (its destination and via ids together).
     * @param mode    VIA ("calling at") matches any later stop or end; DESTINATIONS only an end.
     *
     * FAILS OPEN on a row with nothing to judge by (no destination id and no
     * calling points: a "???" destination, a backend that predates the field),
     * like [com.stationly.core.repository.SqlStorage.matchesFilter] does for TfL.
     */
    /**
     * The station ids a rail board narrows to. The rail picker stores the chosen
     * stations as via ids AND destination ids (so `BoardFilter.isActive` holds);
     * either list is enough. Ingest and re-apply both call this, so they can
     * never disagree about what a rail board shows.
     */
    fun allowedFor(selection: UserSelection): Set<String> =
        (selection.destinationIds + selection.viaStationIds).filter { it.isNotBlank() }.toSet()

    fun matches(destId: String?, rail: RailInfo?, allowed: Set<String>, mode: FilterMode): Boolean {
        if (allowed.isEmpty() || mode == FilterMode.ALL) return true
        val ends = buildSet {
            if (!destId.isNullOrBlank()) add(destId)
            rail?.destinations?.forEach { add(it.id) }
        }
        val calls = rail?.callsAt.orEmpty()
        if (ends.isEmpty() && calls.isEmpty()) return true
        if (ends.any { it in allowed }) return true
        return mode == FilterMode.VIA && calls.any { it in allowed }
    }
}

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
    /** "07:42", UK time. */
    val scheduled: String,
    val destination: String,
    /** "" until announced. Many stations announce minutes before departure. */
    val platform: String,
    val status: RailStatus,
    /** What the status column says: "On time", "Exp 07:58", "Delayed", "Cancelled", or "". */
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
 *  - **The feed decides when a train has gone, while the feed is fresh.** A late
 *    train is still at the platform after its time; Darwin drops it once it
 *    leaves. Only when the data is stale does the clock take over, since it is
 *    then the only witness left.
 *  - **Stale status is withdrawn.** Past [BoardPolicy.railStatusMaxAgeMs] a row
 *    shows its scheduled time only. A stale "On time" is a claim the rider acts
 *    on; a stale countdown merely drifts. "Cancelled" is kept.
 *
 * Pure: no clock, no storage. The Swift widget's twin follows the same rules.
 */
object RailBoard {

    fun rows(
        predictions: List<PredictionDisplay>,
        nowMs: Long,
        /** When the backend last answered for this board (`SyncStatusEntity`); null means never. */
        syncedAtMs: Long?,
        policy: BoardPolicy = BoardPolicyStore.current,
        zone: TimeZone = LONDON,
    ): List<RailRow> {
        val stale = isStale(nowMs, syncedAtMs, policy)
        return predictions
            .asSequence()
            .map { it to (it.rail ?: RailInfo(stdMs = it.targetEpochMs)) }
            .filter { (_, rail) ->
                // With fresh data, trust the feed. With stale data, drop what the clock says has gone.
                !stale || rail.railStatus == RailStatus.CANCELLED ||
                    (rail.departsMs ?: Long.MAX_VALUE) + policy.railStaleDepartedGraceMs >= nowMs
            }
            .sortedWith(compareBy<Pair<PredictionDisplay, RailInfo>>(
                { it.second.stdMs == null }, { it.second.stdMs }, { it.second.serviceId }, { it.first.destination },
            ))
            .take(policy.railRowCap)
            .map { (p, rail) -> row(p, rail, nowMs, stale, zone) }
            .toList()
    }

    /** True when the data is older than a rail row may claim a status from. */
    fun isStale(nowMs: Long, syncedAtMs: Long?, policy: BoardPolicy = BoardPolicyStore.current): Boolean =
        syncedAtMs == null || nowMs - syncedAtMs > policy.railStatusMaxAgeMs

    private fun row(p: PredictionDisplay, rail: RailInfo, nowMs: Long, stale: Boolean, zone: TimeZone): RailRow {
        val status = rail.railStatus
        val expected = rail.expectedMs?.let { clock(it, zone) }
        val label = when {
            status == RailStatus.CANCELLED -> "Cancelled"
            stale -> ""
            status == RailStatus.ON_TIME -> "On time"
            status == RailStatus.EXPECTED && expected != null -> "Exp $expected"
            status == RailStatus.DELAYED -> "Delayed"
            else -> ""
        }
        val inMin = rail.departsMs
            ?.takeIf { !stale && status != RailStatus.CANCELLED && status != RailStatus.DELAYED }
            ?.let { ((it - nowMs) / 60_000L).toInt() }
            ?.takeIf { it > 0 }
        return RailRow(
            key = rail.serviceId.ifEmpty { "${rail.stdMs ?: p.targetEpochMs}_${p.destination}" },
            scheduledMs = rail.stdMs,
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
        )
    }

    /**
     * UK wall-clock "HH:mm". Falls back to the device zone where the time zone
     * database is unavailable (wasm without zone data), which is still right
     * for a phone in the UK.
     */
    val LONDON: TimeZone = runCatching { TimeZone.of("Europe/London") }.getOrElse { TimeZone.currentSystemDefault() }

    fun clock(epochMs: Long, zone: TimeZone = LONDON): String {
        val t = Instant.fromEpochMilliseconds(epochMs).toLocalDateTime(zone)
        return "${t.hour.toString().padStart(2, '0')}:${t.minute.toString().padStart(2, '0')}"
    }
}
