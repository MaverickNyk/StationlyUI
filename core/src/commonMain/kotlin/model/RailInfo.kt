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

/** "18:14": a time, not a word like "On time". Built once: read for every stop drawn. */
private val CLOCK_TIME = Regex("^\\d{1,2}:\\d{2}$")

/**
 * One later stop of a train, as Darwin gave it: name, timetabled "HH:mm", and
 * the live word or time ("On time", "18:14", "Delayed", "Cancelled"). Clock
 * strings, because they are only ever shown.
 */
@Serializable
data class RailStop(
    val name: String = "",
    /** Our station id ("9100…") when the backend knew the stop's CRS. */
    val id: String? = null,
    val st: String = "",
    val et: String? = null,
    val at: String? = null,
    val cancelled: Boolean? = null,
) {
    /** What to print beside the stop: the live time when it differs, else the timetabled one. */
    val shownTime: String get() = (at ?: et)?.takeIf { CLOCK_TIME.matches(it) } ?: st
    val isLate: Boolean get() = shownTime != st
    val isCancelled: Boolean get() = cancelled == true || et.equals("Cancelled", ignoreCase = true)
}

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
    /** Every later stop with times; empty when the payload carried none (an FCM copy). */
    val stops: List<RailStop> = emptyList(),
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
                stops = item.stops.orEmpty().filter { it.name.isNotBlank() && it.st.isNotBlank() },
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

/**
 * GET /api/v1/stations/operators/{id}: every train company that serves a
 * National Rail station, as codes, not only those on its board right now.
 */
@Serializable
data class RailStationOperatorsResponse(
    val id: String = "",
    val operators: List<String> = emptyList(),
)

/** GET /api/v1/rail/operators: the train companies, server-driven (names, colours, logos). */
@Serializable
data class RailOperatorsResponse(
    val version: String = "",
    val operators: List<RailOperatorDto> = emptyList(),
)

@Serializable
data class RailOperatorDto(
    val code: String = "",
    val name: String = "",
    val color: String = "",
    val logoUrl: String? = null,
    /** The mark for a board that draws it in one colour; null where [logoUrl] does for both. */
    val boardLogoUrl: String? = null,
    /** The picture for the small company plates (a one-line wordmark, or the symbol drawn beside the name); null where [logoUrl] does. */
    val plateLogoUrl: String? = null,
    /** How much of that mark's height its letters take (LNER's N hangs below the rest). */
    val boardLetters: Float = 1f,
    val logoWidth: Int? = null,
    val logoHeight: Int? = null,
    /** A one-line wordmark that still reads at row size; stacked logos and roundels show the name instead. */
    val compact: Boolean = false,
)

/**
 * One station trains from here go to, for the destination step's suggestions.
 * [weight]: how many trains go there next to the busiest destination, 0 to 1.
 */
@Serializable
data class RailReachStop(
    val id: String = "",
    val name: String = "",
    val weight: Float = 0f,
    /** TfL modes here, as a searched station has them (`alsoHere`), for its roundels. */
    val alsoHere: List<String> = emptyList(),
    /** "airport", "ferry". */
    val badges: List<String> = emptyList(),
    /** The station's code, "RDG". */
    val crs: String = "",
    /** From the station being set up, as search writes it ("36 mi"); null without coordinates. */
    val distance: String? = null,
    /** Operator codes whose trains call there, as far as is known. */
    val operators: List<String> = emptyList(),
)

/**
 * `GET /stations/reach/{id}`: where a rail station's trains go directly, learned
 * over weeks rather than read off the board of the moment. [top] is where most
 * of them go, most first. [confident] says whether a station missing from [to]
 * can be called "no direct trains"; until then the app only hints.
 */
@Serializable
data class RailStationReachResponse(
    val id: String = "",
    /** The station's own code, for "34 mi from PAD" under each suggestion. */
    val crs: String? = null,
    val to: List<String> = emptyList(),
    val top: List<RailReachStop> = emptyList(),
    val confident: Boolean = false,
    val coverage: Double = 0.0,
    /** [RailReachStop.weight] for every station reached that trains were counted to, by id. */
    val weights: Map<String, Float> = emptyMap(),
)

/**
 * One fetch of `GET /stations/rail-index` (every National Rail station's place):
 * the [body] as sent, or [unchanged] when the copy with [etag] is still current.
 */
data class RailIndexFetch(val body: String?, val etag: String?, val unchanged: Boolean)
