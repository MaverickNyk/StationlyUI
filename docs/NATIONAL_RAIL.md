# National Rail in the app

> Start with `stationly-backend/docs/national-rail/HANDOVER.md` for the whole picture across the four repos.

Live National Rail departure boards, beside the TfL ones, on the home screen,
in the train view, the widget and the screensaver. Built from 2026-12-12 on
`dev_national_rail_integration`; **staging only, Android only, nothing
committed.** The plan, the wire contract and the switch runbook live in the
backend repo:

- `stationly-backend/docs/national-rail/README.md`: overview, how the parts fit
- `stationly-backend/docs/national-rail/PROJECT_PLAN.md`: phases, results, findings, the dated log
- `stationly-backend/docs/national-rail/CONTRACT.md`: ids, endpoints, the payload
- `stationly-backend/docs/national-rail/OPERATIONS.md`: turning it on and off, going live
- `docs/WEB_RAIL_STATIONS.md`: the website's station pages (this repo, `web/`)
- `android/app/src/main/java/com/stationly/mobile/widget/CLAUDE.md`: the widget's rail rules

## Flags

| Flag | Platforms | What the app does |
|---|---|---|
| `nationalRail.enabled` | android, ios (and server) | **Master switch.** Off or not heard: every saved rail station shows paused (below). `FeatureFlags.NATIONAL_RAIL` |
| `nationalRail.mode` | android, ios | The backend adds the National Rail tile to `/modes`; the app adds nothing of its own |

The app treats a flag it has not heard as off (`FeatureFlags.isOn`), so a
fresh install shows rail paused until home-config arrives. The backend sends
the master switch as off whenever its own server target is off, even if the
app target is on.

### Paused (master switch off)

Nothing is deleted: saved stations, their settings, widgets and topic
subscriptions all stay. What changes:

| Surface | Paused |
|---|---|
| Home board | "Live train times paused" / "Your station is saved", the board keeps its rows (unlit), footer says "Paused", no strip, no company mark, the train view does not open |
| Status card | "Train times paused" / "Your stations are saved", pause icon, muted colour. The sheet says "Live train times are paused for now. Your stations are saved." |
| Widget | The same message and unlit rows, footer "Paused" in grey; redrawn as soon as the flag changes (`StationlyApplication` → `FreshDataNotifier.notifyAll`) |
| iOS widget | The same message (`WidgetBoard.railPaused`), "Paused" in grey where the "ago" timer goes, no strip. Rewritten when the flag changes while the app runs (`SummaryViewModel`); the widget's own refresh writes it paused on a 503 `rail_off` and clears it on the next good fetch |
| Screensaver | The same message on each rail station, footer "Paused"; the summary layout's status line says "Live train times paused" |
| Adding a station | The National Rail tile is left out (`SelectionViewModel.loadModes`) |
| Refresh | Rail boards are not asked for and count as done, so a phone of rail boards never looks offline (`DepartureRepository.refreshBoards`, which reads the cached config first so a cold start never decides on no flags at all) |
| Back on | Every surface redraws at once, then every rail board is fetched whole (`StationlyApplication.refreshRailBoards`; on iOS `SummaryViewModel`): a cold start may have read the old value, and pushes alone carry only the next trains |

Code: `RailStation.isPaused()` and `RailStation.paused` (core) drive every
surface; the words are `RailStation.PAUSED_TITLE`, `PAUSED_DETAIL`,
`PAUSED_FOOTER` (core, so the iOS widget writer has them; `RailCopy.PAUSED*`
point at them), and the status card's are in `RailNetwork`. The home board's
can be served (below); the iOS widget's are the compiled ones for now.

## How a board gets to the screen

1. **Push (Android).** The Syncer sends each rail station's board to FCM topic
   `Station_9100…` every time it changes (and every 4th cycle anyway). FCM
   allows 4 KB, so a busy board arrives cut down (`RailFcmTrim`: stops first,
   then later trains) and marked `"trimmed": true`.
2. **Ingest** (`SyncPredictionsUseCase.syncRail`, core). A push
   (`RailPush.isPush`: trimmed, or no train with stops) refreshes only the
   head of the board held: the trains after it stay. A train keeps the stops
   it already had when a lighter copy arrives. The station's filter
   (`RailFilter.allowedFor`) runs here and again whenever the filter changes
   (`SqlStorage.reapplyFilter`).
   **Top-up** (`FcmMessagingService.topUpRail`, rule in `RailPush.topUpDue`):
   a push reaches only about 50 minutes at a busy station, and only a full
   board brings in the trains that have come into range since, so a phone
   that only hears pushes (a widget, the app closed) ran down to the push's
   reach ("calling at Brighton" showed one train of three, 2026-12-19). When
   the trains held past a push run out within 15 minutes of its last train,
   the full board is fetched for every board at that station: from the
   backend's cache, so no National Rail call. At most once per station every
   10 minutes (stored in the `rail_top_up` prefs, so it holds across process
   restarts). Seen on the Fold: Farringdon and Bicester Village topped up on
   the first push after install.
3. **Storage.** Schema v4: `PredictionEntity` has `rail` (JSON `RailInfo`) and
   `serviceId` in its key (two trains to Reading in the same minute are two
   rows); `SyncStatusEntity` has the station `messages`.
4. **Reading** (`RailStation.of`, core): rows, groups, quiet notes, messages,
   sync time and `paused`, one read model for every surface.
5. **Rows** (`RailBoard.rows`): one list in timetable order. While the data is
   fresh the feed decides what has gone; once stale, the clock does. After
   `board.rail.statusMaxAgeMs` (served, default 25 min; the widgets read
   `board.rail.widgetStatusMaxAgeMs`, also 25) every status except
   "Cancelled" is withdrawn and the board says "Live times paused. Showing the
   timetable."
6. **Pull.** On open and on refresh the app asks
   `GET /stations/{id}/predictions` (`DepartureRepository`). A 503 keeps the
   board it has; a never-synced board says "Waiting for live times".

iOS gets boards from the live WebSocket instead of FCM; the core rules are the
same, and the iOS widget has a Swift twin (`AppGroupStorage.swift` `RailDetail`
and `RailTick`). The add-station tile is offered to builds at
`NATIONALRAIL_MIN_VERSION_IOS` or later: `1.2` on staging since 2026-12-20,
unset (none) in production. Rail stations saved on Android sync across.

## Adding a rail station

`SelectionScreen.kt`, `RailSelection.kt`.

- The **National Rail** tile appears when the backend offers it (flag and
  version floor).
- The station step shows "Also here: Elizabeth line, Tube" under a station's
  name. A station only TfL serves opens a card offering that TfL board instead.
- **"Where are you going?"** (`RailDestinationScreen`) replaces the line and
  direction steps: "All departures", chips of the places most trains call at,
  and a search over every rail station. Several can be picked; a train calling
  at any of them shows.
- Saving puts the picks in both `viaStationIds` and `destinationIds` with mode
  VIA (`RailSelection.store`); nothing picked is ALL. Line `national-rail` and
  direction `all` are set automatically.
- **Screen readers:** each station row (`OptRow`) is read as one sentence:
  name, "Also here", code and distance, note, operators, "On board". On iOS a
  part with its own description (the operator logos) used to replace the row's
  text, so VoiceOver read only "CrossCountry, LNER, Northern" for Leeds
  (2026-12-27). Keep any new row part inside `rowSpoken`.

## The "National Rail is new" banner

`ui/common/RailBanners.kt` (the looks and their memory), `ui/common/RailNearby.kt`
(the station list and stations near the phone), `core/util/RailBanner.kt`
(served rules and words), `core/util/RailNearbyPlaces.kt` (list, nearest,
pairing), placed by `ui/summary/SummaryScreen.kt`. Behind `nationalRail.enabled`,
`nationalRail.mode` and `nationalRail.banner`; shown until `rail.banner.until`
(1 April 2027) to everyone with a board, the 4-station limit included (a tap
there gets the usual limit notice). Every rule and word is served
(`rail.banner.*`, see the backend's `OPERATIONS.md` and `RailBannerService`).

**Five looks** (owner, 2026-12-26: final), one per visit, settled on home's
first frame (or within 1.5 s if home is untouched) and never changed while
home is open:

| Look | What it is | When |
|---|---|---|
| `tucked` (default) | A slim card peeking out behind a board; a tap opens it in place, its heading tucks it back, ✕ hides | The usual look, in the list layout |
| `row` | A Settings-style row; swipe it toward the edge to hide | `rail.banner.fallback`: the carousel, very large text |
| `nearby` | Up to four stations near the phone, each opening its setup | When the phone has found 2 or more within 30 miles (location already allowed, precise, never asked, never sent) |
| `caption` | One line under the Stationly name, with a small ✕ | After the first hide, or `look_later_days` (7) after the phone first saw it |
| `capsule` | One small pill with Add and ✕ | Only when served |

**About the phone's own stations** (`rail.banner.personal`, default
`twin,nearby`):

- *Twin*: every saved Tube, DLR, tram, Overground or Elizabeth line board with
  a National Rail station at it or within 500 m gets its own card, "National
  Rail at Paddington" (`twin_title`, `twin_body`, `twin_cta` "Add these
  trains"), drawn **just above that board in the list, or on its page in the
  carousel**, and opening that station's "Where are you going?". A station is
  offered once (the first board at it, in home's order) and never when saved
  already. The caption names the first. Pairs come from the station list's
  sixth cell (`GET /stations/rail-index`), worked out by the backend; the
  phone matches its boards' ids. Stations where only London Overground or
  the Elizabeth line call are left out (they would repeat the TfL board), as
  are stations whose companies are not known yet. A list with no pairs at
  all is fetched again within the hour, otherwise weekly.
- *Nearby*: otherwise the nearby look, unless the phone has moved to the
  caption.
- One hide hides every card (one banner, one memory).

**Memory** (`RailBannerMemory`, in the phone's own storage, outliving
sign-out): first seen, closes, hidden at, the rollout places. Events
(`rail.banner.shown`, `.tapped`, `.opened`, `.hidden`) carry the look, the
split, `at_limit`, `has_rail` and `personal` (`twin`, `nearby`, `none`); a
card tap is `target=twin`; `board.added` carries `from=rail_banner`.

**Mode step:** National Rail is the full-width "New" tile while
`rail.banner.mode` is on and the banner runs; after that an ordinary tile,
first, left of Bus (`rail.mode.first`, ordered by the backend's `/modes`).

## Home board

`RailBoardCard.kt` (`RailStationBoard`), dispatched from `StationBoard`.

- **Header:** the station; under it the company's mark in its own colours when
  one company runs or one is picked, then the destination words ("Calling at
  Brighton", "All departures").
- **Company tabs** from two companies up, like TfL's line pills: "All" and
  each company, the picked one slides to the centre. Or **Pages**, which turn
  through each company every 10 s (station settings).
- **Rows:** amber on black like the TfL board, one line each, TIME, TO, PLAT,
  STATUS. "On time" is quiet; "Exp 06:52" bold; "Cancelled" stands out. No
  letter codes. On the home board only, at a station with several companies
  and "All" picked, the company sits under the destination (its amber
  wordmark where it reads small, else its name). BUS and FERRY tags for
  replacement services.
- **Directions:** at a station where trains split clearly, the board is in
  sections ("To Abbey Wood and Shenfield"); a heading is true of every train
  under it.
- **Quiet and night:** "No trains until 05:05 · 3h 40m away", "No more trains
  tonight", "No trains in the next 4 hours", from the payload's `coversUntil`.
  Waits read in hours from an hour up.
- **Empty boards keep their shape:** 6 lines, unlit rows below a short list.
- **The strip** (the scrolling line under the rows): the station's messages,
  the next train with "Calling at …", and "Powered by National Rail
  Enquiries" once the board has live data.
- **Footer:** the London clock and "X ago" from the real sync time, or
  "Paused".
- **Next train large** (`BoardConfig.railLead`, on by default, owner): the
  next train in big type with its stops scrolling under it, the line under it
  a little smaller than the rows. No coach count on boards (owner, 2026-12-22);
  the train sheet has it.

## Train view

Tap a row. `TrainDetailSheet` in `RailBoardCard.kt`; redesigned 2026-12-19 to
be compact and calm.

- Opens at its full height and stays there when stops unfold
  (`skipPartiallyExpanded`).
- "From London St Pancras International" and Done.
- The company: its mark in its own colours, kept readable on the sheet
  (`readableOn`, contrast 3:1), else its name after a dot of its colour.
- The departure as a board writes it: "06:50 Brighton", with "via …" and the
  line hint underneath. Cancelled: struck through.
- How it is running: "Expected 06:52, 2 min late", "On time", "Cancelled", the
  reason when Darwin gives one, "This estimate may change." when Darwin says so.
- One card of facts: **Platform**, **Leaves** ("in 7 min"), **Coaches** with a
  bar per coach in the company's colour.
- **Calling at**, with the stop count: this station ("Departs here"), the next
  stop, the last stop and the user's own stops are always shown; the rest fold
  into "10 more stops", which opens in place (`RouteFold`, routes of 7 or
  fewer show whole). Late times show the new time with the old one struck
  under it. "Your stop", "No longer stops here", "Departed". A train without
  its stop list yet shows the journey from what the row knows.
- "Runs in a loop and returns here" for circular trains.
- "Powered by National Rail Enquiries" at the foot.

## Station settings

`StationSettingsScreen.kt`. Rail stations hide the TfL layout, arrangement and
line sections and show:

- **Where you're going:** every train, or only the ones calling where you're
  going.
- **Trains to show** (`BoardConfig.railCompanies`): "All trains", or pick
  companies (for example only the Elizabeth line). Offered only where more than
  one company runs. Deep filters live here only, never in board setup.
- **Next train:** one row each, or the next train large (`railLead`).
- **Train companies:** Tabs or Pages (`railCompanyPages`).

## Status card

The home screen's bottom card (`ExploreSection.kt`) speaks for the rail
stations too: "Trains running well / At all 4 stations", "Trains delayed / At
Waterloo", and so on, from the boards on the phone (`RailNetwork.kt`). Tapping
it opens `RailStatusSheet.kt`: one line per station and a link to National
Rail's service page (`explore.rail.statusUrl`).

## Widget

`android/.../widget/WidgetRail.kt`, drawn by `DepartureWidgetProvider`. Full
rules in the widget's `CLAUDE.md`. In short: pages by company (or direction),
no "All trains" page, one-line rows with no company line, notes among the
trains, unlit rows so the widget keeps its size, the strip with the NRE credit,
"Paused" in the footer when switched off.

### iOS widget

Swift (`iosApp/StationlyWidget/`), fed by the app's write in
`Platform.ios.kt` `buildBoard`:

- **Pages**: one group a page, from `RailPages.widgetPages` (core): each
  company busiest first, or each direction where one company runs, the
  station's picked companies applied, no "All trains" page. The extension
  already pages between groups (arrows, "1/3"); the large family stacks two
  pagers. Each page holds up to 12 trains, ticked per minute by `RailTick`.
- **The widget's own refresh** (`WidgetRefreshService.regroupRail`) keeps the
  app's pages: a train goes on the page it was on, else its company's page,
  else the page of a train to the same place; one it cannot place waits for
  the app's next write. With no pages yet, one "Departures" block.
- **Strip**: the station's first message, else the NRE credit once the board
  has synced (a static strip has room for one).
- **Paused**: see the table above. The fallback rung is `railPaused`
  (`BoardFallback.swift`); a rail board never takes the "disrupted" rung, since
  its strip is a message or the credit, not a line status.
- Notes among the trains and quiet-board words come from `RailQuiet`
  (Swift twin, served `board.rail.*` words). Module map:
  `iosApp/StationlyWidget/RAIL_README.md`.

## Screensaver

`DreamBoard.kt` and `DreamRail.kt`. The board keeps the screensaver's frame
and turns through company pages like the widget (no "All trains" page). A busy
station alone takes the lines its trains fill, up to 14 on a phone. The strip
carries the credit; paused shows the message and "Paused". The summary layout
(`DreamSummary.kt`) has the next train large and a status line.

## Served copy and policy

All optional; the app has the same words compiled in.

| Key | Default |
|---|---|
| `board.rail.paused` | Live train times paused |
| `board.rail.paused_detail` | Your station is saved |
| `board.rail.none`, `none_hour`, `night`, `wait`, `away`, `next` | the quiet and night notes |
| `board.rail.statusMaxAgeMs` | 1500000, 25 min (statuses withdrawn after this on the home board and screensaver) |
| `board.rail.widgetStatusMaxAgeMs` | 1500000, 25 min (the same, on the widgets) |
| `board.rail.freshMs`, `board.rail.staleMs` | 900000 and 2400000: the rail "X ago" turns grey at 15 min, red at 40 (TfL keeps 1 and 3). The Syncer checks a rail board every 2 min backing off to 10, and sends phones an unchanged board every 15 |
| `board.rail.staleDepartedGraceMs` | 120000 (once stale, a train stays this long past its time) |
| `board.rail.rowCap` | 40 (the most rows a rail board keeps) |
| `explore.rail.card.*` | the status card: `good`, `late`, `cancelled`, `at_all`, `at_one`, `at_some`, `loading`, `loading_sub`, `paused`, `paused_sub` |
| `explore.rail.sheet.*` | the status sheet: `section`, `basis`, `good`, `late`, `cancelled`, `cancelled_of`, `on_time`, `unknown`, `link`, `paused`, `paused_station` |
| `explore.rail.statusUrl` | National Rail's service page |

## Design rules (owner)

- Amber on black, like the TfL board. Company marks are recoloured amber on
  the board; their own colours only in the header and the train view.
- Rows like TfL's: one line, TfL height, no letter codes.
- The company line under a destination is for the home board only.
- No "All trains" page on the widget or screensaver; "All" is a home tab.
- Deep filters (companies) in station settings only.
- Empty boards keep their rows. Waits in hours from an hour up, everywhere.
- The scrolling strip is the signature; it stays.
- Copy: plain words, no en or em dashes, widget lines within 30 characters.

## Code map

Per-folder module docs with the reasons behind each file: `core/src/commonMain/kotlin/util/RAIL_README.md`, `composeApp/src/commonMain/kotlin/com/stationly/app/ui/RAIL_README.md`, `android/app/src/main/java/com/stationly/mobile/widget/RAIL_README.md`, `iosApp/StationlyWidget/RAIL_README.md`.

**core** (`core/src/commonMain/kotlin/`): `model/RailInfo.kt` (stored per row,
statuses), `model/Models.kt` (payload fields: `messages`, `coversUntil`,
`trimmed`, `stops`), `repository/RailStation.kt` (read model, paused),
`util/RailBoard.kt` (rows, `RailFilter`), `util/RailGrouping.kt` (companies
and directions), `util/RailPages.kt` (pages, notes, unlit rows),
`util/RailQuiet.kt` (quiet and night notes), `util/RailOperators.kt` (names,
colours, order), `usecase/SyncPredictionsUseCase.kt` (`syncRail`),
`repository/DepartureRepository.kt` (refresh), `repository/SqlStorage.kt`,
`config/FeatureFlags.kt`, `config/BoardPolicy.kt`.

**composeApp** (`composeApp/src/commonMain/kotlin/com/stationly/app/`):
`ui/summary/components/RailBoardCard.kt` (board and train view),
`RailOperatorLogos.kt` (logo cache, from `GET /api/v1/rail/operators`; `plateLogoUrl` is the picture for the small company plates: Northern's one-line wordmark, or a company's symbol drawn beside its name, 2026-12-27; a company's pictures are fetched again whenever its entry in the list changes, not only when the version does: an older app saves the list without fields it does not know, so after an upgrade the version matched and the Fold kept Northern's old picture),
`RailStatusSheet.kt`, `RailText.kt`, `ui/util/RailCopy.kt` (every rail word),
`ui/util/RailNetwork.kt` (status card), `ui/util/RouteFold.kt`,
`ui/selection/RailSelection.kt`, `ui/dream/DreamRail.kt`,
`ui/summary/components/Board.kt` (`BoardFooter`).

**android**: `widget/WidgetRail.kt`, `widget/DepartureWidgetProvider.kt`,
`StationlyApplication.kt` (redraws widgets when the switch changes).

**iOS**: `core/src/iosMain/kotlin/platform/Platform.ios.kt` (`buildBoard`),
`WidgetAppGroup.kt` (`WidgetBoard.railPaused`), and in
`iosApp/StationlyWidget/`: `AppGroupStorage.swift` (`RailDetail`, `RailTick`,
`WidgetRailPaused`), `BoardFallback.swift` (paused rung),
`WidgetViews.swift` (footer word), `WidgetRefreshService.swift` (`rail_off`,
`regroupRail`). `sh iosApp/RailTickCheck/run.sh` checks `RailTick` on the Mac.

## Tests

| Test | Covers |
|---|---|
| `core/src/androidUnitTest/kotlin/rail/RailCoreTest.kt` | ingest, push merge, kept stops, trimmed pushes, filter, staleness |
| `core/src/commonTest/kotlin/rail/` | `RailGroupingTest`, `RailPagesTest`, `RailQuietTest`, `WidgetRailTest` |
| `composeApp/src/commonTest/kotlin/RailUiTest.kt` | copy, selection storage, the paused station, the flag, the credit strip |
| `core/src/commonTest/kotlin/rail/RailBannerTest.kt` | the banner's rules: dates, share, looks, later look, personal order, twin words |
| `core/src/commonTest/kotlin/rail/RailNearbyPlacesTest.kt` | the station list (sixth cell), nearest within 30 miles, pairing per board, spoken names |
| `composeApp/src/commonTest/kotlin/RailNetworkTest.kt` | the status card, paused |
| `composeApp/src/commonTest/kotlin/DreamRailTest.kt` | the screensaver |
| `android/app/src/test/.../widget/WidgetRailTest.kt` | the widget strip with the credit, paused |

```
./gradlew :core:testDebugUnitTest :composeApp:testDebugUnitTest :android:app:testStagingDebugUnitTest
./gradlew :core:testDebugUnitTest --tests '*RailCoreTest'
```

## On a phone (staging)

```
./gradlew :android:app:assembleStagingDebug
adb install -r android/app/build/outputs/apk/staging/debug/app-staging-debug.apk
adb shell am start -n com.stationly.mobile/.MainActivity
```

To see the screensaver without waiting for the charger: Home settings →
Screensaver, which opens the system page, then the preview (eye) on the
Stationly tile. `cmd dreams` needs root.

## Not done yet

- iOS: the app's rail screens are shared Compose and pass on Android; the
  iPhone check needs a signed-in staging app. The iOS widget's pages, paused
  state and credit are built (2026-12-20); seen on a device: see PROJECT_PLAN.
- The widget's one-page bar and the screensaver's 14-line board are built but
  not yet seen on a device.
- The NRE logo (needs NRE's permission); the words are used meanwhile.
- Production: see `OPERATIONS.md` "Going live".
