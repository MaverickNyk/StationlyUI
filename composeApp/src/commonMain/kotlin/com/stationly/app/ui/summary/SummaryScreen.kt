@file:OptIn(
    ExperimentalMaterial3Api::class,
    // BringIntoViewRequester, for scrolling a station into view when its widget
    // is tapped. Same API LoginScreen already uses to lift a field above the
    // keyboard.
    androidx.compose.foundation.ExperimentalFoundationApi::class,
)
package com.stationly.app.ui.summary

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.EaseInCubic
import androidx.compose.animation.core.EaseOutCubic
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.border
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.stationly.app.testing.TestTags
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.stationly.app.ui.common.AnnouncementBanner
import com.stationly.app.ui.common.AppBusy
import com.stationly.app.ui.common.NotificationPermissionEffect
import com.stationly.app.ui.common.OfflineBanner
import com.stationly.app.ui.whatsnew.WhatsNew
import com.stationly.app.ui.review.OtherAsks
import kotlinx.coroutines.flow.first
import com.stationly.app.ui.review.ReviewPrompter
import com.stationly.app.ui.review.boardIsHealthy
import com.stationly.app.ui.support.SheetSource
import com.stationly.app.ui.support.LocalSupport
import com.stationly.app.ui.support.SupportBanner
import com.stationly.app.ui.support.SupportMoment
import com.stationly.app.ui.support.SupporterAvatarBadge
import com.stationly.app.ui.support.formatMoney
import com.stationly.app.ui.summary.components.BoardSection
import com.stationly.app.ui.summary.components.StationBoard
import com.stationly.app.ui.summary.components.EmptyStationsState
import com.stationly.app.ui.summary.components.StationExploreSection
import com.stationly.app.ui.summary.components.StationLimitSheet
import com.stationly.app.ui.theme.DisplayFamily
import com.stationly.core.config.BoardQuota
import com.stationly.core.util.MultiLineBoardProcessor
import com.stationly.app.ui.theme.TflAmber
import com.stationly.app.ui.util.RailNetwork
import com.stationly.app.ui.util.rememberMinuteTick
import com.stationly.core.model.PredictionDisplay
import com.stationly.core.model.RailMode
import com.stationly.core.model.StationMessage
import com.stationly.core.util.RailBoard
import com.stationly.core.util.RailOperators
import com.stationly.core.model.user.BoardConfig
import com.stationly.core.model.user.HomeLayout
import com.stationly.core.repository.UserSettings
import com.stationly.app.platform.HapticType
import com.stationly.app.platform.performHaptic
import com.stationly.core.model.UserSelection
import com.stationly.core.platform.Platform
import kotlin.math.floor
import com.stationly.app.ui.common.hapticClick

@Composable
fun SummaryScreen(
    onNavigateToSelection: () -> Unit,
    /** The National Rail banner's "Add a train station": the picker, opened on National Rail. */
    onAddRailStation: () -> Unit = onNavigateToSelection,
    /** The banner's nearby station: the picker opened on National Rail at that station's next step. */
    onAddRailStationAt: (com.stationly.core.model.sdui.SduiDropdownOption) -> Unit = { onAddRailStation() },
    /**
     * Open one station's settings screen — (grouping id, mode, name).
     *
     * The three values the settings screen cannot derive on its own: the
     * grouping id keys the preferences and the boards, and the mode and name are
     * what it puts at the top before its own data loads.
     */
    onOpenStationSettings: (String, String, String) -> Unit = { _, _, _ -> },
    onNavigateToProfile: () -> Unit,
    /** Home-wide settings (theme, boards, screensaver) — the gear in the top bar. */
    onOpenHomeSettings: () -> Unit = {},
    viewModel: SummaryViewModel = viewModel { SummaryViewModel() }
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val selections by viewModel.selections.collectAsStateWithLifecycle()
    val predictions by viewModel.predictions.collectAsStateWithLifecycle()
    val lineStatuses by viewModel.lineStatuses.collectAsStateWithLifecycle()
    val stationNotices by viewModel.stationNotices.collectAsStateWithLifecycle()
    val failedLineStatusKeys by viewModel.failedLineStatusKeys.collectAsStateWithLifecycle()
    val stationUpdates by viewModel.stationUpdates.collectAsStateWithLifecycle()
    val stationMessages by viewModel.stationMessages.collectAsStateWithLifecycle()
    val railCoverage by viewModel.railCoverage.collectAsStateWithLifecycle()
    val announcement by viewModel.announcement.collectAsStateWithLifecycle()
    val homeConfig by viewModel.homeConfig.collectAsStateWithLifecycle()
    val showNotificationDeniedBanner by viewModel.showNotificationDeniedBanner.collectAsStateWithLifecycle()
    val pendingExpansion by BoardExpansion.pending.collectAsStateWithLifecycle()
    val boardConfigs by viewModel.boardConfigs.collectAsStateWithLifecycle()
    // Tells "the user has no preferences" apart from "we have not read them
    // yet" — the two are the same empty map, and they must not render the same.
    val prefsLoaded by viewModel.prefsLoaded.collectAsStateWithLifecycle()
    val homeLayout by viewModel.homeLayout.collectAsStateWithLifecycle()

    // Arrived. Whatever covered the journey here — today only the station
    // delete — comes down on this screen's FIRST FRAME rather than after a
    // guessed duration, so a slow teardown stays covered instead of tearing.
    //
    // Keyed on entry, which is the whole contract: every path that raises
    // [AppBusy] ends on this screen, so the one screen that clears it is the one
    // screen they all reach, and it cannot be left standing.
    LaunchedEffect(Unit) { AppBusy.clear() }

    // First authenticated screen — the one place Android asks too. Re-check the
    // denied banner on the user's answer so a denial surfaces it immediately
    // rather than only after the next foreground.
    NotificationPermissionEffect(onDecision = { viewModel.checkNotificationDeniedBanner() })

    // Reload selections from SQLite whenever this screen resumes (app foreground
    // or returning from Profile). Mirrors Android's ON_RESUME hook: handles a
    // station deleted elsewhere while the in-memory cache was stale, and pulls
    // any board rows an FCM push wrote to SQLite while we were backgrounded —
    // so the in-app board is fresh the instant the user comes back.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.reloadSelectionsFromDb()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // ── The National Rail banner (owner, 2026-12-21 and 2026-12-26) ──
    //
    // The one exception to "nothing advertises a feature": on top for everyone
    // until the served end date, in one of five quiet looks. Decided here, above
    // the top bar, because the caption look stands in the top bar and the others
    // above the boards, and both must agree on home's first frame.
    //
    // Whether it shows on this visit, and in which look, is settled the first
    // time it is due, and kept for the visit. Yes on home's first frame. What it
    // needs (the served settings and flags, its memory) can land a moment after
    // that frame: the settings are read from the phone after home opens, and the
    // iPhone starts closer to its first frame than Android, so a strict
    // first-frame rule kept it off the iPhone on every fresh open (owner,
    // 2026-12-26: "I can't see the banner"). So it may still join, sliding in,
    // within [RAIL_JOIN_MS] of that frame while nobody has touched home; later,
    // it waits for the next visit, so a board never moves under a reader (UX
    // review, round 2). An admin announcement already showing keeps it out for
    // the visit (except the caption, which takes no room).
    val railPlacedAt = remember { longArrayOf(0L) }
    val railTouched = remember { booleanArrayOf(false) }
    val railFlags by com.stationly.core.config.FeatureFlags.on.collectAsStateWithLifecycle()
    val railBanner = remember(homeConfig) { com.stationly.core.util.RailBanner(homeConfig) }
    var railHiddenAt by remember { mutableStateOf<Long?>(null) }
    var railCloses by remember { mutableStateOf<Int?>(null) }
    // The campaign only once a config has loaded: before that it is the
    // built-in "1", and switching to it would wipe a newer campaign's memory.
    val railMemory by com.stationly.app.ui.common.rememberRailBannerMemory(railBanner.campaign.takeIf { homeConfig.isNotEmpty() })
    val railStill = com.stationly.app.platform.rememberReduceMotion() ||
        com.stationly.app.ui.util.LocalStillFrame.current
    val railScope = rememberCoroutineScope()
    val railRailRows = remember(selections) { selections.filter { com.stationly.core.model.RailMode.isRail(it.mode, it.line) } }
    val hasRailStation = railRailRows.isNotEmpty()
    val railNowMs = kotlinx.datetime.Clock.System.now().toEpochMilliseconds()
    val showRailBanner = selections.isNotEmpty() && (railMemory?.let { memory ->
        railBanner.shows(
            com.stationly.core.util.RailBanner.Place.HOME,
            railNowMs,
            hiddenAtMs = railHiddenAt ?: memory.hiddenAtMs,
            railOn = com.stationly.core.config.FeatureFlags.NATIONAL_RAIL in railFlags &&
                com.stationly.core.config.FeatureFlags.RAIL_BANNER in railFlags,
            firstSeenMs = memory.firstSeenMs,
            hasRailStation = hasRailStation,
            bucket = memory.bucket,
            closes = railCloses ?: memory.closes,
        )
    } ?: false)
    // The look this phone is due ("arm": a served split, then a quieter look a
    // week in or after a close), and what home can draw of it on this visit.
    val railArm = railMemory?.let { m -> railBanner.chosenLook(m.armBucket, m.firstSeenMs, railCloses ?: m.closes, railNowMs) }
    val railLocation = remember { com.stationly.app.ui.selection.platformLocationProvider() }
    val railSaved = remember(railRailRows) { railRailRows.map { it.station }.toSet() }
    // "National Rail at Paddington": a saved TfL board at a National Rail station
    // not saved yet, paired on the phone from the station list (no location needed).
    val railPlaces by com.stationly.app.ui.common.RailNearby.places.collectAsStateWithLifecycle()
    val railTflBoards = remember(selections, boardConfigs) {
        // In home's own order (each board's position), so the first card and the
        // caption name the board drawn first.
        val order = UserSettings.ordered(selections.map { it.groupingId }.distinct()).withIndex().associate { (i, id) -> id to i }
        selections.filterNot { com.stationly.core.model.RailMode.isRail(it.mode, it.line) }
            .distinctBy { it.groupingId }
            .sortedBy { order[it.groupingId] ?: Int.MAX_VALUE }
            .map { b ->
                com.stationly.core.util.RailNearbyPlaces.Saved(
                    ids = listOf(b.groupingId, b.station, b.parentStationId).filter { it.isNotBlank() }.distinct(),
                    name = b.stationName,
                    key = b.groupingId,
                )
            }
    }
    // Decided once the phone's list has been read (milliseconds after start), so a
    // visit is not settled as "near you" a moment before its board's pair is known.
    val railPlacesRead by com.stationly.app.ui.common.RailNearby.placesRead.collectAsStateWithLifecycle()
    val railPairKnown = railPlacesRead || railPlaces != null || railTflBoards.isEmpty() ||
        com.stationly.core.util.RailBanner.Personal.TWIN !in railBanner.personal
    // One per saved board at (or within 500 m of) a National Rail station, in home's order.
    val railTwins = remember(railPlaces, railTflBoards, railSaved) {
        railPlaces?.let { com.stationly.core.util.RailNearbyPlaces.twinsOf(it, railTflBoards, railSaved) }.orEmpty()
    }
    val railTwin = railTwins.firstOrNull()
    // Stations near the phone as last found on it, only while location is still allowed.
    var railNearby by remember {
        mutableStateOf(
            if (railLocation.allowedWithoutAsking()) {
                com.stationly.core.util.RailNearbyPlaces.usable(com.stationly.app.ui.common.RailNearby.cached, railSaved, railNowMs)
            } else emptyList()
        )
    }
    val railRoom = com.stationly.core.util.RailBanner.Room(
        carousel = homeLayout == HomeLayout.CAROUSEL && selections.map { it.groupingId }.distinct().size > 1,
        nearbyStations = railNearby.size,
        fontScale = LocalDensity.current.fontScale,
    )
    val railLater = railMemory?.let { m -> railBanner.dueLater(m.firstSeenMs, railCloses ?: m.closes, railNowMs) } == true
    val railPersonalNow = railArm?.let { arm -> railBanner.personalFor(arm, railTwin, railRoom, railLater) }
    val railLookNow = railArm?.takeIf { railPairKnown }?.let { arm ->
        if (railPersonalNow == com.stationly.core.util.RailBanner.Personal.NEARBY) com.stationly.core.util.RailBanner.Look.NEARBY
        else railBanner.drawnLook(arm, railRoom)
    }
    val railVisitLock = remember { mutableStateOf<RailVisit?>(null) }
    val railFirstFrame = railPlacedAt[0] == 0L
    val railJoinable = railFirstFrame || (!railTouched[0] && railNowMs - railPlacedAt[0] in 0..RAIL_JOIN_MS)
    val railVisit = railVisitLock.value ?: RailVisit(
        allowed = railJoinable && (announcement == null || railLookNow == com.stationly.core.util.RailBanner.Look.CAPTION),
        look = railLookNow ?: com.stationly.core.util.RailBanner.DEFAULT_LOOK,
        arm = railArm ?: com.stationly.core.util.RailBanner.DEFAULT_LOOK,
        late = !railFirstFrame,
        personal = railPersonalNow,
        twin = railTwin.takeIf { railPersonalNow == com.stationly.core.util.RailBanner.Personal.TWIN },
        twins = railTwins.takeIf { railPersonalNow == com.stationly.core.util.RailBanner.Personal.TWIN }.orEmpty(),
    )
    if (showRailBanner && railLookNow != null && railVisitLock.value == null) {
        androidx.compose.runtime.SideEffect { if (railVisitLock.value == null) railVisitLock.value = railVisit }
    }
    // Closed on this visit: gone until home is next opened, even with a
    // `snooze_days` of 0 ("it comes back on the next visit").
    val railShown = showRailBanner && railLookNow != null && railVisit.allowed && railHiddenAt == null
    // The layout setting can also land after the look was settled: the tucked
    // card needs the list (it sits behind the first board), so a carousel draws
    // the fallback instead.
    val railLook = railVisit.look.let { look ->
        if (look == com.stationly.core.util.RailBanner.Look.TUCKED && railRoom.carousel) railBanner.fallbackLook else look
    }
    val railCaptionLook = railVisit.allowed && railLook == com.stationly.core.util.RailBanner.Look.CAPTION
    // The twin's heading, line and action in every look; the general words otherwise.
    val railWords = remember(railBanner, railVisit.twin) { railVisit.twin?.let { railBanner.forTwin(it) } ?: railBanner }
    val railLastClose = railBanner.isLastClose(railCloses ?: railMemory?.closes ?: 0)
    // Kept with each of its events (see RailBannerMemory.Visit).
    val railVisitProps = com.stationly.app.ui.common.RailBannerMemory.Visit(
        split = railBanner.armLook(railMemory?.armBucket ?: 0).key,
        atLimit = !com.stationly.core.config.BoardQuota.canAddStation(selections.map { it.groupingId }),
        hasRail = hasRailStation,
        personal = railVisit.personal?.key ?: "none",
    )
    // Its first showing on this phone starts `max_days`; a showing is logged once a day per look.
    if (railShown) LaunchedEffect(Unit) {
        com.stationly.app.ui.common.RailBannerMemory.markSeen()
        com.stationly.app.ui.common.RailBannerMemory.logShown(
            com.stationly.core.util.RailBanner.Place.HOME, railBanner.campaign, look = railLook.key, arm = railVisit.arm.key, visit = railVisitProps,
        )
    }
    // The nearby look finds its stations on the phone, never asking for location;
    // what it finds now is drawn in place within the banner's first seconds, or
    // kept for the next visit.
    // Keyed on the look this visit locked, so fresher settings arriving mid-visit
    // do not cancel it; the search itself finishes even if home moves on.
    val railWantsNearby = showRailBanner && (
        railVisit.arm == com.stationly.core.util.RailBanner.Look.NEARBY ||
            (com.stationly.core.util.RailBanner.Personal.NEARBY in railBanner.personal && !railLater &&
                railVisit.arm != com.stationly.core.util.RailBanner.Look.CAPTION)
        )
    // The station list for the twin, fetched without location when the phone has
    // none or an old one; what it finds is used from the next visit (or this
    // one, within its first moments).
    val railWantsPlaces = showRailBanner && com.stationly.core.util.RailBanner.Personal.TWIN in railBanner.personal && railTflBoards.isNotEmpty()
    LaunchedEffect(railWantsPlaces) {
        if (railWantsPlaces) com.stationly.app.ui.common.RailNearby.ensurePlacesDetached(kotlinx.datetime.Clock.System.now().toEpochMilliseconds())
    }
    LaunchedEffect(railWantsNearby) {
        if (!railWantsNearby) return@LaunchedEffect
        val found = com.stationly.app.ui.common.RailNearby.refreshDetached(railLocation, kotlinx.datetime.Clock.System.now().toEpochMilliseconds())
        if (found != null) {
            railNearby = com.stationly.core.util.RailNearbyPlaces.usable(found, railSaved, kotlinx.datetime.Clock.System.now().toEpochMilliseconds())
        }
    }
    // The tucked card open (or folding back): the boards keep the room they had
    // with it tucked, and the page scrolls instead (UX review, 2026-12-26).
    var railFolded by remember { mutableStateOf(true) }
    // A hide under way, by which means; the banner leaves, then this is committed.
    var railClosingHow by remember { mutableStateOf<String?>(null) }
    // The gap under a banner that was home's only one closes with it, in the same
    // movement: the boards are drawn up by it as the banner's space closes, and
    // the hide is committed (the gap gone from the layout, this back to 0) in one
    // frame. It used to close after, in a second ease: stop, then go (UX review,
    // round 2).
    val railLift = remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    val railGapPx = with(LocalDensity.current) { HOME_GAP.toPx() }
    val commitRailHide: (String, Boolean) -> Unit = { how, _ ->
        val at = kotlinx.datetime.Clock.System.now().toEpochMilliseconds()
        val closes = (railCloses ?: railMemory?.closes ?: 0) + 1
        railLift.floatValue = 0f
        railHiddenAt = at
        railCloses = closes
        railClosingHow = null
        railFolded = true
        railScope.launch {
            com.stationly.app.ui.common.RailBannerMemory.recordClose(at, closes, railBanner.campaign, look = railLook.key, arm = railVisit.arm.key, how = how, visit = railVisitProps)
        }
    }
    val railAddFor: (String, com.stationly.core.util.RailBanner.Twin?) -> Unit = { target, cardTwin ->
        val twin = cardTwin?.takeIf { target == "add" }
        com.stationly.app.ui.common.RailBannerMemory.logTapped(
            com.stationly.core.util.RailBanner.Place.HOME, railBanner.campaign, look = railLook.key, arm = railVisit.arm.key,
            target = if (twin != null) "twin" else target,
            visit = railVisitProps,
        )
        if (twin != null) {
            viewModel.onAddBoardClicked {
                onAddRailStationAt(
                    com.stationly.core.model.sdui.SduiDropdownOption(
                        id = twin.railId, label = twin.railName, secondaryLabel = twin.crs,
                        crs = twin.crs.takeIf { it.isNotBlank() },
                    )
                )
            }
        } else viewModel.onAddBoardClicked(onAddRailStation)
    }
    val railAdd: (String) -> Unit = { target -> railAddFor(target, railVisit.twin) }
    // Several cards may be leaving at once (one per board): the hide is recorded once.
    val railHideCommitted = remember { mutableStateOf(false) }

    Scaffold(
        modifier = Modifier.testTag(TestTags.Home.SCREEN),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            SummaryTopBar(
                onNavigateToProfile = onNavigateToProfile,
                onAddStation = { viewModel.onAddBoardClicked(onNavigateToSelection) },
                onOpenHomeSettings = onOpenHomeSettings,
                userInitial = uiState.userInitial,
                photoUrl = uiState.photoUrl,
                railCaptionLook = railCaptionLook,
                railCaption = if (railShown && railCaptionLook) railWords else null,
                railHasStation = hasRailStation,
                railLastClose = railLastClose,
                railStill = railStill,
                onRailAdd = { railAdd("add") },
                onRailHide = { how -> commitRailHide(how, false) },
            )
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
        ) {
            // TOP padding only — the top bar's height, which content genuinely
            // must start below.
            //
            // The BOTTOM inset is deliberately NOT consumed here. Taking it would
            // end the scrolling list ~34dp above the screen edge, leaving a dead
            // band along the bottom that no content can ever occupy: the board
            // gets cut short and the space below it stays permanently empty.
            //
            // Instead the list runs edge-to-edge and carries the inset as
            // `contentPadding` (below), which is the standard scroll-view
            // treatment: rows scroll UNDER the home indicator as you drag, and
            // the last one can still come to rest clear of it.
            //
            // The theme toggle is outside this box entirely so it can pin to the
            // true screen bottom.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = padding.calculateTopPadding())
            ) {

            // NO delete overlay here any more. Deleting a board is done from
            // the station settings screen, which owns the whole interaction —
            // confirmation, progress and dismissal — and stays on screen for
            // it. The card here simply disappears when the selection does.

            // Measured heights of everything on the home screen that ISN'T a
            // board. The board's cap is whatever is left over, so these have to
            // be real measurements: promos are dismissible, and the Network
            // section's height depends on how many disruptions are live. A
            // hardcoded allowance would be wrong on every device and session.
            //
            // Hoisted ABOVE the AnimatedContent below, which is keyed on
            // `selections` — inside it, adding or removing a board would reset
            // both to zero and flash a full-height card for a frame before the
            // next measurement landed.
            var chromePx by remember { mutableStateOf(0) }
            var explorePx by remember { mutableStateOf(0) }
            val bottomInset = WindowInsets.navigationBars.asPaddingValues()
                .calculateBottomPadding()

            AnimatedContent(
                targetState = selections,
                // Was a 500ms crossfade each way. Half a second is a long time to
                // watch a board fade after adding a station, and the two halves
                // overlapped for all of it — the incoming board spent most of its
                // entrance semi-transparent over the outgoing one. The new board
                // now arrives faster than the old one leaves, which is the order
                // that reads as a replacement rather than a dissolve.
                transitionSpec = {
                    fadeIn(tween(220, delayMillis = 60, easing = EaseOutCubic)) togetherWith
                        fadeOut(tween(160, easing = EaseInCubic))
                },
                label = "selections_content"
            ) { currentSelections ->
                if (currentSelections.isEmpty()) {
                    EmptyStationsState(onNavigateToSelection, strings = homeConfig)
                } else {
                    val pullState = rememberPullToRefreshState()
                    val isIos = remember { Platform.getPlatformName() == "iOS" }

                    // iOS only. Light impact the instant the pull crosses the
                    // trigger point — the clearest signal that letting go will
                    // do something, and its absence is most of why a pull feels
                    // "not quite native". Android's haptic stays where it was,
                    // on release inside `refreshAll()`.
                    //
                    // Latched with hysteresis: fires once when the pull passes
                    // the threshold and only re-arms once it has relaxed back
                    // below 0.85, so a finger resting exactly on the boundary
                    // can't machine-gun the taptic engine.
                    if (isIos) {
                        LaunchedEffect(pullState) {
                            var armed = true
                            snapshotFlow { pullState.distanceFraction }.collect { f ->
                                when {
                                    f >= 1f && armed -> {
                                        performHaptic(HapticType.TAP)
                                        armed = false
                                    }
                                    f < 0.85f -> armed = true
                                }
                            }
                        }
                    }

                    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                      val density = LocalDensity.current
                      // Station ids in CARD ORDER: the sequence the user dragged
                      // them into in home settings, then anything added since.
                      //
                      // This one list is the whole ordering feature — the cards
                      // below iterate it, and the height budget counts it. It
                      // replaced a pinned-first sort, which could not express an
                      // order at all once every station's settings screen offered
                      // the pin: four pinned stations are four stations in
                      // insertion order wearing a badge.
                      // Ordered by each board's own `position`, which is why
                      // `boardConfigs` is the only thing this has to watch: a
                      // drag in home settings and a rows-per-platform change
                      // arrive on the same emission.
                      val stationIds = remember(currentSelections, boardConfigs) {
                          UserSettings.ordered(
                              currentSelections.map { it.groupingId }.distinct()
                          )
                      }

                      // The selections behind each card, grouped on the HUB —
                      // one card is one station, and a bus hub's poles must not
                      // become several cards with the same name.
                      //
                      // Hoisted because two things need it and they must agree:
                      // the height budget below counts a collapsed card's legs
                      // from it, and the cards themselves are built from it. It
                      // was grouped twice, which is two chances for the budget to
                      // be reserving space for a different set of stations than
                      // the one being drawn.
                      val selectionsByStation = remember(currentSelections) {
                          currentSelections.groupBy { it.groupingId }
                      }

                      // ── Which stations are open ──
                      //
                      // Only asked in [HomeLayout.LIST]. A carousel gives every
                      // station a page of its own, so there is nothing to
                      // collapse FOR — collapsing one page would just be a page
                      // with a hole in it.
                      //
                      // A SET, because the user can open several by hand and can
                      // mark several to open themselves (`startExpanded`).
                      //
                      // `null` is not the same as an empty set. Empty means the
                      // user closed everything during THIS session, which must
                      // survive; null means they have not touched anything yet,
                      // and resolves to exactly the stations marked
                      // open-by-default.
                      //
                      // Session state, deliberately. What you had open is not a
                      // setting you configured; the setting is `startExpanded`,
                      // and it is the only thing that survives a cold start.
                      var expandedIdsState by rememberSaveable {
                          mutableStateOf<List<String>?>(null)
                      }
                      val expandedIds: Set<String> = when {
                          // No station is open before we know which ones should
                          // be. Nothing renders in this window either (see the
                          // `prefsLoaded` gate around the cards), so this is not
                          // what the user sees — it keeps the height budget and
                          // `primaryStationId`, which ARE computed here, from
                          // being derived from a guess.
                          //
                          // Above the carousel branch because it is the more
                          // fundamental question: `homeLayout` comes from the
                          // same read and is itself a default until it lands.
                          !prefsLoaded -> emptySet()
                          // Every page is open in a carousel.
                          homeLayout == HomeLayout.CAROUSEL -> stationIds.toSet()
                          // ⚠️ NO exception for a single station.
                          //
                          // There used to be one — a lone station was forced
                          // open, on the reasoning that there is nothing to
                          // collapse FOR when no other card is competing for the
                          // room. True about the room, and it made the setting a
                          // lie: the settings screen offered Expanded/Collapsed,
                          // stored the choice, said "Applies when you switch it
                          // to List", and the home screen then ignored it and
                          // drew the card open. The user with one station is
                          // exactly the user most likely to go looking for why.
                          // The chevron is offered here too, for the same reason
                          // — see `collapsible` at the call site.
                          // Whatever the settings say, and NOTHING else. There
                          // used to be an `else` here force-opening the first
                          // station whenever no station was marked, so that the
                          // page "never opens on a list of shut drawers" — but
                          // that overrode a user who had deliberately collapsed
                          // every one of them, using a rule no screen stated and
                          // no setting could switch off. `startExpanded` now
                          // defaults to true, so a fresh install and every newly
                          // added station open by themselves; a page of shut
                          // drawers is now only ever something the user asked
                          // for.
                          //
                          // Read through the defaults, never off the map: rows
                          // equal to the defaults are pruned on write, so a
                          // board with default configuration is ABSENT from it,
                          // and `boardConfigs[it]?.expanded == true` would read
                          // the new default as false for exactly the boards that
                          // have never been configured.
                          expandedIdsState == null ->
                              stationIds.filter {
                                  (boardConfigs[it] ?: BoardConfig()).expanded
                              }.toSet()
                          // A station can be deleted while it is open, leaving an
                          // id that matches no card — which would then be counted
                          // in the height budget.
                          else -> expandedIdsState!!.filter { it in stationIds }.toSet()
                      }

                      // ── Changing "Default view" applies NOW, not next launch ──
                      //
                      // The stored flag is only the DEFAULT; `expandedIdsState`
                      // above is what is actually open, and it outranks the
                      // default on purpose once the user has touched a chevron.
                      // So a change made on the settings screen has to arrive as
                      // an instruction rather than be inferred from the value
                      // moving — see [BoardExpansion], which carries the full
                      // argument and the bug that produced it.
                      //
                      // Applied in every layout, including the carousel. There it
                      // changes nothing on screen (every page is open), but it
                      // leaves the session state correct for the moment the user
                      // switches back to a list.
                      LaunchedEffect(pendingExpansion, prefsLoaded, stationIds) {
                          if (!prefsLoaded || pendingExpansion.isEmpty()) return@LaunchedEffect
                          val applicable = pendingExpansion.filterKeys { it in stationIds }
                          // Nothing to act on yet. Left PENDING rather than
                          // consumed: the station may simply not have loaded, and
                          // dropping the request would lose a choice the user made.
                          if (applicable.isEmpty()) return@LaunchedEffect
                          val base = expandedIdsState?.toSet()
                              ?: stationIds.filter { (boardConfigs[it] ?: BoardConfig()).expanded }.toSet()
                          expandedIdsState = applicable.entries
                              .fold(base) { open, (id, wanted) -> if (wanted) open + id else open - id }
                              .toList()
                          BoardExpansion.consume(applicable.keys)
                      }

                      // The board that gets the room left over. Everything else
                      // open is held to the floor, because dividing the viewport
                      // equally between three boards gives three boards nobody
                      // can read — and the user has already told us which
                      // station matters by pinning it to the top.
                      val primaryStationId = stationIds.firstOrNull { it in expandedIds }

                      // `maxHeight` is measured INSIDE the Scaffold's content
                      // padding, so the bottom safe-area inset is already gone
                      // from it — but the list adds it back as its own bottom
                      // padding, so it does come out of the budget here.
                      //
                      // A carousel shows exactly one card at a time, so it asks
                      // the same question with the counts it actually has: one
                      // open board, nothing collapsed, plus the dots.
                      //
                      // One station is not a carousel. There is nothing to swipe
                      // to, so the page renders as a plain card and must not be
                      // charged for a row of dots it will not draw.
                      val isCarousel = homeLayout == HomeLayout.CAROUSEL && stationIds.size > 1

                      // ── A widget was tapped: go to that station ──
                      //
                      // [BoardFocus] holds the request until somewhere can act on
                      // it, which matters on a COLD START: the URL is delivered
                      // while the boards are still coming out of SQLite, so the
                      // first pass through here has an empty [stationIds] and
                      // must leave the request alone rather than drop it. Keyed
                      // on the station list as well as the request for exactly
                      // that reason — the retry is the list arriving.
                      //
                      // Mirrored into local state before being consumed. The
                      // global has to be cleared promptly (a request left
                      // standing would re-fire on the next recomposition that
                      // changes the list), but the carousel needs to still see it
                      // on the frame after — so the local copy is what drives the
                      // layouts and it is never cleared, only replaced.
                      val requested by BoardFocus.target.collectAsStateWithLifecycle()
                      var focus by remember { mutableStateOf<BoardFocus.Target?>(null) }
                      val focusRequester = remember { BringIntoViewRequester() }
                      // Resolution only — this half knows nothing about which
                      // layout is on screen, so it cannot go stale when that
                      // changes.
                      LaunchedEffect(requested, stationIds) {
                          val wanted = requested ?: return@LaunchedEffect
                          if (stationIds.isEmpty()) return@LaunchedEffect
                          // The list has loaded, so this request has had its
                          // answer whether or not the station is in it. A widget
                          // pinned to a station since deleted lands here, and
                          // dropping it silently is right: the app simply opens.
                          BoardFocus.consume(wanted)
                          if (wanted.stationId in stationIds) focus = wanted
                      }

                      // The LIST's response: open the station and scroll to it.
                      // The carousel's is a page turn and lives in
                      // [StationCarousel], which is handed `focus` directly.
                      //
                      // A SEPARATE effect from the resolution above, for two
                      // reasons. `isCarousel` is a KEY here rather than something
                      // captured, so switching layout re-evaluates instead of
                      // running against a stale answer. And the requester is
                      // attached by the composition that setting `focus`
                      // triggers, so a `bringIntoView` called from the effect
                      // that sets it would run against a requester bound to no
                      // node at all and do nothing.
                      //
                      // Expanding before scrolling is safe even though the
                      // expansion animates: a card grows DOWNWARDS, so the top
                      // edge being scrolled to is already where it will end up.
                      LaunchedEffect(focus, isCarousel) {
                          val wanted = focus ?: return@LaunchedEffect
                          if (isCarousel) return@LaunchedEffect
                          // Open it ONLY when the user asked to see this board —
                          // a widget tap, where a collapsed card is not what they
                          // tapped. Everything else they had open is left alone,
                          // because rearranging the home screen is a bigger edit
                          // than the one that was asked for.
                          //
                          // ⚠️ A RESTORE must not open anything. It runs when the
                          // user comes BACK from this station's own settings, and
                          // this line used to reopen the card they had just set
                          // to Collapsed — every time, because this effect is
                          // declared after the one that applies the setting and
                          // therefore wins. Two correct features cancelling out.
                          if (wanted.kind == BoardFocus.Kind.REVEAL) {
                              expandedIdsState = (expandedIds + wanted.stationId).toList()
                          }
                          runCatching { focusRequester.bringIntoView() }
                      }

                      // How many leg rows the collapsed cards will draw between
                      // them — one per platform (rail) or pole (bus), since the
                      // collapsed card no longer stops at two.
                      //
                      // Counted from the CACHED rows via `blockCount`, never from
                      // the live legs: a platform that runs dry keeps its block
                      // for a few minutes, so this figure holds still while
                      // trains depart instead of re-flowing every open board
                      // underneath whatever the user is reading. It is therefore
                      // a stable upper bound — it can over-reserve one row
                      // briefly, and can never under-reserve and push the board
                      // off screen.
                      val collapsedLegCount = remember(
                          stationIds, expandedIds, selectionsByStation, predictions, isCarousel, stationNotices, homeConfig,
                      ) {
                          if (isCarousel) 0 else {
                              stationIds.filterNot { it in expandedIds }.sumOf { id ->
                                  val group = selectionsByStation[id].orEmpty()
                                  // A row for each thing closed here, or about to be.
                                  val nowMs = kotlinx.datetime.Clock.System.now().toEpochMilliseconds()
                                  val notices = group.map { s ->
                                      com.stationly.core.repository.StationNoticeStore.forBoard(stationNotices, s, nowMs)
                                  }
                                  val closed = group.zip(notices).mapNotNull { (s, n) ->
                                      n?.title?.takeIf { it.isNotBlank() }?.let { s.station to it }
                                  }.distinct().size
                                  // With every board hidden by a closure the card draws
                                  // only its closure rows (Board.kt collapsedMessage).
                                  val anyOpen = notices.any { it?.hides != true }
                                  // Otherwise at least one row: with nothing departing
                                  // the card says why in one (StationHeader's message).
                                  if (group.isEmpty()) 0 else if (!anyOpen) closed else closed + maxOf(1, MultiLineBoardProcessor.blockCount(
                                      feeds = group.map { selection ->
                                          MultiLineBoardProcessor.Feed(
                                              stationId = selection.station,
                                              line = selection.line,
                                              direction = selection.direction,
                                              terminus = selection.singleTerminus,
                                              nextStop = selection.directionTowards,
                                              predictions = predictions[selection.boardKey].orEmpty(),
                                          )
                                      },
                                      isBus = MultiLineBoardProcessor.isBus(group.first().mode),
                                  ))
                              }
                          }
                      }

                      // How much text has really grown at this font size (the
                      // board rows are 15sp), and the hero's measured height;
                      // see minBoardHeight.
                      val heroHeight = com.stationly.app.ui.summary.components.rememberHeroSizes().height
                      val boardFloor = minBoardHeight(with(density) { 15.sp.toDp().value } / 15f, heroHeight)
                      val primaryBoardMaxHeight = boardMaxHeight(
                          viewportHeight = maxHeight,
                          expandedCount = if (isCarousel) 1 else expandedIds.size,
                          collapsedCount = if (isCarousel) 0 else stationIds.size - expandedIds.size,
                          collapsedLegCount = collapsedLegCount,
                          chromeHeight = with(density) { chromePx.toDp() },
                          exploreHeight = with(density) { explorePx.toDp() },
                          bottomInset = bottomInset,
                          extraChrome = if (isCarousel) PAGER_DOTS_BLOCK else 0.dp,
                          minBoard = boardFloor,
                      )

                      PullToRefreshBox(
                        isRefreshing = uiState.isRefreshing,
                        onRefresh = { viewModel.refreshAll() },
                        state = pullState,
                        modifier = Modifier.fillMaxSize(),
                        indicator = {
                            // iOS gets a faithful UIActivityIndicator; Android
                            // keeps the amber ring it already shipped with.
                            // Both replace Material's spinner-in-a-pill.
                            if (isIos) {
                                IosActivityRefreshIndicator(
                                    state = pullState,
                                    isRefreshing = uiState.isRefreshing,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            } else {
                                CupertinoRefreshIndicator(
                                    state = pullState,
                                    isRefreshing = uiState.isRefreshing,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    ) {
                        // A plain scrolling Column, NOT a LazyColumn.
                        //
                        // The board's height has to be derived from how much room
                        // the rest of the screen needs, and a LazyColumn cannot
                        // tell it: off-screen items are never composed, so the
                        // Network section's height is unknown precisely when the
                        // board is too tall — and sizing the board off that
                        // unknown would push Network further off screen, which
                        // keeps it unmeasured. A circular dependency that never
                        // settles.
                        //
                        // Eager composition costs little here (a handful of
                        // boards, and the per-row draw cost is gone), and it
                        // keeps `verticalScroll` — so the pull-to-refresh nested
                        // scroll and the iOS rubber-band both still work. When
                        // the content fits, scrolling has nowhere to go and all
                        // that is left is the bounce.
                        // The banner's visit rule (above the Scaffold): when this column was
                        // first placed (the frame it is first drawn), and the first touch.
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .onPlaced { if (railPlacedAt[0] == 0L) railPlacedAt[0] = kotlinx.datetime.Clock.System.now().toEpochMilliseconds() }
                                .pointerInput(Unit) {
                                    awaitPointerEventScope {
                                        while (true) {
                                            awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                                            railTouched[0] = true
                                        }
                                    }
                                }
                                // iOS rubber-band: the WHOLE screen follows the pull,
                                // with increasing friction past the trigger point
                                // (f/(1+0.5f) asymptotes instead of tracking 1:1 —
                                // things in the real world slow down, they don't hit
                                // walls). graphicsLayer = transform-only, no relayout.
                                .graphicsLayer {
                                    val f = pullState.distanceFraction
                                    translationY = (f / (1f + 0.5f * f)) * 72.dp.toPx() + railLift.floatValue
                                }
                                .verticalScroll(rememberScrollState())
                                // The bottom safe-area inset lives HERE, not on the
                                // box above — see the comment there. Inside the
                                // scroll it costs the list no height: content moves
                                // through it, and it only guarantees the last item
                                // can rest clear of the home indicator.
                                .padding(
                                    start = 20.dp, end = 20.dp, top = HOME_PADDING_V,
                                    bottom = HOME_PADDING_V + bottomInset,
                                ),
                            verticalArrangement = Arrangement.spacedBy(HOME_GAP)
                        ) {
                            // SummaryHeader (greeting + "Live · N boards") intentionally
                            // removed to match the redesigned Android home — the top-bar
                            // brand lockup already sets context; boards are the focus.
                            //
                            // Banners are grouped so their COMBINED height can be
                            // measured in one place — the board's cap is whatever is
                            // left after them, and they come and go as they are
                            // dismissed. Both survivors are things the user can ACT
                            // on: an admin announcement, and a permission they can
                            // grant. Nothing here advertises a feature.
                            val notifBannerEnabled = (homeConfig["home.notif_denied.show"] ?: "true").equals("true", ignoreCase = true)

                            val railInList = railShown && railLook != com.stationly.core.util.RailBanner.Look.CAPTION
                            // "National Rail at Paddington" sits with the Paddington board: just above
                            // it in the list, on its page in the carousel (owner, 2026-12-26). Every
                            // other banner stays above the boards.
                            val railByBoard: Map<String, com.stationly.core.util.RailBanner.Twin> =
                                if (!railInList) emptyMap()
                                else railVisit.twins.filter { it.savedKey.isNotBlank() && it.savedKey in stationIds }.associateBy { it.savedKey }
                            val railInChrome = railInList && railByBoard.isEmpty()
                            val otherChrome = announcement != null || (showNotificationDeniedBanner && notifBannerEnabled)
                            val hasChrome = otherChrome || railInChrome

                            // The National Rail banner, wherever it is placed: above the boards
                            // ([inChrome]) or beside the board it is about.
                            val railBannerBlock: @Composable (Boolean, com.stationly.core.util.RailBanner.Twin?) -> Unit = { inChrome, cardTwin ->
                                        // Shown at once in home's first frame (the visit's decision is made);
                                        // it leaves by its look's motion, then the hide is committed.
                                        // In place on home's first frame; sliding in when it joined a moment later.
                                        val railVisible = remember {
                                            androidx.compose.animation.core.MutableTransitionState(!railVisit.late).apply { targetState = true }
                                        }
                                        LaunchedEffect(railClosingHow) {
                                            if (railClosingHow != null) {
                                                railVisible.targetState = false
                                                // Its only banner: the gap under it closes in the same movement.
                                                if (inChrome && !otherChrome && !railStill) {
                                                    androidx.compose.animation.core.animate(
                                                        0f, -railGapPx,
                                                        animationSpec = tween(200, delayMillis = 50, easing = com.stationly.app.ui.common.BANNER_EASE_OUT),
                                                    ) { v, _ -> railLift.floatValue = v }
                                                }
                                            }
                                        }
                                        LaunchedEffect(railVisible) {
                                            androidx.compose.runtime.snapshotFlow { railClosingHow != null && railVisible.isIdle && !railVisible.currentState }.first { it }
                                            if (!railHideCommitted.value) {
                                                railHideCommitted.value = true
                                                commitRailHide(railClosingHow ?: com.stationly.app.ui.common.RailHideHow.BUTTON, !inChrome || !otherChrome)
                                            }
                                        }
                                        val tucked = railLook == com.stationly.core.util.RailBanner.Look.TUCKED
                                        androidx.compose.animation.AnimatedVisibility(
                                            visibleState = railVisible,
                                            enter = if (railStill) androidx.compose.animation.fadeIn(tween(150))
                                            else androidx.compose.animation.fadeIn(tween(200)) +
                                                androidx.compose.animation.expandVertically(
                                                    tween(260, easing = com.stationly.app.ui.common.BANNER_EASE_OUT),
                                                    expandFrom = Alignment.Top, clip = !tucked,
                                                ),
                                            exit = railBannerExit(railLook, railStill),
                                        ) {
                                          Column {
                                            if (inChrome && otherChrome) Spacer(Modifier.height(HOME_GAP))
                                            com.stationly.app.ui.common.RailHomeBanner(
                                                banner = cardTwin?.let { railBanner.forTwin(it) } ?: railWords,
                                                look = railLook,
                                                hasRailStation = hasRailStation,
                                                lastClose = railLastClose,
                                                still = railStill,
                                                gapBelow = HOME_GAP,
                                                nearby = railNearby,
                                                onAdd = { target -> railAddFor(target, cardTwin ?: railVisit.twin) },
                                                onAddStation = { near, slot ->
                                                    com.stationly.app.ui.common.RailBannerMemory.logTapped(
                                                        com.stationly.core.util.RailBanner.Place.HOME, railBanner.campaign,
                                                        look = railLook.key, arm = railVisit.arm.key, target = "station", slot = slot,
                                                        visit = railVisitProps,
                                                    )
                                                    val distance = com.stationly.core.util.RailNearbyPlaces.distanceText(near.metres)
                                                    viewModel.onAddBoardClicked {
                                                        onAddRailStationAt(
                                                            com.stationly.core.model.sdui.SduiDropdownOption(
                                                                id = near.id, label = near.name, secondaryLabel = "${near.crs} · $distance",
                                                                crs = near.crs.takeIf { it.isNotBlank() }, distance = distance,
                                                            )
                                                        )
                                                    }
                                                },
                                                onOpened = {
                                                    com.stationly.app.ui.common.RailBannerMemory.logOpened(railBanner.campaign, railLook.key, railVisit.arm.key, visit = railVisitProps)
                                                },
                                                onFolded = { if (inChrome) railFolded = it },
                                                // Always through its exit: with Reduce Motion that is a
                                                // 150 ms fade, never a vanish in one frame (UX review, round 2).
                                                onHide = { how -> railClosingHow = how },
                                            )
                                            // Beside its board: the gap home's spacing gives the boards, inside
                                            // the banner's own motion, so it closes with it when hidden.
                                            if (!inChrome) Spacer(Modifier.height(HOME_GAP))
                                          }
                                        }
                            }
                            if (hasChrome) {
                                // Gaps by hand, not `spacedBy`: the National Rail banner's gap above
                                // it is inside its own animation, so it closes with it rather than
                                // jumping once it has gone (UX review, round 2).
                                Column(
                                    modifier = Modifier.onSizeChanged { if (railFolded) chromePx = it.height },
                                ) {
                                    announcement?.let { banner ->
                                        AnnouncementBanner(
                                            announcement = banner,
                                            onDismiss = { viewModel.dismissAnnouncement() }
                                        )
                                    }
                                    if (showNotificationDeniedBanner && notifBannerEnabled) {
                                        if (announcement != null) Spacer(Modifier.height(HOME_GAP))
                                        NotificationDeniedBanner(
                                            strings = homeConfig,
                                            onDismiss = { viewModel.dismissNotificationDeniedBanner() },
                                            onEnable = { viewModel.dismissNotificationDeniedBanner() },
                                        )
                                    }
                                    // Last above the boards, so the tucked card sits behind the first.
                                    if (railInChrome) railBannerBlock(true, null)
                                }
                            }
                            // Reclaim the chrome's height for the board once the
                            // last banner is dismissed. In an effect, not inline:
                            // the block above is not composed when there is no
                            // chrome, so nothing would otherwise clear the last
                            // measurement — and writing state during composition
                            // (which the inline version did) is how recomposition
                            // loops start.
                            LaunchedEffect(hasChrome) { if (!hasChrome) chromePx = 0 }


                            // One card per STATION, not per selection: a user can
                            // now track several lines at the same station and
                            // expects them stacked in one board, not scattered
                            // across identically-titled cards. `groupBy`
                            // preserves first-encounter order, so cards stay in
                            // the order the stations were added and the lines
                            // within a card stay in the order they were picked.
                            // Group on the HUB, not the fetch key. On bus each direction resolves
                            // to its own pole naptan, so grouping by `station` would split one
                            // stop into a card per pole, all with the same name.
                            // Grouped by station, then walked in `stationIds`
                            // order so the user's own sequence wins — the map's
                            // order is insertion order and knows nothing of it.
                            val stationGroups = stationIds.mapNotNull { id ->
                                selectionsByStation[id]?.let { id to it }
                            }

                            // One card, wherever it is being placed. Written once
                            // as a composable lambda because the two layouts differ
                            // only in how much height a card gets and whether it can
                            // be collapsed — everything else about a station card is
                            // the same in a list and in a carousel, and two copies of
                            // this call is two places for them to drift apart.
                            val stationCard: @Composable (String, List<UserSelection>, Boolean, Dp) -> Unit =
                                { stationId, groupSelections, collapsible, cardMaxHeight ->
                                    val sections = groupSelections.map { selection ->
                                        val boardKey = selection.boardKey
                                        val statusKey = "${selection.mode}_${selection.line}".lowercase()
                                        BoardSection(
                                            selection = selection,
                                            predictions = predictions[boardKey] ?: emptyList(),
                                            lineStatus = lineStatuses[statusKey],
                                            lineStatusFailed = failedLineStatusKeys.contains(statusKey),
                                            lastUpdated = stationUpdates[boardKey] ?: 0L,
                                            messages = stationMessages[boardKey].orEmpty(),
                                            coversUntil = railCoverage[boardKey],
                                        )
                                    }
                                    val primary = groupSelections.first()
                                    val config = boardConfigs[stationId] ?: BoardConfig()

                                    StationBoard(
                                        // Hung on the ONE card a widget tap is
                                        // asking for, and only in the list — the
                                        // carousel turns a page instead. Identity
                                        // everywhere else, so nothing about the
                                        // layout changes for the other cards.
                                        modifier = if (!isCarousel && focus?.stationId == stationId) {
                                            Modifier.bringIntoViewRequester(focusRequester)
                                        } else {
                                            Modifier
                                        },
                                        expanded = stationId in expandedIds,
                                        onToggleExpanded = if (collapsible) {
                                            {
                                                expandedIdsState =
                                                    if (stationId in expandedIds) (expandedIds - stationId).toList()
                                                    else (expandedIds + stationId).toList()
                                            }
                                        } else null,
                                        startsExpanded = config.expanded && !isCarousel,
                                        showHero = config.view.showsHero,
                                        boardPrefs = config,
                                        onOpenSettings = {
                                            onOpenStationSettings(stationId, primary.mode, primary.stationName)
                                        },
                                        stationName = primary.stationName,
                                        mode = primary.mode,
                                        sections = sections,
                                        notices = stationNotices,
                                        homeConfig = homeConfig,
                                        isOnline = uiState.isOnline,
                                        maxHeight = cardMaxHeight,
                                        maxWidth = MAX_BOARD_WIDTH,
                                    )
                                }

                            // ── Nothing is drawn until it can be drawn RIGHT ──
                            //
                            // The stations arrive from one read and their
                            // arrangement from another, and the two races. Draw
                            // on whichever lands first and the home screen paints
                            // a state nobody configured and then corrects itself:
                            // expanded stations snapping shut, or collapsed ones
                            // springing open, a beat after launch. Either way the
                            // first thing the app does is contradict itself.
                            //
                            // Waiting costs a frame or two — this is one
                            // NSUserDefaults string, and it resolves long before
                            // the departures it would be shown alongside. What it
                            // buys is that the first painted frame IS the
                            // configured one: no correction, and no board built
                            // in a state it is about to leave.
                            //
                            // Deliberately renders NOTHING rather than a
                            // placeholder. A skeleton here would be a second
                            // wrong state on the way to the right one, and the
                            // screen around it — the header, the banners — is
                            // already up and already says the app is running.
                            if (prefsLoaded) {
                                if (isCarousel) {
                                    StationCarousel(
                                        stationGroups = stationGroups,
                                        pageHeight = primaryBoardMaxHeight,
                                        focus = focus,
                                    ) { stationId, groupSelections ->
                                        val cardTwin = railByBoard[stationId]
                                        if (cardTwin != null) {
                                            // On its board's page, above the board, which gives up the room.
                                            var railPx by remember { mutableStateOf(0) }
                                            val density = LocalDensity.current
                                            Column {
                                                Box(Modifier.onSizeChanged { railPx = it.height }) { railBannerBlock(false, cardTwin) }
                                                stationCard(
                                                    stationId, groupSelections, false,
                                                    (primaryBoardMaxHeight - with(density) { railPx.toDp() }).coerceAtLeast(0.dp),
                                                )
                                            }
                                        } else stationCard(stationId, groupSelections, false, primaryBoardMaxHeight)
                                    }
                                } else {
                                    stationGroups.forEach { (stationId, groupSelections) ->
                                      // Keyed by the station, so a reorder or a
                                      // delete moves each board's own state with
                                      // it (open train, company tab, height)
                                      // instead of handing it to the next
                                      // station in that slot (PR #126 review).
                                      key(stationId) {
                                      // Just above its board, the two as one item of the list.
                                      Column {
                                        railByBoard[stationId]?.let { railBannerBlock(false, it) }
                                        stationCard(
                                            stationId,
                                            groupSelections,
                                            // Collapsible whenever the card is in
                                            // a LIST, however many stations are
                                            // in it. It used to need a SECOND
                                            // station, which left the one-station
                                            // user with a stored setting, no
                                            // chevron to express it with, and a
                                            // card that ignored it anyway.
                                            !isCarousel,
                                            // The top open station gets the leftover
                                            // room; the rest get the floor, which is
                                            // three departures (minBoardHeight).
                                            if (stationId == primaryStationId) primaryBoardMaxHeight
                                            else boardFloor,
                                        )
                                      }
                                      }
                                    }
                                }
                            }

                            Box(modifier = Modifier.onSizeChanged { explorePx = it.height }) {
                                val rail = rememberRailNetwork(stationGroups, predictions, stationUpdates, stationMessages, boardConfigs)
                                StationExploreSection(
                                    lineStatuses = lineStatuses,
                                    strings = homeConfig,
                                    rail = rail,
                                    railOnly = rail != null && rail.stations.size == stationGroups.size,
                                )
                            }
                        }
                    }
                    }
                }
            }

            OfflineBanner(
                visible = uiState.isBackendOffline,
                onRetry = { viewModel.retryLoad() },
                onDismiss = { viewModel.clearError() }
            )

            // ── Support, after a board lands ─────────────────────────────
            //
            // Bottom-aligned and floating, so it never enters the measured
            // chrome group above and never resizes the board. See the note on
            // `SupportBanner` for why that matters here specifically.
            val support = LocalSupport.current
            val supportState = support?.uiState?.collectAsStateWithLifecycle()?.value
            LaunchedEffect(homeConfig) { support?.onHomeConfig(homeConfig) }

            // Derived once, and used by both the threshold check and the
            // banner's own copy. One card is one STATION, so someone tracking
            // three lines at one stop has one board, not three.
            val boardCount = remember(selections) {
                BoardQuota.stationCount(selections.map { it.groupingId })
            }

            // Every entry to home with boards on it: the one-time What's new
            // for a v1 upgrader first, and otherwise the on-open support ask
            // (which the view model spaces out; see `onHomeShown`). Never both
            // in one visit.
            LaunchedEffect(homeConfig, boardCount > 0) {
                if (boardCount > 0 && homeConfig.isNotEmpty()) {
                    WhatsNew.consider(homeConfig)
                    if (WhatsNew.content.value == null) support?.onHomeShown(boardCount)
                }
            }

            val boardAdded by SupportMoment.boardAdded.collectAsStateWithLifecycle()
            LaunchedEffect(boardAdded?.nonce) {
                if (boardAdded != null) {
                    // Never the ask and What's new in one visit: a v1 upgrader
                    // whose first board brings What's new up skips this ask.
                    if (WhatsNew.content.value == null) support?.onBoardAdded(boardCount)
                    SupportMoment.consumeBoardAdded()
                }
            }

            // ── Store rating ─────────────────────────────────────────────
            //
            // Asked only once the board has shown fresh times for a few
            // seconds, so people rate the app at its best. Never on a day the
            // support ask was raised, and never over any support surface or
            // What's new: one ask per day, of either kind (see ReviewPrompter).
            val hasDepartures = predictions.values.any { it.isNotEmpty() }
            val homeHealthy = uiState.isOnline && !uiState.isBackendOffline &&
                uiState.lastUpdated > 0L && hasDepartures
            LaunchedEffect(homeConfig, boardCount > 0, homeHealthy) {
                if (boardCount <= 0 || homeConfig.isEmpty()) return@LaunchedEffect
                ReviewPrompter.onHomeShown(kotlinx.datetime.Clock.System.now().toEpochMilliseconds())
                if (!homeHealthy) return@LaunchedEffect
                // On a cold launch the board first shows times saved hours ago,
                // so "fresh" is not true yet; waiting for it here, rather than
                // judging once and giving up, is what lets the ask happen on
                // an ordinary launch (final PR #111 review, 2026-12-08). The
                // reads are State, so the flow sees each refresh.
                val freshSoon = kotlinx.coroutines.withTimeoutOrNull(REVIEW_FRESH_WAIT_MS) {
                    androidx.compose.runtime.snapshotFlow {
                        boardIsHealthy(
                            kotlinx.datetime.Clock.System.now().toEpochMilliseconds(),
                            uiState.isOnline, uiState.isBackendOffline, uiState.lastUpdated,
                            predictions.values.any { it.isNotEmpty() },
                        )
                    }.first { it }
                }
                if (freshSoon == null) return@LaunchedEffect
                kotlinx.coroutines.delay(REVIEW_SETTLE_MS)
                val now = kotlinx.datetime.Clock.System.now().toEpochMilliseconds()
                val s = support?.uiState?.value
                ReviewPrompter.considerHome(
                    nowMs = now,
                    strings = homeConfig,
                    boardCount = boardCount,
                    boardHealthy = boardIsHealthy(now, uiState.isOnline, uiState.isBackendOffline, uiState.lastUpdated, predictions.values.any { it.isNotEmpty() }),
                    other = OtherAsks(
                        supportAskedMs = s?.local?.lastAskedMs ?: 0L,
                        supportShowing = s != null && (s.bannerVisible || s.sheetVisible || s.thanksAmountMinor != null),
                        whatsNewShowing = WhatsNew.content.value != null,
                    ),
                )
            }

            if (support != null && supportState != null) {
                SupportBanner(
                    visible = supportState.bannerVisible,
                    icon = supportState.config.icon,
                    strings = supportState.strings,
                    boardCount = boardCount,
                    amountLabel = supportState.config.defaultTier
                        ?.let { com.stationly.app.ui.support.tierPriceLabel(it, supportState.config.currency) }
                        ?: "",
                    onSupport = { support.openSheet(SheetSource.BANNER) },
                    onDismiss = { support.onBannerDismissed() },
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
            }

            StationLimitSheet(
                visible = uiState.showStationLimitDialog,
                onDismiss = { viewModel.dismissStationLimitDialog() },
            )
            } // end padded content box

            // NO floating theme toggle. It sat at the bottom-right corner of
            // every home screen, above the home indicator, cycling
            // light → dark → system on each tap. Appearance now has one home, in
            // home settings, where all three options are visible at once and the
            // one that is set can be seen without tapping to find out. A control
            // permanently overlapping the board is a high price for a setting
            // changed twice a year.
        }
    }
}

@Composable
private fun SummaryTopBar(
    onNavigateToProfile: () -> Unit,
    onAddStation: () -> Unit,
    onOpenHomeSettings: () -> Unit,
    userInitial: String = "?",
    photoUrl: String? = null,
    /** The National Rail banner's caption is this visit's look: the title keeps room to let it fade. */
    railCaptionLook: Boolean = false,
    /** The banner while its caption line shows under the name; null once hidden. */
    railCaption: com.stationly.core.util.RailBanner? = null,
    railHasStation: Boolean = false,
    railLastClose: Boolean = false,
    railStill: Boolean = false,
    onRailAdd: () -> Unit = {},
    onRailHide: (String) -> Unit = {},
) {
    val primary = MaterialTheme.colorScheme.primary
    val onBackground = MaterialTheme.colorScheme.onBackground
    CenterAlignedTopAppBar(
        title = {
            // Single-line brand lockup matching the redesigned Android home.
            val wordmark: @Composable () -> Unit = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                    com.stationly.app.ui.common.StationlyLogo(size = 32.dp)
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "Stationly",
                        color = onBackground,
                        fontFamily = DisplayFamily,
                        fontWeight = FontWeight.Black,
                        fontSize = 22.sp,
                        letterSpacing = (-0.5).sp
                    )
                }
            }
            if (railCaptionLook) {
                com.stationly.app.ui.common.RailCaptionLockup(
                    banner = railCaption,
                    hasRailStation = railHasStation,
                    lastClose = railLastClose,
                    still = railStill,
                    onAdd = onRailAdd,
                    onHide = onRailHide,
                    wordmark = wordmark,
                )
            } else wordmark()
        },
        navigationIcon = {
            // The supporter mark rides the avatar the user already has, rather
            // than adding a permanent element to a top bar with three controls
            // in it. Read from the composition local here instead of threaded
            // down as a parameter: the top bar is composed near the top of the
            // screen and the support state is collected near the bottom, and
            // hoisting the collection that far up would recompose the whole
            // screen on every change to a badge that lives in one corner.
            //
            // `show_on_home` is the server's switch, so the mark can be turned
            // off without a release if it ever reads as bragging.
            val supportVm = LocalSupport.current
            val supportState = supportVm?.uiState?.collectAsStateWithLifecycle()?.value
            val showBadge = supportState?.isSupporter == true &&
                supportState.config.badge.showOnHome

            IconButton(onClick = hapticClick(onClick = onNavigateToProfile), modifier = Modifier.testTag(TestTags.Home.PROFILE).padding(start = 8.dp)) {
                Box(contentAlignment = Alignment.Center) {
                    if (photoUrl != null) {
                        coil3.compose.AsyncImage(
                            model = photoUrl,
                            contentDescription = "Profile",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(onBackground.copy(alpha = 0.05f), CircleShape)
                        )
                    } else {
                        Surface(
                            shape = CircleShape,
                            color = onBackground.copy(alpha = 0.05f),
                            modifier = Modifier.size(34.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(userInitial, color = primary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            }
                        }
                    }
                    // The ring is the top bar's own background, so the disc
                    // reads as sitting ON the avatar rather than as part of
                    // whatever a Google profile picture has in that corner.
                    //
                    // NO OFFSET. `IconButton` clips its content to a circle for
                    // the ripple, and the bottom-end corner is already the
                    // furthest point from that circle's centre that any content
                    // reaches. The old `offset(2.dp, 2.dp)` pushed the badge's
                    // outer edge past the clip, which sheared the side off the
                    // heart. See `SupporterAvatarBadge`.
                    SupporterAvatarBadge(
                        visible = showBadge,
                        size = 15.dp,
                        ringColor = MaterialTheme.colorScheme.background,
                        modifier = Modifier.align(Alignment.BottomEnd),
                    )
                }
            }
        },
        actions = {
            // ADD first, then the app's own settings.
            //
            // This button used to flip between + and a pencil depending on
            // whether any stations existed, and the pencil was a lie: it opened
            // the same "pick a mode, pick a station" flow the plus did, which
            // ADDS. Editing is per station now, behind that station's own
            // settings, so the top bar has exactly one job here.
            //
            // The gear sits to the RIGHT of it, on the very edge, because it is
            // the rarer of the two and the primary action should not be the one
            // pushed inboard. It is a GEAR, deliberately not the sliders glyph a
            // station card uses (`Tune`): two settings surfaces exist now, and
            // the same icon on both would say they lead to the same place. A
            // gear is the heavier, app-wide one.
            Surface(
                onClick = hapticClick(onClick = onAddStation),
                shape = CircleShape,
                color = primary.copy(alpha = 0.10f),
                modifier = Modifier.testTag(TestTags.Home.ADD_STATION).size(38.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.Default.Add,
                        contentDescription = "Add station",
                        tint = primary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            IconButton(onClick = hapticClick(onClick = onOpenHomeSettings), modifier = Modifier.testTag(TestTags.Home.SETTINGS).padding(end = 6.dp)) {
                Icon(
                    Icons.Rounded.Settings,
                    contentDescription = "Home settings",
                    tint = onBackground.copy(alpha = 0.5f),
                    modifier = Modifier.size(22.dp),
                )
            }
        },
        colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
            containerColor = MaterialTheme.colorScheme.background,
            titleContentColor = MaterialTheme.colorScheme.onBackground
        )
    )
}

/**
 * Dismissible one-line nudge above the boards. Port of Android's
 * `PromoBanner` — icon tile, title + subtitle, optional text CTA, X. Every
 * string is SDUI-driven by the caller with a hardcoded fallback, so the
 * banner never renders blank.
 */
@Composable
private fun PromoBanner(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    cta: String?,
    onCta: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.25f),
                shape = RoundedCornerShape(16.dp),
            ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                modifier = Modifier.size(44.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                )
                Text(
                    text = subtitle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                )
            }

            if (!cta.isNullOrBlank()) {
                TextButton(
                    onClick = onCta,
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.primary),
                ) {
                    Text(cta, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
            }

            IconButton(onClick = hapticClick(onClick = onDismiss), modifier = Modifier.size(32.dp)) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Dismiss",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

/**
 * How the user's National Rail stations are running, counted from the rows
 * their boards show; null when none of the stations is National Rail.
 */
@Composable
private fun rememberRailNetwork(
    stations: List<Pair<String, List<UserSelection>>>,
    predictions: Map<String, List<PredictionDisplay>>,
    updates: Map<String, Long>,
    messages: Map<String, List<StationMessage>>,
    configs: Map<String, BoardConfig>,
): RailNetwork? {
    val rail = stations.filter { (_, boards) -> boards.all { RailMode.isRail(it.mode, it.line) } }
    if (rail.isEmpty()) return null
    val nowMin by rememberMinuteTick()
    // National Rail switched off: no claim from trains that are as old as the switch.
    val flags by com.stationly.core.config.FeatureFlags.on.collectAsStateWithLifecycle()
    val paused = com.stationly.core.config.FeatureFlags.NATIONAL_RAIL !in flags
    if (paused) return remember(rail) {
        RailNetwork(rail.map { (_, boards) -> RailNetwork.station(boards.first().stationName, emptyList(), emptyList(), stale = true) }, paused = true)
    }
    return remember(rail, predictions, updates, messages, configs, nowMin) {
        RailNetwork(rail.map { (id, boards) ->
            val synced = boards.maxOf { updates[it.boardKey] ?: 0L }.takeIf { it > 0L }
            val rows = RailBoard.rows(boards.flatMap { predictions[it.boardKey].orEmpty() }, nowMin, synced)
            RailNetwork.station(
                name = boards.first().stationName,
                rows = RailBoard.reachable(
                    RailOperators.picked(rows, configs[id]?.railCompanies.orEmpty()), nowMin, RailBoard.walkMin(configs[id]),
                ),
                messages = boards.flatMap { messages[it.boardKey].orEmpty() }.map { it.text }.distinct(),
                stale = RailBoard.isStale(nowMin, synced),
            )
        })
    }
}

/**
 * Surfaces when the OS reports notification permission as denied. Without it,
 * line-status auto-alerts and admin pushes silently no-op and the user has no
 * way to know they're missing them.
 *
 * "Enable" opens the app's Settings page (iOS has no direct per-app
 * notifications deep link — that page is one tap away from it). The banner
 * re-evaluates on the next foreground, so flipping the switch back on makes
 * it disappear without another nudge.
 */
@Composable
private fun NotificationDeniedBanner(
    strings: Map<String, String>,
    onDismiss: () -> Unit,
    onEnable: () -> Unit,
    modifier: Modifier = Modifier,
) {
    PromoBanner(
        icon = Icons.Default.Notifications,
        title = strings["home.notif_denied.title"] ?: "Turn on notifications",
        subtitle = strings["home.notif_denied.subtitle"]
            ?: "Get told when your line has delays or closures.",
        cta = strings["home.notif_denied.cta"] ?: "Enable",
        onCta = {
            com.stationly.app.platform.openAppNotificationSettings()
            onEnable()
        },
        onDismiss = onDismiss,
        modifier = modifier,
    )
}

// ── The update nudge used to live here ───────────────────────────────────
//
// Moved to `ui/update/UpdateSurfaces.kt`, rendered from `App`. It could only
// ever fire on this screen, its "Maybe Later" was a `remember` that reset on
// the next navigation back to home, and its store URL came from `app.storeUrl`
// — a Play Store link, served to both platforms, which sent iPhone users to
// Google Play.

@Composable
private fun BoxScope.CupertinoRefreshIndicator(
    state: androidx.compose.material3.pulltorefresh.PullToRefreshState,
    isRefreshing: Boolean,
    color: Color,
) {
    // Hook is always called (never conditionally) — spin only matters while refreshing.
    val spin by rememberInfiniteTransition(label = "ptr").animateFloat(
        initialValue = 0f, targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(700, easing = LinearEasing)),
        label = "ptr_spin"
    )
    val fraction = state.distanceFraction
    if (!isRefreshing && fraction <= 0.01f) return  // hidden at rest

    val appear = fraction.coerceIn(0f, 1f)
    val shownAlpha = if (isRefreshing) 1f else appear
    val shownScale = 0.7f + 0.3f * (if (isRefreshing) 1f else appear)

    Box(
        modifier = Modifier
            .align(Alignment.TopCenter)
            .graphicsLayer {
                translationY = if (isRefreshing) 22.dp.toPx()
                else (fraction / (1f + 0.5f * fraction)) * 60.dp.toPx()
                alpha = shownAlpha
                scaleX = shownScale
                scaleY = shownScale
                rotationZ = if (isRefreshing) spin else 0f
            }
            .size(26.dp)
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = 2.5.dp.toPx()
            val arcSize = Size(size.width - stroke, size.height - stroke)
            val topLeft = Offset(stroke / 2f, stroke / 2f)
            if (isRefreshing) {
                drawArc(
                    color, startAngle = -90f, sweepAngle = 285f, useCenter = false,
                    style = Stroke(stroke, cap = StrokeCap.Round), topLeft = topLeft, size = arcSize
                )
            } else {
                // faint full-ring track + amber progress arc filling with the pull
                drawArc(color.copy(alpha = 0.22f), 0f, 360f, false, style = Stroke(stroke), topLeft = topLeft, size = arcSize)
                drawArc(
                    color, startAngle = -90f, sweepAngle = 360f * appear, useCenter = false,
                    style = Stroke(stroke, cap = StrokeCap.Round), topLeft = topLeft, size = arcSize
                )
            }
        }
    }
}

/** Spoke count of a real `UIActivityIndicatorView`. Do not change casually — the
 *  tick rate below assumes one spoke per 1/12s so the chase lands on 1 rev/sec. */
private const val SPOKE_COUNT = 12

/**
 * Pull-to-refresh indicator drawn as a faithful `UIActivityIndicatorView`:
 * [SPOKE_COUNT] rounded bars radiating from the centre.
 *
 * While pulling, the spokes light up one at a time clockwise from twelve
 * o'clock, so the ring reaches exactly "full" at the trigger point — the
 * indicator *is* the progress readout, no separate arc needed. While
 * refreshing, brightness chases around the ring in discrete ticks.
 *
 * The thing that makes this read as iOS rather than as an Android spinner:
 * **the geometry never rotates.** A `UIActivityIndicatorView` holds its spokes
 * perfectly still and moves only the opacity around them, which is why it looks
 * mechanical and precise instead of smoothly swirling. Applying `rotationZ`
 * here would undo the whole effect.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BoxScope.IosActivityRefreshIndicator(
    state: androidx.compose.material3.pulltorefresh.PullToRefreshState,
    isRefreshing: Boolean,
    color: Color,
) {
    // Hook is always called (never behind the early return) so the composable
    // keeps a stable slot table. Animates across the spoke count and is floored
    // below, quantising a continuous animation into 12 discrete steps/second.
    val tick by rememberInfiniteTransition(label = "ptr").animateFloat(
        initialValue = 0f,
        targetValue = SPOKE_COUNT.toFloat(),
        animationSpec = infiniteRepeatable(tween(1000, easing = LinearEasing)),
        label = "ptr_tick",
    )

    val fraction = state.distanceFraction
    if (!isRefreshing && fraction <= 0.01f) return  // hidden at rest

    val appear = fraction.coerceIn(0f, 1f)
    val shownAlpha = if (isRefreshing) 1f else appear
    // iOS grows the indicator in rather than popping it at full size.
    val shownScale = 0.6f + 0.4f * (if (isRefreshing) 1f else appear)
    val head = floor(tick).toInt() % SPOKE_COUNT

    Box(
        modifier = Modifier
            .align(Alignment.TopCenter)
            .graphicsLayer {
                // Same rubber-band curve the list body uses, so the indicator
                // and the content decelerate together instead of drifting apart.
                translationY = if (isRefreshing) 22.dp.toPx()
                else (fraction / (1f + 0.5f * fraction)) * 60.dp.toPx()
                alpha = shownAlpha
                scaleX = shownScale
                scaleY = shownScale
            }
            .size(22.dp)
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val radius = size.minDimension / 2f
            val outer = radius * 0.98f
            val inner = radius * 0.52f
            val stroke = radius * 0.21f
            val centre = Offset(size.width / 2f, size.height / 2f)

            repeat(SPOKE_COUNT) { i ->
                val spokeAlpha = if (isRefreshing) {
                    // Comet tail: the head spoke is solid and brightness decays
                    // around the ring behind it, bottoming out at 0.18 rather
                    // than 0 — iOS keeps the full ring faintly visible so the
                    // shape stays legible at every frame.
                    val behind = (head - i + SPOKE_COUNT) % SPOKE_COUNT
                    0.18f + 0.82f * (1f - behind.toFloat() / SPOKE_COUNT)
                } else {
                    // Each spoke gets 1/12th of the pull and fades across its
                    // own slice, so the reveal is stepped but not jerky.
                    (appear * SPOKE_COUNT - i).coerceIn(0f, 1f)
                }
                if (spokeAlpha <= 0.01f) return@repeat

                rotate(degrees = i * (360f / SPOKE_COUNT), pivot = centre) {
                    drawLine(
                        color = color.copy(alpha = spokeAlpha),
                        start = Offset(centre.x, centre.y - inner),
                        end = Offset(centre.x, centre.y - outer),
                        strokeWidth = stroke,
                        cap = StrokeCap.Round,
                    )
                }
            }
        }
    }
}

/**
 * How long the board shows fresh times before the store rating may be asked
 * for: long enough to have read the next train, so the card never covers the
 * board the moment it appears.
 */
private const val REVIEW_SETTLE_MS = 4_000L

/** How long the rating ask waits for live times to replace saved ones on a cold launch. */
private const val REVIEW_FRESH_WAIT_MS = 60_000L

/** The National Rail banner on one visit to home: whether it shows, the look drawn, and the look this phone was due. */
private data class RailVisit(
    val allowed: Boolean,
    val look: com.stationly.core.util.RailBanner.Look,
    val arm: com.stationly.core.util.RailBanner.Look,
    /** Settled after home's first frame (within [RAIL_JOIN_MS]): it slides in rather than being there. */
    val late: Boolean = false,
    /** What it says about the phone's own stations this visit (null: the general words). */
    val personal: com.stationly.core.util.RailBanner.Personal? = null,
    /** For [personal] twin: the first saved board's National Rail station (the caption's words). */
    val twin: com.stationly.core.util.RailBanner.Twin? = null,
    /** Every saved board's, one card beside each (owner, 2026-12-26). */
    val twins: List<com.stationly.core.util.RailBanner.Twin> = emptyList(),
)

/** How long after home's first frame the banner may still join a visit, if nobody has touched home. */
private const val RAIL_JOIN_MS = 1_500L

/**
 * How each look leaves when hidden (UX review, 2026-12-26): a 120 ms fade, then
 * its space closes over 200 ms from 50 ms; the capsule also settles to 0.96 and
 * closes a little later. The tucked card is never clipped as it goes, since it
 * reaches under the first board.
 */
private fun railBannerExit(look: com.stationly.core.util.RailBanner.Look, still: Boolean): androidx.compose.animation.ExitTransition {
    val ease = com.stationly.app.ui.common.BANNER_EASE_OUT
    // Reduce Motion: a 150 ms fade, then its space goes at once.
    if (still) return fadeOut(tween(150)) + androidx.compose.animation.shrinkVertically(
        tween(1, delayMillis = 150), shrinkTowards = Alignment.Top,
        clip = look != com.stationly.core.util.RailBanner.Look.TUCKED,
    )
    return when (look) {
        com.stationly.core.util.RailBanner.Look.CAPSULE ->
            fadeOut(tween(120)) +
                androidx.compose.animation.scaleOut(animationSpec = tween(120), targetScale = 0.96f) +
                androidx.compose.animation.shrinkVertically(tween(180, delayMillis = 70, easing = ease), shrinkTowards = Alignment.Top)
        com.stationly.core.util.RailBanner.Look.TUCKED ->
            fadeOut(tween(120)) +
                androidx.compose.animation.shrinkVertically(tween(200, delayMillis = 50, easing = ease), shrinkTowards = Alignment.Top, clip = false)
        else ->
            fadeOut(tween(120)) +
                androidx.compose.animation.shrinkVertically(tween(200, delayMillis = 50, easing = ease), shrinkTowards = Alignment.Top)
    }
}
