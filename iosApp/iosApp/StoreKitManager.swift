import Foundation
import UIKit
import StoreKit
import CryptoKit
import FirebaseAuth
import composeApp
import os

private let iapLog = Logger(subsystem: "com.stationly.mobile", category: "iap")

/// StoreKit 2 for the support tiers.
///
/// ## The one rule (I12-03)
/// A transaction is `finish()`ed only once our server has recorded it, or has
/// said it never will (`StoreKitBridge.verify` returns whether we may). A
/// finished transaction is never delivered again, so finishing first, as 1.1
/// did, lost the record of every payment whose server call failed.
///
/// Anything not finished is picked up again by `resumeUnfinished()`
/// (`Transaction.unfinished`), which the shared `resumeNativePurchases()` calls
/// on every Home entry, including the first one after a sign-in. That covers a
/// failed request, a purchase made signed out, and an app killed mid-way.
/// `Transaction.updates` (Ask to Buy, offer codes, another device) takes the
/// same path.
///
/// ## Everything else is shared Kotlin
/// The server call, the funnel rows and the on-sheet notices (served copy) live
/// in `StoreKitBridge` (composeApp iosMain), the same shape as Android's
/// `PlayBilling`. Nothing user-visible is worded here.
@MainActor
public final class StoreKitManager: NSObject, ObservableObject {
    public static let shared = StoreKitManager()

    public static let allProductIds: Set<String> = [
        "uk.co.stationly.support.t4",
        "uk.co.stationly.support.t8",
        "uk.co.stationly.support.t12",
        "uk.co.stationly.support.t25",
        "uk.co.stationly.support.staging.t4",
        "uk.co.stationly.support.staging.t8",
        "uk.co.stationly.support.staging.t12",
        "uk.co.stationly.support.staging.t25",
    ]

    private static let productPrefix = "uk.co.stationly.support."

    private var products: [String: Product] = [:]
    private var updatesTask: Task<Void, Never>? = nil

    /// A purchase is between the tap and StoreKit's sheet closing. Later taps
    /// are absorbed: without this every tap on "Pay" before Apple's sheet
    /// appeared opened its own purchase (owner report, 2026-11-30; Android had
    /// the same bug on 2026-11-26).
    private var purchasing = false

    /// Transactions being sent to the server right now, so `.updates`,
    /// `.unfinished` and a live purchase never send the same one twice at once.
    private var inFlight = Set<UInt64>()
    /// When a transaction the server did not take may be sent again, and how
    /// many times it has been (PR #115 review): without it, a refusal that is
    /// not final, or a 5xx, was resent on every Home entry. In memory only, so
    /// a new launch tries again at once. A purchase the user is making now is
    /// never held back.
    private var retryAt: [UInt64: (at: Date, attempt: Int)] = [:]
    /// Clears [retryAt] on every sign-in, sign-out or account change: a fresh
    /// sign-in is often what fixes the failure (a stale token), so the pauses
    /// start over then. Registered on the first resume, when Firebase is
    /// certainly configured.
    private var authHandle: AuthStateDidChangeListenerHandle?
    private static let retrySteps: [TimeInterval] = [60, 5 * 60, 30 * 60, 60 * 60]

    /// A walk of `Transaction.unfinished` is running.
    private var resuming = false

    private override init() {
        super.init()
        updatesTask = startTransactionListener()
    }

    deinit {
        updatesTask?.cancel()
    }

    /// Preload products from the App Store or local StoreKit configuration.
    public func preloadProducts() async {
        do {
            let loaded = try await Product.products(for: Self.allProductIds)
            for product in loaded {
                products[product.id] = product
            }
            // The price Apple will actually charge, in the buyer's currency and
            // price point, so the sheet never says "£4" for a "£3.99" (I12-14).
            StoreKitBridge.shared.setPrices(prices: Dictionary(
                uniqueKeysWithValues: loaded.map { ($0.id, $0.displayPrice) }))
            iapLog.info("Preloaded \(loaded.count) StoreKit 2 products")
        } catch {
            iapLog.error("Failed to preload StoreKit 2 products: \(error.localizedDescription)")
        }
    }

    // MARK: - Buying

    /// Purchase a product by its Apple Product ID.
    public func purchase(productId: String, amountMinor: Int, tierId: String) async {
        // Checked and set before the first `await`, on the main actor, so a
        // burst of taps cannot slip a second purchase in.
        guard !purchasing else {
            iapLog.info("StoreKit: purchase already in progress, tap absorbed")
            return
        }
        purchasing = true
        defer { purchasing = false }

        iapLog.info("Starting purchase for productId=\(productId), tier=\(tierId), amountMinor=\(amountMinor)")

        do {
            var product = products[productId]
            if product == nil {
                product = try await Product.products(for: [productId]).first
                if let p = product { products[p.id] = p }
            }
            guard let product else {
                iapLog.error("StoreKit: Product not found for id \(productId)")
                StoreKitBridge.shared.logPurchase(result: "unavailable", productId: productId, code: "no_product")
                StoreKitBridge.shared.postNotice(name: "UNAVAILABLE")
                return
            }

            // Bind the purchase to the signed-in account, so its signed
            // transaction names its buyer (the server checks it, I12-02). A
            // purchase made signed out carries none and goes to whoever signs
            // in to send it.
            var options: Set<Product.PurchaseOption> = []
            if let uid = Auth.auth().currentUser?.uid {
                options.insert(.appAccountToken(Self.appAccountToken(for: uid)))
            }

            let result = try await product.purchase(options: options)

            switch result {
            case .success(let verification):
                guard case .verified(let transaction) = verification else {
                    // StoreKit itself could not vouch for it. Not finished, not
                    // sent: there is nothing our server would accept.
                    StoreKitBridge.shared.logPurchase(result: "failed", productId: productId, code: "unverified")
                    StoreKitBridge.shared.postNotice(name: "FAILED")
                    return
                }
                StoreKitBridge.shared.logPurchase(result: "purchased", productId: productId, code: nil)
                // Celebrate now: waiting a server round trip to say thank you
                // reads as nothing having happened. The record follows. Once per
                // transaction: a later resend of it never thanks again.
                try? await StoreKitBridge.shared.thankOnce(
                    transactionId: String(transaction.id),
                    productId: productId,
                    amountMinor: Int32(amountMinor),
                    tierId: tierId
                )
                await handle(verification, interactive: true)

            case .userCancelled:
                StoreKitBridge.shared.logPurchase(result: "cancelled", productId: productId, code: nil)

            case .pending:
                // Ask to Buy, or a payment that settles later. It arrives
                // through `Transaction.updates` once approved.
                StoreKitBridge.shared.logPurchase(result: "pending", productId: productId, code: nil)
                StoreKitBridge.shared.postNotice(name: "PENDING")

            @unknown default:
                StoreKitBridge.shared.logPurchase(result: "failed", productId: productId, code: "unknown_result")
            }
        } catch {
            iapLog.error("StoreKit purchase error: \(error.localizedDescription)")
            StoreKitBridge.shared.logPurchase(result: "failed", productId: productId, code: String(describing: error).prefix(60).description)
            StoreKitBridge.shared.postNotice(name: "FAILED")
        }
    }

    // MARK: - Recording

    /// Send every unfinished transaction to the server. Idempotent; a second
    /// call while one walk is running does nothing.
    public func resumeUnfinished() {
        if authHandle == nil {
            authHandle = Auth.auth().addStateDidChangeListener { [weak self] _, _ in
                Task { @MainActor in self?.retryAt.removeAll() }
            }
        }
        guard !resuming, Auth.auth().currentUser != nil else { return }
        resuming = true
        Task { @MainActor in
            defer { resuming = false }
            for await result in Transaction.unfinished {
                await handle(result, interactive: false)
            }
        }
    }

    /// One transaction: send it to the server, finish it only if we may.
    private func handle(_ verification: VerificationResult<Transaction>, interactive: Bool) async {
        guard case .verified(let transaction) = verification else { return }
        guard transaction.productID.hasPrefix(Self.productPrefix) else { return }

        if transaction.revocationDate != nil {
            // Refunded by Apple before we recorded it: nothing to credit.
            await transaction.finish()
            return
        }

        // Kept, not dropped, while nobody is signed in: sent on the next
        // `resumeUnfinished()` after a sign-in.
        guard let uid = Auth.auth().currentUser?.uid else {
            iapLog.info("StoreKit: transaction \(transaction.id) kept until someone signs in")
            return
        }
        // Bought by another account on this device: kept for its owner rather
        // than sent under the wrong one (the server would refuse it anyway).
        if let stamped = transaction.appAccountToken, stamped != Self.appAccountToken(for: uid) {
            iapLog.info("StoreKit: transaction \(transaction.id) belongs to another account, kept")
            return
        }

        if !interactive, let wait = retryAt[transaction.id], Date() < wait.at {
            iapLog.info("StoreKit: transaction \(transaction.id) kept, next try after \(wait.at)")
            return
        }
        guard inFlight.insert(transaction.id).inserted else { return }
        defer { inFlight.remove(transaction.id) }

        let mayFinish = (try? await StoreKitBridge.shared.verify(
            signedPayload: verification.jwsRepresentation,
            productId: transaction.productID,
            transactionId: String(transaction.id),
            interactive: interactive
        ))?.boolValue ?? false

        if mayFinish {
            retryAt[transaction.id] = nil
            await transaction.finish()
            iapLog.info("StoreKit: transaction \(transaction.id) recorded and finished")
        } else {
            let attempt = (retryAt[transaction.id]?.attempt ?? 0) + 1
            let step = Self.retrySteps[min(attempt, Self.retrySteps.count) - 1]
            retryAt[transaction.id] = (Date().addingTimeInterval(step), attempt)
            iapLog.info("StoreKit: transaction \(transaction.id) kept, will be sent again")
        }
    }

    /// Background listener for transactions that arrive outside a purchase
    /// call (Ask to Buy approvals, offer codes, another device). Same path as
    /// a live purchase: recorded first, finished after.
    private func startTransactionListener() -> Task<Void, Never> {
        Task.detached { [weak self] in
            for await result in Transaction.updates {
                await self?.handle(result, interactive: false)
            }
        }
    }

    // MARK: - Account binding

    /// The StoreKit `appAccountToken` for an account: the first 128 bits of
    /// SHA-256(uid) as a UUID. Lockstep with the backend's
    /// `appleAccountToken(uid)` (stationly-backend `appleIAPService.ts`); a
    /// change to one without the other refuses every purchase as
    /// `account_mismatch`.
    static func appAccountToken(for uid: String) -> UUID {
        let digest = Array(SHA256.hash(data: Data(uid.utf8)))
        return UUID(uuid: (
            digest[0], digest[1], digest[2], digest[3], digest[4], digest[5], digest[6], digest[7],
            digest[8], digest[9], digest[10], digest[11], digest[12], digest[13], digest[14], digest[15]
        ))
    }
}
