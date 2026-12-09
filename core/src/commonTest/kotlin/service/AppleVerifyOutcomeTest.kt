package com.stationly.core.service

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * I12-03: when the iOS app may `finish()` a StoreKit transaction. A finished
 * transaction is never delivered again, so a wrong "yes" loses a payment's
 * record for good, and a wrong "no" only costs one more request next launch.
 */
class AppleVerifyOutcomeTest {

    private fun from(status: Int, body: AppleVerifyResponse?) = AppleVerifyOutcome.from(status, body)

    @Test
    fun `credited, now or before, may finish`() {
        assertEquals(AppleVerifyOutcome.Credited(true), from(200, AppleVerifyResponse(ok = true, recorded = true)))
        assertEquals(AppleVerifyOutcome.Credited(false), from(200, AppleVerifyResponse(ok = true, recorded = false)))
        assertTrue(from(200, AppleVerifyResponse(ok = true)).mayFinish)
    }

    @Test
    fun `a final refusal may finish, any other refusal is kept`() {
        val final = from(400, AppleVerifyResponse(reason = "unknown_product_id", final = true))
        assertEquals(AppleVerifyOutcome.Refused("unknown_product_id", final = true), final)
        assertTrue(final.mayFinish)

        for (reason in listOf("signature_unverified", "account_mismatch")) {
            assertFalse(from(400, AppleVerifyResponse(reason = reason)).mayFinish, reason)
        }
    }

    @Test
    fun `a server from before I12-02 never makes the app finish a refusal`() {
        // Its 400s carry `error`, no `reason`, no `final`.
        val old = from(400, AppleVerifyResponse())
        assertEquals(AppleVerifyOutcome.Refused("rejected", final = false), old)
        assertFalse(old.mayFinish)
    }

    @Test
    fun `no answer, a 401, a 503 or an unreadable body is retried, never finished`() {
        for ((status, body) in listOf(
            401 to null,
            503 to AppleVerifyResponse(reason = "verifier_unavailable"),
            500 to null,
            200 to null,
            400 to null,
            200 to AppleVerifyResponse(ok = false),
        )) {
            val outcome = from(status, body)
            assertEquals(AppleVerifyOutcome.RetryLater(status), outcome, "$status $body")
            assertFalse(outcome.mayFinish)
        }
        assertFalse(AppleVerifyOutcome.RetryLater().mayFinish)
    }

    @Test
    fun `funnel labels`() {
        assertEquals("credited", AppleVerifyOutcome.Credited(true).label)
        assertEquals("already_credited", AppleVerifyOutcome.Credited(false).label)
        assertEquals("rejected:unknown_product_id", AppleVerifyOutcome.Refused("unknown_product_id", true).label)
        assertEquals("rejected:account_mismatch:kept", AppleVerifyOutcome.Refused("account_mismatch", false).label)
        assertEquals("retry:503", AppleVerifyOutcome.RetryLater(503).label)
        assertEquals("retry:network", AppleVerifyOutcome.RetryLater().label)
    }
}
