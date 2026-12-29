@file:OptIn(ExperimentalMaterial3Api::class)
package com.stationly.app.ui.selection

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.onClick
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.state.ToggleableState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.East
import androidx.compose.material.icons.filled.North
import androidx.compose.material.icons.filled.South
import androidx.compose.material.icons.filled.West
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ArrowRightAlt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Loop
import androidx.compose.material.icons.rounded.NearMe
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RocketLaunch
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.Train
import com.stationly.app.platform.ModeIconStore
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Button
import com.stationly.core.config.BoardPolicyStore
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.stationly.app.testing.TestTags
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.stationly.app.ui.common.ServiceUnavailableScreen
import com.stationly.app.ui.common.StationlySpinner
import com.stationly.app.ui.summary.components.LineLimitSheet
import com.stationly.app.ui.summary.components.StationLimitSheet
import com.stationly.app.ui.summary.components.lineColorForTheme
import com.stationly.app.ui.theme.isDarkTheme
import com.stationly.core.model.FilterMode
import com.stationly.core.model.sdui.SduiAppComponent
import com.stationly.core.model.sdui.SduiAppScreen
import com.stationly.core.model.sdui.SduiDropdownOption
import kotlinx.coroutines.delay

/* ═══════════════════════════════════════════════════════════════
   Palette — theme-aware (names preserved so call sites stay unchanged).
   Each reads from MaterialTheme.colorScheme so the screen flips with the
   app theme. The dot-matrix board keeps its own locked dark signage palette.
   ═══════════════════════════════════════════════════════════════ */
private val Amber    @Composable get() = MaterialTheme.colorScheme.primary
private val Surface0 @Composable get() = MaterialTheme.colorScheme.background
private val Surface1 @Composable get() = MaterialTheme.colorScheme.surface
private val Surface2 @Composable get() = MaterialTheme.colorScheme.surfaceVariant
private val White90  @Composable get() = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.90f)
/** Secondary text: 65%, so it reads at 4.5:1 or more on the light theme's cream as on black (UX review round 2: 55% was 3.8:1). */
private val Muted  @Composable get() = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.65f)
private val White25  @Composable get() = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.25f)
private val White08  @Composable get() = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.08f)

/* ═══════════════════════════════════════════════════════════════
   SDUI helpers
   ═══════════════════════════════════════════════════════════════ */
/**
 * Resolve a server-driven string by component id, interpolating any
 * `{mode}` / `{station}` / `{line}` (etc.) placeholders the backend embedded
 * with the live selection. The server can ship "{Mode} stops near you" or
 * "Lines from {station}" and the client fills in the runtime values. Empty
 * substitutions collapse cleanly so a missing var never leaves a dangling
 * token. Returns null when the key isn't in the layout, so call sites fall
 * back to the local default string.
 */
private fun SduiAppScreen.sdText(id: String, vars: Map<String, String?> = emptyMap()): String? =
    components.filterIsInstance<SduiAppComponent.Text>().find { it.id == id }?.text
        ?.let { interpolate(it, vars) }

private val VOWELS = setOf('a', 'e', 'i', 'o', 'u')

/** Vowel letters that SOUND like a consonant: "a Uber Boat pier", "a one-stop line". */
private val CONSONANT_SOUNDS = listOf("uber", "uni", "use", "eu", "one")

/** Whether [word] takes "an": by sound, near enough for the names of modes. */
private fun takesAn(word: String): Boolean {
    val w = word.lowercase()
    return w.firstOrNull() in VOWELS && CONSONANT_SOUNDS.none { w.startsWith(it) }
}

internal fun interpolate(template: String, vars: Map<String, String?>): String {
    if (!template.contains('{')) return template
    var out = template
    vars.forEach { (k, v) ->
        // The template says "a {mode}": "Find an Overground station". Only the
        // mode: other served templates say what they mean.
        if (k == "mode" && v != null && takesAn(v)) out = out.replace(Regex("\\b([Aa]) \\{mode\\}"), "$1n {mode}")
        out = out.replace("{$k}", v ?: "")
    }
    return out.replace(Regex("\\s{2,}"), " ").trim()
}

/* ───────────────────────────────────────────────────────────────
   Context-aware vocabulary. The copy on each step references the choice
   made on the previous step (mode → station → line), so the flow reads like
   a sentence: "Bus stops near you" → "Routes from Trafalgar Square" →
   "Buses from Trafalgar Square". A bus rides on "stops"/"routes"/"Buses";
   rail modes on "stations"/"lines"/"Trains". Backend can still override any
   of these via the screen_* SDUI keys.
   ─────────────────────────────────────────────────────────────── */
internal fun stopNounSingular(modeId: String?): String =
    if (modeId == "bus" || modeId == "tram") "stop" else "station"
internal fun lineNounSingular(modeId: String?): String =
    if (modeId == "bus") "route" else "line"
internal fun lineNounPluralCap(modeId: String?): String =
    if (modeId == "bus") "Routes" else "Lines"
internal fun vehicleNounPlural(modeId: String?): String = when (modeId) {
    "bus"       -> "Buses"
    "tram"      -> "Trams"
    "river-bus" -> "Boats"
    else        -> "Trains"
}

/** Compact destination summary for a junction headline, e.g.
 *  ["Wimbledon","Richmond","Ealing Broadway","Kensington (Olympia)"] →
 *  "Wimbledon, Richmond & 2 more". */
private fun summariseDestinations(labels: List<String>): String = when (labels.size) {
    0 -> ""
    1 -> labels[0]
    2 -> "${labels[0]} & ${labels[1]}"
    3 -> "${labels[0]}, ${labels[1]} & ${labels[2]}"
    else -> "${labels[0]}, ${labels[1]} & ${labels.size - 2} more"
}

/* ═══════════════════════════════════════════════════════════════
   Step helpers  (unified flow: Mode → Station → Line → Direction)
   ═══════════════════════════════════════════════════════════════ */
/**
 * Progress dots. Line and direction are no longer keys in the flat selection
 * map — they live in the multi-line picks — so the last two steps are derived
 * from those instead: any line checked reaches step 2, and every checked line
 * having a direction completes step 3.
 */
private fun computeStep(s: Map<String, String>, picks: Map<String, Set<String>>): Int = when {
    picks.isNotEmpty() && picks.values.all { it.isNotEmpty() } -> 3
    picks.isNotEmpty()                                        -> 2
    "station" in s                                            -> 1
    else                                                      -> 0
}

private fun screenIdx(s: Map<String, String>): Int = when {
    "mode"    !in s -> 0
    "station" !in s -> 1
    else            -> 2  // merged line + direction screen
}

/* ═══════════════════════════════════════════════════════════════
   Root
   ═══════════════════════════════════════════════════════════════ */
@Composable
fun SelectionScreen(
    onNavigateToSummary: () -> Unit,
    onNavigateBack: () -> Unit = onNavigateToSummary,
    onRequestLocationPermission: () -> Unit = {},
    /**
     * Station to open the flow ON, as (grouping id, mode, name) — the home
     * screen's "Edit station". Null starts the flow at the mode step as usual.
     */
    editStation: Triple<String, String, String>? = null,
    /** A line to open expanded — see [SelectionViewModel.openForStation]. */
    focusLine: String? = null,
    /** A mode to open on, past the mode step (the National Rail banner). Ignored while editing a station. */
    startMode: String? = null,
    /**
     * A station to open on, with [startMode]: one of the National Rail banner's
     * nearby stations, chosen as if tapped in the list (the next step is "Where
     * are you going?"; back returns to the list, then the mode step).
     */
    startStation: com.stationly.core.model.sdui.SduiDropdownOption? = null,
    viewModel: SelectionViewModel = viewModel { SelectionViewModel() }
) {
    // Keyed on the station so re-entering for a DIFFERENT one re-runs, and
    // recomposition alone never does — replaying it would fight the user by
    // dragging them back to the line step every time they pressed back.
    LaunchedEffect(editStation, focusLine) {
        editStation?.let { (id, mode, name) ->
            viewModel.openForStation(mode, id, name, focusLine)
        }
    }

    val st by viewModel.uiState.collectAsStateWithLifecycle()
    val selMap by viewModel.selections.collectAsStateWithLifecycle()
    val dropdownData by viewModel.dropdownData.collectAsStateWithLifecycle()
    val loadedModes by viewModel.modes.collectAsStateWithLifecycle()
    // The same list, fetched by two paths that share one error flag. Either will
    // do: taking only the first left an endless spinner, and no Retry, when it
    // failed and the other succeeded.
    val modes = loadedModes.ifEmpty { dropdownData["mode"].orEmpty() }
    // Opened from the National Rail banner: straight to its station step, once,
    // and only if this build is offered the mode. Back still reaches the mode step.
    var startModeDone by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(startMode, modes) {
        if (startModeDone || startMode == null || editStation != null) return@LaunchedEffect
        if (modes.none { it.id == startMode }) return@LaunchedEffect
        startModeDone = true
        if (startStation != null) viewModel.startAtStation(startMode, startStation)
        else if ("mode" !in selMap) viewModel.onDropdownSelected("mode", startMode)
    }
    val recentStations by viewModel.recentStations.collectAsStateWithLifecycle()
    val linePicks by viewModel.linePicks.collectAsStateWithLifecycle()
    val existingPicks by viewModel.existingPicks.collectAsStateWithLifecycle()
    val directionsByLine by viewModel.directionsByLine.collectAsStateWithLifecycle()
    val loadingDirections by viewModel.loadingDirections.collectAsStateWithLifecycle()
    val failedDirections by viewModel.failedDirections.collectAsStateWithLifecycle()
    val selectionComplete by viewModel.isSelectionComplete.collectAsStateWithLifecycle()
    val boardFilters by viewModel.boardFilters.collectAsStateWithLifecycle()
    val railStopResults by viewModel.railStopResults.collectAsStateWithLifecycle()
    val railInsight by viewModel.railInsight.collectAsStateWithLifecycle()
    val railReach by viewModel.railReach.collectAsStateWithLifecycle()
    val railInsightFailed by viewModel.railInsightFailed.collectAsStateWithLifecycle()
    val expandedLine by viewModel.expandedLine.collectAsStateWithLifecycle()

    // (line, direction) whose filter sheet is open; null = closed.
    var filterTarget by remember {
        mutableStateOf<Pair<SduiDropdownOption, SduiDropdownOption>?>(null)
    }

    // App-wide themed primary — flips automatically with light/dark mode and
    // any SDUI ThemeTokens override. Previously this screen parsed
    // `st.layout?.theme?.primaryColor`, which hardcoded a bright TfL-amber that
    // wrecked light-mode contrast (chips, CTA, border all #FFB81C regardless).
    val primary = MaterialTheme.colorScheme.primary

    LaunchedEffect(st.showSuccessDialog) {
        if (st.showSuccessDialog) { onNavigateToSummary(); viewModel.dismissSuccessDialog() }
    }

    // The CTA now waits on the multi-line picks rather than on flat map keys:
    // every checked line must have a direction before the board can be built.
    val done by remember(selMap, selectionComplete) {
        derivedStateOf { "mode" in selMap && "station" in selMap && selectionComplete }
    }

    // Lit up to the step on screen: two on "Find a station", all three once a
    // board's choices are complete (UX review, 2026-12-25: it showed none).
    val step = if (screenIdx(selMap) == 1) 2 else maxOf(2, computeStep(selMap, linePicks))
    // New or edit, settled before saving: saving a new board fills
    // existingPicks, and the title used to flip to "Edit" while it saved (UX
    // review, 2026-12-25). Editing says "Save changes", not "Set Up My Board".
    var saving by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(existingPicks.isNotEmpty()) }
    LaunchedEffect(existingPicks.isNotEmpty()) { if (!saving) editing = existingPicks.isNotEmpty() }
    // A save that failed is over: the title follows the board again. Success
    // clears isSaving and raises the success state in one update, and leaves
    // the screen, so this never runs between the two (code review, 2026-12-25).
    LaunchedEffect(st.isSaving) { if (!st.isSaving && !st.showSuccessDialog) saving = false }
    val idx  = screenIdx(selMap)
    val mode = modes.find { it.id == selMap["mode"] }
    // The chosen station's display name, carried forward into the line /
    // direction copy ("Lines from {station}"). Kept in dropdownData even after
    // selection, so this resolves on the later steps too.
    val stationName = remember(dropdownData, selMap) {
        selMap["station"]?.let { id ->
            dropdownData["station"]?.find { it.id == id }?.label
        }
    }

    // When station screen is shown, auto-load nearby stations (if not already
    // loaded). On iOS there is no Activity permission launcher — we hand off to
    // the host via onRequestLocationPermission and let the VM resolve location.
    LaunchedEffect(idx) {
        if (idx == 1 && !st.isLocating && dropdownData["station"].isNullOrEmpty() && !st.isGpsUnavailable) {
            if (st.userLat != null && st.userLon != null) {
                viewModel.fetchNearbyStations(st.userLat, st.userLon, selMap["mode"])
            } else {
                onRequestLocationPermission()
                viewModel.fetchNearbyStations(null, null, selMap["mode"])
            }
        }
    }

    // If location resolved after the station screen was already shown, re-trigger
    LaunchedEffect(st.userLat, st.userLon) {
        if (idx == 1 && !st.isLocating && dropdownData["station"].isNullOrEmpty()
            && !st.isGpsUnavailable && st.userLat != null && st.userLon != null) {
            viewModel.fetchNearbyStations(st.userLat, st.userLon, selMap["mode"])
        }
    }

    // ── System back = the toolbar arrow ─────────────────────────────────
    //
    // The arrow steps back one stage (directions → station list → mode list),
    // but nothing claimed the SYSTEM back, so the NavHost popped the whole
    // flow: one swipe on the last step threw away the station, lines and
    // directions with no warning (QA 2026-11-23, finding #3). Enabled exactly
    // when the arrow would step rather than leave; otherwise the system back
    // falls through to the NavHost and leaves, as the arrow does.
    //
    // iOS: same common code. The iOS host does not route an edge-swipe here
    // unless back gestures are enabled for its controller, so the arrow stays
    // the iOS path; this keeps the two in agreement wherever it is delivered.
    @OptIn(ExperimentalComposeUiApi::class)
    BackHandler(enabled = editStation == null && "mode" in selMap) {
        viewModel.popLastSelection()
    }

    Box(
        Modifier.fillMaxSize()
            .testTag(TestTags.Selection.SCREEN)
            .background(Surface0)
            .imePadding()
    ) {
        Column(Modifier.fillMaxSize()) {

            // ── top bar ──
            MinimalTopBar(mode?.label, step, "mode" in selMap, primary, editing) {
                // Editing an existing station ENTERED this flow at the line
                // step — the mode and the station were never picked here, they
                // came from the card the user tapped. Stepping back through them
                // walks the user forwards through screens they did not choose
                // and strands them at the mode list; back has to mean "leave",
                // which returns to the station settings screen it came from.
                if (editStation == null && "mode" in selMap) viewModel.popLastSelection()
                else onNavigateBack()
            }

            // ── content ──
            AnimatedContent(
                targetState = idx,
                transitionSpec = {
                    val fwd = targetState >= initialState
                    if (fwd) (slideInHorizontally { it / 2 } + fadeIn(tween(260)))
                        .togetherWith(slideOutHorizontally { -it / 3 } + fadeOut(tween(180)))
                    else (slideInHorizontally { -it / 2 } + fadeIn(tween(260)))
                        .togetherWith(slideOutHorizontally { it / 3 } + fadeOut(tween(180)))
                },
                label = "nav",
                modifier = Modifier.weight(1f)
            ) { i ->
                when (i) {
                    // Screen 0 — Mode
                    0 -> ModeScreen(
                        st.layout, modes, "mode" in st.failedFetches, primary,
                        { viewModel.onDropdownSelected("mode", it.id) }, { viewModel.retryLoad() },
                        hasRailStation = viewModel.hasRailStation,
                    )

                    // Screen 1 — Station (nearby + search combined)
                    1 -> StationScreen(
                        layout          = st.layout,
                        stations        = dropdownData["station"] ?: emptyList(),
                        recentStations  = run {
                            // The row as the server gives it now, in the order
                            // they were picked. A saved row keeps the distance
                            // from wherever the phone was then, and any dot it
                            // had: St Pancras read "4479.5 mi" with a rail dot
                            // in London (iPhone, 2026-12-22).
                            val current = dropdownData["station"].orEmpty().associateBy { it.id }
                            recentStations.mapNotNull { current[it.id] }
                        },
                        selectedId      = selMap["station"],
                        locating        = st.isLocating,
                        noNearby        = st.isGpsUnavailable,
                        nearbyProblem   = st.nearbyProblem,
                        searchEmpty     = st.isSearchEmpty,
                        primary         = primary,
                        modeIcon        = mode?.iconUrl,
                        mode            = selMap["mode"],
                        modeLabel       = mode?.label,
                        onSelect        = { viewModel.onDropdownSelected("station", it.id) },
                        onSearch        = { viewModel.searchStations(it) },
                        onSwitchToTfl   = { tflMode, name -> viewModel.switchToTflBoard(tflMode, name) },
                        onRetryNearby   = { viewModel.fetchNearbyStations(modeId = selMap["mode"]) },
                    )

                    // Screen 2, National Rail — "Where are you going?" (one board
                    // per station: no line or direction to choose).
                    2 -> if (com.stationly.core.model.RailMode.isRail(selMap["mode"])) RailDestinationScreen(
                        primary = primary,
                        modeIcon = mode?.iconUrl,
                        stationName = stationName,
                        direction = directionsByLine[com.stationly.core.model.RailMode.ID]
                            ?.firstOrNull(),
                        loading = railInsightFailed == null || com.stationly.core.model.RailMode.ID in loadingDirections,
                        failed = railInsightFailed == true || com.stationly.core.model.RailMode.ID in failedDirections,
                        filter = boardFilters[SelectionViewModel.boardFilterKey(
                            com.stationly.core.model.RailMode.ID, com.stationly.core.model.RailMode.DIRECTION,
                        )] ?: BoardFilter(),
                        results = railStopResults,
                        insight = railInsight,
                        reach = railReach,
                        originId = selMap["station"],
                        originCrs = dropdownData["station"]?.find { it.id == selMap["station"] }?.crs,
                        onAll = { viewModel.setRailAllDepartures() },
                        onToggle = { id, name -> viewModel.toggleRailStop(id, name) },
                        onSearch = { viewModel.searchRailStops(it) },
                        onRetry = { viewModel.retryDirections(com.stationly.core.model.RailMode.ID) },
                    )
                    // Screen 2 — Lines (multi-select) + a direction per line
                    else LineDirectionScreen(
                        layout            = st.layout,
                        lines             = dropdownData["line"] ?: emptyList(),
                        linePicks         = linePicks,
                        existingPicks     = existingPicks,
                        directionsByLine  = directionsByLine,
                        loadingDirections = loadingDirections,
                        failedDirections  = failedDirections,
                        loadingLines      = dropdownData["line"] == null && "line" !in st.failedFetches,
                        // Only with nothing to show; see ModeScreen.
                        errLines          = dropdownData["line"] == null && "line" in st.failedFetches,
                        primary           = primary,
                        mode              = selMap["mode"],
                        modeIcon          = mode?.iconUrl,
                        modeLabel         = mode?.label,
                        stationName       = stationName,
                        boardFilters      = boardFilters,
                        expandedLine      = expandedLine,
                        onExpandLine      = { viewModel.toggleExpandedLine(it) },
                        onToggleLine      = { viewModel.toggleLine(it.id) },
                        onToggleDir       = { lineId, dir -> viewModel.toggleDirection(lineId, dir.id) },
                        onToggleAllDirs   = { viewModel.toggleAllDirections(it) },
                        onToggleAllLines  = { viewModel.toggleAllLines(it) },
                        onOpenFilter      = { line, dir -> filterTarget = line to dir },
                        onRetryDirections = { viewModel.retryDirections(it) },
                        onRetry           = { viewModel.retryDropdown("line") }
                    )

                    else -> Box(Modifier.fillMaxSize())
                }
            }

            // ── CTA ──
            val ctaBtn = st.layout?.components?.filterIsInstance<SduiAppComponent.Button>()?.firstOrNull()
            // Out of the way while the keyboard is up: results need the room,
            // and it is back the moment the keyboard goes.
            AnimatedVisibility(
                done && !com.stationly.app.ui.common.keyboardUp(),
                enter = slideInVertically { it } + fadeIn(tween(300)),
                exit  = slideOutVertically { it } + fadeOut(tween(200)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        // CTA backdrop fades from transparent into the canvas
                        // background so the floating CTA doesn't sit on bare content.
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Surface0.copy(0.95f), Surface0)))
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp)
                        .padding(top = 16.dp, bottom = 20.dp)
                ) {
                    ModernCtaButton(
                        label   = if (editing) com.stationly.core.config.SduiConfig.text("selection.cta.save", "Save changes")
                                  else ctaBtn?.label ?: "Set up my board",
                        primary = primary,
                        onClick = { saving = true; ctaBtn?.let { viewModel.onActionTriggered(it.action) } }
                    )
                }
            }
        }

        // Per-board departure filter. Hosted at the screen root rather than
        // inside the LazyColumn item so it survives the row scrolling out of
        // view and isn't clipped by the list.
        filterTarget?.let { (line, dir) ->
            BoardFilterSheet(
                lineLabel = line.label,
                originName = stationName ?: "your station",
                directionOption = dir,
                filter = boardFilters[SelectionViewModel.boardFilterKey(line.id, dir.id)]
                    ?: BoardFilter(),
                mode = selMap["mode"],
                primary = primary,
                // The line's own TfL colour, so the route map reads as THAT
                // line rather than as generic app chrome.
                lineColor = lineColorForTheme(line.id, isDarkTheme()),
                onSetMode = { viewModel.setFilterMode(line.id, dir.id, it) },
                onToggleDestination = { viewModel.toggleFilterDestination(line.id, dir.id, it) },
                onToggleVia = { stop -> viewModel.toggleFilterVia(line.id, dir.id, stop.id, stop.name) },
                // Selecting a whole branch = selecting its FIRST unique stop.
                // Everything past a divergence is only reachable through it, so
                // that one id already implies the entire branch downstream.
                // A chip means "this whole service", stored as the pattern it
                // names. It no longer ticks a stop, so nothing in the middle of
                // the branch lights up as though the user had chosen it.
                onToggleBranch = { patterns ->
                    viewModel.toggleFilterBranch(
                        line.id, dir.id,
                        patterns.map { it.id to it.label },
                    )
                },
                onDismiss = { filterTarget = null },
            )
        }

        // overlays
        AnimatedVisibility(st.isSaving, enter = fadeIn(), exit = fadeOut()) {
            Saving(primary, if (editing) com.stationly.core.config.SduiConfig.text("selection.saving.edit", "Saving your changes") else st.layout?.loadingMessage ?: "Setting up your board")
        }
        AnimatedVisibility(
            st.layout == null && st.isBackendOffline,
            enter = fadeIn(tween(400)), exit = fadeOut(tween(300))
        ) {
            ServiceUnavailableScreen(
                context                = "selection",
                overridingErrorMessage = st.error,
                onRetry                = { viewModel.retryLoad() },
                onDismiss              = onNavigateBack
            )
        }

        StationLimitSheet(
            visible = st.showStationLimitDialog,
            onDismiss = { viewModel.dismissStationLimitDialog() },
        )
        LineLimitSheet(
            visible = st.showLineLimitDialog,
            onDismiss = { viewModel.dismissLineLimitDialog() },
        )
    }
}

/* ═══════════════════════════════════════════════════════════════
   Top bar — thin, elegant, animated progress dots
   ═══════════════════════════════════════════════════════════════ */
@Composable
private fun MinimalTopBar(
    modeName: String?,
    step: Int,
    showProgress: Boolean,
    primary: Color,
    isEditing: Boolean = false,
    onBack: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().statusBarsPadding()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack, modifier = Modifier.testTag(TestTags.Selection.BACK).size(40.dp)) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = White90, modifier = Modifier.size(24.dp))
            }
            Spacer(Modifier.weight(1f))
            Text(
                when {
                    // Landing on a station that already has a card is an edit,
                    // not a new board — saying "New" while the list opens
                    // prefilled reads as though the app is about to duplicate it.
                    // Sentence case, as everywhere else in the app (UX review, 2026-12-25).
                    isEditing && modeName != null -> "Edit $modeName board"
                    isEditing                     -> "Edit board"
                    modeName != null              -> "New $modeName board"
                    else                          -> "Set up a board"
                },
                color = White90, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, letterSpacing = 0.3.sp
            )
            Spacer(Modifier.weight(1f))
            Spacer(Modifier.size(40.dp))
        }

        if (showProgress) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 6.dp), Arrangement.spacedBy(5.dp)) {
                repeat(3) { i ->
                    val filled by animateFloatAsState(if (step > i) 1f else 0f, tween(400), label = "bar$i")
                    Box(Modifier.weight(1f).height(2.5.dp).clip(RoundedCornerShape(2.dp)).background(White08)) {
                        Box(Modifier.fillMaxHeight().fillMaxWidth(filled).background(primary))
                    }
                }
            }
        }
    }
}

/* ═══════════════════════════════════════════════════════════════
   Step header — title + subtitle, with the chosen mode's icon carried
   forward as a roundel so the user always sees what they picked.
   ═══════════════════════════════════════════════════════════════ */
@Composable
private fun StepHeader(modeIcon: String?, primary: Color, title: String, subtitle: String) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 24.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (!modeIcon.isNullOrEmpty()) {
            // White roundel — TfL mode glyphs are drawn for a white field.
            Box(
                Modifier.size(40.dp).background(Color.White, CircleShape)
                    .border(1.5.dp, primary.copy(0.3f), CircleShape).padding(7.dp),
                Alignment.Center
            ) {
                coil3.compose.AsyncImage(
                    model = modeIcon, contentDescription = null, modifier = Modifier.fillMaxSize()
                )
            }
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, color = White90, fontWeight = FontWeight.Bold, fontSize = 22.sp,
                lineHeight = 26.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(3.dp))
            Text(subtitle, color = Muted, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

/* ═══════════════════════════════════════════════════════════════
   Screen 0 — Mode picker
   ═══════════════════════════════════════════════════════════════ */
@Composable
private fun ModeScreen(
    layout: SduiAppScreen?, modes: List<SduiDropdownOption>, err: Boolean, primary: Color,
    onSelect: (SduiDropdownOption) -> Unit, onRetry: () -> Unit,
    /** Whether a train station is saved already (the rail banner's `audience`). */
    hasRailStation: Boolean = false,
) {
    val railBannerCampaign = com.stationly.core.util.RailBanner(com.stationly.core.config.SduiConfig.strings).campaign
    val railBannerMemory by com.stationly.app.ui.common.rememberRailBannerMemory(
        railBannerCampaign.takeIf { com.stationly.core.config.SduiConfig.strings.isNotEmpty() },
    )
    when {
        // Only with nothing to show. Modes are fetched more than once, and one
        // late failure must not take down a list that has already loaded.
        modes.isEmpty() && err -> Err("Couldn't load modes", primary, onRetry)
        modes.isEmpty() -> Loader(primary)
        else -> Column(Modifier.fillMaxSize()) {
            // The tiles scroll up under the heading: a hairline marks that edge
            // once they have, and fades out again back at the top.
            val gridState = androidx.compose.foundation.lazy.grid.rememberLazyGridState()
            val ruled by androidx.compose.animation.core.animateFloatAsState(
                if (gridState.canScrollBackward) 1f else 0f, androidx.compose.animation.core.tween(180), label = "modeRule",
            )
            Spacer(Modifier.height(24.dp))
            // Copy is backend-owned (screen_mode_*); these are the offline
            // fallbacks. Functional/clear tone, not the old "Pick your chariot".
            Text(layout?.sdText("screen_mode_title") ?: "How are you travelling?",
                color = White90, fontWeight = FontWeight.Bold, fontSize = 24.sp,
                lineHeight = 30.sp, modifier = Modifier.padding(horizontal = 24.dp))
            Spacer(Modifier.height(6.dp))
            Text(layout?.sdText("screen_mode_subtitle") ?: "Pick a transport mode to track.",
                color = Muted, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 24.dp))
            Spacer(Modifier.height(19.dp))
            Box(Modifier.fillMaxWidth().height(1.dp).graphicsLayer { alpha = ruled }.background(White08))
            // Grows columns as the screen gets wider; two on a phone.
            val fontScale = LocalDensity.current.fontScale
            LazyVerticalGrid(
                columns = remember(fontScale) { ModeColumns(fontScale) },
                state = gridState,
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 4.dp)
            ) {
                // National Rail first, the full width, while it is new: said on top for
                // everyone until the served end date (owner, 2026-12-21), and quiet
                // (2026-12-26). Only where this build is offered the mode.
                val rail = modes.firstOrNull { com.stationly.core.model.RailMode.isRail(it.id) }
                val banner = com.stationly.core.util.RailBanner(com.stationly.core.config.SduiConfig.strings)
                val memory = railBannerMemory
                val railFirst = rail != null && memory != null && banner.shows(
                    com.stationly.core.util.RailBanner.Place.MODE,
                    kotlinx.datetime.Clock.System.now().toEpochMilliseconds(),
                    railOn = com.stationly.core.config.FeatureFlags.isOn(com.stationly.core.config.FeatureFlags.NATIONAL_RAIL) &&
                        com.stationly.core.config.FeatureFlags.isOn(com.stationly.core.config.FeatureFlags.RAIL_BANNER),
                    firstSeenMs = memory.firstSeenMs,
                    hasRailStation = hasRailStation,
                    bucket = memory.bucket,
                )
                if (railFirst) {
                    item(key = "rail_banner", span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
                        // Its first showing on this phone starts `max_days`, here as on home.
                        LaunchedEffect(Unit) {
                            com.stationly.app.ui.common.RailBannerMemory.markSeen()
                            com.stationly.app.ui.common.RailBannerMemory.logShown(com.stationly.core.util.RailBanner.Place.MODE, banner.campaign)
                        }
                        RailModeTile(
                            banner, rail, primary,
                            onPick = {
                                com.stationly.app.ui.common.RailBannerMemory.logTapped(com.stationly.core.util.RailBanner.Place.MODE, banner.campaign)
                                onSelect(rail)
                            },
                        )
                    }
                }
                // The tile below is the one on top, so it is not shown twice.
                val gridModes = if (railFirst) modes.filterNot { it.id == rail.id } else modes
                items(gridModes, key = { it.id }) { m -> ModeCard(m, primary) { onSelect(m) } }
            }
        }
    }
}

/**
 * National Rail as the first mode tile while it is new (`rail.banner.mode_*`,
 * behind `nationalRail.banner`): the full width of the grid, in the tiles' own
 * surface, corner, outline and roundel, with "New" beside its name in the app
 * colour and one line under it. It stands in for the National Rail tile lower
 * down instead of repeating it, and carries the tiles' test tag and name, so it
 * is found as they are (owner, 2026-12-26: "more subtle").
 */
@Composable
private fun RailModeTile(banner: com.stationly.core.util.RailBanner, mode: SduiDropdownOption, primary: Color, onPick: () -> Unit) {
    val spoken = "${mode.label}, ${banner.tag}. ${banner.modeBody}"
    Surface(
        onClick = onPick, color = Surface1, shape = RoundedCornerShape(22.dp), border = BorderStroke(1.dp, White08),
        modifier = Modifier.fillMaxWidth().testTag(TestTags.Selection.MODE).clearAndSetSemantics {
            role = Role.Button
            contentDescription = spoken
            onClick { onPick(); true }
        },
    ) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(contentAlignment = Alignment.Center) {
                Box(Modifier.size(64.dp).background(primary.copy(0.08f), CircleShape))
                Box(
                    Modifier.size(52.dp).background(Color.White, CircleShape).border(2.dp, primary.copy(0.35f), CircleShape).padding(11.dp),
                    Alignment.Center,
                ) {
                    if (!mode.iconUrl.isNullOrEmpty())
                        coil3.compose.AsyncImage(model = mode.iconUrl, contentDescription = null, modifier = Modifier.fillMaxSize())
                    else Text(mode.label.take(1), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Color.Black)
                }
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        mode.label, color = White90, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 20.sp,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(banner.tag, color = primary, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, lineHeight = 16.sp, maxLines = 1)
                }
                Spacer(Modifier.height(2.dp))
                // Balanced, so a two-line sentence never leaves one word on its own line.
                Text(
                    banner.modeBody, color = Muted, fontSize = 13.sp, lineHeight = 17.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    style = androidx.compose.ui.text.TextStyle(lineBreak = androidx.compose.ui.text.style.LineBreak.Heading),
                )
            }
        }
    }
}

/**
 * [GridCells.Adaptive] at 170dp, but two columns wherever two names fit: below
 * 392dp of screen that was one, and each mode filled a 360dp Redmi edge to edge.
 * One still, when the text is too large for "Elizabeth Line" in half the width.
 */
private data class ModeColumns(val fontScale: Float) : GridCells {
    override fun Density.calculateCrossAxisCellSizes(availableSize: Int, spacing: Int): List<Int> {
        val count = modeColumnCount(
            availableSize, spacing,
            minCell = 170.dp.roundToPx(), minHalf = (MODE_NAME_CELL_DP * fontScale.coerceAtLeast(1f)).dp.roundToPx(),
        )
        val room = availableSize - spacing * (count - 1)
        return List(count) { room / count + if (it < room % count) 1 else 0 }
    }
}

/** Pure; see [ModeColumns]. */
internal fun modeColumnCount(available: Int, spacing: Int, minCell: Int, minHalf: Int): Int {
    val adaptive = maxOf(1, (available + spacing) / (minCell + spacing))
    return if (adaptive == 1 && (available - spacing) / 2 >= minHalf) 2 else adaptive
}

/** The narrowest card that holds "Elizabeth Line" on one line at normal text. */
internal const val MODE_NAME_CELL_DP = 132f

/** Past this a card is no taller, so one that has a whole row is not a screenful. */
private val MODE_CARD_MAX_HEIGHT = 180.dp

@Composable
private fun ModeCard(mode: SduiDropdownOption, primary: Color, onClick: () -> Unit) {
    Surface(
        onClick = onClick, color = Surface1, shape = RoundedCornerShape(22.dp),
        border = BorderStroke(1.dp, White08),
        modifier = Modifier.testTag(TestTags.Selection.MODE).fillMaxWidth().layout { measurable, constraints ->
            // Wider than tall (1.25 to 1), up to the cap, and taller only for
            // text: at 0.92 each card was over a fifth of a phone, and the
            // last modes, National Rail among them, sat below the fold (UX
            // review, 2026-12-25).
            val height = (constraints.maxWidth / 1.25f).toInt().coerceAtMost(MODE_CARD_MAX_HEIGHT.roundToPx())
            val placeable = measurable.measure(constraints.copy(minHeight = height, maxHeight = Constraints.Infinity))
            layout(placeable.width, placeable.height) { placeable.place(0, 0) }
        }
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
        ) {
            // White roundel container — always white because TfL line icons are
            // designed to sit on a white field. The fallback letter is forced to
            // black for the same reason: black-on-white roundel typography.
            Box(contentAlignment = Alignment.Center) {
                Box(Modifier.size(72.dp).background(primary.copy(0.08f), CircleShape))
                Box(
                    Modifier.size(60.dp).background(Color.White, CircleShape)
                        .border(2.dp, primary.copy(0.35f), CircleShape).padding(12.dp),
                    Alignment.Center
                ) {
                    if (!mode.iconUrl.isNullOrEmpty())
                        coil3.compose.AsyncImage(
                            model = mode.iconUrl, contentDescription = mode.label,
                            modifier = Modifier.fillMaxSize()
                        )
                    else
                        Text(mode.label.take(1), fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color.Black)
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(mode.label, color = White90, fontWeight = FontWeight.SemiBold, fontSize = 15.sp,
                lineHeight = 18.sp, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

/* ═══════════════════════════════════════════════════════════════
   Screen 1 — Station picker (nearby + search in one screen)
   ═══════════════════════════════════════════════════════════════ */
@Composable
private fun StationScreen(
    layout: SduiAppScreen?,
    stations: List<SduiDropdownOption>,
    recentStations: List<SduiDropdownOption>,
    selectedId: String?,
    locating: Boolean, noNearby: Boolean, searchEmpty: Boolean,
    nearbyProblem: NearbyProblem? = null,
    primary: Color, modeIcon: String?, mode: String?, modeLabel: String?,
    onSelect: (SduiDropdownOption) -> Unit,
    onSearch: (String) -> Unit,
    /** National Rail: a station only TfL trains call at → that TfL mode's board. */
    onSwitchToTfl: (tflMode: String, stationName: String) -> Unit = { _, _ -> },
    /** Ask for a location fix again, after "Couldn't find your location". */
    onRetryNearby: () -> Unit = {},
) {
    var searchQuery by remember { mutableStateOf("") }
    // A tapped station that only TfL trains call at. Shown as a card offering
    // the TfL board instead of being picked (CONTRACT §3 `tflOnly`).
    var tflOnlyPick by remember(mode) { mutableStateOf<SduiDropdownOption?>(null) }
    val isRail = com.stationly.core.model.RailMode.isRail(mode)
    val pick: (SduiDropdownOption) -> Unit = { s ->
        val tfl = s.tflOnly
        if (isRail && tfl != null) tflOnlyPick = s else onSelect(s)
    }
    // A rail station's row: its TfL roundels and an airport or ferry mark beside
    // the name, and the companies that call there under it, as their logos
    // (owner, 2026-12-25). Words ("Also here: ...") only while a roundel is not
    // on the phone yet.
    class RailMarks(
        val connections: List<String>,
        val badges: List<String>,
        val note: String?,
        val operators: List<com.stationly.core.util.RailOperatorBadge>,
    )
    if (isRail) com.stationly.app.ui.summary.components.LoadRailOperatorLogos()
    fun marksFor(s: SduiDropdownOption): RailMarks? {
        if (!isRail) return null
        val icons = RailRowMarks.connections(s.alsoHere) { ModeIconStore.cachedIconBitmap(it) != null }
        val shown = icons.orEmpty()
        return RailMarks(
            connections = shown,
            badges = RailRowMarks.badges(s),
            note = if (icons == null) RailSelection.alsoHere(s.alsoHere) else null,
            operators = RailRowMarks.operatorBadges(s.operators, shown),
        )
    }
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current

    /**
     * Put the keyboard away and drop focus.
     *
     * Both are needed: hiding the keyboard alone leaves the field focused, so
     * the caret keeps blinking and the next tap re-opens the keyboard.
     */
    fun dismissKeyboard() {
        keyboard?.hide()
        focusManager.clearFocus()
    }

    // Dismiss on scroll, the way every native iOS list behaves. Guarded on
    // `available.y` so a settling fling or a horizontal gesture doesn't trigger
    // it, and it is cheap to call repeatedly once already hidden.
    val dismissOnScroll = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && available.y != 0f) dismissKeyboard()
                return Offset.Zero
            }
        }
    }

    LaunchedEffect(searchQuery) { delay(300); onSearch(searchQuery) }

    // Auto-focus search when GPS is unavailable
    LaunchedEffect(noNearby) { if (noNearby && stations.isEmpty()) focusRequester.requestFocus() }

    // Interpolation vars + functional fallbacks. Backend owns the wording via
    // screen_station_title / screen_station_subtitle; templates may use {mode}
    // and {stop} (the mode-correct "station"/"stop" noun).
    val noun = stopNounSingular(mode)
    val vars = mapOf("mode" to modeLabel, "stop" to noun)
    val titleFallback =
        if (!modeLabel.isNullOrBlank()) interpolate("Find a {mode} {stop}", vars) else "Find your $noun"
    val subtitleFallback =
        if (noNearby) "Search by name."
        else "Nearby ${noun}s first, or search for another."
    // Why there is no nearby list, in words true to the cause. It used to say
    // "Location off. Type to find stops" for all of them, on the Tube too
    // (QA 2026-11-23, finding #1).
    val noNearbyDetail = when (nearbyProblem) {
        NearbyProblem.NONE_NEARBY -> "No ${noun}s near you. Type a name to find one"
        NearbyProblem.UNREACHABLE -> "Couldn't load nearby ${noun}s. Type a name to search"
        NearbyProblem.NO_LOCATION, null -> "Couldn't find your location. Type a name to search"
    }
    // A typed search always wins over the nearby lookup, which can still be
    // running; the spinner used to sit over the results (finding #2).
    val searching = searchQuery.isNotBlank()

    // In use (focused, or holding a search), the field rises to the top and
    // the heading steps aside, so the results get the room above the keyboard
    // (owner, 2026-12-24).
    var searchFocused by remember { mutableStateOf(false) }
    val searchActive = searchFocused || searching

    Column(Modifier.fillMaxSize()) {
        Spacer(Modifier.height(12.dp))
        AnimatedVisibility(
            visible = !searchActive,
            enter = expandVertically(tween(240)) + fadeIn(tween(220)),
            exit = shrinkVertically(tween(240)) + fadeOut(tween(140)),
        ) {
            Column {
                Spacer(Modifier.height(4.dp))
                StepHeader(
                    modeIcon = modeIcon,
                    primary  = primary,
                    title    = layout?.sdText("screen_station_title", vars) ?: titleFallback,
                    subtitle = layout?.sdText("screen_station_subtitle", vars) ?: subtitleFallback,
                )
                Spacer(Modifier.height(12.dp))
            }
        }

        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 10.dp)
                .focusRequester(focusRequester)
                .onFocusChanged { searchFocused = it.isFocused }
                .testTag(TestTags.Selection.SEARCH),
            placeholder = { Text(layout?.sdText("station_search_placeholder", vars) ?: "Search ${noun}s…", color = Muted, fontSize = 15.sp) },
            leadingIcon  = { Icon(Icons.Rounded.Search, null, tint = primary.copy(0.6f), modifier = Modifier.size(20.dp)) },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) IconButton({ searchQuery = "" }) {
                    Icon(Icons.Rounded.Clear, com.stationly.core.config.SduiConfig.text("search.clear", "Clear search"), tint = Muted, modifier = Modifier.size(18.dp))
                }
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            // The Search key previously did nothing at all — results are already
            // live-filtered as you type, so the only thing left for it to do is
            // get out of the way and reveal them.
            keyboardActions = KeyboardActions(onSearch = { dismissKeyboard() }),
            shape = RoundedCornerShape(12.dp),
            textStyle = LocalTextStyle.current.copy(fontSize = 15.sp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = primary.copy(0.5f), unfocusedBorderColor = White08,
                focusedContainerColor = Surface2, unfocusedContainerColor = Surface1,
                focusedTextColor = White90, unfocusedTextColor = White90
            )
        )

        when {
            locating && !searching -> Box(Modifier.fillMaxSize(), Alignment.Center) {
                val p by rememberInfiniteTransition("loc").animateFloat(
                    1f, 1.35f, infiniteRepeatable(tween(900), RepeatMode.Reverse), "lp")
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(contentAlignment = Alignment.Center) {
                        Box(Modifier.size(64.dp).graphicsLayer(scaleX = p, scaleY = p, alpha = (2f - p) * 0.25f)
                            .background(primary, CircleShape))
                        Icon(Icons.Rounded.LocationOn, null, tint = primary, modifier = Modifier.size(36.dp))
                    }
                    Spacer(Modifier.height(18.dp))
                    Text("Searching nearby…", color = White90, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                    Text("Letting GPS do the legwork", color = Muted, fontSize = 12.sp)
                }
            }

            // Search returned zero results — don't spin
            searchEmpty -> Box(Modifier.fillMaxSize(), Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(32.dp)) {
                    Icon(Icons.Rounded.SearchOff, null, tint = White25, modifier = Modifier.size(40.dp))
                    Spacer(Modifier.height(12.dp))
                    Text("No stations found", color = Muted, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(4.dp))
                    Text("Try a different search term", color = Muted, fontSize = 12.sp)
                }
            }

            // GPS unavailable but no search active — prompt to search
            stations.isEmpty() && noNearby -> Box(Modifier.fillMaxSize(), Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(32.dp)) {
                    Icon(Icons.Rounded.Search, null, tint = White25, modifier = Modifier.size(40.dp))
                    Spacer(Modifier.height(12.dp))
                    Text("Search for a $noun", color = Muted, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(4.dp))
                    Text(noNearbyDetail, color = Muted, fontSize = 12.sp, textAlign = TextAlign.Center)
                    // Indoors, a phone often has no fix the first time; by a window
                    // or with location switched on, a second try finds one.
                    if (nearbyProblem == NearbyProblem.NO_LOCATION || nearbyProblem == null) {
                        Spacer(Modifier.height(14.dp))
                        Text(
                            com.stationly.core.config.SduiConfig.text("selection.nearby.retry", "Find stations near me"),
                            color = primary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable { onRetryNearby() }
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                        )
                    }
                }
            }

            stations.isEmpty() -> Loader(primary)

            else -> {
                val showRecent = searchQuery.isBlank() && recentStations.isNotEmpty()
                val sectionLabel = if (searchQuery.isBlank()) "Nearby" else "Results"
                LazyColumn(
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 2.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxSize().nestedScroll(dismissOnScroll)
                ) {
                    // Picking a station ADVANCES to the line step, so the
                    // keyboard has to go with it — otherwise it stays up over
                    // the line list, hiding most of it and the CTA below.
                    tflOnlyPick?.let { s ->
                        item(key = "tfl_only") {
                            TflOnlyCard(
                                station = s, primary = primary,
                                onSwitch = {
                                    val tfl = s.tflOnly ?: return@TflOnlyCard
                                    tflOnlyPick = null
                                    searchQuery = s.label
                                    onSwitchToTfl(tfl, s.label)
                                },
                                onDismiss = { tflOnlyPick = null },
                            )
                        }
                    }
                    if (showRecent) {
                        item { SectionHeader("Recent") }
                        items(recentStations, key = { "r_${it.id}" }) { s ->
                            val marks = remember(s) { marksFor(s) }
                            OptRow(s, s.id == selectedId, primary, modeIcon, mode, note = marks?.note,
                                connections = marks?.connections.orEmpty(), badges = marks?.badges.orEmpty(), operators = marks?.operators.orEmpty()) {
                                dismissKeyboard(); pick(s)
                            }
                        }
                        item { Spacer(Modifier.height(4.dp)) }
                    }
                    // A station already under Recent is not listed again under
                    // Nearby (Bicester Village twice, 2026-12-24). A search lists
                    // every match.
                    val listed = if (showRecent) {
                        val recentIds = recentStations.map { it.id }.toSet()
                        stations.filter { it.id !in recentIds }
                    } else stations
                    if (listed.isNotEmpty()) item { SectionHeader(sectionLabel) }
                    items(listed, key = { it.id }) { s ->
                        val marks = remember(s) { marksFor(s) }
                        OptRow(s, s.id == selectedId, primary, modeIcon, mode, note = marks?.note,
                            connections = marks?.connections.orEmpty(), badges = marks?.badges.orEmpty(), operators = marks?.operators.orEmpty()) {
                            dismissKeyboard(); pick(s)
                        }
                    }
                    item { Spacer(Modifier.height(20.dp)) }
                }
            }
        }
    }
}

/* ═══════════════════════════════════════════════════════════════
   Screen 2 — Line + Direction (merged)
   ═══════════════════════════════════════════════════════════════ */
@Composable
private fun LineDirectionScreen(
    layout: SduiAppScreen?,
    lines: List<SduiDropdownOption>,
    linePicks: Map<String, Set<String>>,
    existingPicks: Map<String, Set<String>>,
    directionsByLine: Map<String, List<SduiDropdownOption>>,
    loadingDirections: Set<String>,
    failedDirections: Set<String>,
    loadingLines: Boolean,
    errLines: Boolean,
    primary: Color,
    mode: String?,
    modeIcon: String?,
    modeLabel: String?,
    stationName: String?,
    boardFilters: Map<String, BoardFilter>,
    expandedLine: String?,
    onExpandLine: (String) -> Unit,
    onToggleLine: (SduiDropdownOption) -> Unit,
    onToggleDir: (String, SduiDropdownOption) -> Unit,
    onToggleAllDirs: (String) -> Unit,
    onToggleAllLines: (List<SduiDropdownOption>) -> Unit,
    onOpenFilter: (SduiDropdownOption, SduiDropdownOption) -> Unit,
    onRetryDirections: (String) -> Unit,
    onRetry: () -> Unit
) {
    val lineSelected = linePicks.isNotEmpty()
    // Only meaningful for the single-pick copy templates; with several lines
    // checked the backend's "{line}" wording no longer has one answer, so the
    // header falls back to the count-based copy below.
    val lineName = linePicks.keys.singleOrNull()?.let { id -> lines.find { it.id == id }?.label }

    // Interpolation vars shared by both sub-steps. Backend owns the wording via
    // the screen_line_* / screen_direction_* keys. Templates may use {station},
    // {line}, {mode}, plus the mode-correct nouns {lines}, {line_noun} and
    // {vehicle}. These local strings only show offline.
    val vars = mapOf(
        "mode"      to modeLabel,
        "station"   to stationName,
        "line"      to lineName,
        "lines"     to lineNounPluralCap(mode),
        "line_noun" to lineNounSingular(mode),
        "vehicle"   to vehicleNounPlural(mode),
    )
    val fromStation = if (!stationName.isNullOrBlank()) " from $stationName" else ""

    val title = if (!lineSelected)
        layout?.sdText("screen_line_title", vars)
            ?: "${lineNounPluralCap(mode)}$fromStation"
    else
        layout?.sdText("screen_direction_title", vars) ?: "Which direction?"

    // The line step is now multi-select, so the subtitle has to say so — the
    // old copy ("Which line are you taking?") reads as a single choice and
    // would leave the checkbox affordance looking like a rendering bug.
    val pendingDirections = linePicks.count { it.value.isEmpty() }
    val subtitle = when {
        !lineSelected ->
            layout?.sdText("screen_line_multi_subtitle", vars)
                ?: "Pick every ${lineNounSingular(mode)} you want on this board"
        pendingDirections > 0 ->
            layout?.sdText("screen_direction_subtitle", vars)
                ?: "Choose a direction for each ${lineNounSingular(mode)}"
        else -> {
            val n = linePicks.size
            "$n ${if (n == 1) lineNounSingular(mode) else lineNounPluralCap(mode).lowercase()} selected"
        }
    }

    // Bring a newly ticked line into view. Its direction cards expand BELOW the
    // row, so ticking a line near the bottom of the list would otherwise open
    // them off-screen — the user taps, apparently nothing happens, and the CTA
    // stays disabled with no visible reason.
    val lineListState = rememberLazyListState()
    LaunchedEffect(expandedLine) {
        val target = expandedLine ?: return@LaunchedEffect
        val idx = lines.indexOfFirst { it.id == target }
        if (idx < 0) return@LaunchedEffect
        // Let the expand animation start first, so the scroll lands on the row's
        // settled position rather than fighting the growing item.
        delay(120)
        // +1 for the "Lines" header item above the list.
        runCatching { lineListState.animateScrollToItem(idx + 1) }
    }

    Column(Modifier.fillMaxSize()) {
        Spacer(Modifier.height(16.dp))
        StepHeader(modeIcon = modeIcon, primary = primary, title = title, subtitle = subtitle)
        Spacer(Modifier.height(14.dp))

        when {
            errLines -> Err("Couldn't load lines", primary, onRetry)
            loadingLines -> Loader(primary)
            // Loaded, and nothing boards here (the backend now answers an
            // empty list rather than every route on the mode). Wording is
            // served (screen_line_empty); this is the fallback.
            lines.isEmpty() -> Box(Modifier.fillMaxSize().padding(horizontal = 32.dp), Alignment.Center) {
                Text(
                    layout?.sdText(
                        "screen_line_empty",
                        mapOf(
                            "vehicle" to vehicleNounPlural(mode).lowercase(),
                            "line_noun" to lineNounSingular(mode),
                            "stop" to stopNounSingular(mode),
                        )
                    ) ?: "No ${vehicleNounPlural(mode).lowercase()} leave from this ${stopNounSingular(mode)} right now. Try a ${stopNounSingular(mode)} nearby.",
                    color = Muted, fontSize = 15.sp, textAlign = TextAlign.Center
                )
            }
            else -> LazyColumn(
                state = lineListState,
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 2.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                item {
                    // "Select all" turns an interchange from one tap per line
                    // into one tap total — King's Cross alone serves six.
                    val maxLines = BoardPolicyStore.current.maxLinesPerStation
                    val currentLineCount = linePicks.keys.size
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        SectionHeader("Lines")
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "$currentLineCount / $maxLines",
                            color = if (currentLineCount >= maxLines) primary else Muted,
                            fontSize = 12.sp,
                            fontWeight = if (currentLineCount >= maxLines) FontWeight.Bold else FontWeight.Medium
                        )
                        Spacer(Modifier.weight(1f))
                        if (lines.size > 1) {
                            val allPicked = lines.all { it.id in linePicks }
                            TextButton(
                                onClick = { onToggleAllLines(lines) },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                            ) {
                                Text(
                                    if (allPicked) "Clear all" else "Select all",
                                    color = primary, fontSize = 12.sp, fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }

                items(lines, key = { it.id }) { line ->
                    Column(Modifier.fillMaxWidth()) {
                        val isChecked = line.id in linePicks
                        val isExpanded = expandedLine == line.id
                        OptRow(
                            line, isChecked, primary, null, mode,
                            multiSelect = true,
                            testTag = TestTags.Selection.LINE_ROW,
                            // Rows already saved on this station's card are marked
                            // so a returning user can tell at a glance what the board
                            // holds, instead of reading a prefilled tick as
                            // something they just did.
                            onBoard = line.id in existingPicks
                        ) {
                            // A chosen-but-collapsed line EXPANDS on tap rather than
                            // unticking. With the accordion the row is the only large
                            // target on screen, and having it silently discard a line
                            // the user had already configured (directions + filter)
                            // is a far worse mistake than an extra tap to remove one.
                            if (isChecked && !isExpanded) onExpandLine(line.id) else onToggleLine(line)
                        }

                        // Inline direction picker expands below EACH checked line.
                        // Each line owns its own direction list — Circle's
                        // inner/outer rail and Jubilee's north/south are different
                        // vocabularies, so there is no shared "Direction" step.
                        // Collapsed summary for a line that is chosen but not being
                        // worked on. It has to state WHAT is chosen — a bare collapsed
                        // row would leave the user unable to see their own answers
                        // without reopening each line one at a time.
                        AnimatedVisibility(
                            visible = isChecked && !isExpanded,
                            enter = expandVertically(tween(220)) + fadeIn(tween(180)),
                            exit  = shrinkVertically(tween(160)) + fadeOut(tween(120))
                        ) {
                            CollapsedLineSummary(
                                picks = linePicks[line.id] ?: emptySet(),
                                directions = directionsByLine[line.id],
                                filters = boardFilters,
                                lineId = line.id,
                                modeId = mode,
                                primary = primary,
                                onClick = { onExpandLine(line.id) },
                            )
                        }

                        AnimatedVisibility(
                            visible = isExpanded,
                            enter = expandVertically(tween(280)) + fadeIn(tween(220)),
                            exit  = shrinkVertically(tween(200)) + fadeOut(tween(150))
                        ) {
                            Column(Modifier.padding(start = 8.dp, top = 10.dp)) {
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    SectionHeader("Direction")
                                    Spacer(Modifier.weight(1f))
                                    // "Both ways" is the single most common
                                    // multi-pick — trains each way at one platform —
                                    // and is otherwise a tap per direction.
                                    val opts = directionsByLine[line.id]
                                    if (opts != null && opts.size > 1) {
                                        val picked = linePicks[line.id] ?: emptySet()
                                        val allPicked = opts.all { it.id in picked }
                                        TextButton(
                                            onClick = { onToggleAllDirs(line.id) },
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                                        ) {
                                            Text(
                                                if (allPicked) "Clear" else "Both ways",
                                                color = primary, fontSize = 12.sp, fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                }
                                Spacer(Modifier.height(8.dp))
                                when {
                                    line.id in failedDirections && directionsByLine[line.id] == null ->
                                        InlineErr("Couldn't load directions", primary) {
                                            onRetryDirections(line.id)
                                        }

                                    line.id in loadingDirections ||
                                        directionsByLine[line.id] == null ->
                                        Box(Modifier.fillMaxWidth().height(56.dp), Alignment.Center) {
                                            StationlySpinner(size = 22.dp, color = primary)
                                        }

                                    // Loaded, and nothing to board here: the route
                                    // ends at this stop or no longer calls at it.
                                    // A blank card read as a fault. Wording is
                                    // served (dir_none_label); this is the fallback.
                                    directionsByLine[line.id]!!.isEmpty() ->
                                        Text(
                                            layout?.sdText(
                                                "dir_none_label",
                                                mapOf(
                                                    "vehicle" to vehicleNounPlural(mode).lowercase(),
                                                    "line_noun" to lineNounSingular(mode),
                                                    "stop" to stopNounSingular(mode),
                                                )
                                            ) ?: "No ${vehicleNounPlural(mode).lowercase()} on this ${lineNounSingular(mode)} leave from this ${stopNounSingular(mode)}. It may end here, or no longer call here. Untick it to carry on.",
                                            color = Muted, fontSize = 13.sp,
                                            modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)
                                        )

                                    // Directions side by side, two per row, each
                                    // independently checkable — both directions of a
                                    // line is a valid choice and yields two boards.
                                    else -> directionsByLine[line.id]!!.chunked(2).forEach { pair ->
                                        // IntrinsicSize.Max + fillMaxHeight makes both
                                        // cards in a row match the taller one. Without
                                        // it a direction with more destinations grows
                                        // and its neighbour sits short, which reads as
                                        // a rendering fault rather than a difference in
                                        // content.
                                        Row(
                                            Modifier.fillMaxWidth().height(IntrinsicSize.Max),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            pair.forEach { dir ->
                                                DirChoiceCard(
                                                    opt = dir,
                                                    sel = dir.id in (linePicks[line.id] ?: emptySet()),
                                                    primary = primary,
                                                    layout = layout,
                                                    modifier = Modifier.weight(1f).fillMaxHeight().testTag(TestTags.Selection.DIRECTION),
                                                    filter = boardFilters[
                                                        SelectionViewModel.boardFilterKey(line.id, dir.id)
                                                    ] ?: BoardFilter(),
                                                    modeId = mode,
                                                    onOpenFilter = { onOpenFilter(line, dir) },
                                                ) { onToggleDir(line.id, dir) }
                                            }
                                            // Keep a lone card at half width instead
                                            // of letting it stretch across the row.
                                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                                        }
                                        Spacer(Modifier.height(8.dp))
                                    }
                                }
                            }
                        }
                    }
                }

                item { Spacer(Modifier.height(20.dp)) }
            }
        }
    }
}

@Composable
private fun OptRow(
    opt: SduiDropdownOption,
    sel: Boolean,
    primary: Color,
    modeIcon: String?,
    mode: String? = null,
    multiSelect: Boolean = false,
    onBoard: Boolean = false,
    /** Which list this row is in, for the device UI tests ([TestTags]). */
    testTag: String = TestTags.Selection.STATION_ROW,
    /** A third line under the name, e.g. National Rail's "Also here: Elizabeth line". */
    note: String? = null,
    /** False: shown, greyed, and not pickable, with [note] saying why ("No direct trains from King's Cross"). */
    enabled: Boolean = true,
    /** A rail station's TfL roundels beside its name ([RailRowMarks.connections]). */
    connections: List<String> = emptyList(),
    /** A rail station's other marks beside its name: "airport", "ferry". */
    badges: List<String> = emptyList(),
    /** The companies whose trains call at a rail station, as logo plates under the rest ([OperatorPlates]). */
    operators: List<com.stationly.core.util.RailOperatorBadge> = emptyList(),
    /**
     * False where the distance is not from the person ("34 mi from PAD" in
     * "Where are you going?"): the arrow means "from you" on the station step.
     */
    distanceArrow: Boolean = true,
    /** The second line as a screen reader should say it ("R D G, 34 miles from London Paddington"). */
    secondarySpoken: String? = null,
    onClick: () -> Unit
) {
    val displayLabel = remember(opt.label, mode) {
        if (mode == "bus" && opt.label.all { it.isDigit() || it == ' ' } && opt.label.trim().isNotEmpty())
            "Bus ${opt.label.trim()}"
        else opt.label
    }
    val lineColor = remember(opt.color, mode) {
        val c = opt.color
        if (mode != "bus" && c != null) parseColorSafe(c) else null
    }
    // The whole row as one sentence for a screen reader. On iOS a part with its
    // own description (the operator logos, the spoken distance) replaced the
    // row's text, so VoiceOver read "CrossCountry, LNER, Northern" and never
    // "Leeds" (2026-12-27). Android read the same words; now both read this.
    val rowSpoken = remember(displayLabel, connections, badges, opt.secondaryLabel, secondarySpoken, note, operators, onBoard) {
        listOfNotNull(
            displayLabel,
            RailRowMarks.spoken(connections, badges).takeIf { it.isNotBlank() },
            secondarySpoken ?: opt.secondaryLabel?.takeIf { it.isNotBlank() },
            note?.takeIf { it.isNotBlank() },
            operators.takeIf { it.isNotEmpty() }?.joinToString(", ") { it.name },
            if (onBoard) "On board" else null,
        ).joinToString(". ")
    }

    Surface(
        onClick = onClick,
        enabled = enabled,
        color = if (sel) primary.copy(0.08f) else Surface1,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, if (sel) primary.copy(0.5f) else White08),
        modifier = Modifier.fillMaxWidth().testTag(testTag)
            .then(if (multiSelect) Modifier.semantics { role = Role.Checkbox; toggleableState = ToggleableState(sel) }
                  else Modifier.semantics { selected = sel })
    ) {
        Row(Modifier.padding(end = 14.dp, top = 14.dp, bottom = 14.dp).clearAndSetSemantics { contentDescription = rowSpoken },
            verticalAlignment = Alignment.CenterVertically) {
            if (lineColor != null) {
                Box(Modifier.width(5.dp).height(32.dp).background(lineColor, RoundedCornerShape(topEnd = 4.dp, bottomEnd = 4.dp)))
                Spacer(Modifier.width(12.dp))
            } else Spacer(Modifier.width(14.dp))

            if (modeIcon != null) {
                Box(Modifier.size(34.dp).background(Color.White, CircleShape)
                    .border(1.dp, primary.copy(0.25f), CircleShape).padding(5.dp), Alignment.Center) {
                    coil3.compose.AsyncImage(model = modeIcon, contentDescription = null, modifier = Modifier.fillMaxSize())
                }
                Spacer(Modifier.width(12.dp))
            } else if (opt.iconUrl != null) {
                coil3.compose.AsyncImage(model = opt.iconUrl, contentDescription = null, modifier = Modifier.size(28.dp))
                Spacer(Modifier.width(10.dp))
            }

            Column(Modifier.weight(1f)) {
                // Station name — always high-contrast onSurface. Selected state is
                // indicated by the card's border + tick, not by recolouring the
                // title (which made it disappear on light theme).
                // Medium whether picked or not: a heavier name re-wraps a long one
                // when it is ticked. Marks (the Tube, an airport) follow the last
                // word as one unit, so a name that wraps carries them along.
                val nameColor = MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 1f else 0.45f)
                if (connections.isNotEmpty() || badges.isNotEmpty()) {
                    val density = LocalDensity.current
                    val marksW = 6f + stationMarksWidth(connections.size, badges.size)
                    val marks = remember(connections, badges, enabled, density) {
                        mapOf("marks" to InlineTextContent(
                            with(density) { Placeholder(marksW.dp.toSp(), (ROUNDEL_DP + 1f).dp.toSp(), PlaceholderVerticalAlign.TextCenter) },
                        ) {
                            StationMarks(connections, badges, Modifier.padding(start = 6.dp).graphicsLayer { alpha = if (enabled) 1f else 0.45f })
                        })
                    }
                    Text(
                        buildAnnotatedString { append(displayLabel); appendInlineContent("marks", " ") },
                        inlineContent = marks, color = nameColor, fontWeight = FontWeight.Medium,
                        fontSize = 15.sp, lineHeight = 20.sp, maxLines = 3, overflow = TextOverflow.Ellipsis,
                    )
                } else {
                    Text(displayLabel, color = nameColor, fontWeight = FontWeight.Medium,
                        fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                val hasDistance = opt.secondaryLabel != null
                val hasTags = !opt.tags.isNullOrEmpty()
                if (hasDistance || hasTags) {
                    Spacer(Modifier.height(5.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        opt.secondaryLabel?.let { secondary ->
                            // Muted onSurfaceVariant so it reads as supporting text
                            // in both themes (the old primary tint vanished on light).
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                // The arrow is for a distance ("0.2 mi", "<0.1 mi", "ZFD · 1.1 mi");
                                // "Closed now" may come instead or first, and a count
                                // ("12 trains in the next 2 hours") is not one (2026-12-21).
                                if (distanceArrow && DISTANCE_TEXT.containsMatchIn(secondary)) {
                                    Icon(Icons.Rounded.NearMe, null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(11.dp))
                                    Spacer(Modifier.width(4.dp))
                                }
                                Text(secondary,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = 12.sp,
                                    modifier = if (secondarySpoken != null) Modifier.semantics { contentDescription = secondarySpoken } else Modifier)
                            }
                        }
                        opt.tags?.forEach { hex ->
                            val dotColor = remember(hex) { parseColorSafe(hex) }
                            if (dotColor != null) {
                                Box(Modifier.size(8.dp).background(dotColor, CircleShape)
                                    .border(0.5.dp, White25.copy(alpha = 0.6f), CircleShape))
                            }
                        }
                    }
                }
                if (note != null) {
                    Spacer(Modifier.height(3.dp))
                    Text(note, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                if (operators.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    OperatorPlates(operators)
                }
            }

            // On single-pick steps (mode, station) the tick only appears once
            // something is chosen. On the multi-select line step an EMPTY
            // affordance is drawn on every row as well, because a list where
            // unselected rows show nothing reads as "pick one" — the user has
            // no way to discover they can tick several.
            if (onBoard) {
                Spacer(Modifier.width(8.dp))
                Text(
                    "On board",
                    color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Medium,
                    letterSpacing = 0.4.sp
                )
            }

            if (sel) {
                Spacer(Modifier.width(8.dp))
                Box(Modifier.size(22.dp).background(primary, CircleShape), Alignment.Center) {
                    Icon(Icons.Rounded.Check, null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(14.dp))
                }
            } else if (multiSelect && enabled) {
                Spacer(Modifier.width(8.dp))
                Box(
                    Modifier.size(22.dp)
                        .border(1.5.dp, MaterialTheme.colorScheme.onSurfaceVariant.copy(0.35f), CircleShape)
                )
            }
        }
    }
}

/* ═══════════════════════════════════════════════════════════════
   Small section header
   ═══════════════════════════════════════════════════════════════ */
@Composable
private fun SectionHeader(label: String) {
    Text(label.uppercase(), color = Muted, fontSize = 11.sp,
        fontWeight = FontWeight.Bold, letterSpacing = 1.sp,
        modifier = Modifier.padding(bottom = 4.dp))
}

@Composable
private fun DirCard(opt: SduiDropdownOption, sel: Boolean, primary: Color, layout: SduiAppScreen?, onClick: () -> Unit) {
    // Static chrome labels are backend-overridable via SDUI (dir_* keys); the
    // strings below are only offline fallbacks.
    val towardsLabel  = layout?.sdText("dir_towards_label") ?: "towards"
    val stationsLabel = layout?.sdText("dir_stations_label") ?: "STATIONS THIS WAY"
    val stationsToTpl = layout?.sdText("dir_stations_to_label") ?: "STATIONS TO {dest}"
    val splitHint     = layout?.sdText("dir_split_hint") ?: "This direction splits. Tap a destination above for its full line of stops."
    // Bind to the STRUCTURED route fields the backend sends (directionName /
    // towards / destinations / upcomingStations). Fall back to parsing the
    // legacy label / secondaryLabel strings so older payloads still render.
    val lbl  = opt.label
    val tIdx = lbl.indexOf(" towards", ignoreCase = true)
    val parsedDir     = if (tIdx > 0) lbl.substring(0, tIdx).trim() else lbl.trim()
    val parsedTowards = if (tIdx > 0) lbl.substring(tIdx + 8).trim().substringBefore('\n').trim() else ""

    // "towards X" — the most relevant NEXT station in this direction (what the
    // platform signage shows), not the terminus.
    val towards = opt.towards?.takeIf { it.isNotBlank() }
        ?: opt.upcomingStations?.firstOrNull()
        ?: parsedTowards.takeIf { it.isNotBlank() }
        ?: parsedDir

    // Reachable destinations as FULL objects — each carries its own branch stops
    // in `upcomingStations`, so tapping a chip swaps the timeline to that branch.
    val destObjs = opt.destinations ?: emptyList()
    val fallbackDestLabels = if (destObjs.isEmpty() && tIdx > 0)
        lbl.substring(tIdx + 8).trim().split('\n').map { it.trim() }.filter { it.isNotBlank() }.drop(1)
    else emptyList()

    // Default timeline = the common trunk shared by all branches
    // (direction-level upcomingStations). Empty at a hard junction.
    val commonStops = opt.upcomingStations
        ?: opt.secondaryLabel?.split(" · ")?.map { it.trim() }?.filter { it.isNotBlank() }
        ?: emptyList()

    // Tapping a destination chip selects that branch; null = the default view.
    var selectedDestId by remember(opt.id) { mutableStateOf<String?>(null) }
    val selectedDest = destObjs.firstOrNull { it.id == selectedDestId }
    val routeSplits = destObjs.size > 1

    // Timeline stops: a selected branch → else the common trunk. At a hard
    // junction (no common trunk) we deliberately DON'T preview an arbitrary
    // branch; the headline lists the destinations and a note invites a tap.
    val activeStops = selectedDest?.upcomingStations?.takeIf { it.isNotEmpty() } ?: commonStops

    // Headline target: a chosen branch's NEXT stop → else the next common stop →
    // else (junction, nothing chosen) the destination list itself.
    val displayedTowards = when {
        selectedDest != null -> selectedDest.upcomingStations?.firstOrNull() ?: selectedDest.label
        commonStops.isNotEmpty() -> towards
        destObjs.isNotEmpty() -> summariseDestinations(destObjs.map { it.label })
        else -> towards
    }

    // Compass badge only for rail/tube/overground (Northbound … / Clockwise).
    // Buses report directionName="Towards" and inbound/outbound is meaningless to
    // passengers, so those get no badge — the "towards X" headline carries it.
    val dir = (opt.directionName ?: parsedDir).lowercase()
    val compassIcon: ImageVector? = when {
        dir.contains("north")        -> Icons.Filled.North
        dir.contains("south")        -> Icons.Filled.South
        dir.contains("east")         -> Icons.Filled.East
        dir.contains("west")         -> Icons.Filled.West
        dir.contains("clockwise")    -> Icons.Rounded.Loop   // covers anticlockwise too
        else                         -> null
    }
    val badgeText = (opt.directionName ?: parsedDir).takeIf { compassIcon != null }

    Surface(
        onClick = onClick,
        color = if (sel) primary.copy(0.07f) else Surface1,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(if (sel) 1.5.dp else 1.dp, if (sel) primary.copy(0.55f) else White08),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(Modifier.fillMaxWidth()) {
            Box(
                Modifier
                    .width(4.dp)
                    .fillMaxHeight()
                    .background(
                        if (sel) primary else primary.copy(0.25f),
                        RoundedCornerShape(topStart = 18.dp, bottomStart = 18.dp)
                    )
            )
            Column(Modifier.weight(1f).padding(start = 14.dp, end = 16.dp, top = 16.dp, bottom = 16.dp)) {
                // Compass cue + tick header — RAIL ONLY (compassIcon != null).
                // Gated purely on compass presence, NEVER on `sel`, and pinned to
                // the tick's height so selecting a card only fades the tick in/out
                // *inside* an already-reserved row — the card never changes height.
                if (compassIcon != null) {
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 22.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (badgeText != null) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Icon(compassIcon, null, tint = Muted, modifier = Modifier.size(13.dp))
                                Text(badgeText.uppercase(), color = Muted,
                                    fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        if (sel) {
                            Box(Modifier.size(22.dp).background(primary, CircleShape), Alignment.Center) {
                                Icon(Icons.Rounded.Check, null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(13.dp))
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }

                // "towards {next station}" — the HIGHLIGHTED headline. The station
                // name is the boldest element on the card; "towards" is a quiet
                // muted lead-in, baseline-aligned so they read as one phrase.
                Row(Modifier.fillMaxWidth()) {
                    Text("$towardsLabel ", color = Muted, fontSize = 13.sp,
                        fontWeight = FontWeight.Medium, modifier = Modifier.alignByBaseline())
                    Text(
                        displayedTowards,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).alignByBaseline()
                    )
                    // Bus cards have no compass header, so the selected tick rides
                    // at the end of the headline row instead. The 18sp headline is
                    // already ~tick-tall, so toggling it doesn't grow the row.
                    if (sel && compassIcon == null) {
                        Spacer(Modifier.width(8.dp))
                        Box(
                            Modifier.align(Alignment.CenterVertically)
                                .size(22.dp).background(primary, CircleShape),
                            Alignment.Center
                        ) {
                            Icon(Icons.Rounded.Check, null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(13.dp))
                        }
                    }
                }

                // Destination chips. With >1 destination they're TAPPABLE: tapping
                // one swaps the timeline below to that branch's stops; tapping
                // again returns to the common trunk.
                if (destObjs.isNotEmpty() || fallbackDestLabels.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.horizontalScroll(rememberScrollState())
                    ) {
                        Icon(Icons.Rounded.Place, null, tint = primary.copy(0.7f), modifier = Modifier.size(13.dp))
                        destObjs.forEach { d ->
                            val isSel = d.id == selectedDestId
                            // Only worth tapping if this branch has its own stops AND
                            // there's more than one destination to disambiguate.
                            val tappable = destObjs.size > 1 && !d.upcomingStations.isNullOrEmpty()
                            Box(
                                Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (isSel) primary.copy(0.22f) else primary.copy(0.10f))
                                    .border(0.5.dp, if (isSel) primary.copy(0.6f) else primary.copy(0.30f), RoundedCornerShape(8.dp))
                                    .then(if (tappable) Modifier.clickable { selectedDestId = if (isSel) null else d.id } else Modifier)
                                    .padding(horizontal = 9.dp, vertical = 4.dp)
                            ) {
                                Text(d.label, color = MaterialTheme.colorScheme.onSurface,
                                    fontSize = 12.sp, fontWeight = if (isSel) FontWeight.Bold else FontWeight.SemiBold,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        fallbackDestLabels.forEach { dest ->
                            Box(
                                Modifier
                                    .background(primary.copy(0.10f), RoundedCornerShape(8.dp))
                                    .border(0.5.dp, primary.copy(0.30f), RoundedCornerShape(8.dp))
                                    .padding(horizontal = 9.dp, vertical = 4.dp)
                            ) {
                                Text(dest, color = MaterialTheme.colorScheme.onSurface,
                                    fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }

                // Stations sequence. By default we ALWAYS show a sequence: the
                // common trunk if branches share one, otherwise the selected
                // branch. Tapping a chip swaps to that branch.
                if (activeStops.isNotEmpty()) {
                    val timelineLabel = if (selectedDest != null)
                        interpolate(stationsToTpl, mapOf("dest" to selectedDest.label.uppercase()))
                    else stationsLabel
                    Spacer(Modifier.height(12.dp))
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .background(White08, RoundedCornerShape(10.dp))
                            .padding(horizontal = 10.dp, vertical = 7.dp)
                    ) {
                        Column {
                            Text(
                                timelineLabel,
                                color = Muted,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 0.8.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(bottom = 5.dp)
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.horizontalScroll(rememberScrollState())
                            ) {
                                activeStops.forEachIndexed { i, stop ->
                                    if (i > 0) {
                                        Text("  →  ", color = primary.copy(0.55f), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Box(Modifier.size(5.dp).background(primary.copy(0.6f), CircleShape))
                                        Text(stop, color = White90, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1)
                                    }
                                }
                            }
                        }
                    }
                }

                // "Routes split" note — sits BELOW the stops, shown when the
                // direction branches and no specific destination is chosen yet.
                if (routeSplits && selectedDest == null) {
                    Spacer(Modifier.height(8.dp))
                    Text(splitHint, color = Muted, fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium, lineHeight = 15.sp)
                }
            }
        }
    }
}

/* ═══════════════════════════════════════════════════════════════
   Shared utilities
   ═══════════════════════════════════════════════════════════════ */
/**
 * The step's own content is still loading. Inline rather than an overlay: there
 * is nothing behind it yet to protect, and the back button must stay live.
 */
@Composable private fun Loader(primary: Color) = Box(Modifier.fillMaxSize(), Alignment.Center) {
    StationlySpinner(size = 28.dp, color = primary)
}

@Composable
private fun Err(msg: String, primary: Color, onRetry: () -> Unit) {
    Box(Modifier.fillMaxSize(), Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(32.dp)) {
            Icon(Icons.Rounded.WifiOff, null, tint = White25, modifier = Modifier.size(40.dp))
            Spacer(Modifier.height(12.dp))
            Text(msg, color = Muted, textAlign = TextAlign.Center, fontSize = 13.sp)
            Spacer(Modifier.height(16.dp))
            Button(onClick = onRetry, colors = ButtonDefaults.buttonColors(containerColor = primary),
                shape = RoundedCornerShape(10.dp), modifier = Modifier.height(38.dp)) {
                Icon(Icons.Rounded.Refresh, null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(6.dp))
                Text("Retry", color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Bold, fontSize = 12.sp)
            }
        }
    }
}

/* ═══════════════════════════════════════════════════════════════
   Modern CTA
   ═══════════════════════════════════════════════════════════════ */
@Composable
private fun ModernCtaButton(label: String, primary: Color, onClick: () -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    // Solid primary background — holds clean onPrimary contrast in both themes.
    // (The earlier 3-stop gradient had a lemon mid-stop that swallowed the text
    // on light theme.)
    var pressed by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (pressed) 0.97f else 1f, tween(100), label = "cta_scale")

    Box(
        modifier = Modifier
            .testTag(TestTags.Selection.SAVE)
            .fillMaxWidth().height(60.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(shape).background(primary)
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        pressed = event.changes.any { it.pressed }
                    }
                }
            }
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
            // A tick, not a rocket. This button only appears once the selection
            // is complete, so its job is to read as "accept what I've chosen" —
            // a confirmation glyph says that; a launch glyph says "something
            // else is about to happen".
            Icon(Icons.Rounded.CheckCircle, null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(21.dp))
            Spacer(Modifier.width(10.dp))
            Text(label, color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp, letterSpacing = 0.3.sp)
        }
    }
}

@Composable
private fun Saving(primary: Color, text: String) {
    // Still, like the boards: the title says what is happening and the thin bar
    // that it is under way. No pulsing glow, no sliding train, no "Connecting…"
    // (it saves, it does not connect; UX review round 2, owner: no pulsing).
    Box(
        Modifier.fillMaxSize()
            .pointerInput(Unit) { awaitPointerEventScope { while (true) { awaitPointerEvent() } } }
            .background(MaterialTheme.colorScheme.background.copy(0.97f)).padding(32.dp),
        Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Rounded.Train, null, tint = primary, modifier = Modifier.size(36.dp))
            Spacer(Modifier.height(20.dp))
            Text(text, color = White90, fontWeight = FontWeight.Bold, fontSize = 18.sp, textAlign = TextAlign.Center,
                modifier = Modifier.semantics { liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite })
            Spacer(Modifier.height(28.dp))
            LinearProgressIndicator(
                Modifier.fillMaxWidth(0.5f).height(1.5.dp).clip(RoundedCornerShape(1.dp)),
                color = primary, trackColor = primary.copy(0.1f))
        }
    }
}

private fun parseColorSafe(hex: String): Color? {
    return try {
        val clean = hex.trim().removePrefix("#")
        val argb = when (clean.length) {
            6 -> "FF$clean".toLong(16)
            8 -> clean.toLong(16)
            else -> return null
        }
        Color(argb.toInt())
    } catch (_: Exception) { null }
}

/**
 * Compact direction card, sized to sit two-per-row.
 *
 * The full [DirCard] carries a route timeline, destination branch chips and a
 * split hint — none of which survives being squeezed into half an iPhone 11's
 * width. This variant keeps only what you need to answer "which way am I
 * going": the compass badge, the direction name, and the next station towards.
 * It is a checkbox, not a radio: both directions of a line can be selected, and
 * each one becomes its own board section.
 */
@Composable
private fun DirChoiceCard(
    opt: SduiDropdownOption,
    sel: Boolean,
    primary: Color,
    layout: SduiAppScreen?,
    modifier: Modifier = Modifier,
    filter: BoardFilter = BoardFilter(),
    modeId: String? = null,
    onOpenFilter: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    val towardsLabel = layout?.sdText("dir_towards_label") ?: "towards"

    // Same structured-first, parse-as-fallback binding the full DirCard uses, so
    // both render identically off one payload.
    val lbl = opt.label
    val tIdx = lbl.indexOf(" towards", ignoreCase = true)
    val parsedDir = if (tIdx > 0) lbl.substring(0, tIdx).trim() else lbl.trim()
    val parsedTowards =
        if (tIdx > 0) lbl.substring(tIdx + 8).trim().substringBefore('\n').trim() else ""

    // Buses report directionName as the literal word "Towards" and some modes
    // send nothing at all, which rendered a card titled "Towards" above
    // "towards Gordon Cottages". Fall back to the full label in that case, and
    // suppress the now-duplicate second line.
    val rawDirName = opt.directionName?.trim().orEmpty()
    val hasCompass = rawDirName.isNotBlank() && !rawDirName.equals("Towards", ignoreCase = true)
    val dirName = when {
        hasCompass -> rawDirName
        opt.label.isNotBlank() -> opt.label.trim()
        else -> parsedDir
    }
    val towards = opt.towards?.takeIf { it.isNotBlank() }
        ?: opt.upcomingStations?.firstOrNull()
        ?: parsedTowards.takeIf { it.isNotBlank() }

    val dir = dirName.lowercase()
    val compassIcon: ImageVector? = when {
        dir.contains("north")     -> Icons.Filled.North
        dir.contains("south")     -> Icons.Filled.South
        dir.contains("east")      -> Icons.Filled.East
        dir.contains("west")      -> Icons.Filled.West
        dir.contains("clockwise") -> Icons.Rounded.Loop   // covers anticlockwise too
        else                      -> null
    }

    Surface(
        onClick = onClick,
        color = if (sel) primary.copy(0.10f) else Surface1,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(if (sel) 1.5.dp else 1.dp, if (sel) primary.copy(0.6f) else White08),
        // The tick is drawn, so say it too: VoiceOver and TalkBack read
        // "selected" on a ticked direction (it said nothing either way), and a
        // UI test can see that a terminus's only direction came ticked.
        modifier = modifier.semantics { selected = sel }
    ) {
        Column(Modifier.padding(12.dp).fillMaxHeight()) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                if (compassIcon != null) {
                    Icon(compassIcon, null, tint = primary, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(5.dp))
                }
                Spacer(Modifier.weight(1f))
                // Tick box on every card, filled when checked — the affordance
                // has to read as multi-select even before anything is picked.
                if (sel) {
                    Box(Modifier.size(19.dp).background(primary, CircleShape), Alignment.Center) {
                        Icon(
                            Icons.Rounded.Check, null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(12.dp)
                        )
                    }
                } else {
                    Box(
                        Modifier.size(19.dp).border(
                            1.5.dp,
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(0.35f),
                            CircleShape
                        )
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                dirName.replaceFirstChar { it.uppercase() },
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            // Only when the title is a compass bearing — otherwise the title
            // ALREADY says "Towards X" and this repeats it.
            if (hasCompass && !towards.isNullOrBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    "$towardsLabel $towards",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 11.sp, lineHeight = 14.sp,
                    maxLines = 2, overflow = TextOverflow.Ellipsis
                )
            }

            // Where this direction ENDS UP.
            //
            // `towards` is the next stop — correct platform signage, but it
            // answers the wrong question when you are choosing a board. "Towards
            // Russell Square" gives no hint that this is the Heathrow direction,
            // which is the thing people actually decide on. The termini were
            // already in the payload and simply weren't shown.
            val destLabels = opt.destinations?.map { it.label }.orEmpty()
            if (destLabels.isNotEmpty()) {
                Spacer(Modifier.height(5.dp))
                // One per line rather than a run-on summary: on a junction these
                // are genuinely different journeys and a comma-joined list made
                // them read as one place.
                destLabels.forEach { dest ->
                    Row(verticalAlignment = Alignment.Top) {
                        Icon(
                            Icons.Rounded.ArrowRightAlt, null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(0.7f),
                            modifier = Modifier.size(12.dp).padding(top = 1.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            dest,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(0.85f),
                            fontSize = 10.sp, lineHeight = 13.sp,
                            maxLines = 2, overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(Modifier.height(2.dp))
                }
                // No split warning here: listing several destinations already
                // says the direction divides, so the extra sentence was saying
                // the same thing twice on a card that has little room.
            }

            // Filter row — only once the direction is actually chosen. Showing it
            // on unpicked cards would put a second tap target on something the
            // user hasn't committed to, and read as clutter on a half-width card.
            if (sel && onOpenFilter != null) {
                // Push the filter row to the card's BOTTOM edge. Both cards in a
                // row are the same height now, so without this the control sits
                // at a different vertical position on each — and it reads as the
                // card's footer, which it should look like.
                Spacer(Modifier.weight(1f).heightIn(min = 8.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(0.15f))
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    Modifier.fillMaxWidth().clickable(onClick = onOpenFilter),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Rounded.FilterList, null,
                        tint = if (filter.isActive) primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(13.dp)
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        filter.summary(modeId),
                        color = if (filter.isActive) primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 10.sp, lineHeight = 13.sp,
                        fontWeight = if (filter.isActive) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}


/**
 * A chosen line, collapsed while the user works on another.
 *
 * States the answers rather than merely showing the line is closed: which
 * directions were picked and any filter on each. Without that the user has to
 * reopen lines one at a time to remember what they already decided, which is
 * exactly the cost the accordion was meant to remove.
 */
@Composable
private fun CollapsedLineSummary(
    picks: Set<String>,
    directions: List<SduiDropdownOption>?,
    filters: Map<String, BoardFilter>,
    lineId: String,
    modeId: String?,
    primary: Color,
    onClick: () -> Unit,
) {
    // Resolve ids to labels where the direction list is loaded; fall back to the
    // raw id so a collapsed line is never blank while its fetch is in flight.
    val parts = picks.map { dirId ->
        val label = directions?.find { it.id == dirId }
            ?.let(::directionSummaryLabel)
            ?: dirId.replaceFirstChar { c -> c.uppercase() }
        val filter = filters[SelectionViewModel.boardFilterKey(lineId, dirId)] ?: BoardFilter()
        if (filter.isActive) "$label (${filter.summary(modeId)})" else label
    }

    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 8.dp, top = 6.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .background(primary.copy(0.07f))
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            Icons.Rounded.Check, null,
            tint = primary, modifier = Modifier.size(13.dp)
        )
        Spacer(Modifier.width(6.dp))
        Text(
            if (parts.isEmpty()) "No direction chosen yet" else parts.joinToString(" · "),
            color = if (parts.isEmpty()) MaterialTheme.colorScheme.error else White90,
            fontSize = 11.sp, lineHeight = 14.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 2, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Spacer(Modifier.width(6.dp))
        Text(
            "Edit",
            color = primary, fontSize = 10.sp, fontWeight = FontWeight.Bold
        )
    }
}

/**
 * One-line description of a filter, for the direction card.
 *
 * Takes the transport mode because "All trains" is wrong on a bus, tram or river
 * board — it was hardcoded and shipped that way.
 */
private fun BoardFilter.summary(modeId: String? = null): String = when {
    !isActive -> "All ${vehicleNounPlural(modeId).lowercase()}"
    mode == FilterMode.VIA -> "via $viaSummary"
    destinationIds.size == 1 -> "1 destination"
    else -> "${destinationIds.size} destinations"
}


/**
 * Compact inline error + retry, sized for a row inside a LazyColumn item.
 *
 * The full-screen [Err] centres itself with `fillMaxSize()`, which inside a lazy
 * item has an unbounded height constraint — it degrades to wrap-content and
 * renders a large icon block in the middle of the line list. This is the same
 * affordance at row scale.
 */
@Composable
private fun InlineErr(msg: String, primary: Color, onRetry: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Rounded.WifiOff, null, tint = White25, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(8.dp))
        Text(msg, color = Muted, fontSize = 12.sp, modifier = Modifier.weight(1f))
        TextButton(onClick = onRetry) {
            Text("Retry", color = primary, fontWeight = FontWeight.Bold, fontSize = 12.sp)
        }
    }
}

/**
 * One direction, in the few words the collapsed line summary has room for.
 *
 * A compass direction when the mode has one ("Westbound"). Otherwise where it
 * GOES, its terminus ("Putney Bridge Station", or "Edgware +1" where it
 * divides), then the next stop, then the option's own label. It used to take
 * `directionName` as-is, and every bus stop sends the literal word "Towards"
 * there, so a two-way bus line summarised as "Towards · Towards" (QA
 * 2026-11-23, finding #6). The direction card below already refuses a bare
 * "Towards"; this is the same rule for the summary.
 *
 * iOS: shared code; the iOS app uses this same screen.
 */
private val WHITESPACE = Regex("\\s+")

internal fun directionSummaryLabel(opt: SduiDropdownOption): String {
    val compass = opt.directionName?.trim().orEmpty()
    if (compass.isNotBlank() && !compass.equals("Towards", ignoreCase = true)) return compass
    // Where it ENDS UP, as the direction card's "→" lines say. Not `towards`:
    // that is the NEXT STOP ("Levana Close"), which on device made the summary
    // name two side streets instead of Putney Bridge and Clapham Junction.
    // TfL stop names carry stray double spaces ("Clapham Junction Stn  / the Falcon").
    val termini = opt.destinations?.map { it.label.replace(WHITESPACE, " ").trim() }
        ?.filter { it.isNotBlank() }.orEmpty()
    if (termini.isNotEmpty()) {
        return if (termini.size == 1) termini.first() else "${termini.first()} +${termini.size - 1}"
    }
    return opt.towards?.trim()?.takeIf { it.isNotBlank() }
        ?: opt.label.trim().takeIf { it.isNotBlank() }
        ?: compass
}


/* ═══════════════════════════════════════════════════════════════
   National Rail
   ═══════════════════════════════════════════════════════════════ */

/** A station only TfL trains call at: offer that TfL board instead (wireframe Station.dc.html). */
@Composable
private fun TflOnlyCard(station: SduiDropdownOption, primary: Color, onSwitch: () -> Unit, onDismiss: () -> Unit) {
    val tfl = station.tflOnly ?: return
    Surface(
        color = primary.copy(0.08f),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, primary.copy(0.4f)),
        modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp).testTag(TestTags.Selection.RAIL_TFL_ONLY),
    ) {
        Column(Modifier.padding(14.dp)) {
            Text(station.label, color = White90, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            Spacer(Modifier.height(4.dp))
            Text(RailSelection.tflOnlyNote(tfl), color = Muted, fontSize = 13.sp)
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(onClick = onSwitch, color = primary, shape = RoundedCornerShape(10.dp)) {
                    Text(RailSelection.tflOnlyAction(tfl), color = MaterialTheme.colorScheme.onPrimary,
                        fontWeight = FontWeight.SemiBold, fontSize = 14.sp,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp))
                }
                Spacer(Modifier.width(12.dp))
                Text("Not this one", color = Muted, fontSize = 13.sp,
                    modifier = Modifier.clickable(onClick = onDismiss).padding(6.dp))
            }
        }
    }
}

/**
 * National Rail step 3 (wireframe Destination.dc.html). A rail station has one
 * board, so this replaces the line and direction step: every train, or only
 * the trains calling at the stations chosen here. The chips are the station's
 * most frequent calling points (served on the direction's `destinations`);
 * the search finds any other station.
 */
@Composable
private fun RailDestinationScreen(
    primary: Color,
    modeIcon: String?,
    stationName: String?,
    direction: SduiDropdownOption?,
    loading: Boolean,
    failed: Boolean,
    filter: BoardFilter,
    results: List<SduiDropdownOption>,
    insight: RailStationInsight?,
    /** Where trains from here go, learned over weeks; null until it answers. */
    reach: com.stationly.core.model.RailStationReachResponse? = null,
    originId: String? = null,
    /** The station's own code, for "34 mi from PAD"; the reach answer's when it has one. */
    originCrs: String? = null,
    onAll: () -> Unit,
    onToggle: (id: String, name: String) -> Unit,
    onSearch: (String) -> Unit,
    onRetry: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    LaunchedEffect(query) { delay(300); onSearch(query) }
    // In use (focused, or holding a search), the field rises to the top: the
    // heading, the note and "All departures" step aside, so the results get
    // the room above the keyboard (owner, 2026-12-24).
    var focused by remember { mutableStateOf(false) }
    val searching = focused || query.isNotBlank()
    val keys = com.stationly.app.ui.common.rememberSearchKeyboard()
    val listState = rememberLazyListState()
    LaunchedEffect(searching) { if (searching) listState.animateScrollToItem(0) }
    val chosen = filter.viaStops
    val chosenIds = filter.viaStopIds
    val from = stationName?.takeIf { it.isNotBlank() } ?: "here"
    val code = reach?.crs?.takeIf { it.isNotBlank() } ?: originCrs?.takeIf { it.isNotBlank() }
    // Where trains from here go in general, learned over weeks, so a station
    // set up at midnight still has suggestions (owner, 2026-12-24); the live
    // board's own most-called stations when nothing is learned yet; the
    // timetable list (frequentCallingPoints) when neither has answered.
    val livePopular = insight?.popular.orEmpty()
    // How often trains go to each, next to the busiest place they go: learned
    // first, the live board's own counts before anything is learned.
    fun levelOf(id: String): Int? = RailRowMarks.level(
        reach?.weights?.get(id) ?: reach?.top?.firstOrNull { it.id == id }?.weight?.takeIf { it > 0f }
            ?: insight?.weights?.get(id).takeIf { reach?.top.isNullOrEmpty() }
    )
    // Line 2 of a station here (product and design review, 2026-12-25):
    // "RDG · 34 mi from PAD · Lots of trains". The distance is a straight line
    // from the station being set up, so it names that station, never "you".
    fun whereLine(crs: String?, distance: String?, words: String?): String? = listOfNotNull(
        crs?.takeIf { it.isNotBlank() },
        distance?.takeIf { it.isNotBlank() }?.let { d ->
            if (code == null) d
            else com.stationly.core.config.SduiConfig.text("rail.dest.distance_from", "{distance} from {code}", "distance" to d, "code" to code)
        },
        words,
    ).joinToString(" · ").takeIf { it.isNotEmpty() }
    // The same, as a screen reader says it: the code letter by letter, miles
    // in full, the station by name.
    fun whereSpoken(crs: String?, distance: String?, words: String?): String? = listOfNotNull(
        crs?.takeIf { it.isNotBlank() }?.toList()?.joinToString(" "),
        distance?.takeIf { it.isNotBlank() }?.let { d ->
            com.stationly.core.config.SduiConfig.text("rail.dest.distance_spoken", "{distance} from {station}",
                "distance" to spokenDistance(d), "station" to from)
        },
        words,
    ).joinToString(", ").takeIf { it.isNotEmpty() }
    // Learned suggestions, best first as the backend ranks them: big stations
    // to change at, then where most trains go (owner, 2026-12-25: "the popular
    // big junction ones first").
    val learned = reach?.top.orEmpty().filter { it.id != originId }.map { t ->
        SduiDropdownOption(
            id = t.id, label = t.name, crs = t.crs.takeIf { it.isNotBlank() }, distance = t.distance,
            alsoHere = t.alsoHere, badges = t.badges,
        )
    }
    val chips = learned.takeIf { it.isNotEmpty() } ?: livePopular.takeIf { it.isNotEmpty() } ?: direction?.destinations.orEmpty()
    val chipsLabel = when {
        learned.isNotEmpty() -> com.stationly.core.config.SduiConfig.text("rail.dest.popular_label", "Popular from here")
        livePopular.isNotEmpty() -> com.stationly.core.config.SduiConfig.text("rail.dest.live_label", "Popular from here right now")
        else -> com.stationly.core.config.SduiConfig.text("rail.dest.frequent_label", "Most frequent from here")
    }
    // Eight at first; the rest a tap away, search for anything else.
    var showAll by rememberSaveable(originId) { mutableStateOf(false) }
    val firstCount = 8
    val shownChips = if (showAll) chips else chips.take(firstCount)
    // Every station seen here (search, suggestions), so one picked from a
    // search keeps its code and distance once the search is cleared.
    val seen = remember(originId) { mutableStateMapOf<String, SduiDropdownOption>() }
    LaunchedEffect(results) { results.forEach { seen[it.id] = it } }
    LaunchedEffect(learned) { learned.forEach { seen[it.id] = it } }
    // A searched station no train from here goes to: greyed out with why once
    // the learning has seen enough of the week to say so, a quiet hint before.
    val reached = reach?.to?.toSet()?.takeIf { it.isNotEmpty() }
    val noDirect = com.stationly.core.config.SduiConfig.text("rail.dest.no_direct", "No direct trains from {from}", "from" to from)
    val notSeen = com.stationly.core.config.SduiConfig.text("rail.dest.not_seen", "No direct train from {from} seen yet", "from" to from)

    // One station row here: name and marks, then code, distance and how often
    // trains go, as search shows a station. No location arrow (that means
    // "from you" on the station step), no operators line (a station's
    // operators include ones that never run from here).
    @Composable
    fun StationOpt(o: SduiDropdownOption, words: String?, note: String? = null, enabled: Boolean = true, onClick: () -> Unit) {
        val icons = remember(o) { RailRowMarks.connections(o.alsoHere) { ModeIconStore.cachedIconBitmap(it) != null } }
        val shown = icons.orEmpty()
        val structured = o.crs != null || o.distance != null
        val line = if (structured) whereLine(o.crs, o.distance, words)
            else listOfNotNull(o.secondaryLabel, words).joinToString(" · ").takeIf { it.isNotEmpty() }
        OptRow(o.copy(secondaryLabel = line), o.id in chosenIds, primary, null, multiSelect = true,
            testTag = TestTags.Selection.RAIL_STOP,
            note = note ?: if (icons == null) RailSelection.alsoHere(o.alsoHere) else null, enabled = enabled,
            connections = shown, badges = RailRowMarks.badges(o),
            distanceArrow = false, secondarySpoken = if (structured) whereSpoken(o.crs, o.distance, words) else null,
            onClick = onClick)
    }

    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 2.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxSize().nestedScroll(keys.dismissOnDrag).testTag(TestTags.Selection.RAIL_DESTINATION),
    ) {
        if (!searching) item(key = "head") {
            Column(Modifier.animateItem()) {
                Spacer(Modifier.height(16.dp))
                StepHeader(modeIcon, primary, "Where are you going?", "From $from. See every train, or just yours.")
                Spacer(Modifier.height(12.dp))
            }
        } else item(key = "top") { Spacer(Modifier.height(10.dp)) }
        // A note, not a choice: a quiet surface with no border, so it never
        // reads as picked next to the selected "All departures" card.
        if (insight?.busy == true && !searching) item(key = "busy") {
            Row(
                Modifier.animateItem().fillMaxWidth().background(Surface2, RoundedCornerShape(12.dp)).padding(12.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Icon(Icons.Rounded.Train, null, tint = Muted, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(10.dp))
                Text(insight.busyNote, color = White90, fontSize = 13.sp)
            }
        }
        if (!searching) item(key = "all") {
            Box(Modifier.animateItem()) {
                OptRow(
                    SduiDropdownOption(id = "all", label = "All departures",
                        secondaryLabel = com.stationly.core.config.SduiConfig.text("rail.dest.all_sub", "Every train, like the station board")),
                    sel = !filter.isActive, primary = primary, modeIcon = null, multiSelect = false,
                    testTag = TestTags.Selection.RAIL_ALL, onClick = onAll,
                )
            }
        }
        item(key = "label") {
            Box(Modifier.animateItem().padding(top = if (searching) 0.dp else 16.dp)) { SectionHeader("Trains calling at") }
        }
        item(key = "search") {
            OutlinedTextField(
                value = query, onValueChange = { query = it },
                modifier = Modifier.animateItem().fillMaxWidth()
                    .onFocusChanged { focused = it.isFocused }
                    .testTag(TestTags.Selection.RAIL_STOP_SEARCH),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { keys.dismiss() }),
                placeholder = { Text("Search any station or code", color = Muted, fontSize = 15.sp) },
                leadingIcon = { Icon(Icons.Rounded.Search, null, tint = primary.copy(0.6f), modifier = Modifier.size(20.dp)) },
                trailingIcon = {
                    // Clearing ends the search: the heading and "All departures" come back.
                    if (query.isNotEmpty() || focused) IconButton({ query = ""; keys.dismiss() }) {
                        Icon(Icons.Rounded.Clear, com.stationly.core.config.SduiConfig.text("search.clear", "Clear search"), tint = Muted, modifier = Modifier.size(18.dp))
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                textStyle = LocalTextStyle.current.copy(fontSize = 15.sp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = primary.copy(0.5f), unfocusedBorderColor = White08,
                    focusedContainerColor = Surface2, unfocusedContainerColor = Surface1,
                    focusedTextColor = White90, unfocusedTextColor = White90,
                ),
            )
        }
        if (query.isNotBlank()) {
            // Reached first; the rest after, greyed with why.
            val found = results.filter { it.id != originId }
                .sortedBy { if (reached == null || it.id in reached) 0 else 1 }
            if (found.isEmpty()) item { Text("No stations found yet", color = Muted, fontSize = 13.sp) }
            items(found, key = { "q_${it.id}" }) { r ->
                val off = reached != null && r.id !in reached
                // One already chosen can always be taken off again.
                val blocked = off && reach?.confident == true && r.id !in chosenIds
                StationOpt(r, words = if (off) null else RailRowMarks.levelWords(levelOf(r.id)),
                    note = when { blocked -> noDirect; off -> notSeen; else -> null },
                    enabled = !blocked) { onToggle(r.id, r.label); keys.dismiss() }
            }
        } else {
            // Chosen stations the suggestions do not show (found by search),
            // first, with their code and distance, so they can be taken off again.
            val extra = chosen.filter { c -> shownChips.none { it.id == c.id } }
            items(extra, key = { "c_${it.id}" }) { c ->
                val o = seen[c.id] ?: SduiDropdownOption(id = c.id, label = c.name)
                StationOpt(o, words = RailRowMarks.levelWords(levelOf(c.id))) { onToggle(c.id, c.name) }
            }
            when {
                loading && chips.isEmpty() -> item { Box(Modifier.fillMaxWidth().height(96.dp)) { Loader(primary) } }
                failed && chips.isEmpty() -> item { InlineErr("Couldn't load suggestions", primary, onRetry) }
                chips.isEmpty() && extra.isEmpty() -> item {
                    Text(
                        com.stationly.core.config.SduiConfig.text("rail.dest.none_yet", "No suggestions yet. Search for any station."),
                        color = Muted, fontSize = 13.sp,
                    )
                }
                chips.isNotEmpty() -> {
                    item(key = "chips_label") { Box(Modifier.padding(top = 16.dp)) { SectionHeader(chipsLabel) } }
                    items(shownChips.filter { c -> c.id !in extra.map { it.id } }, key = { "f_${it.id}" }) { chip ->
                        StationOpt(chip, words = if (chip.crs != null || chip.distance != null) RailRowMarks.levelWords(levelOf(chip.id)) else null) {
                            onToggle(chip.id, chip.label)
                        }
                    }
                    if (!showAll && chips.size > firstCount) item(key = "more") {
                        TextButton(
                            onClick = { showAll = true },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag(TestTags.Selection.RAIL_MORE),
                        ) {
                            Text(
                                com.stationly.core.config.SduiConfig.text("rail.dest.more", "Show {count} more", "count" to (chips.size - firstCount).toString()),
                                color = primary, fontSize = 14.sp, fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                }
            }
        }
        if (chosen.isNotEmpty()) item {
            Text(
                "Board: $from, calling at ${chosen.joinToString(" or ") { it.name }}",
                color = Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp),
            )
        }
        item { Spacer(Modifier.height(110.dp)) }
    }
}

/** A distance as a screen reader should say it: "34 miles", "80 metres". */
private fun spokenDistance(d: String): String = d
    .replace(Regex("""(\d)\s?mi\b"""), "$1 miles")
    .replace(Regex("""(\d)\s?km\b"""), "$1 kilometres")
    .replace(Regex("""(\d)\s?m\b"""), "$1 metres")

/** A distance as the backend writes one: "0.2 mi", "<0.1 mi", "23 mi", "80 m", "1.2 km". */
private val DISTANCE_TEXT = Regex("""(^|\s|<)\d+(\.\d+)?\s?(mi|m|km)\b""")
