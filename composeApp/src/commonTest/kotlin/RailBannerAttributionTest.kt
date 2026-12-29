import com.stationly.app.ui.common.RailBannerMemory
import com.stationly.core.util.RailBanner
import kotlinx.datetime.Clock
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * `board.added` says when a National Rail banner tap led to the board (UX
 * review, 2026-12-25): once, within 30 minutes of the tap.
 */
class RailBannerAttributionTest {
    private fun now() = Clock.System.now().toEpochMilliseconds()

    @Test
    fun aTapIsCountedOnceForTheNextBoard() {
        RailBannerMemory.takeAddSource() // nothing left over from another test
        RailBannerMemory.logTapped(RailBanner.Place.HOME, "1")
        assertEquals(
            mapOf("from" to "rail_banner", "banner_place" to "home", "banner_campaign" to "1"),
            RailBannerMemory.takeAddSource(),
        )
        assertTrue(RailBannerMemory.takeAddSource().isEmpty(), "the next board is not counted again")
    }

    @Test
    fun aTapMoreThanHalfAnHourAgoIsNotCounted() {
        RailBannerMemory.takeAddSource()
        RailBannerMemory.logTapped(RailBanner.Place.MODE, "2")
        assertTrue(RailBannerMemory.takeAddSource(now() + 31 * 60 * 1000L).isEmpty())
    }

    @Test
    fun noTapNoSource() {
        RailBannerMemory.takeAddSource()
        assertTrue(RailBannerMemory.takeAddSource().isEmpty())
    }
}
