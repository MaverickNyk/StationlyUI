package com.stationly.app.ui.support

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.stationly.app.platform.HapticType
import com.stationly.app.platform.performHaptic
import com.stationly.app.ui.review.ReviewPrompter
import com.stationly.app.ui.review.sameLondonDay
import com.stationly.core.activity.ActivityEvents
import com.stationly.core.activity.ActivityLog
import com.stationly.core.config.BoardPolicyStore
import com.stationly.core.model.sdui.SupportMoneyView
import com.stationly.core.service.NetworkModule
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.launch
import kotlinx.datetime.Clock

/**
 * What every support surface reads, and the only place that decides anything.
 *
 * The banner, the profile card, the badge and the thank-you are four views of
 * one small state: what the server says the card should say, what this device
 * remembers about being asked, and whether either of the two moments — a board
 * just added, a checkout just returned — is currently live.
 *
 * Held at the app root ([com.stationly.app.App]) rather than per screen. The
 * thank-you has to survive the user tapping through to Profile mid-celebration,
 * and the banner's "already asked in this session" must not reset because the
 * home screen recomposed.
 */
data class SupportUiState(
    val config: SupportMoneyConfig = SupportMoneyConfigDefaults.FALLBACK,
    /**
     * The whole home-config string map.
     *
     * Carried alongside the parsed card because the two halves of this feature
     * are served differently: the card is one JSON string, and the banner plus
     * the handful of labels the card payload has no field for are flat
     * `home.promo.support_money.*` / `support_money.*` keys. Every surface reads
     * its copy from here with a compiled-in fallback, so any of it can be
     * rewritten with a redeploy.
     */
    val strings: Map<String, String> = emptyMap(),
    val local: SupportState = SupportState(),
    /**
     * What the SERVER says about this account's contributions, or null before
     * the first successful fetch.
     *
     * The authority on [isSupporter]. Null is not "not a supporter" — it is "we
     * have not asked yet" — which is why [isSupporter] falls back to the
     * device's optimistic window rather than to false while it is null.
     */
    val server: SupportMoneyView? = null,
    /** The banner is on screen right now. */
    val bannerVisible: Boolean = false,
    /** The tier sheet is open. */
    val sheetVisible: Boolean = false,
    /** A thank-you is playing; the amount it is celebrating (0 = no figure). */
    val thanksAmountMinor: Int? = null,
    /** What the store last said about a payment started from the sheet. See [StoreNotice]. */
    val storeNotice: StoreNotice? = null,
) {
    /** Show the Supporter mark? See [isSupporterAt] for the rule and why. */
    val isSupporter: Boolean get() = isSupporterAt(nowMs())

    /**
     * [isSupporter] against a caller-supplied clock.
     *
     * Exists so the rule is one function rather than a property the tests have
     * to re-implement. A test that spells out its own copy of "server says yes,
     * or the device paid recently" is pinning a rule the app might not be
     * running, which is the one thing a regression test must never do.
     */
    fun isSupporterAt(nowMs: Long): Boolean {
        if (local.contributedOptimistically(nowMs)) return true
        val answer = server
        // No answer yet this session (not asked, or the request failed): the
        // server's previous answer, but only up to the end the server gave it.
        if (answer == null) return nowMs < local.serverActiveUntilMs
        // A fresh answer is the authority. Its own end, when the server sent
        // one, also lapses a badge that runs out while the app stays open.
        return answer.isActiveSupporter && (answer.activeUntilMs == 0L || nowMs < answer.activeUntilMs)
    }

    /**
     * Has the server actually answered for this account yet?
     *
     * `server == null` means "not asked", NOT "not a supporter", and the
     * difference decides whether it is safe to interrupt somebody. See
     * [SupportViewModel.evaluateBanner].
     */
    val serverAnswered: Boolean get() = server != null

    /**
     * How many times this person has contributed.
     *
     * The server's count when we have it, because it spans every device; this
     * device's own until then. Powers copy ("you've done this 3 times") and
     * nothing else — there is no history, here or anywhere.
     */
    val contributionCount: Int get() = server?.count ?: local.contributionCount

    /**
     * Show the support card on Profile at all?
     *
     * Reads the clock ONCE and reuses it. Each of these is read during
     * composition, and three independent `Clock.System.now()` calls in one pass
     * can straddle the optimistic window's expiry and disagree with each other
     * about whether the same person is a supporter.
     */
    val showProfileCard: Boolean
        get() = nowMs().let { now -> config.isOfferable || isSupporterAt(now) }

    // ── The contextual banner's server knobs ─────────────────────────────
    //
    // Served as flat `home.promo.support_money.*` keys and, until this was
    // wired, ignored by the client: the operator could switch the banner off,
    // or move its thresholds, and nothing on the device changed. A knob that
    // does nothing is worse than no knob, because it is trusted.
    //
    // Separate from the card's own `enabled` on purpose — that governs whether
    // support exists at all (the profile card included); this governs only the
    // unprompted ask, so the permanent surface can stay while the interruption
    // is switched off.

    /** May the banner be raised at all? Defaults to the card's own switch. */
    val bannerEnabled: Boolean
        get() = strings["home.promo.support_money.show"]?.equals("true", ignoreCase = true) ?: config.enabled

    /** Boards the user must have before the banner is allowed. */
    val minBoards: Int get() = strings["home.promo.support_money.min_boards"]?.toIntOrNull() ?: 1

    /** Distinct days the app must have been opened before the banner is allowed. */
    val minDays: Int get() = strings["home.promo.support_money.min_days"]?.toIntOrNull() ?: 1

    // ── The ask on reaching the home screen ──────────────────────────────
    //
    // Off unless the server says so for THIS platform. The backend serves
    // `true` to Android only, so a later iOS build that compiles this code does
    // not start asking until the operator adds iOS to the list.

    /** Raise the banner on reaching home, not only after adding a board? */
    val askOnOpen: Boolean
        get() = strings["home.promo.support_money.ask_on_open"]?.equals("true", ignoreCase = true) == true

    /** Separate days of use before the first on-open ask. */
    val askMinDays: Int get() = strings["home.promo.support_money.ask_min_days"]?.toIntOrNull() ?: 7

    /** Least days between two asks, whatever the answer was. */
    val askEveryDays: Int get() = strings["home.promo.support_money.ask_every_days"]?.toIntOrNull() ?: 14

    /** The running-costs line, or null when the server has not switched it on. */
    val progress: SupportProgress? get() = SupportProgress.from(strings)
}

/** Which moment raised the banner. Logged with the ask and with its dismissal. */
internal object AskTrigger {
    const val BOARD_ADDED = "board_added"
    const val ON_OPEN = "on_open"
}

/** Where the amounts sheet was opened from. Logged with `support.sheet_opened`. */
object SheetSource {
    const val BANNER = "banner"
    const val PROFILE = "profile"
    const val WHATS_NEW = "whats_new"
}

/**
 * Should the banner be raised now, and for which moment? Null = no.
 *
 * The whole decision, pure, so it is tested as the rule the app runs rather
 * than as a copy of it. [boardMoment] is the board count after a board was
 * just added; [homeMoment] the board count on reaching the home screen;
 * either may be null when that moment is not live.
 *
 * [reviewAskedMs] is when the store rating was last asked for. The owner's
 * rule is one ask per day, support or rating, so a rating asked today holds
 * the support ask until tomorrow (see `ReviewPrompter`).
 */
internal fun SupportUiState.askTriggerAt(
    nowMs: Long,
    boardMoment: Int?,
    homeMoment: Int?,
    reviewAskedMs: Long = 0L,
): String? {
    // A device UI test run: no ask over a test (see UiTestMode).
    if (com.stationly.app.testing.UiTestMode.quietPrompts) return null
    if (!config.isOfferable) return null
    if (!bannerEnabled) return null
    // Never ask an existing supporter, and never ask before we KNOW whether
    // they are one. `server == null` is "not asked yet", not "no": raising the
    // banner on it means the one person who has already paid is the one most
    // likely to be interrupted, because a cold launch reaches the home screen
    // before the profile request comes back. The caller holds the moment until
    // the server has answered (see `evaluateBanner`).
    if (isSupporterAt(nowMs)) return null
    if (!local.mayAskAgain(nowMs)) return null
    if (bannerVisible || sheetVisible || thanksAmountMinor != null) return null
    if (sameLondonDay(reviewAskedMs, nowMs)) return null

    // A board just added wins: it is the original trigger and its thresholds
    // are the lower ones.
    return when {
        boardMoment != null &&
            boardMoment >= minBoards &&
            local.activeDays >= minDays -> AskTrigger.BOARD_ADDED
        homeMoment != null &&
            askOnOpen &&
            homeMoment >= 1 &&
            local.activeDays >= askMinDays &&
            local.askedLongEnoughAgo(nowMs, askEveryDays) -> AskTrigger.ON_OPEN
        else -> null
    }
}

internal fun nowMs(): Long = Clock.System.now().toEpochMilliseconds()

/**
 * After a failed profile fetch, try again after these gaps, then wait for the
 * next screen entry. Short first (a launch-time blip), long last (a rate limit
 * clears in minutes, not seconds). Four tries in about three minutes: well
 * inside what the `/user` endpoints allow, and the remembered answer holds a supporter's
 * badge meanwhile.
 */
internal val RETRY_DELAYS_MS = longArrayOf(5_000L, 20_000L, 60_000L, 120_000L)

/** Ordinary screen entries refetch at most this often. An account CHANGE ignores it. */
private val fetchMinIntervalMs: Long
    get() = BoardPolicyStore.current.supportFetchIntervalMs

/** How long to wait for the auth bridge to publish a uid before deciding nobody is signed in. */
private const val UID_WAIT_TIMEOUT_MS = 3_000L
private const val UID_POLL_STEP_MS = 150L

class SupportViewModel(
    private val uidProvider: () -> String?,
) : ViewModel() {

    private val _uiState = MutableStateFlow(SupportUiState())
    val uiState: StateFlow<SupportUiState> = _uiState.asStateFlow()

    /**
     * A board was added but the banner has not been decided yet.
     *
     * The moment is raised by NAVIGATION and the card arrives from the NETWORK,
     * and on a cold launch the first can beat the second. Dropping the moment
     * because the config had not landed yet meant the banner never appeared on
     * the run where the user did the very thing it waits for — and the next run
     * would not raise it again. Held here instead, and re-evaluated the instant
     * the config arrives.
     *
     * Not part of [SupportUiState]: nothing renders it, and putting it there
     * would recompose every collector twice per board.
     */
    private var pendingBoardCount: Int? = null

    /**
     * The home screen was reached with this many boards, and the on-open ask
     * has not been judged for that visit yet. Held for the same reason as
     * [pendingBoardCount]: the config and the account can both still be loading.
     */
    private var pendingHomeBoardCount: Int? = null

    /** What raised the banner now on screen, for the dismissal's log row. */
    private var bannerTrigger: String = AskTrigger.BOARD_ADDED

    /** The account the state currently describes. Null until auth restores. */
    private var boundUid: String? = null

    /** When the profile was last fetched, so ordinary screen entries do not spam it. */
    private var lastFetchMs = 0L

    /** The pending retry after a failed fetch; replaced by any newer attempt. */
    private var retryJob: Job? = null

    /** Serialises [syncAccount]; see the note inside it for what races without this. */
    private val syncMutex = Mutex()

    init {
        syncAccount()
        // Loads when the rating was last asked for, so the one-ask-a-day rule
        // holds across launches. Local disk, done long before the profile
        // request that `evaluateBanner` also waits for comes back.
        viewModelScope.launch { ReviewPrompter.warmUp() }
        // The store answers from platform code, after payTier has returned.
        viewModelScope.launch {
            StoreNotices.notice.collect { notice ->
                _uiState.value = _uiState.value.copy(storeNotice = notice)
            }
        }
    }

    /**
     * Make sure the state describes whoever is signed in RIGHT NOW, and that the
     * server's answer is not stale.
     *
     * ## The four ways this used to be wrong
     * All four produced the same symptom, which is why they hid behind each
     * other: a Supporter badge that appeared for people who had never given
     * anything and could not be made to go away.
     *
     * 1. **A successful "no contributions" was indistinguishable from a failed
     *    request.** The fetch read `getUserProfile(uid).supportMoney` and bailed
     *    on null. But the backend OMITS that field entirely for an account that
     *    has never contributed, so deleting the rows in Firestore returned a
     *    perfectly good response that the client threw away, leaving the old
     *    `true` in place. Once set, the badge could never be cleared by the
     *    server. That is the main one.
     * 2. **The fetch happened once, at construction, and raced auth restore.**
     *    `uidProvider()` is backed by the Swift auth bridge, which publishes the
     *    uid slightly after launch. A null read returned early and nothing ever
     *    asked again, so on a cold start the server's answer was often never
     *    fetched at all and the device's optimistic window was the only thing
     *    deciding.
     * 3. **Nothing reacted to the account changing.** This view model lives at
     *    the app root and survives sign-out, so `server` kept the previous
     *    account's answer across a sign-out, a sign-in, and a sign-in as somebody
     *    else entirely.
     * 4. **The device record was not scoped to an account** — see
     *    [SupportStore.bindAccount].
     *
     * @param force skip the debounce, for moments where something is KNOWN to
     *   have changed rather than merely suspected, such as a checkout return.
     */
    fun syncAccount(force: Boolean = false) = syncAccountNow(force)

    /**
     * Failed fetches in a row for [boundUid], counted across screen entries and
     * retries alike, so the backoff keeps climbing under a lasting failure (a
     * 429) instead of restarting at 5 s on every Home or Profile entry (PR #115
     * review). Reset by a success and by an account change.
     */
    private var failures = 0

    /**
     * Try a failed fetch again, on a backoff: [RETRY_DELAYS_MS] by [failures].
     * Past the last step a retry's own failure stops the chain, but a failed
     * screen entry still gets one retry at the longest step (review). Only for
     * the account it failed for.
     */
    private fun scheduleRetry(uid: String, fromRetry: Boolean) {
        val delayMs = RETRY_DELAYS_MS.getOrNull(failures)
            ?: if (fromRetry) return else RETRY_DELAYS_MS.last()
        failures++
        retryJob?.cancel()
        retryJob = viewModelScope.launch {
            delay(delayMs)
            if (boundUid == uid) syncAccountNow(force = true, fromRetry = true)
        }
    }

    private fun syncAccountNow(force: Boolean, fromRetry: Boolean = false) {
        viewModelScope.launch {
            // Serialised, and this is not belt-and-braces. Home and Profile each
            // call `onHomeConfig` from their own `LaunchedEffect`, so two of
            // these run within milliseconds of each other on any navigation
            // between them. Unserialised, both suspend inside `awaitUid`, both
            // then read `boundUid`, both decide the account changed, and both
            // rebind and refetch — and the debounce cannot stop them, because it
            // is read and stamped either side of a suspension point. The exact
            // shape `UserSyncBridge.reconcileOnForeground` documents for the
            // same reason.
            syncMutex.withLock {
                val uid = resolveUid()

                if (uid != boundUid) {
                    // A retry belongs to the account it was scheduled for.
                    retryJob?.cancel()
                    retryJob = null
                    failures = 0
                    boundUid = uid
                    // ONE emission for the whole rebind. It used to be two, and
                    // every collector recomposed twice per account change for a
                    // state nobody was ever meant to see in between.
                    //
                    // `server = null` in the SAME emission that rebinds is what
                    // stops a badge belonging to the previous account surviving
                    // a single frame into the next one.
                    val bound = SupportStore.bindAccount(uid)
                    val local = if (uid != null) {
                        // The active-day count belongs to the ACCOUNT, and this
                        // is the first moment we know which one that is. Not
                        // counted for a signed-out session: `min_days` measures
                        // whether Stationly became routine for a PERSON.
                        SupportStore.recordActiveDay(nowMs())
                    } else {
                        bound
                    }
                    _uiState.value = _uiState.value.copy(server = null, local = local)
                } else if (!force && nowMs() - lastFetchMs < fetchMinIntervalMs) {
                    return@withLock
                }

                if (uid == null) return@withLock
                // Stamped BEFORE the request, on purpose. A failing backend must
                // not turn every screen entry into another attempt; one a minute
                // is the right rate for a cosmetic badge either way.
                lastFetchMs = nowMs()

                // The distinction the old code lost, and the bug that made a
                // badge impossible to clear. A failed REQUEST leaves the previous
                // answer alone, because a timeout is not evidence about anybody's
                // contributions. A successful request carrying no `supportMoney`
                // IS evidence: the backend omits that field entirely for an
                // account with no contributions, so the empty view is the
                // server's way of saying "none", and it must be recorded as one.
                val profile = runCatching { NetworkModule.sduiApi.getUserProfile(uid) }.getOrNull()
                if (profile == null) {
                    // Not left until the next screen entry a minute or more
                    // away: the badge of a supporter rides on this answer (the
                    // remembered one covers the gap, see isSupporterAt).
                    scheduleRetry(uid, fromRetry)
                    return@withLock
                }
                retryJob?.cancel()
                retryJob = null
                failures = 0
                val view = profile.supportMoney ?: SupportMoneyView()
                // Remember it for the next failed request. A "no" is
                // remembered too (as 0), so a lapsed badge cannot come back.
                val remembered = SupportStore.recordServerAnswer(
                    if (view.isActiveSupporter) view.activeUntilMs else 0L,
                )
                if (view != _uiState.value.server || remembered != _uiState.value.local) {
                    _uiState.value = _uiState.value.copy(server = view, local = remembered)
                }
                // A board added before the answer landed is still waiting to be
                // judged. `evaluateBanner` now holds the moment until the server
                // has spoken, so this is the callback that releases it — the
                // same role `onHomeConfig` plays for the card.
                evaluateBanner()
            }
        }
    }

    /**
     * The uid, waiting for auth to restore only when it might still be coming.
     *
     * The wait exists because the Swift auth bridge publishes the uid a moment
     * after launch, and a single read at construction loses that race. It must
     * NOT be paid every time: `syncAccount` runs on every entry to Home and
     * Profile, and an unconditional poll would spend three seconds of a held
     * mutex on each one for a signed-out user, serialising every later call
     * behind it.
     *
     * So it only waits while the answer could still change: before anything has
     * ever been bound. Once an account is known, a null read means they signed
     * out, which is immediate and true.
     */
    private suspend fun resolveUid(): String? {
        currentUid()?.let { return it }
        if (boundUid != null) return null
        var waited = 0L
        while (waited < UID_WAIT_TIMEOUT_MS) {
            delay(UID_POLL_STEP_MS)
            waited += UID_POLL_STEP_MS
            currentUid()?.let { return it }
        }
        return null
    }

    private fun currentUid(): String? = uidProvider()?.takeIf { it.isNotBlank() }

    /**
     * Feed the card in from whichever screen fetched home-config first.
     *
     * Both the home screen and Profile fetch that map independently, so this is
     * called from both and has to be idempotent. Re-parsing an identical payload
     * would churn the state flow and, through it, recompose every collector — so
     * an unchanged config is dropped rather than re-applied.
     */
    fun onHomeConfig(homeConfig: Map<String, String>) {
        // Every entry to Home or Profile lands here, which makes it the cheapest
        // seam in the app for "has anything about this account changed". The
        // debounce inside holds that to one profile read a minute; an account
        // CHANGE ignores the debounce and applies immediately.
        syncAccount()
        if (homeConfig.isEmpty()) return
        val parsed = SupportMoneyConfigDefaults.parse(homeConfig)
        // Support is live for this platform: pick up any purchase that was paid
        // for but never got credited. Here because this is the first point the
        // app knows payments are on at all, and before the unchanged check so a
        // later entry can retry one the server could not answer.
        if (parsed.isOfferable) resumeNativePurchases()
        if (parsed == _uiState.value.config && homeConfig == _uiState.value.strings) return
        _uiState.value = _uiState.value.copy(config = parsed, strings = homeConfig)
        // A board added before the card landed is still waiting to be judged.
        evaluateBanner()
    }

    // ── The banner ────────────────────────────────────────────────────────

    /**
     * A board was just added and the user is landing on the home screen.
     *
     * @param boardCount how many boards they now have, which the server's
     *   `min_boards` threshold is measured against.
     */
    fun onBoardAdded(boardCount: Int) {
        pendingBoardCount = boardCount
        evaluateBanner()
    }

    /**
     * The home screen is showing, with [boardCount] boards.
     *
     * Called on every entry to home, which is safe because the ask it may raise
     * is spaced by `ask_every_days` from the last ask of any kind. Also counts
     * today as a day of use: [syncAccount] only counts one on an account
     * change, and an Android process can live for days, so without this a
     * daily commuter would take weeks to reach `ask_min_days`.
     */
    fun onHomeShown(boardCount: Int) {
        viewModelScope.launch {
            if (boundUid != null) {
                val local = SupportStore.recordActiveDay(nowMs())
                if (local != _uiState.value.local) _uiState.value = _uiState.value.copy(local = local)
            }
            pendingHomeBoardCount = boardCount
            evaluateBanner()
        }
    }

    /**
     * The single place that decides whether the banner may be raised.
     *
     * Called from both directions — a board arriving, and the config arriving —
     * because either can be the last piece. Every reason not to ask is checked
     * here, before any timer starts, so the delay in front of the banner is
     * never spent on one that was never going to show.
     *
     * Three outcomes, and the difference between the last two matters: SHOW,
     * NOT YET (the config has not arrived, so keep waiting), and NO (a settled
     * answer, so forget the moment rather than re-asking on the next config
     * emission).
     */
    private fun evaluateBanner() {
        if (pendingBoardCount == null && pendingHomeBoardCount == null) return
        val state = _uiState.value

        // NOT YET — two things can still be in flight, and neither is an
        // answer. No card means we cannot know whether asking is even enabled;
        // no server response means we cannot know whether this person has
        // already paid. Keep the moment in both cases; `onHomeConfig` and
        // `syncAccount` each call back when their half arrives.
        if (state.strings.isEmpty()) return
        if (!state.serverAnswered) return

        // NO — settled answers. Clear the moments so a later config emission
        // does not re-litigate a decision already made.
        val boardMoment = pendingBoardCount
        val homeMoment = pendingHomeBoardCount
        pendingBoardCount = null
        pendingHomeBoardCount = null
        val now = nowMs()
        val trigger = state.askTriggerAt(now, boardMoment, homeMoment, ReviewPrompter.lastRequestedMs) ?: return

        bannerTrigger = trigger
        _uiState.value = state.copy(bannerVisible = true)
        ActivityLog.record(ActivityEvents.SUPPORT_ASKED, "trigger", trigger)
        viewModelScope.launch {
            val local = SupportStore.recordAsked(now)
            _uiState.update { it.copy(local = local) }
        }
    }


    /**
     * "Maybe later", and now the only way the banner ever leaves.
     *
     * Quiet for [SupportStore.SKIP_DAYS] days. Note what is NOT here: no
     * counter, no escalation, no second chance later in the same session. The
     * user answered the question.
     *
     * There used to be a second, silent exit: the banner timed out after nine
     * seconds and that was deliberately NOT treated as a decline, on the
     * grounds that someone who looked away had not said no. That reasoning was
     * sound and the shape it defended was not, because in practice the timeout
     * fired on people who were still reading. The banner waits now, so every
     * exit is a real answer and every real answer is worth the full window.
     */
    fun onBannerDismissed() {
        _uiState.value = _uiState.value.copy(bannerVisible = false)
        ActivityLog.record(ActivityEvents.SUPPORT_ASK_DISMISSED, "trigger", bannerTrigger)
        viewModelScope.launch {
            val local = SupportStore.recordSkip(nowMs())
            _uiState.update { it.copy(local = local) }
        }
    }

    // ── The sheet ─────────────────────────────────────────────────────────

    /** @param from where it was opened from, one of [SheetSource]; logged. */
    fun openSheet(from: String = SheetSource.PROFILE) {
        StoreNotices.clear()
        performHaptic(HapticType.TAP)
        val state = _uiState.value
        if (!state.sheetVisible) {
            ActivityLog.record(
                ActivityEvents.SUPPORT_SHEET_OPENED,
                mapOf("from" to from, "progress" to (state.progress != null).toString()),
            )
        }
        _uiState.value = state.copy(sheetVisible = true, bannerVisible = false)
    }

    fun closeSheet() {
        StoreNotices.clear()
        if (_uiState.value.sheetVisible) ActivityLog.record(ActivityEvents.SUPPORT_SHEET_CLOSED)
        _uiState.value = _uiState.value.copy(sheetVisible = false)
    }

    /**
     * Open checkout for one tier.
     *
     * Returns whether anything opened, so the sheet can stay put and say
     * something rather than closing on a tap that did nothing. The two ways this
     * fails are both real: an operator who has not wired that tier's link yet
     * (fall back to the custom-amount link), and a signed-out user (nothing to
     * attribute the payment to, so we refuse rather than take money we cannot
     * credit).
     */
    fun payTier(tier: SupportTier?): Boolean {
        // A new attempt: whatever the store said about the last one is over.
        StoreNotices.clear()
        val productId = tier?.let(::nativeProductId).orEmpty()
        if (tier != null && productId.isNotBlank()) {
            val started = startNativePurchase(productId, tier.amountMinor, tier.id)
            ActivityLog.record(
                ActivityEvents.SUPPORT_TIER_TAPPED,
                mapOf("tier" to tier.id, "started" to started.toString()),
            )
            if (started) {
                performHaptic(HapticType.TAP)
                return true
            }
        }
        // Falls through to a web checkout. The backend sends the store apps no
        // Stripe link at all, so on iOS and Android this ends in `return false`
        // (the sheet says it could not open) rather than in a browser.
        val cfg = _uiState.value.config
        val template = tier?.checkoutUrl?.takeIf { it.isNotBlank() } ?: cfg.cta.urlOneoff
        val url = checkoutUrlFor(template, uidProvider())
        ActivityLog.record(
            ActivityEvents.SUPPORT_TIER_TAPPED,
            mapOf("tier" to (tier?.id ?: "custom"), "started" to (url != null).toString(), "route" to "web"),
        )
        if (url == null) return false
        performHaptic(HapticType.TAP)
        openCheckout(url)
        // The sheet is left OPEN behind Safari on purpose. If the user swipes
        // the payment sheet away without paying, they land back on the tiers
        // they were choosing from, not on a home screen that has forgotten what
        // they were doing.
        return true
    }

    // ── The return ────────────────────────────────────────────────────────

    /**
     * A checkout came back. Record it, then celebrate.
     *
     * Recorded FIRST, and only then shown: the write is what makes the badge
     * survive the user backgrounding the app mid-animation, and what stops the
     * same deep link — which iOS can deliver more than once — from being counted
     * as two contributions.
     */
    fun onCheckoutReturned(thanks: SupportReturn.Thanks) {
        viewModelScope.launch {
            val before = SupportStore.load().contributions.size
            val local = SupportStore.recordContribution(
                amountMinor = thanks.amountMinor,
                sessionId = thanks.sessionId,
                nowMs = nowMs(),
            )
            _uiState.value = _uiState.value.copy(
                local = local,
                sheetVisible = false,
                bannerVisible = false,
                thanksAmountMinor = thanks.amountMinor,
            )
            // Once per payment: iOS has delivered one payment as seven deep
            // links, and only the first adds an entry.
            if (local.contributions.size > before) {
                // They may now be asked for a rating, on a LATER day.
                ReviewPrompter.onSupported(nowMs())
                ActivityLog.record(
                    ActivityEvents.SUPPORT_THANKS_SHOWN,
                    if (thanks.tierId.isNotBlank()) mapOf("tier" to thanks.tierId) else emptyMap(),
                )
            }
            // The celebration haptics are NOT fired here. They belong to the
            // overlay, which owns the confetti clock: a buzz that lands before
            // the first piece is drawn reads as a notification, and the point of
            // the thing is that it lands WITH the burst. See
            // `SupportThanksOverlay`.
            //
            // Ask the server to confirm what the device has just assumed. It
            // will usually lose the race with its own webhook and answer "not a
            // supporter", which costs nothing — the optimistic window is
            // covering the badge either way, and the next refresh wins. What it
            // buys is the case where the webhook was ALREADY processed while the
            // browser was still redirecting, which is common enough on a fast
            // connection to be worth one request.
            syncAccount(force = true)
        }
    }

    /** The thank-you has been seen. It plays once, and never again. */
    fun onThanksDismissed() {
        _uiState.value = _uiState.value.copy(thanksAmountMinor = null)
        viewModelScope.launch {
            val local = SupportStore.clearPendingThanks()
            _uiState.update { it.copy(local = local) }
        }
    }
}

/**
 * The one [SupportViewModel], reachable from any screen.
 *
 * Provided at the app root. A `viewModel {}` call inside Profile and another
 * inside the home screen would produce two instances with two copies of the
 * local state, and the first thing to break would be the quietest: the profile
 * card would keep offering to open a sheet the home screen had already decided
 * not to show.
 *
 * Null default rather than a throwing one — a preview or a test that renders a
 * screen without the root provider should render it without support surfaces,
 * not crash.
 */
val LocalSupport = androidx.compose.runtime.compositionLocalOf<SupportViewModel?> { null }
