package com.stationly.app.ui.support

import kotlinx.coroutines.sync.withLock
import com.stationly.core.activity.ActivityEvents
import com.stationly.core.activity.ActivityLog
import com.stationly.core.platform.PushTrace
import com.stationly.core.service.AppleVerifyOutcome
import com.stationly.core.service.NetworkModule
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * On iOS, all support contributions are handled natively via Apple StoreKit 2
 * in compliance with App Store Review Guidelines 3.1.1 and 3.2.1(vii).
 *
 * External web checkout (Stripe) is not used on iOS.
 */
/**
 * iOS can take a contribution: through StoreKit 2 ([startNativePurchase]),
 * not a web checkout. See [checkoutSupported] in `commonMain`.
 */
actual val checkoutSupported: Boolean = true

actual fun openCheckout(url: String) {
    // No-op on iOS: all purchases flow through native StoreKit 2 (startNativePurchase).
}

actual fun dismissCheckout() {
    // No-op on iOS: StoreKit 2 manages its own native modal sheet lifecycle.
}

/**
 * The Swift ↔ Kotlin seam for StoreKit 2 (`iosApp/StoreKitManager.swift`).
 *
 * Swift owns StoreKit (the sheet, `Transaction.updates`, `Transaction.unfinished`,
 * `finish()`). Everything else is here, shared with Android's shape: the call
 * to our server (through [NetworkModule], so the bearer and its refresh are the
 * same as every other signed-in call), the funnel rows, the thank-you for a
 * purchase credited on a later launch, and the on-sheet notices with served
 * copy ([StoreNotice], `support_money.store.*`) instead of hard-coded alerts.
 *
 * Swift registers [handler] and [resumeHandler] at launch (AppDelegate).
 */
object StoreKitBridge {
    /** Starts a purchase. Set by Swift. */
    var handler: ((productId: String, amountMinor: Int, tierId: String) -> Unit)? = null

    /** Sends every unfinished StoreKit transaction to the server. Set by Swift. */
    var resumeHandler: (() -> Unit)? = null

    fun purchase(productId: String, amountMinor: Int, tierId: String): Boolean {
        val h = handler ?: return false
        h(productId, amountMinor, tierId)
        return true
    }

    /**
     * Send one verified StoreKit transaction to the server and say whether
     * Swift may `finish()` it ([AppleVerifyOutcome.mayFinish]). Never throws:
     * any failure reads as "keep it".
     *
     * [interactive] is a purchase made just now (its thank-you already played);
     * otherwise it is one found later (`Transaction.unfinished` or `.updates`),
     * which gets its thank-you the first time the server credits it.
     */
    suspend fun verify(signedPayload: String, productId: String, transactionId: String, interactive: Boolean): Boolean =
        withContext(Dispatchers.Default) {
            val outcome = runCatching { NetworkModule.sduiApi.verifyApplePurchase(signedPayload) }
                .getOrElse { if (it is kotlinx.coroutines.CancellationException) throw it else AppleVerifyOutcome.RetryLater() }
            PushTrace.log("iap:verify $productId ${outcome.label}")
            ActivityLog.record(
                ActivityEvents.SUPPORT_VERIFIED,
                mapOf("outcome" to outcome.label, "product" to productId, "store" to "apple"),
            )
            if (!interactive && outcome is AppleVerifyOutcome.Credited && outcome.newlyRecorded) {
                thankOnce(transactionId, productId, amountMinor = 0, tierId = null)
            }
            outcome.mayFinish
        }

    /** Transaction ids already thanked on this device, newest last. */
    private const val THANKED_KEY = "apple_thanked_transactions"
    private const val THANKED_KEEP = 50
    private val thankLock = kotlinx.coroutines.sync.Mutex()

    /**
     * Play the thank-you for one App Store transaction, at most once per device.
     *
     * Two paths can thank the same transaction: the purchase itself (straight
     * away) and a later resend of it (`Transaction.unfinished` or `.updates`)
     * once the server first credits it, after the first verify failed (401,
     * 429, 5xx, offline) or the resend took the transaction first. Without
     * this the overlay and confetti played twice for one payment (review,
     * 2026-12-08). Remembered durably, so a relaunch in between still counts.
     *
     * The amount is shown only when it is what the buyer saw: the sheet shows
     * the App Store's own price (I12-14) and our served figure is in GBP, so a
     * buyer charged "4,99 €", or "£3.99" at Apple's nearest price point, must
     * not be thanked for "£4". Otherwise the thank-you has no figure.
     */
    suspend fun thankOnce(transactionId: String, productId: String, amountMinor: Int, tierId: String?) {
        val first = thankLock.withLock {
            val storage = com.stationly.core.platform.Platform.storageManager
            val seen = runCatching { storage.loadDurable(THANKED_KEY) }.getOrNull()
                ?.split(',')?.filter { it.isNotBlank() }.orEmpty()
            if (transactionId in seen) return@withLock false
            runCatching { storage.saveDurable(THANKED_KEY, (seen + transactionId).takeLast(THANKED_KEEP).joinToString(",")) }
            true
        }
        if (!first) return
        val storeLabel = StorePrices.prices.value[productId]
        val sameAsSeen = storeLabel == null || poundsMinor(storeLabel) == amountMinor
        SupportReturn.deliver(
            amount = if (sameAsSeen && amountMinor > 0) amountMinor.toString() else null,
            tier = tierId,
            sessionId = "apple_$transactionId",
        )
    }

    /** One `support.purchase` row: what StoreKit answered. See [ActivityEvents.SUPPORT_PURCHASE]. */
    fun logPurchase(result: String, productId: String?, code: String?) {
        val props = buildMap {
            put("result", result)
            put("store", "apple")
            productId?.let { put("product", it) }
            code?.let { put("code", it) }
        }
        ActivityLog.record(ActivityEvents.SUPPORT_PURCHASE, props)
    }

    /**
     * Show a [StoreNotice] under the Pay button, by its name (UNAVAILABLE,
     * FAILED, PENDING, FINISHING_PREVIOUS). The copy is served. An unknown name
     * is ignored rather than crashing the purchase path.
     */
    /** StoreKit's `displayPrice` per product id, once products load (I12-14). */
    fun setPrices(prices: Map<String, String>) = StorePrices.set(prices)

    fun postNotice(name: String) {
        StoreNotice.entries.firstOrNull { it.name == name }?.let(StoreNotices::post)
    }
}

actual fun startNativePurchase(productId: String, amountMinor: Int, tierId: String): Boolean {
    return StoreKitBridge.purchase(productId, amountMinor, tierId)
}

actual fun nativeProductId(tier: SupportTier): String = tier.appleProductId

/**
 * Send any StoreKit transaction a previous run left unfinished (a failed
 * server call, a purchase made signed out, an app killed mid-way). Swift walks
 * `Transaction.unfinished`; see [StoreKitBridge.verify]. Called from
 * [SupportViewModel.onHomeConfig], which every Home/Profile entry passes,
 * including the first one after a sign-in.
 */
actual fun resumeNativePurchases() {
    StoreKitBridge.resumeHandler?.invoke()
}

/**
 * A pounds price label in pence ("£4.00", "£3.99", "4,00 £" -> 400, 399, 400),
 * or null for any other currency or a label that does not parse. A comma
 * followed by exactly two final digits is a decimal comma; any other comma
 * groups thousands.
 */
internal fun poundsMinor(label: String): Int? {
    val t = label.filterNot { it.isWhitespace() || it == '\u00A0' || it == '\u202F' }
    if (t.count { it == '£' } != 1 || !(t.startsWith("£") || t.endsWith("£"))) return null
    var digits = t.replace("£", "")
    digits = if (Regex(",\\d{2}$").containsMatchIn(digits)) {
        digits.replace(".", "").replace(",", ".")
    } else digits.replace(",", "")
    val number = digits.toDoubleOrNull() ?: return null
    return kotlin.math.round(number * 100).toInt()
}
