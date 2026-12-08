import com.stationly.app.ui.dream.BoardLinePlan
import com.stationly.app.ui.dream.BoardLinePlan.Platform
import com.stationly.app.ui.dream.BoardLinePlan.Slot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BoardLinePlanTest {

    private fun lines(page: List<Slot>, platforms: List<Platform>) =
        page.sumOf { (if (platforms[it.platform].named) 1 else 0) + it.trains }

    @Test
    fun earlsCourt_fourPlatforms_twoPagesOfTwoPlatformsWithTwoTrainsEach() {
        val p = List(4) { Platform(named = true, trains = 6) }
        val pages = BoardLinePlan.plan(p, 6)
        assertEquals(listOf(listOf(Slot(0, 2), Slot(1, 2)), listOf(Slot(2, 2), Slot(3, 2))), pages)
    }

    @Test
    fun kingsCross_eightPlatforms_oneTrainEachForFewerPages() {
        val p = List(8) { Platform(named = true, trains = 6) }
        val phone = BoardLinePlan.plan(p, 6)
        assertEquals(3, phone.size)
        assertEquals(listOf(Slot(0, 1), Slot(1, 1), Slot(2, 1)), phone[0])
        // The last page has two left, so they share its spare lines.
        assertEquals(listOf(Slot(6, 2), Slot(7, 2)), phone[2])
        val tablet = BoardLinePlan.plan(p, 8)
        assertEquals(2, tablet.size)
        tablet.forEach { page -> assertEquals(4, page.size); page.forEach { assertEquals(1, it.trains) } }
    }

    @Test
    fun threePlatforms_onePageAtOneTrainEachRatherThanTwoPages() {
        val pages = BoardLinePlan.plan(List(3) { Platform(true, 5) }, 6)
        assertEquals(listOf(listOf(Slot(0, 1), Slot(1, 1), Slot(2, 1))), pages)
    }

    @Test
    fun oneUnnamedBusStop_showsAsManyTrainsAsLines() {
        assertEquals(listOf(listOf(Slot(0, 6))), BoardLinePlan.plan(listOf(Platform(false, 9)), 6))
    }

    @Test
    fun oneNamedPlatform_nameThenFiveTrains() {
        assertEquals(listOf(listOf(Slot(0, 5))), BoardLinePlan.plan(listOf(Platform(true, 9)), 6))
    }

    @Test
    fun twoPlatforms_shareTheSpareLinesInTurn() {
        val pages = BoardLinePlan.plan(listOf(Platform(true, 9), Platform(true, 9)), 8)
        assertEquals(listOf(listOf(Slot(0, 3), Slot(1, 3))), pages)
    }

    @Test
    fun aShortPlatformHandsItsLinesToTheOthers() {
        val pages = BoardLinePlan.plan(listOf(Platform(true, 1), Platform(true, 9)), 6)
        assertEquals(listOf(listOf(Slot(0, 1), Slot(1, 3))), pages)
    }

    @Test
    fun aPlatformWithNoTrainsIsLeftOut() {
        val pages = BoardLinePlan.plan(listOf(Platform(true, 0), Platform(true, 4)), 6)
        assertEquals(listOf(listOf(Slot(1, 4, blanks = 1))), pages)
    }

    @Test
    fun nothingToShow_noPages() {
        assertTrue(BoardLinePlan.plan(emptyList(), 6).isEmpty())
        assertTrue(BoardLinePlan.plan(listOf(Platform(true, 0)), 6).isEmpty())
    }

    @Test
    fun aShortSpace_onePlatformAPageAndNeverNoTrains() {
        val p = List(3) { Platform(named = true, trains = 5) }
        val pages = BoardLinePlan.plan(p, 2)
        assertEquals(3, pages.size)
        pages.forEach { assertEquals(1, it.single().trains) }
    }

    @Test
    fun noPageEverPassesItsBudget() {
        val shapes = listOf(
            List(4) { Platform(true, 6) },
            listOf(Platform(true, 1), Platform(true, 2), Platform(false, 7), Platform(true, 3)),
            List(7) { Platform(true, it) },
        )
        for (budget in 3..8) for (p in shapes) {
            BoardLinePlan.plan(p, budget).forEach { assertTrue(lines(it, p) <= budget, "budget $budget: $it") }
        }
    }

    @Test
    fun tabletsGetMoreLines() {
        assertEquals(BoardLinePlan.PHONE_LINES, BoardLinePlan.linesFor(411f))
        assertEquals(BoardLinePlan.LARGE_LINES, BoardLinePlan.linesFor(800f))
    }

    @Test
    fun budget_growsOnlyWhenTheStationNeedsIt() {
        val earls = List(4) { Platform(true, 6) }
        // Room for 14: four platforms of a name and two trains is 12 lines, one page.
        assertEquals(12, BoardLinePlan.budget(earls, 6, 14))
        assertEquals(1, BoardLinePlan.plan(earls, 12).size)
        // A bus stop both ways fits the usual six: it does not fill the space.
        assertEquals(6, BoardLinePlan.budget(List(2) { Platform(true, 9) }, 6, 14))
        // A short space is a short space.
        assertEquals(4, BoardLinePlan.budget(earls, 6, 4))
        // Room unknown: the usual lines.
        assertEquals(6, BoardLinePlan.budget(earls, 6, 0))
        // Never past the most.
        assertTrue(BoardLinePlan.budget(List(9) { Platform(true, 6) }, 6, 40) <= BoardLinePlan.MOST_LINES)
    }

    @Test
    fun spareLinesSpreadEvenlyAcrossPlatforms() {
        // Twelve lines, two platforms of two trains: each gets three unlit lines, not six at the bottom.
        val page = BoardLinePlan.plan(listOf(Platform(true, 2), Platform(true, 2)), 12).single()
        assertEquals(listOf(Slot(0, 2, 3), Slot(1, 2, 3)), page)
        // Uneven trains: the blanks even the platforms out.
        val uneven = BoardLinePlan.plan(listOf(Platform(true, 1), Platform(true, 3)), 10).single()
        assertEquals(listOf(5, 5), uneven.map { 1 + it.trains + it.blanks })
    }

    @Test
    fun share_stackedRowsByNeed() {
        // Earl's Court (12) above Smithwood Close (6), 18 lines between them.
        assertEquals(listOf(12, 6), BoardLinePlan.share(listOf(12, 6), 18))
        // More room than both need: each up to a third over, the rest left as room.
        val roomy = BoardLinePlan.share(listOf(12, 6), 40)
        assertEquals(listOf(14, 10), roomy)
        // A large screen lets a big station take more.
        assertEquals(listOf(20, 10), BoardLinePlan.share(listOf(12, 6), 40, most = BoardLinePlan.MOST_LINES_LARGE))
        // Short of room: both shrink, the bigger need keeps more.
        val tight = BoardLinePlan.share(listOf(12, 6), 10)
        assertEquals(10, tight.sum())
        assertTrue(tight[0] > tight[1])
    }

    @Test
    fun plan_oneLineShowsTheTrainNotTheName() {
        // A named platform on a one-line board: the train, no name line.
        val pages = BoardLinePlan.plan(listOf(BoardLinePlan.Platform(named = true, trains = 3)), 1)
        assertEquals(listOf(listOf(BoardLinePlan.Slot(0, 1, 0))), pages)
        // Two lines: the name and one train, as before.
        assertEquals(listOf(listOf(BoardLinePlan.Slot(0, 1, 0))), BoardLinePlan.plan(listOf(BoardLinePlan.Platform(true, 3)), 2))
    }

    @Test
    fun share_neverGivesMoreLinesThanExist() {
        // Three rows, two lines: the two that need most get one each.
        val few = BoardLinePlan.share(listOf(5, 9, 7), 2)
        assertEquals(2, few.sum())
        assertEquals(listOf(0, 1, 1), few)
        assertEquals(listOf(0, 0), BoardLinePlan.share(listOf(5, 5), 0))
        // Exactly one line per row is still one each.
        assertEquals(listOf(1, 1, 1), BoardLinePlan.share(listOf(5, 5, 5), 3))
    }
}
