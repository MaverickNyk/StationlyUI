package com.stationly.core.service

import com.stationly.core.activity.ActivityBatchRequest
import com.stationly.core.activity.ActivityUploadOutcome
import com.stationly.core.model.refresh.RefreshPolicy
import com.stationly.core.model.sdui.*
import com.stationly.core.platform.Platform
import io.ktor.client.*
import io.ktor.client.call.*
import io.ktor.client.request.*
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType

/**
 * Thrown when the backend reports a user profile no longer exists (HTTP 404).
 * Distinct from transient errors so callers (e.g. cross-device reconcile) can
 * react to a remote account deletion by forcing a logout, while treating
 * 429/5xx as "retry later" and leaving local state intact.
 */
class UserNotFoundException(message: String) : Exception(message)

/**
 * SDUI API Service Interface
 */
interface SduiApiService {
    suspend fun getSelectionLayout(track: String? = null): SduiAppScreen
    suspend fun getLoginLayout(): SduiAppScreen
    suspend fun getRegisterLayout(): SduiAppScreen
    suspend fun getForgotPasswordLayout(): SduiAppScreen
    suspend fun getAboutLayout(): SduiAppScreen

    /**
     * The widget guide screen, served by `GET /sdui/app/widget-guide`.
     *
     * Unlike every other layout here, a failure is NOT fatal to the screen:
     * `WidgetGuideDefaults` ships the same guide compiled in, so a cold offline
     * launch still explains the widget. See `docs/SDUI.md` §3, test 3.
     */
    suspend fun getWidgetGuideLayout(): SduiAppScreen
    suspend fun getHomeAnnouncement(): SduiAppScreen
    suspend fun getHomeConfig(): SduiStrings
    /**
     * App-wide theme tokens. Each call returns the canonical palette; the
     * Android side caches the response in SharedPrefs so cold launches
     * never block on this network call. See [SduiThemeTokens] docstring.
     */
    suspend fun getThemeTokens(): SduiThemeTokens

    /**
     * The cadence schedule for glanceable surfaces — see
     * [com.stationly.core.model.refresh.RefreshPolicy].
     *
     * Read on cold launch and when a `policy.update` push says the cached copy
     * is stale, NOT per refresh: the client caches the document and evaluates
     * it locally, so the schedule costs one small GET a day rather than a
     * request every time a widget wants to know what to do.
     */
    suspend fun getRefreshPolicy(): RefreshPolicy

    /**
     * Per-platform version floors and store links — see
     * [com.stationly.core.model.release.ReleasePolicy].
     *
     * Deliberately EXEMPT from the server's own version gate, so a client that
     * has just been refused with a 426 can still fetch the document that
     * explains the refusal and says where to go.
     */
    suspend fun getReleasePolicy(): com.stationly.core.model.release.ReleasePolicy
    suspend fun getDropdownData(urlPath: String): List<SduiDropdownOption>
    suspend fun getNearbyStations(lat: Double, lon: Double, mode: String? = null): List<SduiDropdownOption>

    /**
     * Resolves the exact physical stop (naptanId) for a grouped station + mode + line + direction.
     * Returns the original [stationId] if no better match is found.
     */
    suspend fun resolveStation(stationId: String, mode: String, line: String, direction: String): String

    // Auth
    suspend fun sendPasswordResetEmail(email: String): Boolean
    /**
     * Triggers the backend to send a Stationly-branded verification email via Resend
     * (mirrors sendPasswordResetEmail). Identifies the user via their Firebase ID
     * token in the Authorization header — no email argument needed.
     */
    suspend fun sendVerificationEmail(): Boolean

    // User Sync & Firestore
    suspend fun syncProfile(request: SyncProfileRequest): UserProfileResponse
    /**
     * LEGACY station list — the **projection**, not the authority.
     *
     * A full replace of `users/{uid}.stations`, with no staleness check and no
     * empty guard: the server stores exactly what it is given. That is what it
     * always did, and it is why this must only ever be called immediately after
     * [syncBoards] has ACCEPTED the same content — the boards write carries both
     * guards, so calling in that order borrows them. Calling this on its own is
     * a way to wipe an account's board list with an empty array nobody checked.
     *
     * ## Why a v2 client writes a v1 array at all
     * Because during the rollout an account can hold a v1 Android device and a
     * v2 device at once, and this array is the only list a v1 device can read.
     * A v2 client that wrote only `boards` would leave that phone describing the
     * world as it was before the upgrade — and the next thing the user does on
     * it replaces `stations` wholesale from that stale view. Writing both keeps
     * the old device **degraded but correct**: no filters, which it cannot
     * render anyway. See [com.stationly.core.model.user.toSubscribedStations].
     *
     * Retired when Q2 says so — a remaining-v1-install count, not a date.
     *
     * ## [deviceId] now has a producer
     * The server uses it as `excludeDeviceId` so its `user.sync` fan-out skips
     * the writer. Until AV2-4.3 nothing sent one: the only callers were in the
     * frozen APK, which cannot be rebuilt to send it, and iOS writes through
     * [syncBoards]. That comment has been removed rather than corrected because
     * it said the parameter was reserved, and it is not any more.
     *
     * @return the same envelope [syncBoards] returns. The rev matters: this is
     *   the LAST write of the pair, so its revision is the one that accounts for
     *   both, and stamping it is what stops the writing device fetching back its
     *   own echo. The response used to be reduced to a `Boolean` here and the
     *   rev thrown away — which was harmless while nothing called it.
     */
    suspend fun syncStations(
        uid: String,
        stations: List<SubscribedStation>,
        deviceId: String? = null,
    ): SyncStateResponse
    /**
     * v2 board list. Full replace, guarded by [SyncBoardsRequest.updatedAt].
     *
     * A 200 with `applied = false` means the server declined the write and the
     * caller should re-read rather than retry — either it holds a NEWER list
     * (`reason = "stale"`), or the write would have emptied a non-empty list
     * without [allowEmpty] (`reason = "empty_rejected"`).
     *
     * The endpoint is platform-neutral by design: Android writes the legacy
     * `stations` array today and moves to this one unchanged when it adopts the
     * board model.
     */
    suspend fun syncBoards(
        boards: List<com.stationly.core.model.user.Board>,
        updatedAt: Long,
        allowEmpty: Boolean = false,
        deviceId: String? = null,
    ): SyncStateResponse
    suspend fun getUserProfile(uid: String): UserProfileResponse

    /**
     * The account's current revision — the cheap half of the sync fabric.
     *
     * Answered from the backend's own SQLite mirror, so asking costs no
     * Firestore read at all in the common case. A client compares the answer
     * against the rev it last applied and fetches the profile only when it has
     * moved; an app open on an account nobody has touched therefore reads
     * nothing.
     *
     * Takes no uid on the wire: the account is whichever one the bearer token
     * names. The parameter is here only so callers read symmetrically with
     * [getUserProfile] and so a future multi-account client has a seam.
     *
     * Returns 0 when the backend predates the field or cannot answer. **Zero
     * means "I cannot tell you", and the gate treats it as FETCH** — see
     * [LocalRevStore.shouldFetch]. Not "nothing has changed": every account that
     * predates `stateRev` reads 0, so a gate that skipped on zero would switch
     * off cross-device reconcile for all of them.
     */
    suspend fun getUserStateRev(uid: String): Long
    suspend fun logOut(uid: String, deviceId: String? = null): Boolean
    suspend fun deleteAccount(uid: String): Boolean

    /**
     * Upload a batch of queued activity events.
     *
     * Called on a schedule, never per action — see
     * [com.stationly.core.activity.ActivityLog]. Idempotent server-side, so a
     * batch whose response was lost is safe to resend.
     *
     * Returns the OUTCOME rather than a boolean because the caller's decision
     * is three-way, not two: a batch the server rejected as malformed must be
     * discarded, and one that failed transiently must be kept. Collapsing those
     * to "not ok" either loses events or retries a poisoned batch forever.
     */
    suspend fun uploadActivity(request: ActivityBatchRequest): ActivityUploadOutcome

    /**
     * Register / unregister this device's FCM token under the user's
     * profile. Required for `uid`-targeted admin notifications — the
     * server resolves UIDs to tokens via Firestore `users/{uid}/fcm_tokens`.
     * Both calls are idempotent; the client invokes register on cold
     * launch + on token rotation, and unregister on logout.
     */
    /**
     * Ask the backend to verify a Google Play purchase with Google, credit it to
     * the signed-in account, and consume it. See [PlayVerifyOutcome] for why the
     * answer has three shapes rather than two.
     */
    suspend fun verifyPlayPurchase(productId: String, purchaseToken: String): PlayVerifyOutcome

    /**
     * Ask the backend to verify an App Store purchase (StoreKit 2 JWS) with
     * Apple's signature and credit it to the signed-in account. The account is
     * the bearer token's; nothing names it in the body. See [AppleVerifyOutcome]
     * for what the app may do with the transaction afterwards.
     */
    suspend fun verifyApplePurchase(signedPayload: String): AppleVerifyOutcome

    suspend fun registerFcmToken(token: String, platform: String = "android", appVersion: String? = null): Boolean
    suspend fun unregisterFcmToken(token: String): Boolean
}

/**
 * Ktor-based implementation of SduiApiService
 */
class SduiApiServiceImpl(private val client: HttpClient) : SduiApiService {
    
    private val baseUrl = Platform.getBaseUrl() + "/api/v1"
    
    override suspend fun getSelectionLayout(track: String?): SduiAppScreen {
        val url = if (track != null) "$baseUrl/sdui/app/layout?track=$track" else "$baseUrl/sdui/app/layout"
        return client.get(url).body()
    }
    
    override suspend fun getLoginLayout(): SduiAppScreen {
        return client.get("$baseUrl/sdui/app/login").body()
    }

    override suspend fun getRegisterLayout(): SduiAppScreen {
        return client.get("$baseUrl/sdui/app/register").body()
    }

    override suspend fun getForgotPasswordLayout(): SduiAppScreen {
        return client.get("$baseUrl/sdui/app/forgot-password").body()
    }

    override suspend fun getAboutLayout(): SduiAppScreen {
        return client.get("$baseUrl/sdui/app/about").body()
    }

    override suspend fun getWidgetGuideLayout(): SduiAppScreen {
        return client.get("$baseUrl/sdui/app/widget-guide").body()
    }

    override suspend fun getHomeAnnouncement(): SduiAppScreen {
        return client.get("$baseUrl/sdui/app/home-announcement").body()
    }

    override suspend fun getHomeConfig(): SduiStrings {
        return client.get("$baseUrl/sdui/app/home-config").body()
    }

    override suspend fun getThemeTokens(): SduiThemeTokens {
        return client.get("$baseUrl/sdui/app/theme-tokens").body()
    }

    override suspend fun getRefreshPolicy(): RefreshPolicy {
        return client.get("$baseUrl/sdui/app/refresh-policy").body()
    }

    override suspend fun getReleasePolicy(): com.stationly.core.model.release.ReleasePolicy {
        return client.get("$baseUrl/sdui/app/release-policy").body()
    }

    override suspend fun getDropdownData(urlPath: String): List<SduiDropdownOption> {
        val fullUrl = if (urlPath.startsWith("http")) urlPath else "$baseUrl$urlPath"
        return client.get(fullUrl).body()
    }

    override suspend fun getNearbyStations(lat: Double, lon: Double, mode: String?): List<SduiDropdownOption> {
        val url = "$baseUrl/stations/nearby?lat=$lat&lon=$lon" + if (mode != null) "&mode=$mode" else ""
        return client.get(url).body()
    }

    override suspend fun resolveStation(stationId: String, mode: String, line: String, direction: String): String {
        return try {
            val response: kotlinx.serialization.json.JsonObject = client.get("$baseUrl/stations/resolve") {
                url {
                    parameters.append("station", stationId)
                    parameters.append("mode", mode)
                    parameters.append("line", line)
                    parameters.append("direction", direction)
                }
            }.body()
            (response["naptanId"] as? kotlinx.serialization.json.JsonPrimitive)?.content ?: stationId
        } catch (_: Exception) { stationId }
    }

    override suspend fun sendPasswordResetEmail(email: String): Boolean {
        @kotlinx.serialization.Serializable
        data class ResetRequest(val email: String)

        val response = client.post("$baseUrl/auth/forgot-password") {
            contentType(ContentType.Application.Json)
            setBody(ResetRequest(email))
        }
        return response.status == HttpStatusCode.OK
    }

    override suspend fun sendVerificationEmail(): Boolean {
        // Body is empty — the backend derives the user from the bearer token
        // already attached by StationlyAuth (Platform.getAuthToken()). Lives under
        // /user/* so the StationlyAuth Ktor plugin attaches the Firebase token;
        // /auth/* paths are token-less by convention (forgot-password, etc.).
        val response = client.post("$baseUrl/user/send-verification-email") {
            contentType(ContentType.Application.Json)
        }
        return response.status == HttpStatusCode.OK
    }

    override suspend fun syncProfile(request: SyncProfileRequest): UserProfileResponse {
        return client.post("$baseUrl/user/sync/profile") {
            contentType(ContentType.Application.Json)
            setBody(request)
        }.body()
    }

    override suspend fun syncStations(
        uid: String,
        stations: List<SubscribedStation>,
        deviceId: String?,
    ): SyncStateResponse {
        val response = client.post("$baseUrl/user/sync/stations") {
            contentType(ContentType.Application.Json)
            setBody(SyncStationsRequest(uid, stations, deviceId))
        }
        // `applied` is absent from this endpoint's body and defaults to true,
        // which is the right reading: the legacy path has no branch that
        // succeeds without writing.
        return if (response.status == HttpStatusCode.OK) response.body()
        else SyncStateResponse(success = false, applied = false, reason = "http_${response.status.value}")
    }

    override suspend fun syncBoards(
        boards: List<com.stationly.core.model.user.Board>,
        updatedAt: Long,
        allowEmpty: Boolean,
        deviceId: String?,
    ): SyncStateResponse {
        // No uid in the body: the server takes it from the validated bearer
        // token. This endpoint REPLACES a list the user cannot afford to lose,
        // so a self-asserted uid is not something it should ever accept.
        val response = client.post("$baseUrl/user/sync/boards") {
            contentType(ContentType.Application.Json)
            setBody(SyncBoardsRequest(boards, updatedAt, allowEmpty, deviceId))
        }
        return if (response.status == HttpStatusCode.OK) response.body()
        else SyncStateResponse(success = false, applied = false, reason = "http_${response.status.value}")
    }

    override suspend fun uploadActivity(request: ActivityBatchRequest): ActivityUploadOutcome {
        val response = client.post("$baseUrl/user/activity/batch") {
            contentType(ContentType.Application.Json)
            setBody(request)
        }
        return when (response.status.value) {
            200 -> ActivityUploadOutcome.Accepted
            // 400 is the only status that means "this exact payload is wrong".
            // 401 will pass once the token refreshes and 429 once the window
            // rolls, so both keep the batch — and 5xx obviously does.
            400 -> ActivityUploadOutcome.Rejected
            else -> ActivityUploadOutcome.Retry
        }
    }

    override suspend fun getUserStateRev(uid: String): Long {
        // Every failure answers 0, and 0 means "I CANNOT TELL YOU".
        //
        // Which the gate reads as *go and look* ([LocalRevStore.shouldFetch]),
        // not as "nothing has changed". Getting that backwards is the single
        // most dangerous misreading in this whole mechanism: every account that
        // predates `stateRev` reads 0, so a gate that skipped on zero would
        // silently disable cross-device reconcile for all of them, and the
        // symptom — boards not appearing on the other device — looks nothing
        // like a gate. An earlier version of this comment said exactly that
        // wrong thing while the code did the right one.
        //
        // Answering rather than throwing is the deliberate part: the rev check
        // is an optimisation, and an optimisation that throws turns a transient
        // network blip into a visible failure on the most frequent path in the
        // app. Falling back to a fetch is the correct, and more expensive,
        // direction — which is the one to fail in.
        //
        // The one case worth distinguishing — the account is gone — is not this
        // call's job. The profile fetch raises `UserNotFoundException` and the
        // `deleted` push forces a sign-out; both are stronger signals than a
        // 404 here, and duplicating that decision in two places is how the two
        // copies drift.
        return runCatching {
            val response = client.get("$baseUrl/user/state/rev")
            if (response.status == HttpStatusCode.OK) response.body<UserStateRevResponse>().rev else 0L
        }.getOrDefault(0L)
    }

    override suspend fun getUserProfile(uid: String): UserProfileResponse {
        val response = client.get("$baseUrl/user/sync/profile?uid=$uid")
        // Distinguish "account gone" (404) from transient failures so callers
        // can force-logout on the former but safely retry the latter. Never
        // deserialize a non-200 body as a profile — a 401 "Unauthorized" JSON
        // has none of the required fields and would throw a confusing
        // MissingFieldException.
        return when (response.status) {
            HttpStatusCode.OK -> response.body()
            HttpStatusCode.NotFound ->
                throw UserNotFoundException("User profile not found — account deleted?")
            else ->
                throw IllegalStateException("getUserProfile failed: HTTP ${response.status.value}")
        }
    }

    override suspend fun logOut(uid: String, deviceId: String?): Boolean {
        @kotlinx.serialization.Serializable
        data class LogOutRequest(val uid: String, val deviceId: String? = null)

        val response = client.post("$baseUrl/user/logout") {
            contentType(ContentType.Application.Json)
            setBody(LogOutRequest(uid, deviceId))
        }
        return response.status == HttpStatusCode.OK
    }

    override suspend fun deleteAccount(uid: String): Boolean {
        @kotlinx.serialization.Serializable
        data class DeleteAccountRequest(val uid: String)

        val response = client.post("$baseUrl/user/delete-account") {
            contentType(ContentType.Application.Json)
            setBody(DeleteAccountRequest(uid))
        }
        return response.status == HttpStatusCode.OK
    }

    override suspend fun verifyPlayPurchase(productId: String, purchaseToken: String): PlayVerifyOutcome {
        val response = try {
            client.post("$baseUrl/support-money/verify-play") {
                contentType(ContentType.Application.Json)
                setBody(PlayVerifyRequest(productId, purchaseToken))
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            // Offline, DNS, timeout: no answer about the purchase at all.
            return PlayVerifyOutcome.RetryLater()
        }
        val body = runCatching { response.body<PlayVerifyResponse>() }.getOrNull()
        return PlayVerifyOutcome.from(response.status.value, body)
    }

    override suspend fun verifyApplePurchase(signedPayload: String): AppleVerifyOutcome {
        val response = try {
            client.post("$baseUrl/support-money/verify-iap") {
                contentType(ContentType.Application.Json)
                setBody(AppleVerifyRequest(signedPayload))
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            // Offline, DNS, timeout: no answer about the purchase at all.
            return AppleVerifyOutcome.RetryLater()
        }
        val body = runCatching { response.body<AppleVerifyResponse>() }.getOrNull()
        return AppleVerifyOutcome.from(response.status.value, body)
    }

    override suspend fun registerFcmToken(token: String, platform: String, appVersion: String?): Boolean {
        @kotlinx.serialization.Serializable
        data class RegisterFcmTokenRequest(val token: String, val platform: String, val appVersion: String?)
        val response = client.post("$baseUrl/user/fcm/register") {
            contentType(ContentType.Application.Json)
            setBody(RegisterFcmTokenRequest(token, platform, appVersion))
        }
        return response.status == HttpStatusCode.OK
    }

    override suspend fun unregisterFcmToken(token: String): Boolean {
        @kotlinx.serialization.Serializable
        data class UnregisterFcmTokenRequest(val token: String)
        val response = client.post("$baseUrl/user/fcm/unregister") {
            contentType(ContentType.Application.Json)
            setBody(UnregisterFcmTokenRequest(token))
        }
        return response.status == HttpStatusCode.OK
    }
}

object SduiApiServiceFactory {
    fun create(): SduiApiService = NetworkModule.sduiApi
}

@kotlinx.serialization.Serializable
private data class PlayVerifyRequest(val productId: String, val purchaseToken: String)

@kotlinx.serialization.Serializable
private data class AppleVerifyRequest(val signedPayload: String)

/** The backend's answer from `POST /support-money/verify-iap`. */
@kotlinx.serialization.Serializable
data class AppleVerifyResponse(
    val ok: Boolean = false,
    /** True only the first time the transaction is credited; false on a retry. */
    val recorded: Boolean = false,
    /** Why it was refused, on a 400 or 503. */
    val reason: String? = null,
    /** On a 400: sending it again can never succeed, so the app may finish it. */
    val final: Boolean = false,
)

/**
 * What the backend said about one App Store transaction, and so whether the
 * app may `finish()` it (I12-03). A finished StoreKit transaction is never
 * delivered again, so finishing one the server has not recorded loses the
 * record of a real payment for good.
 *
 * - [Credited]: recorded (now or before). Finish.
 * - [Refused]: the server looked and said no. Finish only when [Refused.final]
 *   (not our product, an environment this server never takes, already credited
 *   to the account that bought it). Otherwise keep it: a failed signature check
 *   is also what a broken setup on our side looks like, and an account
 *   mismatch belongs to whoever signs in next.
 * - [RetryLater]: no answer, a 401 (token), a 5xx (no verifier yet), or an
 *   unreadable body. Keep it; it is sent again on the next look.
 */
sealed interface AppleVerifyOutcome {
    /** Whether the app may finish the StoreKit transaction. */
    val mayFinish: Boolean

    /** [newlyRecorded] is false on a retry of a transaction already credited: no second thank-you. */
    data class Credited(val newlyRecorded: Boolean) : AppleVerifyOutcome {
        override val mayFinish: Boolean get() = true
    }

    data class Refused(val reason: String, val final: Boolean) : AppleVerifyOutcome {
        override val mayFinish: Boolean get() = final
    }

    /** [httpStatus] is for the log only; null when there was no answer at all. */
    data class RetryLater(val httpStatus: Int? = null) : AppleVerifyOutcome {
        override val mayFinish: Boolean get() = false
    }

    /** The `outcome` of a `support.verified` row. Never the payload. */
    val label: String
        get() = when (this) {
            is Credited -> if (newlyRecorded) "credited" else "already_credited"
            is Refused -> "rejected:$reason${if (final) "" else ":kept"}"
            is RetryLater -> "retry:${httpStatus ?: "network"}"
        }

    companion object {
        /**
         * Reads an HTTP answer. Pure, so the mapping is tested without a server.
         *
         * Only a 200 with `ok` credits, and only a 400 with a body refuses. A
         * server from before I12-02 answers a refusal without `final`, which
         * reads as "keep it": the safe direction, since keeping costs one more
         * request next launch and finishing can lose a payment.
         */
        fun from(httpStatus: Int, body: AppleVerifyResponse?): AppleVerifyOutcome = when {
            httpStatus in 200..299 && body?.ok == true -> Credited(newlyRecorded = body.recorded)
            httpStatus == 400 && body != null -> Refused(body.reason ?: "rejected", final = body.final)
            else -> RetryLater(httpStatus)
        }
    }
}

/** The backend's answer from `POST /support-money/verify-play`. */
@kotlinx.serialization.Serializable
data class PlayVerifyResponse(
    val ok: Boolean = false,
    /** True only the first time the purchase is credited; false on a retry. */
    val recorded: Boolean = false,
    /** Why it was refused, on a 400. `purchase_pending` is "not yet", not "no". */
    val reason: String? = null,
)

/**
 * What the backend said about one Play purchase.
 *
 * Three shapes because the client does three different things with them:
 * - [Credited]: recorded and consumed. Done.
 * - [Rejected]: the server looked and said no (another account's token, an
 *   unknown product). Retrying cannot change that.
 * - [RetryLater]: no answer, or "pending". The purchase stays on the device
 *   unconsumed and is sent again on the next launch, which is what lets a
 *   payment survive the app dying between Play's sheet and our server.
 */
sealed interface PlayVerifyOutcome {
    /** [newlyRecorded] is false on a retry of a purchase already credited: no second thank-you. */
    data class Credited(val newlyRecorded: Boolean) : PlayVerifyOutcome
    data class Rejected(val reason: String) : PlayVerifyOutcome
    /** [httpStatus] is for the log only; null when there was no answer at all. */
    data class RetryLater(val httpStatus: Int? = null) : PlayVerifyOutcome

    companion object {
        /**
         * Reads an HTTP answer. Pure, so the mapping is tested without a server.
         *
         * Only a 200 with `ok` credits, and only a 400 refuses; a 401 (token
         * expired), a 5xx (Google unreachable, or not set up yet) or an
         * unreadable body is a question to ask again, never a "no", because a
         * "no" lets Google refund a payment that should have been credited.
         */
        fun from(httpStatus: Int, body: PlayVerifyResponse?): PlayVerifyOutcome = when {
            httpStatus == 200 && body?.ok == true -> Credited(newlyRecorded = body.recorded)
            httpStatus == 400 && body != null && body.reason != PENDING -> Rejected(body.reason ?: "rejected")
            else -> RetryLater(httpStatus)
        }

        private const val PENDING = "purchase_pending"
    }
}
