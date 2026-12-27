package com.stationly.app.ui.station

import androidx.compose.foundation.background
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
    var stations by remember { mutableStateOf<List<HomeStation>>(emptyList()) }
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

    Scaffold(
        modifier = Modifier.testTag(TestTags.HomeSettings.SCREEN),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text("Home settings", fontWeight = FontWeight.SemiBold, fontSize = 17.sp) },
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
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState(), enabled = !reordering)
                .padding(horizontal = 16.dp)
                .padding(bottom = 32.dp),
        ) {
            // ── Layout ──
            //
            // First, because it decides what the rest of this screen means: the
            // order below is a top-to-bottom order in a list and a left-to-right
            // one in a carousel, and the per-station Expanded setting only
            // applies to the list.
            SettingsSectionLabel("Layout")
            LayoutPicker(
                selected = homeLayout,
                onSelect = { option ->
                    if (option != homeLayout) {
                        performHaptic(HapticType.TAP)
                        // The repository publishes to the backend itself, so
                        // there is no sync call here — every write through it
                        // syncs, which is the only way a setting cannot be
                        // added without one.
                        scope.launch { UserSettings.setLayout(option) }
                        ActivityLog.record(ActivityEvents.SETTINGS_HOME_LAYOUT, "layout", option.name)
                    }
                },
            )
            SettingsCaption(
                if (homeLayout == HomeLayout.CAROUSEL) "Swipe left and right between stations."
                else "All your stations on one scrolling page."
            )

            Spacer(Modifier.height(28.dp))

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
            if (stations.size > 1) {
                SettingsSectionLabel("Your stations")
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
                    )
                    SettingsCaption("Hold and drag a page left or right. Tap for settings.")
                } else {
                    StationOrderCard(
                        stations = stations,
                        onReorder = reorder,
                        onOpen = openStation,
                        onDraggingChange = draggingChange,
                    )
                    SettingsCaption("Hold and drag to reorder. Tap for settings.")
                }

                Spacer(Modifier.height(28.dp))
            }

            BoardTextSetting(rail = stations.isNotEmpty() && stations.all { it.mode == RailMode.ID })
            Spacer(Modifier.height(28.dp))

            // ── Elsewhere ──
            //
            // No station-wide board section. It held bulk versions of the
            // per-station switches, and each was a second way to set something
            // that already has one home on the station's own settings screen.
            SettingsSectionLabel("More")
            SettingsCard {
                SettingsActionRow(
                    icon = Icons.Rounded.Bedtime,
                    title = "Screensaver",
                    subtitle = "Live departures while charging",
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
                    title = "Widgets",
                    subtitle = if (onManageWidgets != null) "Choose what each widget shows"
                    else "Boards on your Home Screen",
                    onClick = onManageWidgets ?: onOpenWidgetGuide,
                )
                SettingsDivider()
                SettingsActionRow(
                    icon = Icons.Rounded.Notifications,
                    title = "Notifications",
                    // Not "iOS notification settings", which is what this said
                    // while the shared UI only ran on iOS — it is now on screen
                    // in the Android app too. Both platforms open the OS's own
                    // settings, so the copy names neither.
                    subtitle = "Open notification settings",
                    onClick = { openAppNotificationSettings() },
                )
            }
            LineAlertsSetting()

            Spacer(Modifier.height(28.dp))

            // ── Appearance, last ──
            //
            // A theme is set once and then never thought about again, while the
            // station list is the thing someone came here to change. One
            // segmented row rather than three full rows, for the same reason.
            SettingsSectionLabel("Appearance")
            ThemeSegmentedRow(
                selected = themeState.theme,
                onSelect = { option ->
                    if (themeState.theme != option) {
                        performHaptic(HapticType.TAP)
                        themeState.onChange(option)
                    }
                },
            )
            SettingsCaption("The departure board stays dark in every theme.")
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
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        BoardText.entries.forEach { option ->
            PickerTile(
                label = SduiConfig.text("settings.board_text.${option.wire}", option.label),
                selected = option == current,
                onClick = {
                    if (option != current) {
                        performHaptic(HapticType.TAP)
                        scope.launch { UserSettings.setBoardText(option) }
                        ActivityLog.record(ActivityEvents.SETTINGS_BOARD_TEXT, "text", option.wire)
                    }
                },
                modifier = Modifier.weight(1f).testTag(TestTags.HomeSettings.boardText(option.wire)),
                contentPadding = 8.dp,
                showTick = true,
            ) { BoardTextSample(rail, option) }
        }
    }
    SettingsCaption(SduiConfig.text("settings.board_text.caption", "For every board in the app. Dot matrix draws them in lamps, like the signs on a platform."))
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
private fun LineAlertsSetting() {
    if (Platform.getPlatformName() != "Android") return
    val policy = NotificationPolicyStore.current
    if (!policy.enabled) return
    val scope = rememberCoroutineScope()
    var level by remember { mutableStateOf<AlertLevel?>(null) }
    LaunchedEffect(Unit) {
        level = LineAlertPreferences.effective(policy)
    }
    val current = level ?: return

    Spacer(Modifier.height(16.dp))
    SettingsSectionLabel("Line alerts")
    SegmentedRow(
        options = AlertLevel.entries,
        selected = current,
        onSelect = { option ->
            if (option != current) {
                performHaptic(HapticType.TAP)
                level = option
                scope.launch { LineAlertPreferences.set(option) }
            }
        },
        label = {
            when (it) {
                AlertLevel.SEVERE -> "Severe"
                AlertLevel.ALL -> "All"
                AlertLevel.OFF -> "Off"
            }
        },
    )
    SettingsCaption(
        // Served, like what each level MEANS (notify.line.*Severities), so the
        // words can never describe a policy the backend has since changed.
        when (current) {
            AlertLevel.SEVERE -> policy.copy.levelSevere
            AlertLevel.ALL -> policy.copy.levelAll
            AlertLevel.OFF -> policy.copy.levelOff
        },
    )
}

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
    val accent = MaterialTheme.colorScheme.primary
    PickerTile(
        label = layout.label,
        selected = selected,
        onClick = onClick,
        modifier = modifier,
    ) {
        Box(modifier = Modifier.fillMaxWidth().height(58.dp), contentAlignment = Alignment.Center) {
            when (layout) {
                HomeLayout.LIST -> ListMock(accent, selected)
                HomeLayout.CAROUSEL -> CarouselMock(accent, selected)
            }
        }
    }
}

/** Three stacked cards, the top one open. */
@Composable
private fun ListMock(accent: Color, selected: Boolean) {
    val on = MaterialTheme.colorScheme.onBackground
    Column(
        modifier = Modifier.fillMaxWidth(0.66f).fillMaxHeight(),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .background(
                    if (selected) accent.copy(alpha = 0.35f) else on.copy(alpha = 0.16f),
                    RoundedCornerShape(4.dp),
                )
        )
        repeat(2) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(9.dp)
                    .background(on.copy(alpha = 0.14f), RoundedCornerShape(3.dp))
            )
        }
    }
}

/** One card centre stage, its neighbours peeking, dots underneath. */
@Composable
private fun CarouselMock(accent: Color, selected: Boolean) {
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
            Box(
                modifier = Modifier
                    .width(6.dp)
                    .fillMaxHeight(0.72f)
                    .background(on.copy(alpha = 0.14f), RoundedCornerShape(3.dp))
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(
                        if (selected) accent.copy(alpha = 0.35f) else on.copy(alpha = 0.16f),
                        RoundedCornerShape(4.dp),
                    )
            )
            Box(
                modifier = Modifier
                    .width(6.dp)
                    .fillMaxHeight(0.72f)
                    .background(on.copy(alpha = 0.14f), RoundedCornerShape(3.dp))
            )
        }
        Spacer(Modifier.height(7.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            repeat(3) { i ->
                Box(
                    modifier = Modifier
                        .size(4.dp)
                        .background(
                            if (i == 1) {
                                if (selected) accent else on.copy(alpha = 0.5f)
                            } else on.copy(alpha = 0.18f),
                            CircleShape,
                        )
                )
            }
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
