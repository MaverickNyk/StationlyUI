package com.stationly.app.ui.station

import com.stationly.core.config.SduiConfig

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.selection.toggleable
import kotlinx.coroutines.delay
import com.stationly.app.ui.common.pressScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.togetherWith
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.expandVertically
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.draw.clip
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animate
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.rounded.Check
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Velocity
import com.stationly.app.ui.common.SettingsDoneButton
import com.stationly.app.ui.summary.components.OperatorMark
import kotlin.math.roundToInt
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Tune
import com.stationly.app.ui.common.pressHighlight
import com.stationly.app.ui.summary.components.RailOperatorLogos
import com.stationly.app.ui.summary.components.LoadRailOperatorLogos
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ViewHeadline
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material3.AlertDialog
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
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.stationly.app.testing.TestTags
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.stationly.app.platform.HapticType
import com.stationly.app.platform.ModeIconStore
import com.stationly.app.platform.performHaptic
import com.stationly.app.ui.common.AppBusy
import com.stationly.app.ui.common.LoadingOverlay
import com.stationly.app.ui.common.MINI_DEPARTURES
import com.stationly.app.ui.common.MiniBoard
import com.stationly.app.ui.common.MiniBoardDeparture
import com.stationly.app.ui.common.MiniBoardHeader
import com.stationly.app.ui.common.MiniBoardPalette
import com.stationly.app.ui.common.PickerTile
import com.stationly.app.ui.common.SegmentedRow
import com.stationly.app.ui.common.SettingsActionRow
import com.stationly.app.ui.common.SettingsCaption
import com.stationly.app.ui.common.SettingsCard
import com.stationly.app.ui.common.SettingsDivider
import com.stationly.app.ui.common.SettingsSectionLabel
import com.stationly.app.ui.summary.components.lineColorForTheme
import com.stationly.app.ui.theme.DisplayFamily
import com.stationly.app.ui.theme.isDarkTheme
import com.stationly.core.model.user.HomeLayout
import com.stationly.core.model.user.BoardConfig
import com.stationly.core.model.user.BoardView
import com.stationly.app.platform.widgetsAreEditableInApp
import com.stationly.core.repository.UserSettings
import com.stationly.core.model.UserSelection
import com.stationly.core.util.BoardLabels
import com.stationly.core.util.LineShortNames
import com.stationly.core.util.MultiLineBoardProcessor

/**
 * Scroll distance past which the station header collapses.
 *
 * Small on purpose: the header should shrink as soon as the page moves at all,
 * because the reason it shrinks is to give the settings the screen. A larger
 * value spends the first section of the page on a header nobody is reading any
 * more.
 *
 * In **dp**, converted at the call site. It was a raw pixel constant, which is a
 * different distance on every device — roughly 3x tighter on a 3x screen than on
 * the 1x one the number was chosen against.
 */
private val HEADER_COLLAPSE_DISTANCE = 6.dp

/**
 * Everything about ONE station, on its own screen.
 *
 * A screen rather than the popover this replaced. Three of the four things here
 * need more room than a menu row gives: the layout choice is best made by
 * SEEING the two layouts, the boards list is a list, and deleting a station is
 * destructive enough to deserve a page it cannot be tapped into by accident.
 *
 * @param stationId the GROUPING id (hub) — see [StationSettingsViewModel].
 * @param stationName carried in rather than looked up so the screen has a title
 *   on its first frame, before its own repository read returns.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StationSettingsScreen(
    stationId: String,
    stationName: String,
    mode: String,
    onBack: () -> Unit,
    /**
     * Open the line picker. The line id is non-null when the user tapped ONE
     * board's row, so the picker can open already expanded on it instead of
     * making them find it again — the filter lives two taps inside that line.
     */
    onEditLines: (String?) -> Unit,
    /**
     * Put a widget for THIS station on the home screen, or null where the
     * platform cannot.
     *
     * **The Android front door, and iOS has no equivalent.** The moment somebody
     * wants a widget is while they are looking at a station — right here — and
     * Android's `requestPinAppWidget` lets the app act on it: the launcher shows
     * a confirm dialog and the widget arrives already showing this station. An
     * iOS app cannot place a widget at all, so its users must go to the home
     * screen and find Stationly in the widget gallery; a row promising otherwise
     * would be a row that lies.
     *
     * Null on iOS, and also on an Android launcher that refuses pin requests —
     * the host asks before passing one. Hidden rather than disabled: an action
     * that cannot happen is not a feature that is switched off, it is a feature
     * that is absent.
     */
    onAddWidget: (() -> Unit)? = null,
    /**
     * Open the settings for the widget ALREADY showing this station.
     *
     * Separate from [onAddWidget] because they are different verbs and the row
     * picks between them on [widgetPlacement]. Null on a platform that cannot
     * edit a placed widget's settings from inside the app — see
     * `widgetsAreEditableInApp`.
     */
    onOpenWidgetSettings: (() -> Unit)? = null,
    /** What the app knows about widgets showing this station. */
    widgetPlacement: com.stationly.core.model.user.WidgetPlacement =
        com.stationly.core.model.user.WidgetPlacement(),
    viewModel: StationSettingsViewModel = viewModel(key = "station-settings-$stationId") {
        StationSettingsViewModel(stationId)
    },
) {
    val boards by viewModel.boards.collectAsStateWithLifecycle()
    val configs by viewModel.configs.collectAsStateWithLifecycle()
    val deleted by viewModel.deleted.collectAsStateWithLifecycle()
    // Deleting a board tears down its stream subscriptions and its widget rows,
    // which is not instant. Every control that could start another one is held
    // shut until it finishes — a second tap would race the `remaining` list the
    // teardown is computed from.
    val isDeleting by viewModel.isDeleting.collectAsStateWithLifecycle()
    val homeLayout by UserSettings.layout.collectAsStateWithLifecycle()
    // Whether a home-screen widget is showing this station, so the delete
    // confirmation can say what deleting it does to that widget. Absent means
    // not placed: the probe replaces this map wholesale and is never allowed to
    // report a FAILED look as an empty one, so a missing entry is an answer
    // rather than an unknown. See [WidgetPlacement].
    val widgets by UserSettings.widgets.collectAsStateWithLifecycle()
    val onHomeScreen = widgets[stationId]?.placed == true
    val platforms by viewModel.platforms.collectAsStateWithLifecycle()
    val stops by viewModel.stops.collectAsStateWithLifecycle()
    // Defaulted ONCE, here, so every control below reads the same thing the home
    // screen does. Rows equal to the defaults are dropped on write, so a board
    // nobody has configured is ABSENT from this map — and reading a field off it
    // with `?.` resolves every default to false. That cost real behaviour once:
    // the screen showed "Collapsed" selected while the home screen opened the
    // station expanded, and because the picker ignores a tap on the
    // already-selected segment, the user could not collapse it without first
    // tapping Expanded.
    val config = configs[stationId] ?: BoardConfig()
    val startExpanded = config.expanded
    // National Rail: no countdown hero, no platform blocks and one board per
    // station, so the layout, arrangement and line sections are TfL settings
    // that would change nothing there.
    val isRail = com.stationly.core.model.RailMode.isRail(mode, boards.firstOrNull()?.line)
    val railPreview by viewModel.railPreview.collectAsStateWithLifecycle()
    val isDark = isDarkTheme()

    // Re-read the boards whenever this screen comes back to the front — the
    // line picker edits them through its OWN repository instance, so returning
    // from it would otherwise show the list as it was before the edit. Same
    // ON_RESUME hook the home screen uses, for the same reason.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) viewModel.refresh()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var confirmDelete by remember { mutableStateOf(false) }
    var boardToDelete by remember { mutableStateOf<UserSelection?>(null) }
    // One `isDeleting` flag covers both kinds of delete, so the words are chosen
    // when the user confirms rather than inferred afterwards from state that has
    // already been cleared.
    var deleteLabel by remember { mutableStateOf("Removing…") }

    // The station this screen is about no longer exists, so neither should the
    // screen. Covers both routes out: deleting the station outright, and
    // deleting its last remaining board one at a time.
    //
    // The overlay is HANDED OVER before the pop, not dropped with it. This
    // screen's own `LoadingOverlay` below dies with the screen, so the user was
    // covered for the teardown and then uncovered for the arrival — the home
    // screen re-reading its repository, the remaining cards re-flowing into the
    // deleted one's space, the pager clamping to page zero. `AppBusy` is drawn
    // above the whole NavHost and is cleared by the home screen on entry, so the
    // two halves are one cover. See [AppBusy].
    LaunchedEffect(deleted) {
        if (!deleted) return@LaunchedEffect
        AppBusy.begin(deleteLabel)
        onBack()
    }

    // ── Which station am I editing? ──
    //
    // This screen is a long scroll — how it opens, what the card shows, board
    // arrangement, every line, delete — and the station used to be named only at
    // the very top of it, gone by the second section. Every heading below reads
    // the same whichever station you are on, so a user who scrolled had nothing
    // on screen telling them which of their stations they were about to change,
    // or delete.
    //
    // ## The header does not change into something else
    // It is the SAME block throughout — roundel, name, line tags — and scrolling
    // only makes it smaller and moves it to the centre. An earlier attempt faded
    // a plain text title into the app bar instead, which meant the thing you
    // scrolled away from and the thing you ended up with were two different
    // objects that happened to share a word.
    //
    // ## Two states, not a per-frame transform
    // The size is animated between an expanded and a collapsed state rather than
    // driven continuously from the scroll offset. Continuous would recompose the
    // header on every frame of every scroll, for a header that is only ever read
    // at one end or the other. Type and icon sizes are INTERPOLATED rather than
    // scaled with `graphicsLayer`, because a scaled font is a soft font and this
    // one comes to rest small.
    //
    // One threshold and a pure predicate. A two-threshold latch would need state
    // written from inside `derivedStateOf`, which is allowed to re-evaluate
    // whenever it likes — and the 220ms tween already absorbs the jitter a latch
    // would have been for.
    val scrollState = rememberScrollState()
    val collapseAfterPx = with(LocalDensity.current) { HEADER_COLLAPSE_DISTANCE.toPx() }
    val collapsedHeader by remember(collapseAfterPx) {
        derivedStateOf { scrollState.value > collapseAfterPx }
    }
    val headerT by animateFloatAsState(
        targetValue = if (collapsedHeader) 1f else 0f,
        animationSpec = tween(220),
        label = "station_header_collapse",
    )

    // Done in reach at every scroll position (owner, 2026-12-24: "they don't
    // always have to scroll all the way down"). Served, so "end" puts it back
    // after Delete without a release.
    val donePinned = com.stationly.core.config.SduiConfig.text("settings.done.placement", "pinned") != "end"

    Scaffold(
        modifier = Modifier.testTag(TestTags.StationSettings.SCREEN),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            // The bar carries the back button and nothing else. The station is
            // named by the header BELOW it, which is the same block whether the
            // page is scrolled or not — see the note at [collapsedHeader].
            Column {
                CenterAlignedTopAppBar(
                    title = {},
                    navigationIcon = {
                        IconButton(onClick = onBack, modifier = Modifier.testTag(TestTags.StationSettings.BACK)) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back")
                        }
                    },
                    colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                        containerColor = Color.Transparent,
                    ),
                )
                // Not on a rail station: the live board under the bar names the
                // station in its own header, and a second name above it was the
                // same words twice and a hundred points of a small screen.
                if (!isRail) StationIdentity(
                    stationName = stationName,
                    mode = mode,
                    boards = boards,
                    isDark = isDark,
                    collapse = headerT,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
        },
        bottomBar = {
            // Gone while a delete is under way: the cover over the page stops
            // at this bar, and a Done tapped mid-teardown would race its pop.
            if (donePinned && !isDeleting && !deleted) {
                DoneBar(ruled = scrollState.canScrollForward, onDone = onBack)
            }
        },
    ) { padding ->
      androidx.compose.foundation.layout.BoxWithConstraints(modifier = Modifier.fillMaxSize().padding(padding)) {
       // Most of a tall phone's page for the board, less of a small one's, so
       // the settings under it always have room to be read and reached.
       val previewHeight = (maxHeight * RAIL_PREVIEW_SHARE).coerceIn(RAIL_PREVIEW_LEAST, RAIL_PREVIEW_MOST)
       // ── The held board gives way as the settings scroll ──
       //
       // At rest it is the whole board. As the settings scroll it shrinks as a
       // whole, smaller and smaller around its top, the way a messaging app's
       // profile photo does (owner, 2026-12-24: "it minimises it ... in a very
       // smooth way"), so more of the settings show and the board is still all
       // there, in miniature. The scroll goes to the board first and then to the
       // settings, both ways; let go between the two, it settles. The board is
       // laid out once, at its full size: only its scale moves, so nothing in
       // it reflows. Back at the top of the page it is whole again by itself
       // (owner: "no need for a button").
       val previewProgress = remember { mutableFloatStateOf(0f) }
       val previewNatural = remember { mutableFloatStateOf(0f) }
       val previewCollapse = remember {
           PreviewCollapse(
               progress = previewProgress,
               mostPx = { previewNatural.floatValue },
               leastPx = { previewNatural.floatValue * RAIL_PREVIEW_MIN_SCALE },
               atTop = { scrollState.value == 0 },
           )
       }
        // ── The board itself, live, above everything ──
        //
        // National Rail (owner, 2026-12-22: settings that look and feel the
        // best they can): the station's own board, drawn with the choices on
        // this screen, held in place while they scroll under it. Every choice
        // below shows its effect here the moment it is made, the way the
        // Android widget's settings show the widget.
        val preview = railPreview
        val showPreview = isRail && !preview.isNullOrEmpty()
        // Where it is held depends on the window. On top suits a phone held
        // upright. A wide one (a phone on its side, a tablet, a Fold opened)
        // has it beside the settings at the page's full height: on top, a
        // phone on its side left the settings a strip one row high and the
        // board one train with its stops cut in half (Fold, 2026-12-23). A
        // short upright one (split screen) cannot spare a held board, so
        // there it leads the settings and scrolls away with them.
        val beside = showPreview && maxWidth >= RAIL_PREVIEW_BESIDE_WIDTH
        val pinned = showPreview && !beside && maxHeight >= RAIL_PREVIEW_PIN_HEIGHT
        val besideHeight = maxHeight - RAIL_PREVIEW_PAD_TOP - RAIL_PREVIEW_PAD_BOTTOM
        val settings: @Composable (Modifier) -> Unit = { placed ->
        Column(
            modifier = placed
                .verticalScroll(scrollState)
                .padding(horizontal = 16.dp)
                .padding(bottom = 32.dp),
        ) {
            if (showPreview && !beside && !pinned) {
                RailSettingsPreview(
                    stationName, mode, preview.orEmpty(), config, height = RAIL_PREVIEW_MOST,
                    modifier = Modifier.fillMaxWidth().padding(top = RAIL_PREVIEW_PAD_TOP, bottom = RAIL_PREVIEW_PAD_BOTTOM),
                    rowsScroll = false,
                )
            }
            // No station identity here: it is pinned in the top bar, so it stays
            // legible for the whole scroll rather than being the thing that
            // scrolls away first.
            Spacer(Modifier.height(8.dp))

            // ── The widget, first ──────────────────────────────────────────
            //
            // At the TOP because this is the moment the want exists: somebody
            // looking at a station's settings is looking at the station, and
            // "put this on my home screen" is the thing they are most likely to
            // have come here for. It sat under the board arrangement and above
            // Delete, which is where settings go to be undiscovered.
            //
            // ## It knows whether this station already HAS one
            // The app tracks every placed widget and the station it shows
            // (`UserSettings.widgets`, kept current by the placement probe), so
            // this row does not have to offer "add" to somebody who added one
            // months ago. When a widget exists the row goes to THAT widget's
            // settings; when none does, it offers to make one. One row, two
            // honest states, rather than one row that is wrong half the time.
            // The home screen's two questions: a widget for this station, and
            // whether its card opens. The widget comes first on every station
            // (owner, 2026-12-24: "keep widget add to home screen on top"); how
            // it opens follows the board's own choices on a rail one.
            val widgetSection: @Composable ColumnScope.() -> Unit = {
            if (onAddWidget != null || onOpenWidgetSettings != null) {
                val placement = widgetPlacement
                val hasWidget = placement.placed
                // `families` is one entry per widget showing this station, so
                // its size is how many there are. `placed` is the question the
                // row actually asks; the count only changes the wording.
                val widgetCount = placement.families.size
                SettingsSectionLabel("Home screen")
                SettingsCard {
                    SettingsActionRow(
                        icon = Icons.Rounded.GridView,
                        title = if (hasWidget) "Widget settings" else "Add to Home Screen",
                        subtitle = when {
                            widgetCount > 1 -> "$widgetCount widgets show this station"
                            hasWidget -> "Choose what this station's widget shows"
                            else -> "A widget showing this station's live departures"
                        },
                        onClick = {
                            if (hasWidget) onOpenWidgetSettings?.invoke()
                            else onAddWidget?.invoke()
                        },
                    )
                }
                Spacer(Modifier.height(28.dp))
            }
            }
            val opensSection: @Composable ColumnScope.() -> Unit = {

            // ── How this station appears on the home screen ──
            //
            // These two first and together, because they are one subject: does
            // it open, and what is in it when it does. They used to sit at
            // opposite ends of this screen with the board settings between them,
            // which put the two halves of one question two scrolls apart.
            //
            // ⚠️ Shown on BOTH home layouts, including the carousel.
            //
            // It used to be hidden whenever the home screen was a carousel, on
            // the reasoning that a station with a page to itself has nothing to
            // collapse. True, and still the wrong call: a user who went looking
            // for a setting they had seen before found the section simply gone,
            // with nothing to say why or where it went. A setting that is not in
            // force is a setting to explain, not one to hide — and switching the
            // home screen back to a list is one tap away, at which point the
            // choice made here applies immediately.
            run {
                // Two named states rather than a switch. "Open by default" made
                // the user work out what its off position meant, and the answer
                // (collapsed to its next departures, not hidden) is not obvious
                // enough to leave unsaid. Both words are on screen now.
                //
                // "When the app opens" named the MOMENT and left the setting
                // itself unlabelled, so the two words underneath had to carry
                // both what they were and when they applied. "Default view" then
                // named the setting but in the app's vocabulary rather than the
                // user's. This heading is a plain description of what the choice
                // below decides, and the captions say what each one does.
                //
                // No "Pin to top" here any more. Every station's settings screen
                // offered it, so every station could be pinned, and a rank that
                // everything can claim ranks nothing. Ordering moved to home
                // settings, where the stations are shown as one list and dragged
                // into the sequence the user wants.
                SettingsSectionLabel("How this station opens")
                ExpansionPicker(
                    startExpanded = startExpanded,
                    // ⚠️ NO "only if it changed" guard here, and that is the
                    // whole fix.
                    //
                    // This picker shows the stored DEFAULT. The card on the home
                    // screen shows the live SESSION, which outranks the default
                    // the moment the user touches a chevron. The two therefore
                    // disagree routinely — a station stored as Collapsed can be
                    // sitting open right now — and the guard swallowed exactly
                    // the tap that mattered: the user sees "Collapsed" already
                    // selected, taps it to collapse the card they can picture,
                    // and nothing at all is dispatched.
                    //
                    // A tap is an instruction about the board, not a diff against
                    // a stored value. The ViewModel still skips the WRITE when
                    // nothing changed.
                    onChoose = { wanted ->
                        performHaptic(HapticType.TAP)
                        viewModel.setExpanded(wanted)
                    },
                )
                // Both sentences are measured, so the page does not move when
                // the choice changes — see the list overload of SettingsCaption.
                SettingsCaption(
                    variants = listOf(
                        "Shows the next departure each way. Tap the card for the full board.",
                        "Shows the full board as soon as the app opens.",
                    ),
                    selected = if (startExpanded) 1 else 0,
                )
                if (homeLayout == HomeLayout.CAROUSEL) {
                    // Says what is true rather than removing the control: on a
                    // carousel every station already fills its own page, so this
                    // choice is stored and waiting rather than ignored.
                    SettingsCaption(
                        "Home is in Carousel, where every board opens in full. " +
                            "This choice counts in List."
                    )
                }

                Spacer(Modifier.height(28.dp))
            }
            }
            widgetSection()
            if (!isRail) opensSection()

            // ── National Rail: two groups ──────────────────────────────────
            //
            // Which trains, then how the board draws them: a card each and a
            // row per choice, so the page reads as two short lists instead of
            // a heading over every control (owner, 2026-12-24, from the
            // wireframes: "looks good neat"). A row that would change nothing
            // here is left out: companies where one company runs every train,
            // trains each way where the board does not split.
            if (isRail) {
                LoadRailOperatorLogos()
                val railChoices by viewModel.railChoices.collectAsStateWithLifecycle()
                val picked = config.railCompanies.map { it.uppercase() }
                val offersCompanies = railChoices.size >= 2 || picked.isNotEmpty()
                // "Choose" is somewhere to be before anything is picked, so it is
                // the screen's to hold rather than the config's: nothing picked
                // is every train, whichever segment is lit.
                var choosing by rememberSaveable(stationId) { mutableStateOf(picked.isNotEmpty()) }
                LaunchedEffect(picked.isNotEmpty()) { if (picked.isNotEmpty()) choosing = true }
                // What "All trains" cleared, so Choose puts it straight back.
                var stash by remember(stationId) { mutableStateOf(emptyList<String>()) }
                // The plates file in when Choose is tapped, not every time the
                // page opens with it already chosen.
                var platesArrive by remember { mutableStateOf(false) }

                SettingsSectionLabel(railText("group.trains", "Which trains"))
                SettingsCard {
                    RailValueRow(
                        label = railText("dest.label", "Going to"),
                        // The places alone: "Going to: Luton", not the board's
                        // "Calling at Luton" again.
                        value = run {
                            val anywhere = railText("dest.anywhere", "Anywhere")
                            boards.firstOrNull()?.let {
                                com.stationly.app.ui.util.RailCopy.goingTo(it, anywhere, railText("dest.ends_at", "Ends at {places}"))
                            } ?: anywhere
                        },
                        tag = TestTags.StationSettings.GOING_TO,
                        onClick = { onEditLines(com.stationly.core.model.RailMode.ID) },
                    )
                    if (offersCompanies) {
                        GroupDivider()
                        RailGroupRow(label = railText("companies.label", "Operators")) {
                            SegmentedRow(
                                options = listOf(false, true),
                                selected = choosing,
                                onSelect = { wantsChoose ->
                                    if (wantsChoose != choosing) {
                                        choosing = wantsChoose
                                        platesArrive = wantsChoose
                                        if (!wantsChoose && picked.isNotEmpty()) {
                                            stash = picked
                                            viewModel.setRailCompanies(emptyList())
                                        } else if (wantsChoose && picked.isEmpty()) {
                                            val back = stash.filter { code -> railChoices.any { it.badge.code == code } }
                                            if (back.isNotEmpty()) viewModel.setRailCompanies(back)
                                        }
                                    }
                                },
                                label = { if (it) railText("companies.choose", "Choose") else railText("companies.all", "All trains") },
                                optionTag = { "${TestTags.StationSettings.COMPANIES_MODE}.${if (it) "choose" else "all"}" },
                            )
                            AnimatedVisibility(
                                visible = choosing,
                                enter = expandVertically(spring(dampingRatio = 1f, stiffness = Spring.StiffnessMediumLow)) +
                                    fadeIn(tween(200, delayMillis = 40)),
                                exit = shrinkVertically(spring(dampingRatio = 1f, stiffness = Spring.StiffnessMedium)) +
                                    fadeOut(tween(120)),
                            ) {
                                RailCompanyPlates(
                                    choices = railChoices,
                                    picked = picked,
                                    arrive = platesArrive,
                                    onToggle = { code ->
                                        performHaptic(HapticType.TAP)
                                        viewModel.setRailCompanies(if (code in picked) picked - code else picked + code)
                                    },
                                    modifier = Modifier.padding(top = 12.dp),
                                )
                            }
                        }
                    }
                }
                // A company that runs here: naming the Elizabeth line at St Pancras read as a mistake.
                val example = railChoices.firstOrNull()?.badge?.name?.let { if (it.endsWith(" line")) "the $it" else it }
                SettingsCaption(
                    variants = if (offersCompanies) {
                        listOf(
                            if (example != null) {
                                railText("companies.caption_all", "Every operator that runs here. Choose to keep only the trains you take, like just {company}.", "company" to example)
                            } else {
                                railText("companies.caption_all_plain", "Every operator that runs here. Choose to keep only the trains you take.")
                            },
                            railText("companies.caption_choose", "Tap the operators you travel with. Until you pick one, every train shows."),
                            railText("companies.caption_picked", "Only the operators you picked. Tap one to add it or take it off."),
                        )
                    } else {
                        listOf(railText("dest.subtitle", "Every train, or only the ones calling where you're going"))
                    },
                    selected = when {
                        !offersCompanies || !choosing -> 0
                        picked.isEmpty() -> 1
                        else -> 2
                    },
                )
                // Behind a backend flag (owner, 2026-12-22): hidden, it leaves
                // no train off either (RailBoard.walkMin), and a time saved
                // comes back with it.
                val flagsOn by com.stationly.core.config.FeatureFlags.on.collectAsState()
                if (com.stationly.core.config.FeatureFlags.RAIL_WALK_TIME in flagsOn) {
                    Spacer(Modifier.height(28.dp))
                    // Trains you could not catch, left off on every surface
                    // (RailBoard.reachable, and the iOS widget's twin as the
                    // minutes pass). Stops five minutes apart, Off to 30.
                    val walkMin = config.railWalkMin.coerceIn(0, com.stationly.core.util.RailBoard.MAX_WALK_MIN)
                    val walkStops = com.stationly.core.util.RailBoard.MAX_WALK_MIN / 5
                    SettingsSectionLabel(if (walkMin > 0) railText("walk.title_set", "{min} min to get here", "min" to walkMin.toString()) else railText("walk.title", "Time to get here"))
                    DepthSlider(
                        rows = ((walkMin + 2) / 5).coerceIn(0, walkStops),
                        label = railText("walk.title", "Time to get here"),
                        onChange = { viewModel.setRailWalkMin(it * 5) },
                        min = 0,
                        max = walkStops,
                        labelOf = { if (it == 0) railText("walk.off", "Off") else (it * 5).toString() },
                        valueText = { if (it == 0) railText("walk.off", "Off") else railText("walk.value", "{min} minutes", "min" to (it * 5).toString()) },
                    )
                    SettingsCaption(
                        variants = listOf(
                            railText("walk.caption_off", "Every train shows. Set how long it takes you to get here, and trains you would miss come off the board."),
                            railText("walk.caption_on", "Trains leaving in under {min} min come off the board, the widget and the screensaver, so the first one you see is one you can catch.", "min" to walkMin.toString()),
                        ),
                        selected = if (walkMin > 0) 1 else 0,
                    )
                }
                Spacer(Modifier.height(28.dp))
                SettingsSectionLabel(railText("group.board", "The board"))
                // Only where the board splits by direction: on a board that is
                // one list the slider would change nothing.
                // Keyed on the flags too: walk time and the rail switch change the
                // trains shown, and can flip while this screen is open (PR #126 review).
                // [flagsOn] is read above, for the walk time row.
                val splits = remember(preview, config.railCompanies, config.railWalkMin, flagsOn) {
                    preview?.let { railBoardSplits(it, config) } ?: false
                }
                SettingsCard {
                    RailGroupRow(label = railText("lead.title", "Next train")) {
                        SegmentedRow(
                            // Large first: it is the default (owner, 2026-12-22).
                            options = listOf(true, false),
                            selected = config.railLead,
                            onSelect = { if (it != config.railLead) viewModel.setRailLead(it) },
                            label = { if (it) railText("lead.large", "Large") else railText("lead.list", "In the list") },
                            icon = { if (it) Icons.Rounded.ViewAgenda else Icons.Rounded.ViewHeadline },
                            iconRotation = { 0f },
                        )
                        GroupCaption(
                            variants = listOf(
                                railText("lead.large_caption", "The next train leads in bold, with its stops scrolling under it."),
                                railText("lead.list_caption", "Every train is one row. The strip at the bottom says where the next one calls."),
                            ),
                            selected = if (config.railLead) 0 else 1,
                        )
                    }
                    AnimatedVisibility(
                        visible = splits,
                        enter = expandVertically(spring(dampingRatio = 1f, stiffness = Spring.StiffnessMediumLow)) + fadeIn(tween(200)),
                        exit = shrinkVertically(spring(dampingRatio = 1f, stiffness = Spring.StiffnessMedium)) + fadeOut(tween(120)),
                    ) {
                        Column {
                            GroupDivider()
                            RailGroupRow(
                                label = railText("each_way.label", "Trains each way"),
                                value = {
                                    CountValue(config.railEachWayCap) { n ->
                                        railText("each_way.value", "Up to {count}", "count" to n.toString())
                                    }
                                },
                            ) {
                                DepthSlider(
                                    rows = config.railEachWayCap,
                                    label = railText("each_way.label", "Trains each way"),
                                    onChange = { viewModel.setRailRowsEachWay(it) },
                                    min = com.stationly.core.model.user.BoardConfig.MIN_RAIL_ROWS_EACH_WAY,
                                    max = com.stationly.core.model.user.BoardConfig.MAX_RAIL_ROWS_EACH_WAY,
                                )
                                GroupCaption(
                                    listOf(railText("each_way.caption", "The next train counts as one. More looks further ahead, fewer keeps the board short.")),
                                    0,
                                )
                            }
                        }
                    }
                    // Only where the board will show more than one company: at
                    // Bicester (all Chiltern), or with one company picked, there
                    // is nothing to tab between.
                    val shownCompanies = if (picked.isEmpty()) railChoices.size
                        else picked.count { code -> railChoices.any { it.badge.code == code } }
                    AnimatedVisibility(
                        visible = shownCompanies >= 2,
                        enter = expandVertically(spring(dampingRatio = 1f, stiffness = Spring.StiffnessMediumLow)) + fadeIn(tween(200)),
                        exit = shrinkVertically(spring(dampingRatio = 1f, stiffness = Spring.StiffnessMedium)) + fadeOut(tween(120)),
                    ) {
                      Column {
                        GroupDivider()
                        // One switch where there were "Tabs | Pages" (owner,
                        // 2026-12-24: a toggle, in plain words). On: the board
                        // turns to each company in turn; off: it stays on All.
                        RailToggleRow(
                            label = railText("pages.toggle", "Show each operator in turn"),
                            checked = config.railCompanyPages,
                            onChange = { on ->
                                if (on != config.railCompanyPages) {
                                    performHaptic(HapticType.TAP)
                                    viewModel.setRailCompanyPages(on)
                                }
                            },
                            tag = TestTags.StationSettings.COMPANY_PAGES,
                        ) {
                            GroupCaption(
                                variants = listOf(
                                    railText("pages.caption_off", "The board stays on All. Tap an operator above it to see just its trains."),
                                    railText("pages.caption_on", "The board turns to each operator every 10 seconds, like a station display."),
                                ),
                                selected = if (config.railCompanyPages) 1 else 0,
                            )
                        }
                      }
                    }
                }
                Spacer(Modifier.height(28.dp))
            }
            if (isRail) opensSection()
            if (!isRail) {
            SettingsSectionLabel("What the card shows")
            LayoutPicker(
                view = config.view,
                onChoose = {
                    if (it != config.view) {
                        performHaptic(HapticType.TAP)
                        viewModel.setView(it)
                    }
                },
            )
            // Says what each choice GIVES you, in the order you are choosing
            // between them. The old copy ("the countdown shows the soonest
            // train") described the thing rather than the decision, and its
            // second half — "the board gets its space" — never said that the
            // space buys real departure rows.
            //
            // ⚠️ One variant per [BoardView], in enum order — `selected` is an
            // index into `BoardView.entries`. There used to be a third variant
            // here, left behind when a third view was removed, and nothing could
            // ever select it: `indexOf` only ever returns 0 or 1. A list longer
            // than the enum is dead copy that reads as live copy.
            SettingsCaption(
                variants = listOf(
                    "The soonest departure is called out above the board, counting down.",
                    "No countdown above the board. That space becomes more departures.",
                ),
                selected = BoardView.entries.indexOf(config.view),
            )

            Spacer(Modifier.height(28.dp))

            // ── How the board itself is arranged ──
            //
            // Below the two above because it is a narrower question: those decide
            // where this station appears and what it contains, this decides what
            // the panel inside it does with the departures. Everything after is
            // about lines and deletion, which is different again.
            //
            // The grouping is not among these settings and must not become one —
            // BoardConfig in core carries the argument.
            BoardArrangementSection(
                prefs = config,
                platforms = platforms,
                stops = stops,
                // In selection order, which is the order the pills and the
                // boards list are already in. The picker is one more place the
                // user's own sequence should survive.
                lines = boards.map { it.line }.distinct(),
                isBus = MultiLineBoardProcessor.isBus(mode),
                onRowsPerPlatform = viewModel::setRowsPerPlatform,
                onPin = viewModel::setPin,
            )

            Spacer(Modifier.height(28.dp))

            // ── Boards ──
            SettingsSectionLabel("Lines and directions")
            SettingsCard {
                // Grouped by LINE, with a row per direction underneath.
                //
                // A flat list repeated the line name once per direction —
                // "Victoria, Victoria" — which reads as a duplicate rather than
                // as two boards, and gave the user two identical-looking rows to
                // choose between when they wanted to delete one of them. The
                // direction is the entire difference, so the direction is what
                // the deletable row is labelled with.
                //
                // `groupBy` keeps first-encounter order, so the lines stay in
                // the order they were picked.
                boards.groupBy { it.line }.forEach { (line, lineBoards) ->
                    LineGroup(
                        line = line,
                        boards = lineBoards,
                        color = lineColorForTheme(line, isDark),
                        onEditLine = { onEditLines(line) },
                        // The last board IS the station: removing it here would
                        // silently delete the station from a row that does not
                        // say so. Delete Station below is where that decision
                        // belongs, and it asks first.
                        onDeleteBoard = if (boards.size > 1 && !isDeleting) {
                            { boardToDelete = it }
                        } else null,
                    )
                    SettingsDivider()
                }
                SettingsActionRow(
                    icon = Icons.Rounded.Tune,
                    title = "Add or edit lines",
                    subtitle = "Add a line, change a direction, or set a filter",
                    onClick = { onEditLines(null) },
                )
            }

            Spacer(Modifier.height(28.dp))
            } // !isRail

            // ── Danger ──
            // "Delete", matching the row inside it and the dialog it opens. It
            // read "Remove" while everything under it said delete, which is two
            // words for one irreversible action.
            SettingsSectionLabel("Delete")
            SettingsCard(borderColor = MaterialTheme.colorScheme.error.copy(alpha = 0.28f)) {
                SettingsActionRow(
                    icon = Icons.Rounded.DeleteOutline,
                    title = "Delete this station",
                    // The same words as the dialog it opens (UX review round 2).
                    subtitle = if (boards.size == 1) {
                        SduiConfig.text("settings.delete.row_sub", "Removes its board. You can add it back any time.")
                    } else {
                        SduiConfig.text("settings.delete.row_sub_many", "Removes all {count} boards. You can add them back any time.", "count" to boards.size.toString())
                    },
                    tint = MaterialTheme.colorScheme.error,
                    enabled = !isDeleting,
                    testTag = TestTags.StationSettings.DELETE,
                    onClick = { confirmDelete = true },
                )
            }
            // Every choice above is kept the moment it is made; Done says so,
            // and is the way out for those who look for one (owner, 2026-12-24).
            // Pinned under the page (the bottom bar) unless served as "end".
            if (!donePinned) {
                Spacer(Modifier.height(36.dp))
                SettingsDoneButton(
                    label = com.stationly.core.config.SduiConfig.text("settings.done", "Done"),
                    savedLabel = com.stationly.core.config.SduiConfig.text("settings.saved", "Saved"),
                    onDone = onBack,
                    testTag = TestTags.StationSettings.DONE,
                )
            }
        }
        }
        if (beside) {
            Row(Modifier.fillMaxSize()) {
                RailSettingsPreview(
                    stationName, mode, preview.orEmpty(), config, height = besideHeight,
                    modifier = Modifier.weight(1f).fillMaxHeight()
                        .padding(start = 16.dp, end = 12.dp, top = RAIL_PREVIEW_PAD_TOP, bottom = RAIL_PREVIEW_PAD_BOTTOM),
                )
                PreviewRule(Modifier.width(1.dp).fillMaxHeight())
                settings(Modifier.weight(1f).fillMaxHeight())
            }
        } else {
            // The shrink is the whole page's, the held board's included: a drag
            // that starts on the board shrinks it and then scrolls the settings,
            // exactly as one that starts on the settings does (owner, 2026-12-25:
            // "when we touch it and scroll from there that should also be possible").
            Column(Modifier.fillMaxSize().then(if (pinned) Modifier.nestedScroll(previewCollapse) else Modifier)) {
                if (pinned) {
                    Column(
                        Modifier.fillMaxWidth()
                            .scrollable(
                                state = scrollState,
                                orientation = androidx.compose.foundation.gestures.Orientation.Vertical,
                                // A finger moves with the content, as verticalScroll has it.
                                reverseDirection = androidx.compose.foundation.gestures.ScrollableDefaults.reverseDirection(
                                    androidx.compose.ui.platform.LocalLayoutDirection.current,
                                    androidx.compose.foundation.gestures.Orientation.Vertical,
                                    reverseScrolling = false,
                                ),
                            )
                            .padding(horizontal = 16.dp)
                            .padding(top = RAIL_PREVIEW_PAD_TOP, bottom = RAIL_PREVIEW_PAD_BOTTOM),
                    ) {
                        PreviewHeading()
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .testTag(TestTags.StationSettings.PREVIEW)
                                .layout { measurable, constraints ->
                                    val board = measurable.measure(constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity))
                                    val scale = previewCollapse.scale()
                                    layout(board.width, (board.height * scale).roundToInt()) {
                                        board.placeWithLayer(0, 0) {
                                            scaleX = scale
                                            scaleY = scale
                                            transformOrigin = TransformOrigin(0.5f, 0f)
                                        }
                                    }
                                },
                        ) {
                            RailSettingsPreview(
                                stationName, mode, preview.orEmpty(), config, height = previewHeight,
                                modifier = Modifier.fillMaxWidth()
                                    .onSizeChanged { previewNatural.floatValue = it.height.toFloat() },
                                rowsScroll = false,
                            )
                        }
                    }
                    // Marks where the controls start scrolling under it.
                    PreviewRule(Modifier.fillMaxWidth().height(1.dp))
                }
                settings(Modifier.fillMaxWidth().weight(1f))
            }
        }

        // ── Cover the delete ──
        //
        // Deleting tears down stream subscriptions, unsubscribes push topics,
        // clears the board's widget rows and rewrites the selection table, then
        // pops this screen. Uncovered, that read as the page juddering: rows
        // vanishing one at a time under the finger, the list reflowing, the
        // header resizing as the line tags go, and only then the navigation.
        //
        // Held up through `deleted` as well as `isDeleting`. The work finishes
        // slightly before the pop lands, and dropping the overlay in that gap
        // shows the half-emptied screen for a frame or two — which is the exact
        // thing it is here to hide.
        //
        // `LoadingOverlay` swallows every gesture, so a second tap during the
        // teardown cannot race the `remaining` list the teardown is computed
        // from.
        LoadingOverlay(
            visible = isDeleting || deleted,
            label = deleteLabel,
        )
      }
    }

    if (confirmDelete) {
        ConfirmDialog(
            title = "Delete $stationName?",
            // ── Warned BEFORE, not reported after ──
            //
            // A widget pinned to this station cannot be cleared: its station
            // lives in an AppIntent configuration that nothing on this side can
            // rewrite. So it stops showing departures and says the station was
            // removed, and only the user's own tap can point it somewhere else.
            // See `StationResolver` in the widget target.
            //
            // It used to switch to another station by itself, and this text used
            // to say so. That substitution is gone: a board is glanced at, not
            // read, so "wrong station, right-looking times" was the worst
            // failure available.
            //
            // Nothing is lost by deleting. The configured id survives, so
            // re-adding this station brings its widget back with no action from
            // the user, which is why the text below promises exactly that.
            body = buildString {
                // "The app", not "your home screen": the phone's home screen is
                // where its widget lives, said in the next sentence (UX review,
                // 2026-12-25: one word for two places).
                append(
                    if (boards.size == 1) {
                        SduiConfig.text("settings.delete.body_one", "Its board is removed from the app. You can add it back any time.")
                    } else {
                        SduiConfig.text("settings.delete.body_many", "All {count} boards are removed from the app. You can add them back any time.",
                            "count" to boards.size.toString())
                    },
                )
                if (onHomeScreen) {
                    append("\n\nA widget is showing this station. It will stop showing departures. ")
                    // The gesture, and it is NOT the same on both platforms —
                    // see [widgetsAreEditableInApp]. Each sentence is the words
                    // that platform's own widget uses in that state, because two
                    // surfaces describing one tap differently is how a user ends
                    // up hunting for a control that was named twice.
                    //
                    // Android reached this with the iOS sentence for as long as
                    // the shared UI has been the Android app: there is no "Edit
                    // Widget" menu item there to touch and hold for, and the app
                    // can simply do it for them instead.
                    append(
                        if (widgetsAreEditableInApp) {
                            "Open Settings \u2192 Widgets to point it at another station."
                        } else {
                            "Touch and hold it, then tap Edit Widget, to choose another station."
                        },
                    )
                }
            },
            confirmLabel = "Delete",
            onConfirm = {
                confirmDelete = false
                deleteLabel = "Deleting $stationName"
                viewModel.deleteStation()
            },
            onDismiss = { confirmDelete = false },
        )
    }

    boardToDelete?.let { board ->
        ConfirmDialog(
            // Named by LINE AND DIRECTION. The row this opens from is one
            // direction of one line, and a line tracked both ways gives two rows
            // — so "Remove Victoria?" asked about a board the user could not
            // identify, on the one dialog where getting it wrong deletes the
            // other one.
            title = "Remove ${LineShortNames.displayName(board.line)} " +
                "${BoardLabels.directionPhrase(board)}?",
            body = "Only this board goes. The rest of $stationName stays.",
            confirmLabel = "Remove",
            onConfirm = {
                boardToDelete = null
                deleteLabel = "Removing ${LineShortNames.displayName(board.line)} " +
                    BoardLabels.directionPhrase(board)
                viewModel.deleteBoard(board)
            },
            onDismiss = { boardToDelete = null },
        )
    }
}

/**
 * "Trains to show" as the board's own plates: every company that serves this
 * station, in its logo, whether or not it has a train on the board right now
 * (StationSettingsViewModel.railChoices), and no counts (owner, 2026-12-24:
 * "just the companies are fine"). A wrap of plates where there was a list of
 * rows (owner, 2026-12-24: save space). "All trains" comes first and is lit
 * until a company is picked; a picked company is lit, with a tick; any number
 * may be.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RailCompanyPlates(
    choices: List<RailCompanyChoice>,
    picked: List<String>,
    /** File in one after another, for a Choose just tapped. */
    arrive: Boolean,
    onToggle: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val logos by RailOperatorLogos.logos.collectAsStateWithLifecycle()
    FlowRow(
        modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        choices.forEachIndexed { index, choice ->
            val lit = choice.badge.code in picked
            CompanyPlate(
                lit = lit,
                // Once some are picked, the rest step back so the choice reads.
                dim = !lit && picked.isNotEmpty(),
                spoken = choice.badge.name,
                tag = "${TestTags.StationSettings.COMPANY_PLATE}.${choice.badge.code}",
                onClick = { onToggle(choice.badge.code) },
                arriveAfterMs = if (arrive) 30L + index * 35L else null,
            ) {
                // The company's own logo, in its own colours (owner, 2026-12-24:
                // "show the actual icon"), a touch bigger than it was (owner,
                // 2026-12-25: "gone very small"). As the board does: a one-line
                // wordmark alone; a roundel (Elizabeth line, London Overground)
                // with the name beside it, as its own letters are too small to
                // read here (owner, 2026-12-25); a two-line logo, which reads
                // as a smudge this small, by its name; the name where we hold
                // no logo.
                val art = logos[choice.badge.code]
                when {
                    art != null && art.compact -> OperatorMark(choice.badge, height = PLATE_MARK, maxWidth = 80.dp, plate = false, forPlate = true)
                    art != null && art.roundel -> Row(verticalAlignment = Alignment.CenterVertically) {
                        OperatorMark(choice.badge, height = PLATE_MARK, maxWidth = 24.dp, plate = false, forPlate = true)
                        Spacer(Modifier.width(4.dp))
                        PlateName(choice.badge.name)
                    }
                    else -> PlateName(choice.badge.name)
                }
            }
        }
    }
}

/** How tall a logo stands on a company plate (its picture a touch less: OperatorMark pads it). */
private val PLATE_MARK = 17.dp

/** A company's name on its plate, where its logo would not read. */
@Composable
private fun PlateName(name: String) =
    Text(name, color = Color(0xFF1B1B1B), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)

/**
 * One company to pick: its logo on a white plate (logos need light behind
 * them, in either theme), no count, with an empty circle beside it. Picked, it
 * is ringed in the app colour and the circle fills with a tick, in place, so
 * picking never moves the others. [dim] steps an unpicked one back once others
 * are picked. It gives under the finger, and [arriveAfterMs] has it rise into
 * place after that long, for a Choose just tapped.
 */
@Composable
private fun CompanyPlate(
    lit: Boolean,
    dim: Boolean,
    spoken: String,
    tag: String,
    onClick: () -> Unit,
    arriveAfterMs: Long? = null,
    mark: @Composable () -> Unit,
) {
    val primary = MaterialTheme.colorScheme.primary
    val ring by animateColorAsState(
        if (lit) primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f), tween(160), label = "plate_ring",
    )
    val ringWidth by androidx.compose.animation.core.animateDpAsState(if (lit) 2.dp else 1.dp, tween(160), label = "plate_ring_width")
    val markAlpha by animateFloatAsState(if (dim) 0.45f else 1f, tween(180), label = "plate_dim")
    val tick by animateFloatAsState(
        if (lit) 1f else 0f,
        spring(dampingRatio = 1f, stiffness = Spring.StiffnessMedium),
        label = "plate_tick",
    )
    val appear = remember { Animatable(if (arriveAfterMs != null) 0f else 1f) }
    if (arriveAfterMs != null) {
        LaunchedEffect(Unit) {
            delay(arriveAfterMs)
            appear.animateTo(1f, tween(280, easing = EaseOutQuint))
        }
    }
    val shape = RoundedCornerShape(8.dp)
    Row(
        Modifier
            .testTag(tag)
            .graphicsLayer {
                alpha = appear.value
                translationY = (1f - appear.value) * 8.dp.toPx()
            }
            .pressScale(onClick = onClick, scale = 0.95f, haptic = null)
            .semantics(mergeDescendants = true) {
                contentDescription = spoken
                role = Role.Checkbox
                // A checkbox reads ticked or not ticked from its toggle state;
                // `selected` alone left TalkBack and VoiceOver saying nothing
                // about it (code review, 2026-12-25).
                toggleableState = androidx.compose.ui.state.ToggleableState(lit)
            }
            .heightIn(min = 34.dp)
            .clip(shape)
            .background(Color.White)
            .border(ringWidth, ring, shape)
            .padding(start = 7.dp, end = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // An empty circle on every plate says "tick me" (owner, 2026-12-24:
        // they read as labels); picking fills it with the tick.
        Box(
            Modifier.size(13.dp).border(1.25.dp, Color(0xFF9AA0A6).copy(alpha = 1f - tick), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier.size(13.dp).graphicsLayer {
                    alpha = tick
                    scaleX = 0.4f + 0.6f * tick
                    scaleY = 0.4f + 0.6f * tick
                }.background(primary, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Check, null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(9.dp))
            }
        }
        Spacer(Modifier.width(5.dp))
        Box(Modifier.graphicsLayer { alpha = markAlpha }) { mark() }
    }
}

/**
 * A choice that is on or off: its name with the switch beside it, and
 * [content] (its caption) under. The whole row is the switch, for the finger
 * and for VoiceOver and TalkBack alike.
 */
@Composable
private fun RailToggleRow(
    label: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    tag: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            // No ripple over the row: the switch moving is the answer, as on
            // both phones' own settings.
            .toggleable(
                value = checked,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Switch,
                onValueChange = onChange,
            )
            .testTag(tag)
            .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 14.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                label,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(12.dp))
            // A white thumb of one size on a filled track, either way: the
            // switch both phones draw in their own settings, not Material's
            // outlined one whose thumb grows when it is turned on.
            androidx.compose.material3.Switch(
                checked = checked,
                onCheckedChange = null,
                thumbContent = {},
                colors = androidx.compose.material3.SwitchDefaults.colors(
                    checkedThumbColor = Color.White,
                    checkedTrackColor = MaterialTheme.colorScheme.primary,
                    checkedBorderColor = Color.Transparent,
                    uncheckedThumbColor = Color.White,
                    uncheckedTrackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.22f),
                    uncheckedBorderColor = Color.Transparent,
                ),
            )
        }
        Spacer(Modifier.height(6.dp))
        content()
    }
}

/** Ease-out quint: quick to move, slow to arrive, never past where it is going. */
private val EaseOutQuint = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

/**
 * One choice inside a settings card: its name on the left (with its value on
 * the right where it has one) and the control under it.
 */
@Composable
private fun RailGroupRow(
    label: String,
    value: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 13.dp, bottom = 14.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                label,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f).semantics { heading() },
            )
            value?.invoke()
        }
        Spacer(Modifier.height(10.dp))
        content()
    }
}

/** A row that goes somewhere: what it is, what it is set to, and the chevron. */
@Composable
private fun RailValueRow(label: String, value: String, tag: String? = null, onClick: () -> Unit) {
    val ink = MaterialTheme.colorScheme.onSurface
    Row(
        Modifier
            .then(if (tag != null) Modifier.testTag(tag) else Modifier)
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .pressHighlight(onClick = onClick)
            .padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = ink)
        Spacer(Modifier.width(16.dp))
        Text(
            value,
            fontSize = 15.sp,
            color = ink.copy(alpha = 0.62f),
            textAlign = TextAlign.End,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(6.dp))
        Icon(
            Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            null,
            tint = ink.copy(alpha = 0.3f),
            modifier = Modifier.size(20.dp),
        )
    }
}

/** Hairline between the rows of a card. */
@Composable
private fun GroupDivider() {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(start = 16.dp)
            .height(1.dp)
            .background(MaterialTheme.colorScheme.onBackground.copy(alpha = 0.07f)),
    )
}

/**
 * A caption under a control inside a card. Like [SettingsCaption]'s list form,
 * every variant is laid out so the card never changes height as the choice
 * does; only the chosen one is painted, cross-faded.
 */
@Composable
private fun GroupCaption(variants: List<String>, selected: Int) {
    Box(Modifier.padding(top = 8.dp)) {
        variants.forEachIndexed { index, text ->
            val shown = index == selected
            val fade by animateFloatAsState(if (shown) 1f else 0f, label = "group_caption")
            Text(
                text,
                fontSize = 12.sp,
                lineHeight = 17.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.62f),
                modifier = Modifier
                    .alpha(fade)
                    .then(if (shown) Modifier else Modifier.clearAndSetSemantics {}),
            )
        }
    }
}

/** A number that rolls to its new value: up when it grows, down when it falls. */
@Composable
private fun CountValue(count: Int, text: (Int) -> String) {
    AnimatedContent(
        targetState = count,
        transitionSpec = {
            val up = targetState > initialState
            (slideInVertically(tween(200, easing = EaseOutQuint)) { if (up) it / 2 else -it / 2 } + fadeIn(tween(160))) togetherWith
                (slideOutVertically(tween(160)) { if (up) -it / 2 else it / 2 } + fadeOut(tween(120)))
        },
        label = "count_value",
    ) { n ->
        Text(text(n), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
    }
}

/**
 * Done, held under the page so it is one tap from anywhere in it. A hairline
 * shows over it only while there is more page under it to scroll to.
 */
@Composable
internal fun DoneBar(
    ruled: Boolean,
    onDone: () -> Unit,
    testTag: String = TestTags.StationSettings.DONE,
) {
    val rule by animateFloatAsState(if (ruled) 1f else 0f, tween(180), label = "done_rule")
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background)) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(1.dp)
                .alpha(rule)
                .background(MaterialTheme.colorScheme.onBackground.copy(alpha = 0.10f)),
        )
        Box(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
            contentAlignment = Alignment.Center,
        ) {
            SettingsDoneButton(
                label = com.stationly.core.config.SduiConfig.text("settings.done", "Done"),
                savedLabel = com.stationly.core.config.SduiConfig.text("settings.saved", "Saved"),
                onDone = onDone,
                modifier = Modifier.widthIn(max = 520.dp),
                testTag = testTag,
            )
        }
    }
}

/**
 * "Preview" over the held board: it is a preview of the choices under it, not
 * the board itself, and the label says so (owner, 2026-12-24).
 */
@Composable
private fun PreviewHeading() {
    Row(Modifier.fillMaxWidth().height(30.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            railText("preview.label", "Preview"),
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f),
            modifier = Modifier.padding(start = 4.dp),
        )
    }
}

/**
 * The scroll the held board takes first, the way a messaging app's profile
 * photo does. Scrolling into the settings shrinks the board, whole, before
 * they move. Coming back up it grows again once the settings reach their top,
 * and arriving there on the way up always ends with the whole board, so there
 * is nothing to press to get it back (owner, 2026-12-24: "when I scroll up and
 * reach the top it should be back to normal, no need for a button"). Let go
 * part way on the way down and it settles to the nearer end. [progress] is the
 * share of the way (0 whole, 1 shrunk), so a board that changes size (a
 * setting changed) keeps its place in the shrink.
 */
private class PreviewCollapse(
    private val progress: MutableFloatState,
    private val mostPx: () -> Float,
    private val leastPx: () -> Float,
    private val atTop: () -> Boolean,
) : NestedScrollConnection {
    /** Which way the last scroll went: 1 towards the top, -1 into the settings. */
    private var heading = 0

    private fun range(): Float = (mostPx() - leastPx()).coerceAtLeast(0f)
    private fun shownPx(): Float = mostPx() - progress.floatValue * range()
    /** The board's scale now: 1 whole, down to the least's share of it. */
    fun scale(): Float = mostPx().let { most -> if (most <= 0f) 1f else (shownPx() / most).coerceIn(0f, 1f) }

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        if (available.y != 0f) heading = if (available.y > 0f) 1 else -1
        val range = range()
        val p = progress.floatValue
        if (available.y >= 0f || range <= 0f || p >= 1f) return Offset.Zero
        val next = (p - available.y / range).coerceAtMost(1f)
        progress.floatValue = next
        return Offset(0f, -(next - p) * range)
    }

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        val range = range()
        val p = progress.floatValue
        if (available.y <= 0f || range <= 0f || p <= 0f) return Offset.Zero
        val next = (p - available.y / range).coerceAtLeast(0f)
        progress.floatValue = next
        return Offset(0f, (p - next) * range)
    }

    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
        val p = progress.floatValue
        when {
            p <= 0.001f -> Unit
            // Back at the top on the way up: the whole board, every time.
            atTop() && (heading > 0 || available.y > 0f) -> settle(p, 0f)
            p < 0.999f -> settle(p, if (atTop() && p < 0.5f) 0f else 1f)
        }
        return Velocity.Zero
    }

    // Settles as a finger would leave it: critically damped, so it never overshoots or bounces.
    private suspend fun settle(from: Float, to: Float) {
        animate(from, to, animationSpec = spring(dampingRatio = 1f, stiffness = Spring.StiffnessMediumLow)) { value, _ -> progress.floatValue = value }
    }
}

/**
 * Roundel, name, and what is actually being tracked here.
 *
 * The lines are named in their OWN colours rather than as one grey run-on. A
 * user reads "Victoria · Piccadilly" as a list of words; they recognise the
 * navy bar and the dark blue one without reading either. It is also the only
 * thing on this screen that says which lines are involved before the user has
 * scrolled to the boards list, and colour is what makes that legible at a
 * glance rather than a sentence to parse.
 *
 * Same colour source as the board, the line group below and the pin chips
 * ([lineColorForTheme]), so one line is one colour everywhere in the app.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StationIdentity(
    stationName: String,
    mode: String,
    boards: List<UserSelection>,
    isDark: Boolean,
    /** 0 = full size, left-aligned. 1 = small, centred. */
    collapse: Float,
    modifier: Modifier = Modifier,
) {
    // Real sizes interpolated, not a `graphicsLayer` scale. This header comes to
    // REST at the small end, and a scaled font is a soft font — fine for a
    // transition, wrong for something you then sit and read.
    val iconSize = lerp(34.dp, 22.dp, collapse)
    val nameSize = lerp(26.sp, 17.sp, collapse)
    val gap = lerp(12.dp, 8.dp, collapse)
    val verticalPad = lerp(4.dp, 2.dp, collapse)

    Box(
        modifier = modifier.fillMaxWidth().padding(vertical = verticalPad),
        // Start when open, centre when collapsed. The bias is what moves it;
        // nothing is re-laid-out to a different width.
        contentAlignment = BiasAlignment(horizontalBias = lerp(-1f, 0f, collapse), verticalBias = 0f),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val icon = remember(mode) { ModeIconStore.cachedIconBitmap(mode) }
            if (icon != null) {
                Image(bitmap = icon, contentDescription = null, modifier = Modifier.size(iconSize))
            } else {
                Box(
                    modifier = Modifier.size(iconSize)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.15f), CircleShape)
                )
            }
            Spacer(Modifier.width(gap))
            Column(
                // `fill = false` is what lets the alignment above work: the
                // Column takes only the width it needs, so the Row wraps its
                // content and there is slack for the bias to move it into.
                //
                // NOT conditional on [collapse]. Swapping the modifier at
                // exactly 1f re-measures the row on the final frame of the
                // animation, which lands as a visible hop right where the eye
                // has followed the movement to.
                modifier = Modifier.weight(1f, fill = false),
            ) {
                Text(
                    stationName,
                    fontFamily = DisplayFamily,
                    // Inter Tight is bundled, so it is spaced the same on both
                    // platforms (Material's body spacing, as it always had).
                    letterSpacing = 0.5.sp,
                    fontSize = nameSize,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                    // One line once collapsed: the header is a label there, and
                    // a name that wraps to two lines while shrinking makes the
                    // page below it jump.
                    maxLines = if (collapse > 0.5f) 1 else 2,
                    overflow = TextOverflow.Ellipsis,
                )
                // Lines, not board count: "2 lines" is what the user chose, where
                // "3 boards" is an implementation detail of tracking one of them
                // both ways.
                //
                // They stay through the collapse rather than fading out. They are
                // part of what identifies the station — the whole point of
                // keeping ONE header — and at 10sp they cost a few points of
                // height.
                val lines = boards.map { it.line }.distinct()
                if (lines.isNotEmpty()) {
                    Spacer(Modifier.height(lerp(6.dp, 3.dp, collapse)))
                    // Wraps rather than truncating when open. A station with four
                    // lines is exactly the one where knowing which four matters
                    // most, and an ellipsis would always hide the same ones —
                    // the end of the user's own ordering.
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(lerp(6.dp, 4.dp, collapse)),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        lines.forEach { line ->
                            LineTag(line = line, isDark = isDark, collapse = collapse)
                        }
                    }
                }
            }
        }
    }
}

/**
 * One line, named in its own colour.
 *
 * A tinted capsule rather than coloured text. Line colours are chosen to be
 * told apart from each other on a map, not to be legible as small type on a
 * dark or light background — Bakerloo brown and Waterloo & City turquoise both
 * fail as 13sp text. The colour goes in the fill and the rail, and the name
 * stays in the foreground ink, so the identity is carried by the swatch and the
 * legibility by the type.
 */
@Composable
private fun LineTag(line: String, isDark: Boolean, collapse: Float) {
    val color = lineColorForTheme(line, isDark)
    Row(
        modifier = Modifier
            .background(color.copy(alpha = 0.14f), RoundedCornerShape(6.dp))
            .padding(horizontal = lerp(7.dp, 6.dp, collapse), vertical = lerp(3.dp, 2.dp, collapse)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.width(3.dp)
                .height(lerp(11.dp, 9.dp, collapse))
                .background(color, RoundedCornerShape(1.5.dp))
        )
        Spacer(Modifier.width(lerp(6.dp, 5.dp, collapse)))
        Text(
            LineShortNames.displayName(line),
            fontSize = lerp(12.sp, 10.sp, collapse),
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.85f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * The two board layouts, drawn rather than described.
 *
 * "Hide next departure" was a sentence the user had to simulate in their head to
 * understand. These are small but honest renderings of the two real layouts —
 * same dark panel, same amber, hero block present or absent — so the choice is
 * made by looking rather than by parsing.
 */
@Composable
private fun LayoutPicker(view: BoardView, onChoose: (BoardView) -> Unit) {
    // Driven off the enum rather than hand-written tiles, so a view added there
    // cannot be missing here — and the label IS the enum's own, which is what
    // stops this screen and the rest of the app naming the same thing two ways.
    //
    // It said so before and did not do it: the tiles carried a local `when` with
    // "Next dept. + board" in it, an abbreviation of a label that was already
    // sitting unused on the enum. Two names for one view, and the shorter one
    // was the one people read.
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        BoardView.entries.forEach { option ->
            LayoutOption(
                label = option.label,
                withHero = option.showsHero,
                selected = option == view,
                onClick = { onChoose(option) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun LayoutOption(
    label: String,
    withHero: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    PickerTile(
        label = label,
        selected = selected,
        onClick = onClick,
        modifier = modifier,
        contentPadding = 10.dp,
        // The artwork here is a near-black board. A 2dp accent border around it
        // is easy to miss, so selection gets a second, redundant cue.
        showTick = true,
    ) {
        BoardPreview(withHero = withHero, modifier = Modifier.fillMaxWidth())
    }
}

/**
 * A miniature of the real station, with plausible departures on it.
 *
 * Drawn with the real thing's ingredients — the surface hero with its line dot
 * and countdown, the black panel, the amber platform header and rows — rather
 * than grey placeholder bars. The choice being made here is "what does my station
 * look like", and bars cannot answer that: they show a shape where the user
 * needs to see a board.
 *
 * The data is fixed and fictional on purpose. It has to render identically for
 * every station, including one whose last train has gone, and a preview that
 * said "No departures" would be describing tonight rather than the layout.
 */
@Composable
private fun BoardPreview(withHero: Boolean, modifier: Modifier = Modifier) {
    val accent = MaterialTheme.colorScheme.primary
    Column(modifier = modifier.aspectRatio(0.98f)) {
        if (withHero) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(6.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, accent.copy(alpha = 0.22f)),
            ) {
                Row(
                    modifier = Modifier
                        .background(accent.copy(alpha = 0.05f))
                        .padding(horizontal = 6.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(3.dp).background(accent, CircleShape))
                            Spacer(Modifier.width(3.dp))
                            Text(
                                "NEXT DEPARTURE",
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                                fontSize = 6.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.4.sp,
                                maxLines = 1,
                            )
                        }
                        Spacer(Modifier.height(2.dp))
                        Text(
                            "\u2192 Brixton",
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(Modifier.width(4.dp))
                    Text(
                        "2",
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        "min",
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                        fontSize = 7.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(start = 2.dp, bottom = 1.dp),
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
        }
        MiniBoard(
            modifier = Modifier.fillMaxWidth().weight(1f),
            background = MiniBoardPalette.Panel,
            borderColor = null,
            corner = 7.dp,
            padding = 5.dp,
            textSize = 7.sp,
            departures = emptyList(),
        ) {
            MiniBoardHeader("PLATFORM 3")
            MINI_DEPARTURES.take(2).forEach { MiniBoardDeparture(it, textSize = 7.sp) }
            if (!withHero) {
                // The rows the hero was costing. This is the whole point of the
                // choice, so the preview has to actually show them.
                MiniBoardHeader("PLATFORM 4")
                MINI_DEPARTURES.drop(2).forEach { MiniBoardDeparture(it, textSize = 7.sp) }
            }
        }
    }
}

/**
 * How this station starts on the home screen: Expanded or Collapsed.
 *
 * Two named states rather than a switch labelled with one of them. A switch
 * makes the user infer its off state, and here that inference is wrong as often
 * as not — "not open by default" sounds like the station is hidden, when in fact
 * it still shows its next departure each way.
 *
 * ## It is drawn as the station itself, not as a control
 * The glyph is the station header's own chevron, turned the way that chevron
 * actually points in each state: up for expanded, down for collapsed. One icon
 * rotated rather than two icons chosen — whatever pair could be found, the two
 * halves never read as exact opposites, and these have to.
 *
 * And the selected segment's tinted pill is the same accent, at the same weight,
 * as the disc that appears behind the chevron on the station. Choosing "Expanded"
 * here and going back shows the same shape in the same colour doing the same
 * job, which is what makes the two surfaces one setting rather than two.
 */
@Composable
private fun ExpansionPicker(startExpanded: Boolean, onChoose: (Boolean) -> Unit) {
    SegmentedRow(
        options = listOf(true, false),
        selected = startExpanded,
        onSelect = onChoose,
        label = { if (it) "Expanded" else "Collapsed" },
        icon = { Icons.Rounded.ExpandMore },
        iconRotation = { if (it) 180f else 0f },
    )
}

/**
 * One tracked LINE, with a row per direction beneath it.
 *
 * The line names itself once. Its directions are what the user acts on — each
 * is a board that can be deleted on its own — so each gets its own row, its own
 * filter caption and its own control.
 */
@Composable
private fun LineGroup(
    line: String,
    boards: List<UserSelection>,
    color: Color,
    onEditLine: () -> Unit,
    onDeleteBoard: ((UserSelection) -> Unit)?,
) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(modifier = Modifier.width(4.dp).height(18.dp).background(color, RoundedCornerShape(2.dp)))
            Spacer(Modifier.width(12.dp))
            Text(
                LineShortNames.displayName(line),
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                // Directions, not "boards". A board is what the code calls one
                // of these; a direction is what the user chose, and it is what
                // the rows underneath are.
                if (boards.size == 1) "1 direction" else "${boards.size} directions",
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f),
            )
        }
        boards.forEach { board ->
            DirectionRow(
                board = board,
                onEdit = onEditLine,
                onDelete = onDeleteBoard?.let { delete -> { delete(board) } },
            )
        }
    }
}

/**
 * One direction of one line: which way it runs, what it shows, and a way to
 * remove just this board.
 *
 * Both lines come from the SAVED SELECTION and nothing else — see [BoardLabels],
 * which carries the argument for why. The second line is always present: a board
 * the user never narrowed says "All destinations" rather than saying nothing,
 * because silence there reads as missing information rather than as an answer.
 *
 * The filter is spelled out here because the board itself no longer says so —
 * the "VIA GREEN PARK" caption was removed from the dot-matrix panel to keep it
 * to station signage. This is where a filtered board explains itself.
 */
@Composable
private fun DirectionRow(board: UserSelection, onEdit: () -> Unit, onDelete: (() -> Unit)?) {
    val label = BoardLabels.forBoard(board)
    Row(
        modifier = Modifier.fillMaxWidth()
            // The row IS the way into this board's filter. It was inert, and the
            // only route to the thing it describes was the generic "Add or edit
            // lines" below, which reopens the whole picker on a collapsed list.
            .clickable(onClick = onEdit)
            .padding(start = 32.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                label.title,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                label.detail,
                fontSize = 11.sp,
                lineHeight = 15.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                // Two lines, because this now names real destinations rather
                // than a single word. "To Ealing Broadway and Richmond" does not
                // fit beside a delete button at 11sp, and truncating it hides
                // the half the user came here to read.
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (onDelete != null) {
            IconButton(onClick = onDelete, modifier = Modifier.size(34.dp)) {
                Icon(
                    Icons.Rounded.DeleteOutline,
                    "Remove ${label.title} ${LineShortNames.displayName(board.line)}",
                    tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f),
                    modifier = Modifier.size(19.dp),
                )
            }
        }
    }
}

@Composable
private fun ConfirmDialog(
    title: String,
    body: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        // The app's own surface, as Profile's dialogs: Material's default
        // container is lilac on cream and purple-grey on black (UX round 3).
        containerColor = MaterialTheme.colorScheme.surfaceVariant,
        title = { Text(title, fontWeight = FontWeight.Bold) },
        text = { Text(body, fontSize = 14.sp, lineHeight = 19.sp) },
        confirmButton = {
            TextButton(onClick = onConfirm, modifier = Modifier.testTag(TestTags.Dialog.CONFIRM)) {
                Text(confirmLabel, color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.testTag(TestTags.Dialog.CANCEL)) { Text("Cancel") }
        },
    )
}

/**
 * The live preview in a National Rail station's settings: the station's own
 * board, as home draws it, with the settings on screen applied (owner,
 * 2026-12-22). Held to [height] so the controls beside or under it always
 * have room; the board scrolls inside it, as it does on home. Where it sits
 * (on top, beside, or leading the scroll) is the caller's, by the window.
 */
@Composable
private fun RailSettingsPreview(
    stationName: String,
    mode: String,
    sections: List<com.stationly.app.ui.summary.components.BoardSection>,
    config: BoardConfig,
    height: androidx.compose.ui.unit.Dp,
    modifier: Modifier = Modifier,
    /** Whether its rows scroll under a drag; false where a drag on it should move the page. */
    rowsScroll: Boolean = true,
) {
    Box(modifier) {
        com.stationly.app.ui.summary.components.RailStationBoard(
            stationName = stationName,
            mode = mode,
            sections = sections,
            maxHeight = height,
            expanded = true,
            onToggleExpanded = null,
            config = config,
            showSettings = false,
            rowsScroll = rowsScroll,
        )
    }
}

/** The hairline between the held board and the controls that scroll. */
@Composable
private fun PreviewRule(modifier: Modifier) {
    Box(modifier.background(MaterialTheme.colorScheme.onBackground.copy(alpha = 0.08f)))
}

/** The share of the page the live board takes, and its bounds: the header, the next train and a few rows at the least; never so much the controls have no room. */
private const val RAIL_PREVIEW_SHARE = 0.42f
private val RAIL_PREVIEW_LEAST = 230.dp
private val RAIL_PREVIEW_MOST = 340.dp
/** The held board scrolled away from: the whole board at this share of its size, centred. */
private const val RAIL_PREVIEW_MIN_SCALE = 0.46f
private val RAIL_PREVIEW_PAD_TOP = 4.dp
private val RAIL_PREVIEW_PAD_BOTTOM = 10.dp
/** From this width (Material's medium window: a phone on its side, a tablet, a Fold opened) the board sits beside the settings. */
private val RAIL_PREVIEW_BESIDE_WIDTH = 600.dp
/** Below this height an upright window does not hold the board: the least board and a usable list of settings do not both fit, so it scrolls with them. */
private val RAIL_PREVIEW_PIN_HEIGHT = 520.dp

/**
 * Whether this station's board splits into sections right now ("To London
 * Marylebone" and "To Oxford", or "To London Waterloo" and "Other trains"),
 * with its own "Trains to show" and walking time applied: the case "trains
 * each way" governs.
 */
private fun railBoardSplits(
    sections: List<com.stationly.app.ui.summary.components.BoardSection>,
    config: BoardConfig,
): Boolean {
    val now = kotlinx.datetime.Clock.System.now().toEpochMilliseconds()
    val station = com.stationly.core.repository.RailStation(
        predictions = sections.flatMap { it.predictions },
        picked = config.railCompanies,
        messages = emptyList(),
        syncedAtMs = sections.maxOf { it.lastUpdated }.takeIf { it > 0L },
        coversUntilMs = null,
        // As the board itself: a switched-off board shows no trains to split.
        paused = com.stationly.core.repository.RailStation.isPaused(),
        walkMin = com.stationly.core.util.RailBoard.walkMin(config),
    )
    // As the board decides it: more than one section (two directions, or one
    // direction and "Other trains") is when each way is held to the slider.
    val rows = station.rows(now)
    if (com.stationly.core.util.RailGrouping.groups(rows).size > 1) return true
    // A company's own page, by tab or by Pages turning, splits on its own:
    // Thameslink at St Pancras runs both ways while the whole board is one
    // list, and the slider holds that page too.
    val byCompany = rows.groupBy { it.operatorCode?.uppercase().orEmpty() }.filterKeys { it.isNotEmpty() }
    return byCompany.size >= 2 && byCompany.values.any { com.stationly.core.util.RailGrouping.groups(it).size > 1 }
}

/**
 * National Rail's station settings wording, served as `rail.settings.<key>`
 * (backend sduiService) so it can be reworded for both phones without a
 * release; [fallback] is the same words, for before any config arrives.
 */
private fun railText(key: String, fallback: String, vararg with: Pair<String, String>): String =
    com.stationly.core.config.SduiConfig.text("rail.settings.$key", fallback, *with)
