package com.stationly.app.ui.review

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** I12-09: when the rating prompt may be asked for. */
class ReviewRuleTest {
    private val day = 86_400_000L
    private val now = 20_000 * day + 12 * 3_600_000L
    private val on = ReviewRule(enabled = true, minDays = 3, everyDays = 120)

    private fun ask(
        rule: ReviewRule = on, live: Boolean = true, days: Int = 3, last: Long = 0L,
        support: Long = 0L, banner: Boolean = false,
    ) = rule.shouldAsk(live, days, last, support, banner, now)

    @Test fun `asks once the app has been useful on enough days`() = assertTrue(ask())
    @Test fun `never before min days, so never on first launch`() = assertFalse(ask(days = 2))
    @Test fun `only with live times on a board`() = assertFalse(ask(live = false))
    @Test fun `never while the support banner is up`() = assertFalse(ask(banner = true))
    @Test fun `never on a day the support banner asked`() {
        assertFalse(ask(support = now - 3_600_000L))
        assertTrue(ask(support = now - day), "yesterday's support ask does not block today")
    }
    @Test fun `spaced by every_days`() {
        assertFalse(ask(last = now - 30 * day))
        assertTrue(ask(last = now - 121 * day))
    }
    @Test fun `off unless served true`() {
        assertFalse(ask(rule = on.copy(enabled = false)))
        assertFalse(ReviewRule.from(emptyMap()).enabled)
        assertFalse(ReviewRule.from(mapOf(ReviewPrompt.KEY_ENABLED to "yes")).enabled)
    }
    @Test fun `served thresholds, clamped, with defaults`() {
        assertEquals(ReviewRule(true, 5, 90), ReviewRule.from(mapOf(
            ReviewPrompt.KEY_ENABLED to "true", ReviewPrompt.KEY_MIN_DAYS to "5", ReviewPrompt.KEY_EVERY_DAYS to "90")))
        assertEquals(ReviewRule(true, 1, 7), ReviewRule.from(mapOf(
            ReviewPrompt.KEY_ENABLED to "true", ReviewPrompt.KEY_MIN_DAYS to "0", ReviewPrompt.KEY_EVERY_DAYS to "1")))
        assertEquals(ReviewRule(true, 3, 120), ReviewRule.from(mapOf(ReviewPrompt.KEY_ENABLED to "true", ReviewPrompt.KEY_MIN_DAYS to "x")))
    }
}
