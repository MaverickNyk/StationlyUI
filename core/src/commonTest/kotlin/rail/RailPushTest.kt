package rail

import com.stationly.core.model.StationMessage
import com.stationly.core.util.RailPush
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** What a cut-down rail push leaves of the board held (PR #126 review). */
class RailPushTest {
    private val min = 60_000L
    private val sync = 1_000 * min
    private val at1820 = sync + 10 * min

    @Test
    fun aTrainInThePushsLastMinuteThatThePushDroppedStays() {
        // SW-1 kept at 18:20, SW-2 (also 18:20) dropped by the trim.
        assertTrue(RailPush.keepsHeld(at1820, "SW-2", lastNewMs = at1820, syncMs = sync))
        assertTrue(RailPush.keepsHeld(at1820 + 5 * min, "SW-3", lastNewMs = at1820, syncMs = sync))
    }

    @Test
    fun anEarlierTrainOrAGoneMinuteOrNoServiceIdDoesNot() {
        assertFalse(RailPush.keepsHeld(at1820 - min, "SW-0", lastNewMs = at1820, syncMs = sync))
        assertFalse(RailPush.keepsHeld(sync, "SW-2", lastNewMs = sync, syncMs = sync), "that minute has gone")
        assertFalse(RailPush.keepsHeld(at1820, "", lastNewMs = at1820, syncMs = sync))
        assertFalse(RailPush.keepsHeld(null, "SW-9", lastNewMs = at1820, syncMs = sync))
    }

    private fun notes(vararg t: String) = t.map { StationMessage(it) }

    @Test
    fun aCutFirstNoticeKeepsTheFullNoticesHeld() {
        val long = "Disruption between Clapham Junction and Wimbledon until the end of the day on Sunday 27 December. " +
            "Replacement buses run between the stations. Tickets are accepted on London Buses and South Western Railway."
        val cut = long.substring(0, 199).trim() + "…"
        val stored = notes(long, "Lifts out of order at platform 4.")
        assertEquals(stored, RailPush.noticesAfterPush(notes(cut), stored))
        // Only the first kept, uncut: still the trim, the rest stand.
        assertEquals(stored, RailPush.noticesAfterPush(notes(long), stored))
    }

    @Test
    fun aDifferentOrEmptyNoticeIsNews() {
        val stored = notes("Lifts out of order at platform 4.", "Second notice.")
        assertEquals(notes("Strike on Monday."), RailPush.noticesAfterPush(notes("Strike on Monday."), stored))
        assertEquals(emptyList(), RailPush.noticesAfterPush(emptyList(), stored))
        assertEquals(notes("A", "B"), RailPush.noticesAfterPush(notes("A", "B"), stored))
        assertEquals(notes("Same."), RailPush.noticesAfterPush(notes("Same."), notes("Same.")))
    }
}
