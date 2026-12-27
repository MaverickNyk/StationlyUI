package rail

import com.stationly.core.util.RailBanner
import com.stationly.core.util.RailBanner.Place
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The owner's rule, 2026-12-21: for everybody, every time, until April 2027, all served. */
class RailBannerTest {
    private val zone = TimeZone.of("Europe/London")
    private fun at(s: String) = LocalDateTime.parse(s).toInstant(zone).toEpochMilliseconds()
    private val served = RailBanner(mapOf("rail.banner.show" to "true", "rail.banner.until" to "2027-04-01"))

    @Test fun `shows on home and the mode step while served on`() {
        assertTrue(served.shows(Place.HOME, at("2026-12-21T21:00")))
        assertTrue(served.shows(Place.MODE, at("2026-12-21T21:00")))
    }

    @Test fun `not only the first time - it is there on every visit`() {
        val now = at("2027-01-10T08:00")
        repeat(3) { assertTrue(served.shows(Place.HOME, now + it * 3_600_000L)) }
    }

    @Test fun `gone from London midnight of the end date, cached or not`() {
        assertTrue(served.shows(Place.HOME, at("2027-03-31T23:59")))
        assertFalse(served.shows(Place.HOME, at("2027-04-01T00:00")))
        assertFalse(served.shows(Place.MODE, at("2027-04-02T09:00")))
    }

    @Test fun `off unless the server says on`() {
        assertFalse(RailBanner(emptyMap()).shows(Place.HOME, at("2026-12-21T21:00")))
        assertFalse(RailBanner(mapOf("rail.banner.show" to "false")).shows(Place.MODE, at("2026-12-21T21:00")))
    }

    @Test fun `never while National Rail is switched off`() {
        assertFalse(served.shows(Place.HOME, at("2026-12-21T21:00"), railOn = false))
    }

    @Test fun `each place can be switched off on its own`() {
        val b = RailBanner(served.strings + ("rail.banner.home" to "false"))
        assertFalse(b.shows(Place.HOME, at("2026-12-21T21:00")))
        assertTrue(b.shows(Place.MODE, at("2026-12-21T21:00")))
    }

    @Test fun `hidden on home comes back after the served days, the mode step is never hidden`() {
        val hid = at("2026-12-21T21:00")
        assertFalse(served.shows(Place.HOME, at("2027-01-03T21:00"), hiddenAtMs = hid))
        assertTrue(served.shows(Place.HOME, at("2027-01-04T21:01"), hiddenAtMs = hid))
        assertTrue(served.shows(Place.MODE, at("2026-12-21T21:05"), hiddenAtMs = hid))
        val week = RailBanner(served.strings + ("rail.banner.snooze_days" to "7"))
        assertTrue(week.shows(Place.HOME, at("2026-12-28T21:01"), hiddenAtMs = hid))
    }

    @Test fun `a bad end date shows nothing rather than forever`() {
        assertFalse(RailBanner(mapOf("rail.banner.show" to "true", "rail.banner.until" to "April")).shows(Place.HOME, at("2026-12-21T21:00")))
    }

    @Test fun `a start date holds it back until London midnight of that day, cached or not`() {
        val b = RailBanner(served.strings + ("rail.banner.from" to "2027-01-10"))
        assertFalse(b.shows(Place.HOME, at("2027-01-09T23:59")))
        assertTrue(b.shows(Place.HOME, at("2027-01-10T00:00")))
        assertTrue(RailBanner(served.strings + ("rail.banner.from" to "-")).shows(Place.HOME, at("2026-12-21T21:00")))
        // An unreadable start date shows nothing rather than starting early.
        assertFalse(RailBanner(served.strings + ("rail.banner.from" to "soon")).shows(Place.HOME, at("2027-03-01T09:00")))
    }

    @Test fun `max days counts from the first time this phone showed it`() {
        val b = RailBanner(served.strings + ("rail.banner.max_days" to "10"))
        val first = at("2027-01-01T09:00")
        assertTrue(b.shows(Place.HOME, at("2027-01-10T09:00"), firstSeenMs = first))
        assertFalse(b.shows(Place.HOME, at("2027-01-11T09:00"), firstSeenMs = first))
        assertFalse(b.shows(Place.MODE, at("2027-01-11T09:00"), firstSeenMs = first))
        assertTrue(b.shows(Place.HOME, at("2027-01-11T09:00")), "never seen: its first day")
        assertTrue(served.shows(Place.HOME, at("2027-03-30T09:00"), firstSeenMs = first), "0: every day to the end")
    }

    @Test fun `audience can leave out people who already have a train station`() {
        val b = RailBanner(served.strings + ("rail.banner.audience" to "no_rail_station"))
        assertFalse(b.shows(Place.HOME, at("2026-12-21T21:00"), hasRailStation = true))
        assertTrue(b.shows(Place.HOME, at("2026-12-21T21:00"), hasRailStation = false))
        assertTrue(served.shows(Place.HOME, at("2026-12-21T21:00"), hasRailStation = true), "everyone by default")
    }

    @Test fun `percent is a share of phones, each keeping its place`() {
        val half = RailBanner(served.strings + ("rail.banner.percent" to "50"))
        assertTrue(half.shows(Place.HOME, at("2026-12-21T21:00"), bucket = 49))
        assertFalse(half.shows(Place.HOME, at("2026-12-21T21:00"), bucket = 50))
        assertFalse(RailBanner(served.strings + ("rail.banner.percent" to "0")).shows(Place.MODE, at("2026-12-21T21:00"), bucket = 0))
        assertTrue(served.shows(Place.HOME, at("2026-12-21T21:00"), bucket = 99), "100 by default")
        assertTrue(RailBanner(served.strings + ("rail.banner.percent" to "150")).shows(Place.HOME, at("2026-12-21T21:00"), bucket = 99), "clamped")
    }

    @Test fun `clear words by default, every one served`() {
        val d = RailBanner(emptyMap())
        assertEquals("National Rail", d.title)
        assertEquals("Add a train station", d.cta)
        assertEquals("Go", RailBanner(mapOf("rail.banner.cta" to "Go")).cta)
        assertEquals("Add a train station", RailBanner(mapOf("rail.banner.cta" to " ")).cta)
    }

    @Test fun `closes are unlimited by default, a served limit keeps it hidden on home only`() {
        val now = at("2027-01-10T08:00")
        assertTrue(served.shows(Place.HOME, now, closes = 40), "no limit unless served")
        assertFalse(served.isLastClose(5))
        val twice = RailBanner(served.strings + ("rail.banner.max_closes" to "2"))
        assertTrue(twice.shows(Place.HOME, now, closes = 1))
        assertTrue(twice.isLastClose(1), "the second close is the last")
        assertFalse(twice.isLastClose(0))
        assertFalse(twice.shows(Place.HOME, now, closes = 2))
        assertTrue(twice.shows(Place.MODE, now, closes = 2), "the mode step has no close")
    }

    @Test fun `the words, look and campaign are served with clear defaults`() {
        assertEquals("New", served.tag)
        assertEquals("Live departures at every station", served.sign)
        assertEquals("Live trains, every station", served.signShort)
        assertEquals("Add another train station", served.ctaMore)
        assertEquals("Don't show again", served.closeLast)
        assertEquals("1", served.campaign)
        assertEquals("Add", served.ctaShort)
        assertEquals("National Rail is new on Stationly", served.slotBody)
        assertEquals(RailBanner.Look.TUCKED, served.look, "the tucked card unless served")
        for (look in RailBanner.Look.entries) {
            assertEquals(look, RailBanner(mapOf("rail.banner.look" to " ${look.key.uppercase()} ")).look, "served ${look.key}")
        }
        for (retired in listOf("note", "ticket", "slot", "sign")) {
            // Retired or added later, a look this build does not know draws the plain fallback (product review, round 2).
            assertEquals(RailBanner.Look.ROW, RailBanner(mapOf("rail.banner.look" to retired)).look, "a look this build does not show: $retired")
        }
        assertEquals("spring", RailBanner(mapOf("rail.banner.campaign" to " spring ")).campaign)
        assertEquals("Trains", RailBanner(mapOf("rail.banner.sign" to "Trains")).sign)
        for (w in listOf(served.tag, served.sign, served.signShort, served.ctaMore, served.closeLast, served.ctaShort, served.slotBody, served.modeBody,
                served.cardBody, served.caption, served.captionShort, served.nearbyTitle, served.hideShort, served.search,
                served.searchSpoken, served.openSpoken, served.tuckSpoken, served.tokenSpoken("London Waterloo", "0.4 miles"))) {
            assertFalse(w.contains('\u2013') || w.contains('\u2014'), "no dashes: $w")
        }
    }

    @Test fun `the five looks are served, with the row for any it cannot draw`() {
        assertEquals("National Rail is here", served.caption)
        assertEquals("National Rail", served.captionShort)
        assertEquals("Search", served.search)
        assertEquals("Add London Waterloo, 0.4 miles away", served.tokenSpoken("London Waterloo", "0.4 miles"))
        assertEquals("Add London Waterloo", served.tokenSpoken("London Waterloo", null), "no distance: none said")
        val room = RailBanner.Room()
        assertEquals(RailBanner.Look.TUCKED, served.drawnLook(RailBanner.Look.TUCKED, room))
        assertEquals(RailBanner.Look.ROW, served.drawnLook(RailBanner.Look.TUCKED, room.copy(carousel = true)), "a peek cannot stay behind a turning page")
        assertEquals(RailBanner.Look.TUCKED, served.drawnLook(RailBanner.Look.TUCKED, room.copy(fontScale = 1.3f)))
        assertEquals(RailBanner.Look.ROW, RailBanner(mapOf("rail.banner.look" to "sixth")).look, "a look this build does not know: the plain fallback")
        assertEquals(RailBanner.Look.TUCKED, RailBanner(emptyMap()).look, "none served: the default")
        assertEquals(RailBanner.Look.ROW, served.drawnLook(RailBanner.Look.TUCKED, room.copy(fontScale = 1.4f)), "the peek's slim row would clip larger text")
        assertEquals(RailBanner.Look.ROW, served.drawnLook(RailBanner.Look.NEARBY, room.copy(nearbyStations = 1)), "fewer than two stations")
        assertEquals(RailBanner.Look.NEARBY, served.drawnLook(RailBanner.Look.NEARBY, room.copy(nearbyStations = 2)))
        assertEquals(RailBanner.Look.ROW, served.drawnLook(RailBanner.Look.NEARBY, room.copy(nearbyStations = 4, fontScale = 1.6f)))
        assertEquals(RailBanner.Look.ROW, served.drawnLook(RailBanner.Look.CAPTION, room.copy(fontScale = 1.4f)))
        assertEquals(RailBanner.Look.CAPTION, served.drawnLook(RailBanner.Look.CAPTION, room.copy(fontScale = 1.3f)))
        assertEquals(RailBanner.Look.ROW, served.drawnLook(RailBanner.Look.CAPSULE, room.copy(fontScale = 2f)))
        val capsuleFallback = RailBanner(served.strings + ("rail.banner.fallback" to "capsule"))
        assertEquals(RailBanner.Look.CAPSULE, capsuleFallback.drawnLook(RailBanner.Look.TUCKED, room.copy(carousel = true)))
        assertEquals(RailBanner.Look.ROW, capsuleFallback.drawnLook(RailBanner.Look.TUCKED, room.copy(carousel = true, fontScale = 2f)), "the fallback cannot draw either: the row")
        assertEquals(RailBanner.Look.ROW, RailBanner(mapOf("rail.banner.fallback" to "tucked")).fallbackLook, "never tucked or nearby")
    }

    @Test fun `a split gives each phone its look by its kept place`() {
        val split = RailBanner(mapOf("rail.banner.look" to "tucked", "rail.banner.looks" to "row:34, nearby:33 ,capsule:33"))
        assertEquals(RailBanner.Look.ROW, split.armLook(0))
        assertEquals(RailBanner.Look.ROW, split.armLook(33))
        assertEquals(RailBanner.Look.NEARBY, split.armLook(34))
        assertEquals(RailBanner.Look.CAPSULE, split.armLook(99))
        for (bad in listOf("row:50,nearby:40", "row:50,sign:50", "row", "row:50,row:50", "-", " ")) {
            assertEquals(RailBanner.Look.TUCKED, RailBanner(mapOf("rail.banner.look" to "tucked", "rail.banner.looks" to bad)).armLook(10), "no split: $bad")
        }
    }

    @Test fun `a phone moves to the quieter look a week in, or after it hides it`() {
        val now = at("2027-01-20T08:00")
        val day = 24 * 60 * 60 * 1000L
        assertEquals(RailBanner.Look.CAPTION, served.lookLater)
        assertEquals(7, served.laterDays)
        assertEquals(RailBanner.Look.TUCKED, served.chosenLook(5, firstSeenMs = now - 6 * day, closes = 0, nowMs = now))
        assertEquals(RailBanner.Look.CAPTION, served.chosenLook(5, firstSeenMs = now - 7 * day, closes = 0, nowMs = now), "a week in")
        assertEquals(RailBanner.Look.CAPTION, served.chosenLook(5, firstSeenMs = now, closes = 1, nowMs = now), "after a close")
        assertEquals(RailBanner.Look.TUCKED, served.chosenLook(5, firstSeenMs = null, closes = 0, nowMs = now), "never seen: the first look")
        val none = RailBanner(served.strings + ("rail.banner.look_later" to "-"))
        assertEquals(null, none.lookLater)
        assertEquals(RailBanner.Look.TUCKED, none.chosenLook(5, now - 30 * day, 3, now))
        val onlyAfterClose = RailBanner(served.strings + ("rail.banner.look_later_days" to "0"))
        assertEquals(RailBanner.Look.TUCKED, onlyAfterClose.chosenLook(5, now - 60 * day, 0, now))
        assertEquals(RailBanner.Look.CAPTION, onlyAfterClose.chosenLook(5, now - 60 * day, 1, now))
    }

    // ── About the phone's own stations (owner, 2026-12-26) ─────────────────

    private val pad = RailBanner.Twin(savedName = "Paddington", railId = "9100PADTON", railName = "London Paddington", crs = "PAD")
    private val near = RailBanner.Room(nearbyStations = 3)

    @Test fun `personal notes put the twin first, then stations near you, served and switchable`() {
        val served = RailBanner(emptyMap())
        assertEquals(listOf(RailBanner.Personal.TWIN, RailBanner.Personal.NEARBY), served.personal, "both, the twin first, by default")
        assertEquals(RailBanner.Personal.TWIN, served.personalFor(RailBanner.Look.TUCKED, pad, near, later = false))
        assertEquals(RailBanner.Personal.NEARBY, served.personalFor(RailBanner.Look.TUCKED, null, near, later = false))
        assertNull(served.personalFor(RailBanner.Look.TUCKED, null, RailBanner.Room(nearbyStations = 1), later = false), "one station is not a row of them")
        assertNull(served.personalFor(RailBanner.Look.TUCKED, null, near, later = true), "never the bigger nearby look once a phone has asked for less")
        assertNull(served.personalFor(RailBanner.Look.CAPTION, null, near, later = false), "nor in place of the caption")
        assertEquals(RailBanner.Personal.TWIN, served.personalFor(RailBanner.Look.CAPTION, pad, near, later = true), "the twin's words fit any look")
        assertNull(served.personalFor(RailBanner.Look.NEARBY, pad, near, later = false), "the nearby look is already about the phone")

        val nearbyFirst = RailBanner(mapOf("rail.banner.personal" to "nearby,twin"))
        assertEquals(RailBanner.Personal.NEARBY, nearbyFirst.personalFor(RailBanner.Look.TUCKED, pad, near, later = false))
        assertEquals(RailBanner.Personal.TWIN, nearbyFirst.personalFor(RailBanner.Look.TUCKED, pad, RailBanner.Room(), later = false))
        val off = RailBanner(mapOf("rail.banner.personal" to "-"))
        assertTrue(off.personal.isEmpty())
        assertNull(off.personalFor(RailBanner.Look.TUCKED, pad, near, later = false), "\"-\": the look it is due, in its own words")
        assertEquals(served.personal, RailBanner(mapOf("rail.banner.personal" to "sideways")).personal, "a value this build does not know: the default")
    }

    @Test fun `the twin's words replace the heading, line and action in every look`() {
        val words = RailBanner(emptyMap()).forTwin(pad)
        assertEquals("National Rail at Paddington", words.title)
        assertEquals("National Rail at Paddington", words.caption, "the caption's and capsule's words too")
        assertEquals("National Rail", words.captionShort, "the short words stay, for where it does not fit")
        assertEquals("Add these trains", words.cta)
        assertEquals("Add these trains", words.ctaMore, "the same with a train station saved already")
        assertEquals("Live trains from London Paddington, next to your other boards.", words.cardBody)
        assertEquals("New", words.tag)
        val served = RailBanner(mapOf("rail.banner.twin_title" to "{station} has National Rail too", "rail.banner.twin_cta" to "Add {rail}")).forTwin(pad)
        assertEquals("Paddington has National Rail too", served.title)
        assertEquals("Add London Paddington", served.cta)
    }

    @Test fun `a phone moves to the later look after a close or a week`() {
        val served = RailBanner(emptyMap())
        val day = 24 * 60 * 60 * 1000L
        assertTrue(served.dueLater(firstSeenMs = 0L, closes = 1, nowMs = day))
        assertTrue(served.dueLater(firstSeenMs = 0L, closes = 0, nowMs = 7 * day))
        assertTrue(!served.dueLater(firstSeenMs = 0L, closes = 0, nowMs = 6 * day))
        assertTrue(!RailBanner(mapOf("rail.banner.look_later" to "-")).dueLater(firstSeenMs = 0L, closes = 3, nowMs = 30 * day), "no later look: never")
    }
}
