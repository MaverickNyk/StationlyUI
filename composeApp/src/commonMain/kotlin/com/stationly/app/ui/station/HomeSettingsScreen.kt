package com.stationly.app.ui.station

import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.BrightnessAuto
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.stationly.app.testing.TestTags
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.stationly.app.platform.HapticType
import com.stationly.app.platform.openAppNotificationSettings
import com.stationly.app.platform.NotificationAuthState
import com.stationly.app.platform.notificationAuthState
import com.stationly.app.platform.appNotificationsAllowed
import com.stationly.app.platform.requestNotificationAuthorization
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.runtime.DisposableEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.Lifecycle
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import com.stationly.app.ui.common.SettingsDoneButton
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.draw.alpha
import com.stationly.app.ui.summary.components.BoardAmber
import com.stationly.app.ui.summary.components.PanelBg
import com.stationly.app.platform.performHaptic
import com.stationly.app.ui.common.PickerTile
import com.stationly.app.ui.common.SegmentedRow
import com.stationly.app.ui.common.SettingsActionRow
import com.stationly.app.ui.common.SettingsCaption
import com.stationly.app.ui.common.SettingsCard
import com.stationly.app.ui.common.SettingsDivider
import com.stationly.app.ui.common.SettingsSectionLabel
import com.stationly.app.ui.summary.components.BoardTextSample
import com.stationly.core.config.SduiConfig
import com.stationly.core.model.user.BoardText
import com.stationly.app.ui.common.boardText
import com.stationly.core.model.RailMode
import com.stationly.app.ui.theme.AppTheme
import com.stationly.app.ui.theme.LocalAppTheme
import com.stationly.core.model.user.HomeLayout
import com.stationly.core.repository.UserSettings
import com.stationly.core.activity.ActivityEvents
import com.stationly.core.activity.ActivityLog
import com.stationly.core.config.NotificationPolicy.AlertLevel
import com.stationly.core.config.NotificationPolicyStore
import com.stationly.core.notification.LineAlertPreferences
import com.stationly.core.platform.Platform
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch

/**
 * Settings for the home screen as a whole, reached from the gear in the top bar.
 *
 * Everything here applies across stations. Anything that is a property of ONE
 * station — its layout, its lines — belongs on that station's own
 * settings screen, which is one tap away from its card; splitting the two is
 * what keeps either list short enough to read.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeSettingsScreen(
    onBack: () -> Unit,
    onOpenScreensaver: () -> Unit,
    onOpenWidgetGuide: () -> Unit,
    /**
     * Open the platform's widget manager — the screen that lists every widget
     * on the home screen and lets each one be pointed at a station.
     *
     * **Null on iOS, and that is not a gap.** An iOS app can never read a
     * widget's AppIntent configuration (`getCurrentConfigurations` returns `[]`
     * inside a timeline), so there is no list to show and no binding to write;
     * changing an iOS widget's station is long-press-and-edit, on the home
     * screen. Android has `AppWidgetManager.getAppWidgetIds()` and owns its own
     * binding store, so it can do both. The row is hidden rather than disabled
     * where the platform cannot answer.
     */
    onManageWidgets: (() -> Unit)? = null,
    /** Straight through to that station's own settings — see [StationOrderCard]. */
    onOpenStationSettings: (stationId: String, mode: String, stationName: String) -> Unit = { _, _, _ -> },
) {
    val themeState = LocalAppTheme.current
    // The board CONFIGS, because the user's order is each board's own
    // `position` — one flow to watch instead of a list kept beside the boards it
    // ranks and reconciled with them on every read.
    val boardConfigs by UserSettings.configs.collectAsStateWithLifecycle()
    val homeLayout by UserSettings.layout.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    // Every tracked station, in the user's own order. Names and modes as well as
    // ids: this list is something the user READS and rearranges, not just a set
    // of keys.
    // Seeded from what this screen showed last time, so coming back from a
    // station's settings does not draw the page without its station list for a
    // frame and then push everything under it down when the list arrives.
    // Only this account's: after a sign-out and another sign-in the remembered
    // list is someone else's, so the page starts empty and loads as before.
    var stations by remember {
        // Not for a signed-out session: every one of those is the same "anon"
        // account, so the list must not carry from one to the next (PR #126 review).
        mutableStateOf(if (lastStationsAccount == UserSettings.account && UserSettings.account != UserSettings.NO_USER) lastStations else emptyList())
    }
    LaunchedEffect(stations) {
        lastStations = stations
        lastStationsAccount = UserSettings.account
    }
    LaunchedEffect(Unit) {
        UserSettings.ensureLoaded()
        stations = withContext(Dispatchers.Default) {
            val byId = Platform.sqlStorage.getAllSelections()
                .groupBy { it.groupingId }
            UserSettings.ordered(byId.keys.toList()).mapNotNull { id ->
                byId[id]?.firstOrNull()?.let { first ->
                    HomeStation(
                        id = id,
                        name = first.stationName,
                        mode = first.mode,
                        lines = byId.getValue(id).map { it.line }.distinct(),
                    )
                }
            }
        }
    }
    // A reorder made HERE writes the saved order, and this pulls the list back
    // into line with it. Cheap insurance rather than a second source of truth:
    // the drag already updates `stations` optimistically, and this only matters
    // if the write is rejected or something else reorders while the screen is up.
    LaunchedEffect(boardConfigs) {
        if (stations.isNotEmpty()) {
            val ordered = UserSettings.ordered(stations.map { it.id })
            if (ordered != stations.map { it.id }) {
                stations = ordered.mapNotNull { id -> stations.firstOrNull { it.id == id } }
            }
        }
    }

    // A row being dragged owns the whole gesture, and the page must hold still
    // under it. The drag detector already claims its events before the scroller
    // can see them (see [StationOrderCard]); this is the second lock, and the
    // one that also stops a fling started elsewhere from carrying on mid-drag.
    var reordering by remember { mutableStateOf(false) }
    // Whether the current drag moved anything, so a tap-and-release sends nothing.
    var orderMoved by remember { mutableStateOf(false) }
    val scrollState = rememberScrollState()

    // Whether the phone lets this app notify, read again each time the screen
    // comes back, because the row sends people to the phone's settings and
    // they usually come straight back having changed it.
    var notifyAllowed by remember { mutableStateOf(lastNotifyAllowed) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                scope.launch {
                    notifyAllowed = runCatching { appNotificationsAllowed() }.getOrNull()
                    lastNotifyAllowed = notifyAllowed
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val donePinned = SduiConfig.text("settings.done.placement", "pinned") != "end"

    Scaffold(
        modifier = Modifier.testTag(TestTags.HomeSettings.SCREEN),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text(SduiConfig.text("settings.home.title", "Home settings"), fontWeight = FontWeight.SemiBold, fontSize = 17.sp) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag(TestTags.HomeSettings.BACK)) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back")
                    }
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                    containerColor = Color.Transparent,
                ),
            )
        },
        // Every choice here is kept the moment it is made. Done says so, and is
        // the way out for those who look for one; held under the page, as on a
        // station's settings, so it is one tap from anywhere.
        bottomBar = {
            if (donePinned) {
                DoneBar(ruled = scrollState.canScrollForward, onDone = onBack, testTag = TestTags.HomeSettings.DONE)
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(scrollState, enabled = !reordering)
                .padding(horizontal = 16.dp)
                .padding(bottom = if (donePinned) 16.dp else 32.dp),
        ) {
            // ── Layout ──
            //
            // First, because it decides what the rest of this screen means: the
            // order below is a top-to-bottom order in a list and a left-to-right
            // one in a carousel, and the per-station Expanded setting only
            // applies to the list.
            SettingsSectionLabel(SduiConfig.text("settings.home.layout", "Layout"))
            LayoutPicker(
                selected = homeLayout,
                onSelect = { option ->
                    if (option != homeLayout) {
                        // Device-only by design, like board text and theme
                        // (see UserStateRepository): no account sync here.
                        scope.launch { UserSettings.setLayout(option) }
                        ActivityLog.record(ActivityEvents.SETTINGS_HOME_LAYOUT, "layout", option.name)
                    }
                },
            )
            // Both sentences laid out at once, so the page never moves when the
            // choice changes; the words cross-fade.
            SettingsCaption(
                variants = listOf(
                    SduiConfig.text("settings.home.layout.list_caption", "All your stations on one scrolling page."),
                    SduiConfig.text("settings.home.layout.carousel_caption", "One station at a time. Swipe between them."),
                ),
                selected = if (homeLayout == HomeLayout.CAROUSEL) 1 else 0,
            )

            Spacer(Modifier.height(24.dp))

            // ── Order ──
            //
            // Where "Pin to top" ended up, and the reason it could not stay a
            // per-station switch: pinning is a claim about POSITION, and a
            // position only exists relative to the other stations. Offered once
            // per station, every station could hold it, and four pinned stations
            // are just four stations. Here the whole list is present at once, so
            // the user states the order directly.
            //
            // Only past one station. A drag handle on a list of one is an
            // affordance for something that cannot happen.
            // Shown from ONE station. With one there is nothing to reorder, but the
            // row is still the way to that station's settings from here; it just
            // drops its drag handle (see StationOrderCard).
            if (stations.isNotEmpty()) {
                val limit = com.stationly.core.config.BoardPolicyStore.current.maxBoards
                SettingsSectionLabel(
                    SduiConfig.text("settings.home.stations", "Your stations"),
                    // "5 of 4" would read as an error if the served limit is
                    // ever lowered under someone's list; then just the count.
                    trailing = if (stations.size > limit) stations.size.toString() else SduiConfig.text(
                        "settings.home.stations.count", "{count} of {max}",
                        "count" to stations.size.toString(), "max" to limit.toString(),
                    ),
                )
                // The control matches the layout it arranges: a stack for the
                // list, a strip for the carousel. Ordering a set of side-by-side
                // pages in a top-to-bottom list would make the user map one
                // picture onto the other every time.
                val reorder: (List<HomeStation>) -> Unit = { reordered ->
                    stations = reordered
                    scope.launch { UserSettings.reorder(reordered.map { it.id }) }
                    // Saved to the account when the drag ENDS (below), not per step.
                    orderMoved = true
                    // Fires per drag step. The events are the cheap half and
                    // worth keeping at that grain.
                    ActivityLog.record(
                        ActivityEvents.SETTINGS_HOME_REORDERED, "count", reordered.size.toString()
                    )
                }
                // The account keeps the stations' ORDER (not the rest of the
                // arrangement), so a sign-in elsewhere shows it too. Once per
                // drag, at its end; see UserStateSync.orderChanged for when it
                // is safe to send.
                val draggingChange: (Boolean) -> Unit = { dragging ->
                    reordering = dragging
                    if (!dragging && orderMoved) {
                        orderMoved = false
                        scope.launch { com.stationly.app.sync.UserStateSync.orderChanged() }
                    }
                }
                // A screen reader's Move up / Move down: a whole move at once, so
                // saved to the account straight away.
                val moved: (List<HomeStation>) -> Unit = { reordered ->
                    stations = reordered
                    performHaptic(HapticType.TAP)
                    scope.launch {
                        UserSettings.reorder(reordered.map { it.id })
                        com.stationly.app.sync.UserStateSync.orderChanged()
                    }
                    ActivityLog.record(
                        ActivityEvents.SETTINGS_HOME_REORDERED, "count", reordered.size.toString()
                    )
                }
                val openStation: (HomeStation) -> Unit = { s ->
                    performHaptic(HapticType.TAP)
                    onOpenStationSettings(s.id, s.mode, s.name)
                }
                if (homeLayout == HomeLayout.CAROUSEL) {
                    StationOrderStrip(
                        stations = stations,
                        onReorder = reorder,
                        onOpen = openStation,
                        onDraggingChange = draggingChange,
                        onMoved = moved,
                    )
                    SettingsCaption(
                        if (stations.size > 1) SduiConfig.text("settings.home.stations.carousel_caption", "Hold and drag a page left or right. Tap a station for its settings.")
                        else SduiConfig.text("settings.home.stations.single_caption", "Tap your station for its settings.")
                    )
                } else {
                    StationOrderCard(
                        stations = stations,
                        onReorder = reorder,
                        onOpen = openStation,
                        onDraggingChange = draggingChange,
                        onMoved = moved,
                    )
                    SettingsCaption(
                        if (stations.size > 1) SduiConfig.text("settings.home.stations.caption", "Hold and drag to reorder. Tap a station for its settings.")
                        else SduiConfig.text("settings.home.stations.single_caption", "Tap your station for its settings.")
                    )
                }

                Spacer(Modifier.height(24.dp))
            }

            BoardTextSetting(rail = stations.isNotEmpty() && stations.all { it.mode == RailMode.ID })
            Spacer(Modifier.height(24.dp))

            // ── Elsewhere ──
            //
            // No station-wide board section. It held bulk versions of the
            // per-station switches, and each was a second way to set something
            // that already has one home on the station's own settings screen.
            // Where the boards show up away from the app. Notifications are a
            // different subject and have their own section below.
            SettingsSectionLabel(SduiConfig.text("settings.home.outside", "Outside the app"))
            SettingsCard {
                SettingsActionRow(
                    icon = Icons.Rounded.Bedtime,
                    title = SduiConfig.text("settings.home.screensaver", "Screensaver"),
                    subtitle = SduiConfig.text("settings.home.screensaver.subtitle", "Live departures while charging"),
                    // Android's screensaver is set in the phone's own settings,
                    // and the row goes there, so it points out like Notifications.
                    trailingIcon = if (Platform.getPlatformName() == "Android") Icons.AutoMirrored.Rounded.OpenInNew
                    else Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    onClick = onOpenScreensaver,
                )
                SettingsDivider()
                // A row, not a banner on the home screen. The "add a widget"
                // promo was removed on 2026-08-23 for asking without being
                // asked; the guide is the same subject reached the other way
                // round. See `WidgetGuideScreen`.
                // ONE widget row, and where it goes depends on what the
                // platform can do about widgets.
                //
                // It was briefly two — "Widgets" (a guide) and "Widget
                // stations" (the manager) — and that was worse than either
                // alone. Somebody looking for widget settings taps the row
                // called "Widgets", gets a page explaining what a widget is,
                // and concludes the app has no widget settings. Reported by
                // the owner within a day of it shipping.
                //
                // Android goes to the manager: it lists the placed widgets,
                // adds one, and explains how if the launcher will not. iOS
                // cannot list or place anything, so its row keeps the guide,
                // which is genuinely all iOS has to offer here.
                SettingsActionRow(
                    icon = Icons.Rounded.GridView,
                    title = SduiConfig.text("settings.home.widgets", "Widgets"),
                    subtitle = if (onManageWidgets != null) SduiConfig.text("settings.home.widgets.subtitle_android", "Choose what each widget shows")
                    else SduiConfig.text("settings.home.widgets.subtitle_ios", "Boards on your Home Screen"),
                    onClick = onManageWidgets ?: onOpenWidgetGuide,
                )
                SettingsDivider()
                // The phone's own switch for this app, and whether it is on. It
                // leaves the app, so its arrow points out. Before the phone has
                // ever asked, its settings page has nothing to switch on, so the
                // first tap asks instead.
                SettingsActionRow(
                    icon = Icons.Rounded.Notifications,
                    title = SduiConfig.text("settings.home.notifications", "Notifications"),
                    // Both platforms open the OS's own settings, so the copy names neither.
                    subtitle = SduiConfig.text("settings.home.notifications.subtitle", "Change this in your phone's settings"),
                    value = when (notifyAllowed) {
                        true -> SduiConfig.text("settings.value.on", "On")
                        false -> SduiConfig.text("settings.value.off", "Off")
                        null -> null
                    },
                    trailingIcon = Icons.AutoMirrored.Rounded.OpenInNew,
                    onClick = {
                        scope.launch {
                            if (runCatching { notificationAuthState() }.getOrNull() == NotificationAuthState.NOT_DETERMINED) {
                                runCatching { requestNotificationAuthorization() }
                                notifyAllowed = runCatching { appNotificationsAllowed() }.getOrNull()
                                lastNotifyAllowed = notifyAllowed
                            } else {
                                openAppNotificationSettings()
                            }
                        }
                    },
                )
            }
            LineAlertsSetting(notificationsOn = notifyAllowed != false)

            Spacer(Modifier.height(24.dp))

            // ── Appearance, last ──
            //
            // A theme is set once and then never thought about again, while the
            // station list is the thing someone came here to change. One
            // segmented row rather than three full rows, for the same reason.
            SettingsSectionLabel(SduiConfig.text("settings.home.appearance", "Appearance"))
            ThemeSegmentedRow(
                selected = themeState.theme,
                onSelect = { option ->
                    if (themeState.theme != option) {
                        themeState.onChange(option)
                        ActivityLog.record(ActivityEvents.SETTINGS_THEME, "theme", option.name)
                    }
                },
            )
            SettingsCaption(SduiConfig.text("settings.home.appearance.caption", "The departure board stays dark in every theme."))

            if (!donePinned) {
                Spacer(Modifier.height(36.dp))
                SettingsDoneButton(
                    label = SduiConfig.text("settings.done", "Done"),
                    savedLabel = SduiConfig.text("settings.saved", "Saved"),
                    onDone = onBack,
                    testTag = TestTags.HomeSettings.DONE,
                )
            }

            // A quiet sign-off: which version this is, and the one fact about
            // this screen worth stating once.
            Spacer(Modifier.height(24.dp))
            Text(
                SduiConfig.text(
                    "settings.home.footer", "Stationly {version}. Settings save as you go.",
                    "version" to Platform.appVersion(),
                ),
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.5f),
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}


/* ── Board text ─────────────────────────────────────────────────────────── */

/**
 * What the boards are set in, chosen by looking at a real line of each: a TfL
 * platform, or a National Rail station's trains where that is all there is here.
 */
@Composable
private fun BoardTextSetting(rail: Boolean) {
    val current = boardText()
    val scope = rememberCoroutineScope()
    SettingsSectionLabel(SduiConfig.text("settings.board_text.title", "Board text"))
    // The two samples are drawn in their own lettering, and a line of lamps is
    // shorter than a line of the phone's face, so the boxes came out different
    // heights. Both board panels take the taller one's height, lines centred,
    // so the boxes match and each label sits right under its panel.
    val density = LocalDensity.current
    // Measured afresh when anything that sizes a sample changes (station kind,
    // text size, the served names): it only grows while measuring, since each
    // panel is held to it, so without the keys it never shrank (PR #126 review).
    val names = BoardText.entries.joinToString("|") { SduiConfig.text("settings.board_text.${it.wire}", it.label) }
    var tallestPx by remember(rail, density.fontScale, density.density, names) { mutableIntStateOf(0) }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        BoardText.entries.forEach { option ->
            val name = SduiConfig.text("settings.board_text.${option.wire}", option.label)
            PickerTile(
                label = name,
                selected = option == current,
                onClick = {
                    if (option != current) {
                        scope.launch { UserSettings.setBoardText(option) }
                        ActivityLog.record(ActivityEvents.SETTINGS_BOARD_TEXT, "text", option.wire)
                    }
                },
                modifier = Modifier.weight(1f).testTag(TestTags.HomeSettings.boardText(option.wire)),
                contentPadding = 8.dp,
                showTick = true,
                // Each sample's header line names its own lettering, so no
                // caption row under it (owner, 2026-12-27).
                showLabel = false,
            ) {
                BoardTextSample(
                    rail, option,
                    title = name,
                    minHeight = with(density) { tallestPx.toDp() },
                    modifier = Modifier.onSizeChanged { if (it.height > tallestPx) tallestPx = it.height },
                )
            }
        }
    }
    BoardTextCaption(current)
}

/**
 * What the chosen lettering is, then where it shows, and only where it truly
 * does. The Android home screen widget cannot draw in the app's own font (the
 * launcher loads it without the app's font files), so on Android the caption
 * says the widgets keep their usual lettering instead of promising "every board".
 */
@Composable
private fun BoardTextCaption(current: BoardText) {
    val where = if (Platform.getPlatformName() == "Android")
        SduiConfig.text("settings.board_text.scope_android", "Widgets keep their own lettering.")
    else
        SduiConfig.text("settings.board_text.scope_ios", "Widgets and screensaver too.")
    SettingsCaption(
        variants = BoardText.entries.map { option ->
            val what = when (option) {
                BoardText.CLASSIC -> SduiConfig.text("settings.board_text.caption_classic", "Clear, modern lettering.")
                BoardText.DOTS -> SduiConfig.text("settings.board_text.caption_dots", "Lit lamps, like a platform sign.")
            }
            "$what $where"
        },
        selected = BoardText.entries.indexOf(current),
    )
}

/* ── Line alerts ────────────────────────────────────────────────────────── */

/**
 * How loud line-status alerts are: Severe only / All changes / Off.
 *
 * Android only: it is the only platform that turns a line-status change into a
 * notification (iOS shows none, so the row would be a control for nothing).
 * Hidden too while the backend's kill switch (`notify.line.enabled`) is off,
 * for the same reason. Which severities each level means is SERVED
 * (`notify.line.alertSeverities` / `allSeverities`); an untouched setting
 * follows `notify.line.defaultLevel`. See docs/LINE_ALERTS.md.
 */
@Composable
private fun LineAlertsSetting(notificationsOn: Boolean) {
    if (Platform.getPlatformName() != "Android") return
    val policy = NotificationPolicyStore.current
    if (!policy.enabled) return
    val scope = rememberCoroutineScope()
    // Seeded with the last level shown (or the served default) so the section
    // is there on the first frame instead of arriving late and pushing
    // Appearance down.
    var level by remember { mutableStateOf(lastLineLevel ?: policy.defaultLevel) }
    // A tap while the saved level is still being read wins: the read must not
    // snap the control back to the old level (PR #126 review).
    var touched by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        val saved = LineAlertPreferences.effective(policy)
        if (!touched) {
            level = saved
            lastLineLevel = saved
        }
    }
    val current = level

    Spacer(Modifier.height(24.dp))
    SettingsSectionLabel(SduiConfig.text("settings.line_alerts.title", "Line alerts"))
    // Dimmed while the phone will not deliver anything: a level still set but
    // nothing to hear from it. The control still works, so it is ready when
    // notifications are turned back on.
    SegmentedRow(
        modifier = Modifier.alpha(if (notificationsOn) 1f else 0.5f),
        options = AlertLevel.entries,
        selected = current,
        onSelect = { option ->
            if (option != current) {
                touched = true
                level = option
                lastLineLevel = option
                scope.launch { LineAlertPreferences.set(option) }
                ActivityLog.record(ActivityEvents.SETTINGS_LINE_ALERTS, "level", option.name)
            }
        },
        label = {
            when (it) {
                AlertLevel.SEVERE -> SduiConfig.text("settings.line_alerts.severe", "Severe only")
                AlertLevel.ALL -> SduiConfig.text("settings.line_alerts.all", "All changes")
                AlertLevel.OFF -> SduiConfig.text("settings.line_alerts.off", "Off")
            }
        },
    )
    // Served, like what each level MEANS (notify.line.*Severities), so the
    // words can never describe a policy the backend has since changed. Every
    // variant laid out at once, so switching level never moves the page.
    val off = SduiConfig.text("settings.line_alerts.notifications_off", "Notifications are off, so line alerts cannot reach you.")
    SettingsCaption(
        variants = listOf(policy.copy.levelSevere, policy.copy.levelAll, policy.copy.levelOff, off),
        selected = if (!notificationsOn) 3 else AlertLevel.entries.indexOf(current),
    )
}

/* ── What this screen showed last ─────────────────────────────────────────
 *
 * Process memory only, never saved: what the screen drew last time, so coming
 * back to it (from a station's settings, from the phone's notification page)
 * draws the same page on the first frame instead of an emptier one that grows.
 * Each is replaced by the real value as soon as that is read. The stations are
 * kept per account (never for a signed-out session); the notification
 * permission and the line alert level belong to the phone, not the account,
 * so they carry across accounts on purpose.
 */
private var lastStations: List<HomeStation> = emptyList()
private var lastStationsAccount: String? = null
private var lastNotifyAllowed: Boolean? = null
private var lastLineLevel: AlertLevel? = null

/* ── Layout picker ──────────────────────────────────────────────────────── */

/**
 * List or carousel, drawn rather than described.
 *
 * The same argument as the station card's layout picker: the choice is about
 * what the home screen will LOOK like, and a sentence makes the user build the
 * picture themselves. Two tiny mocks answer it at a glance — three stacked cards
 * against one card with pages either side.
 */
@Composable
private fun LayoutPicker(selected: HomeLayout, onSelect: (HomeLayout) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        HomeLayout.entries.forEach { option ->
            LayoutTile(
                layout = option,
                selected = option == selected,
                onClick = { onSelect(option) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun LayoutTile(
    layout: HomeLayout,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    PickerTile(
        label = SduiConfig.text("settings.home.layout.${layout.name.lowercase()}", layout.label),
        selected = selected,
        onClick = onClick,
        modifier = modifier,
        // The same tick as the Board text tiles below, so the two pickers on
        // this page say "chosen" the same way.
        showTick = true,
    ) {
        Box(modifier = Modifier.fillMaxWidth().height(46.dp), contentAlignment = Alignment.Center) {
            when (layout) {
                HomeLayout.LIST -> ListMock(selected)
                HomeLayout.CAROUSEL -> CarouselMock(selected)
            }
        }
    }
}

/**
 * Three small boards stacked, the top one open: the list, drawn in the same dark
 * panel and amber as the Board text samples so the two pickers look like one set.
 * The boards stay dark in every theme, like the real ones.
 */
@Composable
private fun ListMock(selected: Boolean) {
    Column(
        modifier = Modifier.fillMaxWidth(0.66f).fillMaxHeight(),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        MiniBoard(Modifier.fillMaxWidth().weight(1f), rows = 2, lit = selected)
        repeat(2) {
            MiniBoard(Modifier.fillMaxWidth().height(9.dp), rows = 0, lit = selected)
        }
    }
}

/** One small board centre stage, its neighbours peeking, dots underneath. */
@Composable
private fun CarouselMock(selected: Boolean) {
    val on = MaterialTheme.colorScheme.onBackground
    Column(
        modifier = Modifier.fillMaxWidth().fillMaxHeight(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().weight(1f),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MiniBoard(Modifier.width(6.dp).fillMaxHeight(0.72f), rows = 0, lit = false, faded = true)
            MiniBoard(Modifier.weight(1f).fillMaxHeight(), rows = 3, lit = selected)
            MiniBoard(Modifier.width(6.dp).fillMaxHeight(0.72f), rows = 0, lit = false, faded = true)
        }
        Spacer(Modifier.height(7.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            repeat(3) { i ->
                Box(
                    modifier = Modifier
                        .size(4.dp)
                        .background(
                            if (i == 1) {
                                if (selected) BoardAmber else on.copy(alpha = 0.5f)
                            } else on.copy(alpha = 0.18f),
                            CircleShape,
                        )
                )
            }
        }
    }
}

/**
 * A board in miniature: the dark panel with [rows] amber hairlines for its
 * departures. Lit amber when its tile is chosen, a dim amber otherwise, so an
 * unchosen tile reads as switched off rather than broken.
 */
@Composable
private fun MiniBoard(modifier: Modifier, rows: Int, lit: Boolean, faded: Boolean = false) {
    val amber = if (lit) BoardAmber else BoardAmber.copy(alpha = 0.35f)
    // A hairline round the panel: black on a dark card is otherwise invisible,
    // and on a light card the panel needs no help but the line does no harm.
    val edge = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.18f)
    Column(
        modifier = modifier
            .alpha(if (faded) 0.55f else 1f)
            .background(PanelBg, RoundedCornerShape(4.dp))
            .border(1.dp, edge, RoundedCornerShape(4.dp))
            .padding(horizontal = 5.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
    ) {
        repeat(rows) { i ->
            Box(
                modifier = Modifier
                    // First row the longest, like a destination over its times.
                    .fillMaxWidth(if (i == 0) 0.8f else 0.6f)
                    .height(2.dp)
                    .background(amber, RoundedCornerShape(1.dp))
            )
        }
    }
}

/**
 * The three themes as one row of equal segments.
 *
 * A segmented control rather than a list of rows because the options are three
 * words with three icons and are mutually exclusive — the thing a user wants from
 * this is to see all three and tap one, which a list makes them scroll to do.
 *
 * Icon and label sit on ONE line. Stacked, the row was as tall as a card for a
 * choice that is made once. The control itself is [SegmentedRow], shared with the
 * station screen's expanded/collapsed picker so the two cannot drift apart.
 */
@Composable
private fun ThemeSegmentedRow(selected: AppTheme, onSelect: (AppTheme) -> Unit) {
    SegmentedRow(
        options = AppTheme.entries,
        selected = selected,
        onSelect = onSelect,
        label = { it.displayName },
        icon = {
            when (it) {
                AppTheme.LIGHT -> Icons.Rounded.LightMode
                AppTheme.DARK -> Icons.Rounded.DarkMode
                AppTheme.SYSTEM -> Icons.Rounded.BrightnessAuto
            }
        },
    )
}
