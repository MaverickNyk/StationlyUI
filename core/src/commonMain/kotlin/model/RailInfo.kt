package com.stationly.core.model

import com.stationly.core.util.StationlyFormatters
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * National Rail. The wire contract is the backend's
 * `docs/national-rail/CONTRACT.md`; this file holds the app's side of it.
 *
 * A rail board is an ordinary board (`UserSelection`, `PredictionEntity`, the
 * same sync and stream) whose rows carry a [RailInfo]. Everything TfL-specific
 * keeps working because every rail field is additive and null on TfL rows.
 */
object RailMode {
    /** Mode id, line id: both are `national-rail` (CONTRACT §1). */
    const val ID = "national-rail"

    /** The one direction a rail board has. */
    const val DIRECTION = "all"

    /**
     * True for a rail board. Checks the line as well as the mode, because a
     * board restored from an older record can carry a blank mode, and the
     * line id is `national-rail` on every rail board by construction.
     */
    fun isRail(mode: String?, line: String? = null): Boolean =
        mode.equals(ID, ignoreCase = true) || line.equals(ID, ignoreCase = true)
}

@Serializable
data class RailDestination(val id: String = "", val name: String = "")

/** One station message (Darwin NRCC), plain text. */
@Serializable
data class StationMessage(val text: String = "")

/** Darwin's verdict on a departure. Unknown wire values read as [NO_REPORT]. */
enum class RailStatus {
    ON_TIME, EXPECTED, DELAYED, CANCELLED, NO_REPORT;

    companion object {
        fun fromWire(raw: String?): RailStatus =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: NO_REPORT
    }
}

/**
 * The National Rail detail of one departure, as stored with its row.
 *
 * Times are epoch millis, parsed once at ingest: the board re-reads rows every
 * second and must not parse ISO strings on that path.
 */
@Serializable
data class RailInfo(
    val stdMs: Long? = null,
    val status: String = RailStatus.NO_REPORT.name,
    val expectedMs: Long? = null,
    val uncertain: Boolean = false,
    val reason: String? = null,
    val operator: String? = null,
    val operatorCode: String? = null,
    val coaches: Int? = null,
    val serviceType: String? = null,
    val callsAt: List<String> = emptyList(),
    val destinations: List<RailDestination> = emptyList(),
    val lineHint: String? = null,
    val circular: Boolean = false,
    val serviceId: String = "",
) {
    val railStatus: RailStatus get() = RailStatus.fromWire(status)
    val isBus: Boolean get() = serviceType.equals("bus", ignoreCase = true)
    val isFerry: Boolean get() = serviceType.equals("ferry", ignoreCase = true)

    /** When the train is expected to leave: Darwin's time if it gave one, else the timetable's. */
    val departsMs: Long? get() = expectedMs ?: stdMs

    fun encode(): String = JSON.encodeToString(serializer(), this)

    companion object {
        /** Lenient both ways: a newer app's row read by an older one must not throw. */
        internal val JSON = Json { ignoreUnknownKeys = true; coerceInputValues = true; encodeDefaults = false }

        /**
         * The rail detail of a wire prediction, or null when it carries none
         * (every TfL prediction). Ids and names are taken as sent; blanks dropped.
         */
        fun from(item: PredictionItem): RailInfo? {
            if (item.std == null && item.status == null) return null
            return RailInfo(
                stdMs = item.std?.let(StationlyFormatters::parseTargetEpochMs),
                status = RailStatus.fromWire(item.status).name,
                expectedMs = item.expected?.let(StationlyFormatters::parseTargetEpochMs),
                uncertain = item.uncertain == true,
                reason = item.reason?.trim()?.ifEmpty { null },
                operator = item.operator?.trim()?.ifEmpty { null },
                operatorCode = item.operatorCode?.trim()?.ifEmpty { null },
                coaches = item.coaches?.takeIf { it > 0 },
                serviceType = item.serviceType?.trim()?.lowercase()?.ifEmpty { null },
                callsAt = item.callsAt.orEmpty().filter { it.isNotBlank() }.distinct(),
                destinations = item.destinations.orEmpty().filter { it.id.isNotBlank() },
                lineHint = item.lineHint?.trim()?.ifEmpty { null },
                circular = item.circular == true,
                serviceId = item.serviceId?.trim().orEmpty(),
            )
        }

        /** Null for a TfL row, and for a stored value this build cannot read (shown as a plain row, never a crash). */
        fun decode(raw: String?): RailInfo? =
            raw?.takeIf { it.isNotBlank() }?.let { runCatching { JSON.decodeFromString(serializer(), it) }.getOrNull() }

        fun encodeMessages(messages: List<StationMessage>): String? =
            messages.filter { it.text.isNotBlank() }.takeIf { it.isNotEmpty() }
                ?.let { JSON.encodeToString(kotlinx.serialization.builtins.ListSerializer(StationMessage.serializer()), it) }

        fun decodeMessages(raw: String?): List<StationMessage> =
            raw?.takeIf { it.isNotBlank() }
                ?.let { runCatching { JSON.decodeFromString(kotlinx.serialization.builtins.ListSerializer(StationMessage.serializer()), it) }.getOrNull() }
                .orEmpty()
    }
}
