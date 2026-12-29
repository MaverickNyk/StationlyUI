package com.stationly.core.util

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn

/**
 * The National Rail banner: when it shows, and what it says.
 *
 * Owner, 2026-12-21: on top for everybody, not only the first time, until April
 * 2027, and all of it served. The backend decides who may see it at all
 * (`rail.banner.show`, only for builds offered the rail tile: backend
 * `RailBannerService`), and this keeps a cached "true" from outliving
 * `rail.banner.until`. The home copy can be hidden on a phone for
 * `rail.banner.snooze_days`; then it comes back.
 *
 * Pure, so the rules are unit tests (`RailBannerTest`). Every word is served,
 * these are the compiled defaults.
 */
data class RailBanner(val strings: Map<String, String>) {

    /** Where the banner can stand. */
    enum class Place(val key: String) { HOME("rail.banner.home"), MODE("rail.banner.mode") }

    private fun word(key: String, default: String) = strings[key]?.takeIf { it.isNotBlank() } ?: default
    private fun on(key: String, default: Boolean) = strings[key]?.trim()?.lowercase()?.let { it == "true" } ?: default

    private fun londonMidnight(day: String): Long? = runCatching {
        LocalDate.parse(day.trim()).atStartOfDayIn(TimeZone.of("Europe/London")).toEpochMilliseconds()
    }.getOrNull()

    /** The first moment it is no longer shown: London midnight of `until`. */
    val endsMs: Long? get() = londonMidnight(word(KEY_UNTIL, UNTIL))

    /**
     * The first moment it shows: London midnight of `from`; null for none ("-"
     * or not served). Held here rather than on the server, so a config fetched
     * the day before still starts on time.
     */
    val startsMs: Long?
        get() = strings[KEY_FROM]?.trim()?.takeIf { it.isNotEmpty() && it != "-" }?.let { londonMidnight(it) ?: Long.MAX_VALUE }

    val snoozeMs: Long get() = (strings[KEY_SNOOZE]?.trim()?.toLongOrNull()?.coerceIn(0, 365) ?: SNOOZE_DAYS) * DAY_MS

    /** How long a phone sees it, from the first time; null for every day until the end. */
    val maxMs: Long? get() = strings[KEY_MAX_DAYS]?.trim()?.toLongOrNull()?.coerceIn(0, 365)?.takeIf { it > 0 }?.let { it * DAY_MS }

    /** Only for people with no train station saved yet (`no_rail_station`); else everyone. */
    val onlyWithoutRail: Boolean get() = strings[KEY_AUDIENCE]?.trim()?.lowercase() == "no_rail_station"

    /** The share of phones (0..100) that see it. */
    val percent: Int get() = strings[KEY_PERCENT]?.trim()?.toIntOrNull()?.coerceIn(0, 100) ?: 100

    /** After this many "Hide for now" on home it stays hidden; 0 (the default) for never. */
    val maxCloses: Int get() = strings[KEY_MAX_CLOSES]?.trim()?.toIntOrNull()?.coerceIn(0, 50) ?: 0

    /**
     * Which showing of the banner this is. A phone's memory of it (hidden,
     * closes, first seen, lit) belongs to one campaign: serving a new one shows
     * it afresh everywhere, keeping each phone's place in the rollout.
     */
    val campaign: String get() = strings[KEY_CAMPAIGN]?.trim()?.takeIf { it.isNotEmpty() } ?: "1"

    /**
     * Whether it shows at [place] now. Off unless served on: an old config, or
     * none, says nothing about a feature this build may not be offered.
     * [hiddenAtMs] is when it was last hidden on this phone (home only).
     * [firstSeenMs] is when this phone first showed it (for `max_days`),
     * [hasRailStation] whether a train station is already saved (for
     * `audience`), [bucket] this phone's kept place, 0..99 (for `percent`).
     */
    fun shows(
        place: Place,
        nowMs: Long,
        hiddenAtMs: Long? = null,
        railOn: Boolean = true,
        firstSeenMs: Long? = null,
        hasRailStation: Boolean = false,
        bucket: Int = 0,
        closes: Int = 0,
    ): Boolean {
        if (!railOn || !on(KEY_SHOW, false) || !on(place.key, true)) return false
        val ends = endsMs ?: return false
        if (nowMs >= ends) return false
        startsMs?.let { if (nowMs < it) return false }
        if (bucket !in 0 until percent) return false
        if (onlyWithoutRail && hasRailStation) return false
        maxMs?.let { max -> if (firstSeenMs != null && nowMs - firstSeenMs >= max) return false }
        if (place == Place.HOME && hiddenAtMs != null && nowMs - hiddenAtMs in 0 until snoozeMs) return false
        if (place == Place.HOME && maxCloses > 0 && closes >= maxCloses) return false
        return true
    }

    /** Whether the next close on home is the last one allowed: its words say so ("Don't show again"). */
    fun isLastClose(closes: Int): Boolean = maxCloses > 0 && closes + 1 >= maxCloses

    // Owner, 2026-12-21: a headline, one sentence, one action. Quiet since
    // 2026-12-26 (`look`).
    val title get() = word("rail.banner.title", "National Rail")
    val cta get() = word("rail.banner.cta", "Add a train station")
    val close get() = word("rail.banner.close", "Hide for now")
    /** The one line under National Rail's name as the first mode tile. */
    val modeBody get() = word("rail.banner.mode_body", "Live departures at every station in Great Britain.")
    /** "New", beside the name, on home and the mode step. */
    val tag get() = word("rail.banner.tag", "New")
    /** The line under the name on home; [signShort] where it does not fit. */
    val sign get() = word("rail.banner.sign", "Live departures at every station")
    val signShort get() = word("rail.banner.sign_short", "Live trains, every station")
    /** The action for someone with a train station saved already. */
    val ctaMore get() = word("rail.banner.cta_more", "Add another train station")
    /** The close's words when it is the last allowed ([isLastClose]). */
    val closeLast get() = word("rail.banner.close_last", "Don't show again")

    /**
     * How the home banner looks (`rail.banner.look`). Owner, 2026-12-26: the
     * five quiet, Apple-like looks are the final set. Each has its served [key];
     * a value this build does not know, including the retired `note`, `ticket`
     * and `slot`, is [DEFAULT_LOOK].
     */
    enum class Look(val key: String) {
        /** A slim National Rail card tucked behind the first station's card, as Wallet stacks cards; a tap opens it. */
        TUCKED("tucked"),
        /** One row, as Settings offers a suggestion: an app-style tile, the name, the action, a chevron. */
        ROW("row"),
        /** Train stations near the phone, as the share sheet offers people; one tap starts that station. */
        NEARBY("nearby"),
        /** One small line under the Stationly name in the top bar. */
        CAPTION("caption"),
        /** One small centred pill. */
        CAPSULE("capsule");

        companion object {
            fun of(value: String?): Look? = value?.trim()?.lowercase()?.let { v -> entries.firstOrNull { it.key == v } }
        }
    }

    /**
     * The served look; [DEFAULT_LOOK] for none. One this build does not know (a
     * look added later) draws [fallbackLook], the plain one, rather than this
     * build's busiest (product review, round 2).
     */
    val look: Look
        get() {
            val raw = strings[KEY_LOOK]?.trim()?.takeIf { it.isNotEmpty() } ?: return DEFAULT_LOOK
            return Look.of(raw) ?: fallbackLook
        }

    /**
     * A split of phones between looks (`rail.banner.looks`, e.g.
     * `row:34,nearby:33,capsule:33`), so the looks can be compared during the
     * rollout. Weights must be whole and add up to 100; anything else, or "-",
     * is no split (every phone gets [look]). Each phone keeps its own place for
     * it ([armBucket]), apart from its place in `percent`, so a small `percent`
     * does not put every phone it lets in into one look.
     */
    val looks: List<Pair<Look, Int>>?
        get() {
            val raw = strings[KEY_LOOKS]?.trim()?.takeIf { it.isNotEmpty() && it != "-" } ?: return null
            val parts = raw.split(',').map { part ->
                val (name, weight) = part.split(':').map { it.trim() }.takeIf { it.size == 2 } ?: return null
                (Look.of(name) ?: return null) to (weight.toIntOrNull()?.takeIf { it in 0..100 } ?: return null)
            }
            return parts.takeIf { it.isNotEmpty() && it.sumOf { p -> p.second } == 100 && it.map { p -> p.first }.distinct().size == it.size }
        }

    /** The look this phone is given (its "arm"): its share of [looks] by its kept [armBucket] (0..99), else [look]. */
    fun armLook(armBucket: Int): Look {
        val split = looks ?: return look
        var upTo = 0
        for ((l, weight) in split) {
            upTo += weight
            if (armBucket < upTo) return l
        }
        return look
    }

    /**
     * The quieter look a phone moves to (`rail.banner.look_later`) once it has
     * seen the banner for [laterDays] days, or after its first "Hide for now":
     * "less, please". Per phone rather than by date, because the rollout is
     * staggered. Null ("-") for none.
     */
    val lookLater: Look?
        get() = when (val v = strings[KEY_LOOK_LATER]?.trim()?.lowercase()) {
            null, "" -> LOOK_LATER
            "-" -> null
            else -> Look.of(v) ?: LOOK_LATER
        }

    /** Days from a phone's first sight of the banner to [lookLater]; 0 for only after a close. */
    val laterDays: Int get() = strings[KEY_LOOK_LATER_DAYS]?.trim()?.toIntOrNull()?.coerceIn(0, 365) ?: LOOK_LATER_DAYS

    /** The look this phone is due: its [armLook], or [lookLater] once that applies. */
    fun chosenLook(armBucket: Int, firstSeenMs: Long?, closes: Int, nowMs: Long): Look {
        val later = lookLater ?: return armLook(armBucket)
        return if (dueLater(firstSeenMs, closes, nowMs)) later else armLook(armBucket)
    }

    /** Whether this phone has moved to [lookLater]: after a close, or [laterDays] after it first saw the banner. */
    fun dueLater(firstSeenMs: Long?, closes: Int, nowMs: Long): Boolean {
        if (lookLater == null) return false
        val days = laterDays
        val aged = days > 0 && firstSeenMs != null && nowMs - firstSeenMs >= days * DAY_MS
        return closes > 0 || aged
    }

    /**
     * A saved TfL board's station that is a National Rail station too:
     * [savedName] as people say it ("Paddington"), and that station
     * ([railName], "London Paddington"). Found by `RailNearbyPlaces.twinOf`.
     */
    data class Twin(
        val savedName: String, val railId: String, val railName: String, val crs: String,
        /** The saved board it is about: home draws the banner beside that board (owner, 2026-12-26). */
        val savedKey: String = "",
    )

    /** What the banner may say about the phone's own stations (`rail.banner.personal`). */
    enum class Personal(val key: String) {
        /** "National Rail at Paddington", in the look it is due, opening that station's setup. */
        TWIN("twin"),
        /** The nearby look, in place of the one it is due. */
        NEARBY("nearby"),
    }

    /** [Personal] notes allowed, the first that applies wins; none for "-". */
    val personal: List<Personal>
        get() {
            val raw = strings[KEY_PERSONAL]?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return DEFAULT_PERSONAL
            if (raw == "-") return emptyList()
            val list = raw.split(',').mapNotNull { v -> Personal.entries.firstOrNull { it.key == v.trim() } }.distinct()
            return list.ifEmpty { DEFAULT_PERSONAL }
        }

    /**
     * What this visit says about the phone's own stations (owner, 2026-12-26:
     * "National Rail stations near you", "Paddington has National Rail too"):
     * the first of [personal] it has. [Personal.TWIN] for a [twin], in any
     * look; [Personal.NEARBY] where the nearby look can be drawn ([room]),
     * unless the phone has moved to the quieter later look ([later]) or is due
     * the caption. Null for neither, and for a phone served the nearby look,
     * which already is about its own stations.
     */
    fun personalFor(arm: Look, twin: Twin?, room: Room, later: Boolean): Personal? {
        if (arm == Look.NEARBY) return null
        return personal.firstOrNull { p ->
            when (p) {
                Personal.TWIN -> twin != null
                Personal.NEARBY -> !later && arm != Look.CAPTION && canDraw(Look.NEARBY, room)
            }
        }
    }

    private fun fill(template: String, twin: Twin) = template.replace("{station}", twin.savedName).replace("{rail}", twin.railName)

    /** "National Rail at Paddington": the heading, and the caption's and capsule's words, for [twin]. */
    fun twinTitle(twin: Twin) = fill(word(KEY_TWIN_TITLE, "National Rail at {station}"), twin)
    /** The open tucked card's line for [twin]. */
    fun twinBody(twin: Twin) = fill(word(KEY_TWIN_BODY, "Live trains from {rail}, next to your other boards."), twin)
    /** The action for [twin]: it opens that station's setup. */
    fun twinCta(twin: Twin) = fill(word(KEY_TWIN_CTA, "Add these trains"), twin)

    /**
     * These words for [twin]: its heading, line and action in place of the
     * general ones, in every look (the short words stay, for where it does not fit).
     */
    fun forTwin(twin: Twin): RailBanner {
        val title = twinTitle(twin)
        val cta = twinCta(twin)
        return copy(
            strings = strings + mapOf(
                "rail.banner.title" to title,
                "rail.banner.caption" to title,
                "rail.banner.cta" to cta,
                "rail.banner.cta_more" to cta,
                "rail.banner.card_body" to twinBody(twin),
            ),
        )
    }

    /**
     * The look for a phone that cannot draw the one it is due (`rail.banner.fallback`):
     * the row unless served; never tucked or nearby, which have conditions of their own.
     */
    val fallbackLook: Look
        get() = Look.of(strings[KEY_FALLBACK])?.takeIf { it != Look.NEARBY && it != Look.TUCKED } ?: Look.ROW

    /**
     * What home has room for on this visit, which decides whether a look can be
     * drawn: [carousel] (a peek cannot stay behind a page that turns),
     * [nearbyStations] found for this phone (home never asks for location),
     * and the phone's [fontScale] (UX review, 2026-12-26).
     */
    data class Room(val carousel: Boolean = false, val nearbyStations: Int = 0, val fontScale: Float = 1f)

    /** Whether [look] can be drawn in [room]. */
    fun canDraw(look: Look, room: Room): Boolean = when (look) {
        // Text above 130%: the peek's slim row would clip the name (UX review, round 2).
        Look.TUCKED -> !room.carousel && room.fontScale <= 1.3f
        Look.ROW -> true
        Look.NEARBY -> room.nearbyStations >= NEARBY_MIN && room.fontScale <= 1.5f
        Look.CAPTION -> room.fontScale <= 1.35f
        Look.CAPSULE -> room.fontScale <= 1.5f
    }

    /** The look home draws for [chosen] in [room]: it, else [fallbackLook], else the row, which always draws. */
    fun drawnLook(chosen: Look, room: Room): Look = when {
        canDraw(chosen, room) -> chosen
        canDraw(fallbackLook, room) -> fallbackLook
        else -> Look.ROW
    }

    /** The action in a word, where it sits in a small button (the capsule). */
    val ctaShort get() = word("rail.banner.cta_short", "Add")
    /** Served for builds from before the five looks (their empty board's place); not drawn here. */
    val slotBody get() = word("rail.banner.slot_body", "National Rail is new on Stationly")

    /** The open tucked card's sentence. */
    val cardBody get() = word("rail.banner.card_body", "Live trains from every station in Great Britain.")
    /** "National Rail is here": the caption's and the capsule's words; [captionShort] where they do not fit. */
    val caption get() = word("rail.banner.caption", "National Rail is here")
    val captionShort get() = word("rail.banner.caption_short", "National Rail")
    /** The heading over the nearby stations. */
    val nearbyTitle get() = word("rail.banner.nearby_title", "National Rail near you")
    /** The text button that hides the nearby stations, and the row's swipe action. */
    val hideShort get() = word("rail.banner.hide_short", "Hide")
    /** The nearby stations' last token, which opens the station list, and what a screen reader says for it. */
    val search get() = word("rail.banner.search", "Search")
    val searchSpoken get() = word("rail.banner.search_spoken", "Search train stations")
    /** A nearby station for a screen reader: `{station}` and `{distance}` filled in. */
    fun tokenSpoken(station: String, distance: String?): String {
        val template = word("rail.banner.token_spoken", "Add {station}, {distance} away")
        return if (distance.isNullOrBlank()) template.replace(Regex(",?\\s*\\{distance}[^,.]*"), "").replace("{station}", station).trim()
        else template.replace("{station}", station).replace("{distance}", distance)
    }
    /** The tucked card's tap for a screen reader, tucked and open. */
    val openSpoken get() = word("rail.banner.open_spoken", "Show more")
    val tuckSpoken get() = word("rail.banner.tuck_spoken", "Show less")

    companion object {
        const val KEY_SHOW = "rail.banner.show"
        const val KEY_UNTIL = "rail.banner.until"
        const val KEY_SNOOZE = "rail.banner.snooze_days"
        const val KEY_FROM = "rail.banner.from"
        const val KEY_MAX_DAYS = "rail.banner.max_days"
        const val KEY_AUDIENCE = "rail.banner.audience"
        const val KEY_PERCENT = "rail.banner.percent"
        const val KEY_MAX_CLOSES = "rail.banner.max_closes"
        const val KEY_CAMPAIGN = "rail.banner.campaign"
        const val KEY_LOOK = "rail.banner.look"
        const val KEY_LOOKS = "rail.banner.looks"
        const val KEY_LOOK_LATER = "rail.banner.look_later"
        const val KEY_LOOK_LATER_DAYS = "rail.banner.look_later_days"
        const val KEY_FALLBACK = "rail.banner.fallback"
        const val KEY_PERSONAL = "rail.banner.personal"
        const val KEY_TWIN_TITLE = "rail.banner.twin_title"
        const val KEY_TWIN_BODY = "rail.banner.twin_body"
        const val KEY_TWIN_CTA = "rail.banner.twin_cta"
        val DEFAULT_PERSONAL = listOf(Personal.TWIN, Personal.NEARBY)
        val LOOK_LATER = Look.CAPTION
        const val LOOK_LATER_DAYS = 7
        /** Fewer nearby stations than this and the nearby look is not drawn. */
        const val NEARBY_MIN = 2
        /** Where a phone keeps its place in [looks] (0..99), apart from its place in `percent`. */
        const val ARM_BUCKET_KEY = "rail_banner_arm_bucket"
        val DEFAULT_LOOK = Look.TUCKED
        /** Where a phone keeps how many times the home banner was hidden (the phone's own storage, beside [HIDDEN_AT_KEY]). */
        const val CLOSES_KEY = "rail_banner_closes"
        /** Where a phone keeps the campaign its memory belongs to. */
        const val CAMPAIGN_MEMORY_KEY = "rail_banner_campaign"
        /** Where a phone keeps the London day it last logged a showing, per place (`_home`, `_mode`). */
        const val SHOWN_DAY_KEY = "rail_banner_shown_day"
        /** Where a phone keeps when it first showed the banner (for `max_days`). */
        const val FIRST_SEEN_KEY = "rail_banner_first_seen"
        /** Where a phone keeps its place in the banner's rollout (for `percent`). */
        const val BUCKET_KEY = "rail_banner_bucket"
        /** Where a phone keeps when the home banner was last hidden. */
        const val HIDDEN_AT_KEY = "rail_banner_hidden_at"
        const val UNTIL = "2027-04-01"
        const val SNOOZE_DAYS = 14L
        private const val DAY_MS = 24 * 60 * 60 * 1000L
    }
}
