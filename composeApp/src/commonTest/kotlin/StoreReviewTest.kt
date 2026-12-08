import com.stationly.app.ui.review.OtherAsks
import com.stationly.app.ui.review.ReviewConfig
import com.stationly.app.ui.review.ReviewState
import com.stationly.app.ui.review.ReviewTrigger
import com.stationly.app.ui.review.boardIsHealthy
import com.stationly.app.ui.review.reviewTriggerAt
import com.stationly.app.ui.review.sameLondonDay
import com.stationly.app.ui.support.AskTrigger
import com.stationly.app.ui.support.SupportMoneyConfig
import com.stationly.app.ui.support.SupportState
import com.stationly.app.ui.support.SupportTier
import com.stationly.app.ui.support.SupportUiState
import com.stationly.app.ui.support.askTriggerAt
import com.stationly.core.model.sdui.SupportMoneyView
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The store rating ask, and the owner's rule that it never collides with the
 * support ask: one ask per day, of either kind.
 */
class StoreReviewTest {

    private val day = 86_400_000L
    // Midday UTC, so "earlier today" and "tomorrow" are unambiguous.
    private val now = 20_000L * day + 12 * 3_600_000L

    private fun ask(
        state: ReviewState = ReviewState(activeDays = 4),
        config: ReviewConfig = ReviewConfig(),
        boards: Int = 1,
        healthy: Boolean = true,
        other: OtherAsks = OtherAsks(),
    ) = reviewTriggerAt(now, config, state, boards, healthy, other)

    @Test fun asksARegularOnAHealthyBoard() = assertEquals(ReviewTrigger.HOME, ask())

    @Test fun notBeforeEnoughDays() = assertNull(ask(state = ReviewState(activeDays = 3)))

    @Test fun notWithoutABoard() = assertNull(ask(boards = 0))

    @Test fun notOnAStaleOrBrokenBoard() = assertNull(ask(healthy = false))

    @Test fun killSwitch() = assertNull(ask(config = ReviewConfig.from(mapOf("home.promo.review.show" to "false"))))

    @Test fun servedKnobsAreRead() {
        val c = ReviewConfig.from(
            mapOf("home.promo.review.min_days" to "2", "home.promo.review.every_days" to "30", "home.promo.review.min_boards" to "2"),
        )
        assertEquals(ReviewConfig(enabled = true, minDays = 2, minBoards = 2, everyDays = 30), c)
    }

    @Test fun badServedNumbersCannotMakeItAskEveryLaunch() {
        val c = ReviewConfig.from(
            mapOf("home.promo.review.min_days" to "0", "home.promo.review.every_days" to "-5", "home.promo.review.min_boards" to "x"),
        )
        assertEquals(ReviewConfig(enabled = true, minDays = 1, minBoards = 1, everyDays = 1), c)
        assertNull(ask(state = ReviewState(activeDays = 9, lastRequestedMs = now - 3_600_000L), config = c))
    }

    @Test fun spacedByEveryDays() {
        assertNull(ask(state = ReviewState(activeDays = 9, lastRequestedMs = now - 59 * day)))
        assertEquals(ReviewTrigger.HOME, ask(state = ReviewState(activeDays = 9, lastRequestedMs = now - 60 * day)))
    }

    @Test fun clockGoingBackwardsDoesNotSilenceIt() =
        assertEquals(ReviewTrigger.HOME, ask(state = ReviewState(activeDays = 9, lastRequestedMs = now + day)))

    // ── Never collide with the support ask ──────────────────────────────────

    @Test fun notOnADaySupportWasAsked() =
        assertNull(ask(other = OtherAsks(supportAskedMs = now - 3_600_000L)))

    @Test fun fineTheDayAfterSupportWasAsked() =
        assertEquals(ReviewTrigger.HOME, ask(other = OtherAsks(supportAskedMs = now - day)))

    @Test fun notOverAnySupportSurfaceOrWhatsNew() {
        assertNull(ask(other = OtherAsks(supportShowing = true)))
        assertNull(ask(other = OtherAsks(whatsNewShowing = true)))
    }

    @Test fun supportAskWaitsADayAfterARatingAsk() {
        val support = SupportUiState(
            config = SupportMoneyConfig(
                enabled = true,
                tiers = listOf(SupportTier(id = "t8", amountMinor = 800, url = "https://example.test/t8", googleProductId = "p.t8")),
            ),
            strings = mapOf(
                "home.promo.support_money.show" to "true",
                "home.promo.support_money.min_boards" to "1",
                "home.promo.support_money.min_days" to "1",
            ),
            local = SupportState(activeDays = 5),
            server = SupportMoneyView(),
        )
        assertEquals(AskTrigger.BOARD_ADDED, support.askTriggerAt(now, boardMoment = 1, homeMoment = null))
        assertNull(support.askTriggerAt(now, boardMoment = 1, homeMoment = null, reviewAskedMs = now - 60_000L))
        assertEquals(
            AskTrigger.BOARD_ADDED,
            support.askTriggerAt(now, boardMoment = 1, homeMoment = null, reviewAskedMs = now - day),
        )
    }

    // ── After paying ────────────────────────────────────────────────────────

    @Test fun neverOnTheDayTheyPaidEvenARegular() {
        // 10 days of use, paid an hour ago from Profile (no banner raised).
        assertNull(ask(state = ReviewState(activeDays = 10, supportedAtMs = now - 3_600_000L)))
        // Next day: asked as usual.
        assertEquals(ReviewTrigger.HOME, ask(state = ReviewState(activeDays = 10, supportedAtMs = now - day)))
    }

    @Test fun aSupporterIsAskedOnALaterDayEvenBeforeTheDaysRule() {
        assertNull(ask(state = ReviewState(activeDays = 1, supportedAtMs = now - 60_000L)))
        assertEquals(ReviewTrigger.AFTER_SUPPORT, ask(state = ReviewState(activeDays = 1, supportedAtMs = now - day)))
    }

    // ── Helpers ─────────────────────────────────────────────────────────────

    @Test fun neverIsNotToday() {
        assertFalse(sameLondonDay(0L, now))
        assertTrue(sameLondonDay(now - 3_600_000L, now))
    }

    @Test fun oneAskADayIsALondonDayInSummerTime() {
        // 2026-07-15 00:30 BST is 2026-07-14 23:30 UTC; 01:30 BST is 00:30 UTC.
        val halfPastMidnightBst = 1_784_071_800_000L
        val halfPastOneBst = halfPastMidnightBst + 3_600_000L
        // Different UTC days, the same London night: still one ask.
        assertTrue(sameLondonDay(halfPastMidnightBst, halfPastOneBst))
        assertNull(
            reviewTriggerAt(
                halfPastOneBst, ReviewConfig(), ReviewState(activeDays = 9), 1, true,
                OtherAsks(supportAskedMs = halfPastMidnightBst),
            ),
        )
    }

    @Test fun healthyMeansOnlineAndFresh() {
        assertTrue(boardIsHealthy(now, true, false, now - 30_000L, hasDepartures = true))
        assertFalse(boardIsHealthy(now, false, false, now - 30_000L, hasDepartures = true))
        assertFalse(boardIsHealthy(now, true, true, now - 30_000L, hasDepartures = true))
        assertFalse(boardIsHealthy(now, true, false, now - 10 * 60_000L, hasDepartures = true))
        assertFalse(boardIsHealthy(now, true, false, 0L, hasDepartures = true))
        // Fresh but empty: "Service starting soon" before first trains.
        assertFalse(boardIsHealthy(now, true, false, now - 30_000L, hasDepartures = false))
    }
}
