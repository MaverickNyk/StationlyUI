package com.stationly.core.util

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The home banner's "National Rail near you" (UX and product review,
 * 2026-12-26), worked out on the phone: it holds every station's place
 * (`GET /stations/rail-index`, the same for everyone) and measures from its
 * own fix, so its location is never sent. A nearby search from home would send
 * it without the person doing anything about location, and the server's
 * request log keeps query strings.
 */
object RailNearbyPlaces {
    /**
     * One station's place, as the index sends it, with the ids of the TfL stops
     * at the same place ([tflIds]: the Tube, DLR, tram, Overground and
     * Elizabeth line stations a board may be saved under), for [twinOf].
     */
    data class Place(val id: String, val name: String, val crs: String, val lat: Double, val lon: Double, val tflIds: List<String> = emptyList())

    /** One station near the phone, [metres] from where it was. */
    data class Near(val id: String, val name: String, val crs: String, val metres: Double)

    /** The stations found near the phone at [atMs], nearest first. */
    data class Found(val atMs: Long, val stations: List<Near>)

    /** Within 30 miles, as the setup's nearby stations (owner, 2026-12-21). */
    const val RADIUS_M = 48_280.0
    /** Kept beyond the few drawn, so stations already saved can be skipped. */
    const val KEEP = 12
    /** A fix less sure than this (an approximate location) is not "near you". */
    const val PRECISE_M = 1_500.0
    /** Older than this and home does not draw them (they may be somewhere else now). */
    const val MAX_AGE_MS = 24 * 60 * 60 * 1000L

    private val json = Json { ignoreUnknownKeys = true }

    /**
     * A cell's text, or null when it is not a string or number (an array, an
     * object, JSON null). Per cell, so one bad row is skipped rather than
     * failing the whole list, and JSON null is never the text "null"
     * (PR #126 review).
     */
    private fun text(cell: kotlinx.serialization.json.JsonElement?): String? =
        (cell as? JsonPrimitive)?.takeIf { it !is kotlinx.serialization.json.JsonNull }?.content

    private fun number(cell: kotlinx.serialization.json.JsonElement?): Double? =
        (cell as? JsonPrimitive)?.takeIf { it !is kotlinx.serialization.json.JsonNull }?.doubleOrNull

    /** The index's stations; rows that are not [id, name, crs, lat, lon] are skipped, never fatal. */
    fun parse(body: String): List<Place> = runCatching {
        val rows = json.parseToJsonElement(body).jsonObject["stations"]?.jsonArray ?: return emptyList()
        rows.mapNotNull { row ->
            val cells = (row as? JsonArray)?.takeIf { it.size >= 5 } ?: return@mapNotNull null
            val id = text(cells[0])?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val name = text(cells[1])?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val lat = number(cells[3]) ?: return@mapNotNull null
            val lon = number(cells[4]) ?: return@mapNotNull null
            if (lat !in -90.0..90.0 || lon !in -180.0..180.0) return@mapNotNull null
            // A sixth cell since 2026-12-26; a row without one (or a bad one) has no TfL stops.
            val tfl = (cells.getOrNull(5) as? JsonArray)?.mapNotNull { text(it)?.takeIf { id -> id.isNotBlank() } }.orEmpty()
            Place(id, name, text(cells[2]).orEmpty(), lat, lon, tfl)
        }
    }.getOrDefault(emptyList())

    /** The [keep] nearest within [radiusM] of ([lat], [lon]), nearest first. */
    fun nearest(places: List<Place>, lat: Double, lon: Double, radiusM: Double = RADIUS_M, keep: Int = KEEP): List<Near> =
        places.asSequence()
            .map { p -> p to metresBetween(lat, lon, p.lat, p.lon) }
            .filter { (_, m) -> m <= radiusM }
            .sortedWith(compareBy<Pair<Place, Double>> { it.second }.thenBy { it.first.name })
            .take(keep)
            .map { (p, m) -> Near(p.id, p.name, p.crs, m) }
            .toList()

    /** What home may draw at [nowMs]: found under [MAX_AGE_MS] ago, without the stations already [saved]. */
    fun usable(found: Found?, saved: Set<String>, nowMs: Long): List<Near> {
        if (found == null || nowMs - found.atMs !in 0..MAX_AGE_MS) return emptyList()
        return found.stations.filter { it.id !in saved }
    }

    /** A saved TfL board's station, as [twinOf] needs it: the ids it may be saved under, and its name. */
    data class Saved(val ids: List<String>, val name: String, val key: String = "")

    /**
     * "National Rail at Paddington" (owner, 2026-12-26): the first of the
     * [saved] TfL boards, in home's order, that stands at a National Rail
     * station not saved already ([railSaved]), as the index pairs them. Null
     * for none.
     */
    fun twinOf(places: List<Place>, saved: List<Saved>, railSaved: Set<String>): RailBanner.Twin? =
        twinsOf(places, saved, railSaved).firstOrNull()

    /**
     * Every saved board's National Rail station, in home's order: one card each
     * during the banner (owner, 2026-12-26). A station is offered once, by the
     * first board at it, and never when it is saved already.
     */
    /** Whole words, for "the same place": "Bank" is not in "Banking", "Paddington" is in "London Paddington". */
    private fun words(name: String): Set<String> =
        name.lowercase().replace("'", "").split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() }.toSet()

    fun twinsOf(places: List<Place>, saved: List<Saved>, railSaved: Set<String>): List<RailBanner.Twin> {
        if (saved.isEmpty()) return emptyList()
        val byTfl = HashMap<String, Place>()
        for (place in places) for (id in place.tflIds) if (id !in byTfl) byTfl[id] = place
        if (byTfl.isEmpty()) return emptyList()
        val offered = HashSet<String>()
        val out = ArrayList<RailBanner.Twin>()
        for (board in saved) {
            val place = board.ids.firstNotNullOfOrNull { byTfl[it] } ?: continue
            if (place.id in railSaved || !offered.add(place.id)) continue
            // The board's own name only when it is the same place: a DLR board at Bank
            // with Cannon Street 260 m away is "National Rail at London Cannon Street".
            val same = spokenName(board.name).let { n -> n.isNotBlank() && words(place.name).containsAll(words(n)) }
            val name = if (same) spokenName(board.name) else place.name
            out += RailBanner.Twin(savedName = name, railId = place.id, railName = place.name, crs = place.crs, savedKey = board.key)
        }
        return out
    }

    /**
     * "Paddington" from "Paddington Underground Station" or "Paddington (H&C
     * Line)-Underground": the name people say. A bracket that names a line goes;
     * one that is part of the name stays ("Kensington (Olympia)").
     */
    fun spokenName(name: String): String {
        var n = name.replace(Regex("\\s*\\([^)]*\\bline\\b[^)]*\\)", RegexOption.IGNORE_CASE), "").trim()
        n = n.replace(Regex("\\s*-\\s*Underground$", RegexOption.IGNORE_CASE), "")
        for (tail in listOf(" Underground Station", " Rail Station", " DLR Station", " Overground Station", " Tram Stop", " Station")) {
            if (n.endsWith(tail, ignoreCase = true)) n = n.dropLast(tail.length)
        }
        return n.trim()
    }

    /** "0.4 mi", "12 mi", "80m": the setup's wording (nationalRailSelection.formatDistance). */
    fun distanceText(metres: Double): String {
        val miles = metres / 1609.34
        return when {
            miles < 0.1 -> "${metres.roundToInt()}m"
            miles >= 10 -> "${miles.roundToInt()} mi"
            else -> "${tenths(miles)} mi"
        }
    }

    /** The same for a screen reader: "0.4 miles", "1 mile", "80 metres". */
    fun distanceSpoken(metres: Double): String {
        val miles = metres / 1609.34
        return when {
            miles < 0.1 -> "${metres.roundToInt()} metres"
            miles >= 10 -> "${miles.roundToInt()} miles"
            else -> tenths(miles).let { if (it == "1.0") "1 mile" else "$it miles" }
        }
    }

    private fun tenths(miles: Double): String {
        val t = (miles * 10).roundToInt()
        return "${t / 10}.${t % 10}"
    }

    /** Kept on the phone between visits: `[atMs, [id, name, crs, metres], ...]`. */
    fun encode(found: Found): String = buildJsonArray {
        add(JsonPrimitive(found.atMs))
        found.stations.forEach { n ->
            add(buildJsonArray {
                add(JsonPrimitive(n.id)); add(JsonPrimitive(n.name)); add(JsonPrimitive(n.crs)); add(JsonPrimitive(n.metres.roundToInt()))
            })
        }
    }.toString()

    fun decode(text: String?): Found? = runCatching {
        val all = json.parseToJsonElement(text ?: return null).jsonArray
        val at = all.firstOrNull()?.jsonPrimitive?.longOrNull ?: return null
        Found(at, all.drop(1).mapNotNull { cell ->
            val c = (cell as? JsonArray)?.takeIf { it.size >= 4 } ?: return@mapNotNull null
            Near(
                text(c[0]) ?: return@mapNotNull null, text(c[1]) ?: return@mapNotNull null,
                text(c[2]).orEmpty(), number(c[3]) ?: return@mapNotNull null,
            )
        })
    }.getOrNull()

    /** Great-circle distance in metres. */
    fun metresBetween(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6_371_000.0
        val p1 = lat1 * PI_180; val p2 = lat2 * PI_180
        val dp = (lat2 - lat1) * PI_180; val dl = (lon2 - lon1) * PI_180
        val h = sin(dp / 2) * sin(dp / 2) + cos(p1) * cos(p2) * sin(dl / 2) * sin(dl / 2)
        return 2 * r * asin(sqrt(h.coerceIn(0.0, 1.0)))
    }

    private const val PI_180 = kotlin.math.PI / 180.0
}
