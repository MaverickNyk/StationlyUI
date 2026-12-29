package com.stationly.app.gallery

import com.stationly.app.ui.summary.components.BoardSection
import com.stationly.app.ui.dream.DreamSnapshot
import com.stationly.core.model.FilterMode
import com.stationly.core.model.LineStatus
import com.stationly.core.model.PredictionDisplay
import com.stationly.core.model.RailInfo
import com.stationly.core.model.RailStop
import com.stationly.core.model.StationMessage
import com.stationly.core.model.StationNotice
import com.stationly.core.model.UserSelection
import com.stationly.core.model.user.BoardConfig
import com.stationly.core.repository.RailStation
import com.stationly.core.util.MultiLineBoardProcessor
import com.stationly.core.util.RailBoard

/** The made-up boards of [BoardGalleryActivity], each named for what it shows. */
internal object GalleryBoards {
    class Case(
        val name: String, val station: String, val mode: String, val sections: List<BoardSection>,
        val config: BoardConfig = BoardConfig(), val online: Boolean = true, val paused: Boolean = false,
        val hero: Boolean = false, val strings: Map<String, String> = emptyMap(),
        val notices: Map<String, StationNotice> = emptyMap(),
    ) {
        val rail get() = mode == "national-rail"
    }

    private val all: Map<String, () -> Case> = linkedMapOf(
        "tfl-one" to ::tflOne, "tfl-many" to ::tflMany, "tfl-shared" to ::tflShared, "tfl-bus" to ::tflBus,
        "tfl-dlr" to ::tflDlr, "tfl-elizabeth" to ::tflElizabeth, "tfl-quiet" to ::tflQuiet, "tfl-offline" to ::tflOffline,
        "rail-busy" to ::railBusy, "rail-lead" to ::railLead, "rail-three" to ::railThree, "rail-one" to ::railOne,
        "rail-two-ways" to ::railTwoWays, "rail-trouble" to ::railTrouble, "rail-filter" to ::railFilter,
        "rail-picked" to ::railPicked, "rail-walk" to ::railWalk, "rail-night" to ::railNight, "rail-empty" to ::railEmpty,
        "rail-stale" to ::railStale, "rail-paused" to ::railPaused, "rail-unknown" to ::railUnknown, "rail-long" to ::railLong,
    )
    val names: String get() = all.keys.joinToString()

    /** One board, or several: "rail-busy,tfl-many". */
    fun named(which: String): List<Case> = which.split(",").mapNotNull { all[it.trim()]?.invoke() }

    /** [case]'s station as the screensaver reads one. */
    fun snapshot(case: Case): DreamSnapshot {
        val sections = case.sections
        val first = sections.first()
        val synced = sections.maxOf { it.lastUpdated }
        if (case.rail) return DreamSnapshot(
            first.selection, first.predictions, lineStatus = null, lastUpdatedMs = synced,
            rail = RailStation(
                first.predictions, case.config.railCompanies, first.messages.map { it.text }, synced.takeIf { it > 0 },
                first.coversUntil, case.paused, case.config.railWalkMin,
            ),
        )
        val (severity, reason) = first.lineStatus?.split(" : ", limit = 2).orEmpty().let { it.getOrNull(0) to it.getOrNull(1) }
        return DreamSnapshot(
            first.selection, sections.flatMap { it.predictions },
            LineStatus(first.selection.line, first.selection.line, first.selection.mode, severity ?: "Good Service", reason, ""),
            feeds = sections.map {
                MultiLineBoardProcessor.Feed(
                    stationId = it.selection.station, line = it.selection.line, direction = it.selection.direction,
                    terminus = it.selection.singleTerminus, nextStop = it.selection.directionTowards, predictions = it.predictions,
                )
            },
            lastUpdatedMs = synced,
        )
    }

    // ── TfL ──

    private val now get() = System.currentTimeMillis()

    private fun arrival(to: String, minutes: Int, platform: String, stop: String? = null) = PredictionDisplay(
        destination = to, platform = platform, eta = if (minutes == 0) "Due" else "$minutes min", isDue = minutes == 0,
        stopLetter = stop, targetEpochMs = now + minutes * 60_000L + 25_000L,
    )

    private fun line(
        mode: String, line: String, station: String, direction: String, arrivals: List<PredictionDisplay>,
        status: String? = "Good Service", ageS: Int = 12, termini: List<String> = emptyList(),
    ) = BoardSection(
        selection = UserSelection(
            mode = mode, line = line, station = "gallery-$station", stationName = station, direction = direction,
            destinations = emptyList(), destinationIds = emptyList(), directionName = direction, directionDestinations = termini,
        ),
        predictions = arrivals, lineStatus = status, lastUpdated = now - ageS * 1000L,
    )

    private fun tflOne() = Case("One line, both ways", "Oxford Circus", "tube", listOf(
        line("tube", "victoria", "Oxford Circus", "Northbound", listOf(
            arrival("Walthamstow Central", 0, "Platform 5"), arrival("Walthamstow Central", 2, "Platform 5"),
            arrival("Seven Sisters", 4, "Platform 5"),
        )),
        line("tube", "victoria", "Oxford Circus", "Southbound", listOf(
            arrival("Brixton", 1, "Platform 6"), arrival("Brixton", 3, "Platform 6"),
            arrival("Brixton", 11, "Platform 6"),
        )),
    ), hero = true)

    private fun tflMany() = Case("Three lines, one in trouble", "King's Cross St. Pancras", "tube", listOf(
        line("tube", "victoria", "King's Cross", "Northbound", listOf(
            arrival("Walthamstow Central", 0, "Platform 3"), arrival("Walthamstow Central", 1, "Platform 3"),
            arrival("Walthamstow Central", 3, "Platform 3"))),
        line("tube", "piccadilly", "King's Cross", "Westbound", listOf(
            arrival("Heathrow via T4 Loop", 4, "Platform 5"), arrival("Uxbridge", 7, "Platform 5"))),
        line("tube", "northern", "King's Cross", "Southbound", listOf(
            arrival("Morden via Bank", 2, "Platform 8"), arrival("Morden via Bank", 5, "Platform 8"),
            arrival("Kennington via Bank", 9, "Platform 8")),
            status = "Minor Delays : Northern Line: Minor delays between Camden Town and Morden due to an earlier track inspection at Tufnell Park."),
    ))

    private fun tflShared() = Case("Lines sharing a platform", "Baker Street", "tube", listOf(
        line("tube", "circle", "Baker Street", "Eastbound", listOf(
            arrival("Hammersmith", 1, "Platform 5"), arrival("Edgware Road", 9, "Platform 5"))),
        line("tube", "hammersmith-city", "Baker Street", "Eastbound", listOf(
            arrival("Barking", 4, "Platform 5"), arrival("Plaistow", 12, "Platform 5"))),
        line("tube", "metropolitan", "Baker Street", "Southbound", listOf(
            arrival("Aldgate", 3, "Platform 3"), arrival("Aldgate", 65, "Platform 3"))),
    ))

    private fun tflBus() = Case("Buses", "Clapham Junction Station", "bus", listOf(
        line("bus", "39", "Clapham Junction", "Outbound", listOf(
            arrival("Putney Bridge", 1, "", "C"), arrival("Putney Bridge", 13, "", "C")), status = null, termini = listOf("Putney Bridge")),
        line("bus", "345", "Clapham Junction", "Outbound", listOf(
            arrival("South Kensington", 6, "", "C")), status = null, termini = listOf("South Kensington")),
    ))

    private fun tflDlr() = Case("DLR", "Canary Wharf", "dlr", listOf(
        line("dlr", "dlr", "Canary Wharf", "Northbound", listOf(
            arrival("Stratford", 2, "Platform 4"), arrival("Bank", 4, "Platform 4"), arrival("Stratford", 8, "Platform 4")))))

    private fun tflElizabeth() = Case("The Elizabeth line, from TfL", "Farringdon", "elizabeth-line", listOf(
        line("elizabeth-line", "elizabeth", "Farringdon", "Eastbound", listOf(
            arrival("Abbey Wood", 2, "Platform A"), arrival("Shenfield", 5, "Platform A"), arrival("Abbey Wood", 7, "Platform A"))),
        line("elizabeth-line", "elizabeth", "Farringdon", "Westbound", listOf(
            arrival("Heathrow Terminal 4", 1, "Platform B"), arrival("Paddington", 3, "Platform B"), arrival("Reading", 9, "Platform B"))),
    ))

    private fun tflQuiet() = Case("Nothing due", "Chesham", "tube", listOf(
        line("tube", "metropolitan", "Chesham", "Southbound", emptyList(), ageS = 30)))

    private fun tflOffline() = Case("No signal", "Chesham", "tube", listOf(
        line("tube", "metropolitan", "Chesham", "Southbound", emptyList(), ageS = 1200)), online = false)

    // ── National Rail ──

    private fun train(
        inMin: Int, to: String, code: String, platform: String = "", status: String = "ON_TIME", lateMin: Int = 0,
        coaches: Int? = null, reason: String? = null, type: String? = null, stops: List<String> = emptyList(), matches: Boolean = true,
    ): PredictionDisplay {
        val std = now / 60_000L * 60_000L + inMin * 60_000L
        return PredictionDisplay(
            destination = to, platform = platform, eta = RailBoard.clock(std), isDue = false, targetEpochMs = std, matchesFilter = matches,
            rail = RailInfo(
                stdMs = std, status = status, expectedMs = if (status == "EXPECTED") std + lateMin * 60_000L else null, reason = reason,
                operator = COMPANIES[code], operatorCode = code, coaches = coaches, serviceType = type, serviceId = "$code-$inMin-$to",
                stops = stops.mapIndexed { i, s -> RailStop(name = s, st = RailBoard.clock(std + (i + 1) * 6 * 60_000L)) },
            ),
        )
    }

    private val COMPANIES = mapOf(
        "XR" to "Elizabeth line", "TL" to "Thameslink", "SW" to "South Western Railway", "EM" to "East Midlands Railway",
        "SE" to "Southeastern", "CH" to "Chiltern Railways", "GW" to "GWR", "VT" to "Avanti West Coast",
    )

    private fun rail(
        name: String, station: String, trains: List<PredictionDisplay>, config: BoardConfig = BoardConfig(), ageS: Int = 16,
        messages: List<String> = emptyList(), coversMin: Int? = null, via: List<String> = emptyList(),
        online: Boolean = true, paused: Boolean = false,
    ) = Case(name, station, "national-rail", listOf(BoardSection(
        selection = UserSelection(
            mode = "national-rail", line = "national-rail", station = "gallery-rail", stationName = station, direction = "all",
            destinations = emptyList(), destinationIds = via.map { "id-$it" },
            filterMode = if (via.isEmpty()) FilterMode.ALL else FilterMode.VIA, viaStationIds = via.map { "id-$it" }, viaStationNames = via,
        ),
        predictions = trains, lineStatus = null, lastUpdated = now - ageS * 1000L,
        messages = messages.map { StationMessage(it) }, coversUntil = coversMin?.let { now + it * 60_000L },
    )), config = config, online = online, paused = paused)

    private val farringdon get() = listOf(
        train(1, "Abbey Wood", "XR", "A", coaches = 9, stops = listOf("Liverpool Street", "Whitechapel", "Canary Wharf", "Custom House", "Woolwich", "Abbey Wood")),
        train(2, "London Paddington", "XR", "B"), train(3, "Luton", "TL", "4", coaches = 12), train(4, "Heathrow Airport T4", "XR", "B"),
        train(4, "Shenfield", "XR", "A"), train(6, "Bedford", "TL", "4", "EXPECTED", 5), train(7, "Sutton (London) via Wimbledon", "TL", "3"),
        train(8, "Abbey Wood", "XR", "A"), train(9, "Horsham", "TL", "3", "DELAYED"), train(11, "Reading", "XR", "B"),
        train(12, "Three Bridges", "TL", "3", "CANCELLED", reason = "A shortage of train crew"), train(14, "St Albans City", "TL", "4"),
        train(31, "Peterborough", "TL"), train(35, "Cambridge", "TL"),
    )

    private fun railBusy() = rail("Two companies", "Farringdon", farringdon)
    private fun railLead() = rail("The next train and its stops", "Farringdon", farringdon, BoardConfig(railLead = true))

    private fun railThree() = rail("Three companies and a message", "London St Pancras International", listOf(
        train(2, "Brighton", "TL", "A", coaches = 12), train(3, "Bedford", "TL", "B"), train(5, "Sheffield", "EM", "3", coaches = 7),
        train(8, "Ramsgate via Dover Priory", "SE", "11"), train(9, "Corby", "EM", "2", "EXPECTED", 4), train(12, "Margate via Canterbury West", "SE", "12"),
        train(15, "Nottingham", "EM", "4"), train(16, "Gatwick Airport", "TL", "A"), train(25, "Faversham via Gravesend", "SE"),
    ), messages = listOf("Trains between Bedford and Luton may be delayed by up to 20 minutes because of a fault with the signalling."))

    private fun railOne() = rail("One company, busy", "London Waterloo", listOf(
        train(-5, "Exeter St Davids", "SW", "7", "DELAYED"), train(-1, "Hounslow", "SW", "21"), train(1, "Southampton Central", "SW", "12", coaches = 10,
            stops = listOf("Woking", "Basingstoke", "Winchester", "Southampton Airport Parkway", "Southampton Central")),
        train(3, "Windsor & Eton Riverside", "SW", "19"), train(4, "Alton", "SW", "10", "EXPECTED", 6), train(4, "Chessington South", "SW", "2"),
        train(6, "Addlestone", "SW", "20"), train(7, "Dorking", "SW"), train(11, "Guildford via Cobham", "SW"), train(14, "Portsmouth Harbour", "SW", "", "CANCELLED"),
        train(17, "Weymouth", "SW"), train(20, "Hampton Court", "SW"), train(33, "Shepperton", "SW"),
    ))

    private fun railTwoWays() = rail("Two ways, a train or two an hour", "Bicester Village", listOf(
        train(8, "London Marylebone", "CH", "1", coaches = 6, stops = listOf("Haddenham & Thame Parkway", "High Wycombe", "London Marylebone")),
        train(14, "Oxford", "CH", "2", coaches = 4), train(38, "London Marylebone", "CH", "1"), train(44, "Oxford", "CH", "2"),
        train(68, "London Marylebone", "CH"), train(74, "Oxford", "CH"), train(98, "London Marylebone", "CH"),
    ))

    private fun railTrouble() = rail("Everything at once", "Reading", listOf(
        train(1, "London Paddington", "GW", "10", "EXPECTED", 12, reason = "A points failure"), train(2, "Bristol Temple Meads", "GW", "8", "CANCELLED", reason = "A shortage of train crew"),
        train(4, "Basingstoke", "GW", "", "ON_TIME", type = "bus"), train(6, "Gatwick Airport", "GW", "4", "DELAYED"),
        train(9, "Penzance", "GW", "7"), train(12, "Newbury", "GW", "1", "NO_REPORT"),
    ), messages = listOf("Due to a points failure at Slough, trains may be cancelled or delayed by up to 45 minutes.", "The lift to platforms 7 to 11 is out of order."))

    private fun railFilter() = rail("Calling at two places", "London Waterloo", listOf(
        train(3, "Portsmouth Harbour", "SW", "9"), train(12, "Alton", "SW", "10"), train(18, "Basingstoke", "SW", "8", "EXPECTED", 3), train(33, "Weymouth", "SW"),
    ), via = listOf("Woking", "Guildford"))

    private fun railPicked() = rail("Only the Elizabeth line", "Farringdon", farringdon, BoardConfig(railCompanies = listOf("XR")))
    private fun railWalk() = rail("Ten minutes away", "Farringdon", farringdon, BoardConfig(railWalkMin = 10))

    private fun railNight() = rail("The middle of the night", "Bicester Village", listOf(
        train(220, "London Marylebone", "CH", "1"), train(236, "Oxford", "CH", "2"), train(250, "London Marylebone", "CH", "1"),
    ), coversMin = 260)

    private fun railEmpty() = rail("Nothing for hours", "Bicester Village", emptyList(), coversMin = 240)
    private fun railStale() = rail("Live times stopped", "London Waterloo", railOne().sections.first().predictions, ageS = 420)
    private fun railPaused() = rail("National Rail switched off", "London Waterloo", railOne().sections.first().predictions, paused = true)
    private fun railUnknown() = rail("Not heard from yet", "London Waterloo", emptyList(), ageS = 0).let { c ->
        Case(c.name, c.station, c.mode, c.sections.map { it.copy(lastUpdated = 0L) })
    }

    private fun railLong() = rail("Long names", "Haverfordwest", listOf(
        train(2, "London St Pancras International", "TL", "12"), train(5, "Birmingham International via Coventry", "VT", "14"),
        train(9, "Ashford International via Maidstone East", "SE", "3", "EXPECTED", 8), train(14, "Manchester Piccadilly via Stockport", "VT", "5"),
        train(20, "Llanfairpwllgwyngyll", "VT", "1"),
    ))
}
