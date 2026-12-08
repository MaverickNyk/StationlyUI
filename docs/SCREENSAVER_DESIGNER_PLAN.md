# Screensaver Designer: the full plan

Status: **phase 1 built on `dev_dream_designer`, behind `dream.designer` (on for staging),
seen working on the Pixel 10 Pro Fold.** Plan written 2026-12-04; build log in section 23.
Wireframes: https://claude.ai/artifact/7sWzEf9TTz2nX4VyR3EfV7 (5 artboards: layouts,
designer, examples, every screen, made for you).

The owner's brief, in their words: make the screensaver "great, adaptable and very
very very flexible", "design your screensaver your way", working "on tablets and more
places", and "recommend what one perfect layout is" for each person.

---

## Contents

1. What we are building, in one page
2. Where the screensaver is today (the real code)
3. Words used in this plan
4. The layouts
5. Fitting any screen: phones, foldables, tablets, docks
6. What a space can show
7. Night, dimming and burn-in
8. The designer screens
9. Made for you: the recommendation
10. AI: rules in the app, or an LLM call
11. Through the day: layouts by time
12. Data model, storage and migration
13. Served config (SDUI) and flags
14. Platforms: Android, iOS, iPad
15. Performance and battery
16. Accessibility
17. Privacy and analytics
18. Testing
19. Phases and rollout
20. Decisions the owner still has to make
21. Risks
22. File map
23. Build log

---

## 1. What we are building, in one page

Today the screensaver has two layouts (Clock + Board, Fullscreen Board) and shows
**one station**. After this work:

- **Many layouts.** 10 ready-made layouts (1 to 5 spaces) plus "Your own", a grid the
  user draws on. Today's two layouts stay first, so nobody loses what they have.
- **Spaces, not a fixed board.** Each space shows a station board, the clock, the
  weather, line status, or "when to leave". Two to four stations at once.
- **Every screen.** The same layout fits a phone on its side, an upright phone on a
  dock, an open foldable, and a tablet. Text size follows how far away it is read.
- **Made for you.** Three questions (where, how far, what matters). The app picks one
  layout and says why, using the person's own stations. Two alternatives below it.
- **Through the day.** Optional: a commute layout in the morning, a calm one in the
  day, a dim clock at night.
- **Kind at night.** Dims on a schedule, drops to the clock, shifts a few pixels now
  and then so OLED screens do not burn in.

What it is **not**: a free-form canvas with pixel positions, a widget host, or a
cloud-synced layout (a layout belongs to a screen, see section 12).

---

## 2. Where the screensaver is today (the real code)

All shared Compose code, in `composeApp/src/commonMain/kotlin/com/stationly/app/ui/dream/`
(3,578 lines across 11 files).

| File | What it does today |
|---|---|
| `DreamHost.kt` (438) | Top-level composable. Reads settings once, loads data, picks landscape or portrait by `maxWidth > maxHeight`, sizes text with `DreamDims.fromScreen(scale, shortEdgeDp)`. Keeps the screen awake. |
| `DreamData.kt` (223) | `loadDreamSnapshot(preferredStationId)` reads SQL. `dreamBoardsFor` picks ONE station (the chosen one, else the first) and every board at it. |
| `DreamBoard.kt` (691) | The dot-matrix board, status strip (`boardMarquee`, never `basicMarquee`). |
| `DreamFullscreenBoard.kt` (93) | The "Fullscreen Board" layout, always dark. |
| `DreamClock.kt` (284) | Digital and analog clocks. |
| `DreamWeatherStrip.kt`, `WeatherStation.kt` | Date and weather line (met.no). |
| `DreamSettings.kt` (255) | Enums `DreamLayout` (2 values), `DreamTheme`, `ClockStyle`, `PlatformNav`; keys `layout`, `theme`, `clock_style`, `platform_nav`, `station_id`. Keys are scoped per account (`bindAccount(uid)`), stored in a prefs file that survives logout. |
| `DreamSettingsScreen.kt` (960) | The settings screen with the two layout tiles. |
| `DreamSummary.kt`, `DreamTheme.kt` | Summary card and colours. |

Platform hosts:
- **Android:** `android/app/src/main/java/com/stationly/mobile/dream/StationlyDreamService.kt`,
  a system `DreamService` (isInteractive, isFullscreen, isScreenBright all true; draws
  through the cutout). Manifest contract test: `DreamManifestContractTest`.
- **iOS:** an in-app route (no system screensaver API on iOS), kept awake while shown.
  The iOS app is **iPhone only** today (`TARGETED_DEVICE_FAMILY = 1`).

Refresh: event-driven. `FreshDataNotifier` fires after FCM/refresh writes SQL; the
dream re-reads SQL. Plus a minute tick for closures. No polling. This stays.

Board limit: `BoardPolicy.maxBoards`, default 4, served as `limits.boards.max` (1 to 12).

---

## 3. Words used in this plan

- **Station board**: everything the user follows at one station, the same grouping as
  a station card on the home screen (`dreamStationOptions`). One station board can hold
  several lines.
- **Layout**: a grid with named spaces. Each layout has a **wide**, a **square** and a
  **tall** form (section 5).
- **Space**: one rectangle in a layout. It shows one thing (section 6).
- **Setup**: a layout plus what is in each space plus options (theme, clock style). This
  is what gets saved.
- **Screen profile**: what the app knows about the screen right now: size in dp, shape,
  and the reading distance the user chose.
- **Schedule**: optional list of times, each with its own setup (section 11).

---

## 4. The layouts

Grid sizes are columns x rows. "Span" is how many cells a space covers.

| # | Name | Spaces | Wide form | Tall form |
|---|---|---|---|---|
| 1 | One board (today: Fullscreen Board) | 1 | 1x1 | 1x1 |
| 2 | Clock and board (today: Clock + Board) | 2 | 10x1: clock 3, board 7 | 1x3: clock 1, board 2 |
| 3 | Two side by side | 2 | 2x1 | becomes Two stacked |
| 4 | Two stacked | 2 | 1x2 | 1x2 |
| 5 | One big, two small | 3 | 3x2: A 2x2, B and C 1x1 | 2x3: A 2x2 top, B and C below |
| 6 | Three in a row | 3 | 3x1 | 1x3 |
| 7 | Four, 2 x 2 | 4 | 2x2 | 2x2 |
| 8 | Clock and four | 5 | 8x2: clock 2x2, boards 3x1 each | 2x3: clock across the top, 2x2 boards |
| 9 | Clock on top, one big and two small | 4 | 2x3 (rows 0.8, 1, 1): clock across, A tall left, B and C right | same |
| 10 | Clock and three, upright | 4 | becomes Clock and three in a row | 1x4 |
| 11 | Your own | 1 to 8 | draw on a 4x3 grid | draw on a 3x4 grid |

Rules for layouts:
- Every space is a whole number of grid cells. No free positions, no overlaps.
- Every ready-made layout defines all three forms. "Your own" stores the wide and tall
  grids separately; the square form uses the wide one.
- A layout is **offered** on a screen only if every space passes the fit rule (5.3).
  A layout that does not fit is shown greyed with "Needs a bigger screen".
- Layouts are code, not served. Their **names and descriptions** are served strings
  (section 13), so wording can change without a release.
- New layouts can be added later with a new id. Ids are never reused or renamed.

---

## 5. Fitting any screen: phones, foldables, tablets, docks

### 5.1 Screen shape

Measured live from `BoxWithConstraints` (DreamHost already does this):

| Shape | Rule (width / height) | Examples |
|---|---|---|
| Wide | 1.3 or more | phone on its side, tablet landscape |
| Square | 0.77 to 1.3 | open foldable (Pixel Fold, Galaxy Z Fold), small tablets in some docks |
| Tall | under 0.77 | upright phone on a dock, tablet upright |

The shape is re-checked on every size change, so a foldable that opens or closes, or a
tablet that turns, switches form at once. No restart.

### 5.2 Reading distance

The user picks **Arm's length** (default) or **Across the room**. It sets one number:

- Arm's length: text factor 1.0
- Across the room: text factor 1.6

All board text sizes are today's `DreamDims` sizes times this factor. Across the room
also caps the layout at 4 spaces.

### 5.3 The fit rule

A station board space must fit, at the chosen text size:
- the station name on one line (may end with "..."), and
- **3 departures**, and
- the status strip.

Minimum space size, at text factor f and board scale s (`boardTextScale`):
- height >= (header 40 + 3 x row 32 + strip 28) x s x f dp, about **164 dp** at arm's length
- width >= 260 x s x f dp

Clock and weather spaces have their own, smaller minimums (clock 120 x 80 dp, weather
120 x 60 dp). These numbers start as constants in code, tuned on the Fold, then made
servable (section 13).

### 5.4 How many departures

A board space shows as many departures as fit, from 3 up to the station's own
"Show up to N" setting. It never scrolls by itself. The user can still drag the rows,
as today (Android dream is interactive).

### 5.5 Edges

- Cutouts and rounded corners: keep today's mirrored cutout padding.
- Gaps between spaces: 8 dp at arm's length, 12 dp across the room.
- Each space has its own rounded panel, so separate stations never read as one board.

### 5.6 Device examples (wireframe 4)

| Where | Screen | Suggested setup |
|---|---|---|
| Kitchen tablet | wide, ~1280 x 800 dp | clock and weather down the side, four boards, 6 departures each |
| Front door tablet | tall | Leave in 4 min, one large board, line status |
| Open foldable on a desk | square | clock across the top, two boards |
| Old phone on a bedside dock | wide, small | dim clock at night, two boards in the morning |
| Across the room | any | one board, very large text, 4 departures |

---

## 6. What a space can show

| Kind | Content | Data source | In first version? |
|---|---|---|---|
| Station board | One station's boards, today's dot-matrix board | `loadDreamSnapshot`, per station | Yes |
| Clock | Digital or analog, date under it | `DreamClock` | Yes |
| Weather | Now, plus what is coming ("rain from 2 am") | `WeatherStation` (met.no) | Yes |
| Line status | The user's lines, worst first | Same data as the home Network section and status strip (`LineStatusRanker`) | Owner to decide (D5) |
| When to leave | "Leave in 4 min" for one board, using a walk time | Board departures minus walk time | Owner to decide (D2) |
| Empty | Nothing (only in "Your own") | none | Yes |

Rules:
- **No station shows twice.** Picking a station for a space removes it from the others.
- **Missing station.** If a station in a setup is later deleted, its space takes the
  next station not shown. If none is left, it shows the clock. Never an error.
- **Board limit.** The number of station spaces can never be more than the user's
  boards, and (if D6 says so) never more than `maxBoards`.
- **Empty board states** use the existing fallback system (`board.fallback.*`), the same
  as home, widget and today's dream.
- **When to leave** needs a walk time per board (minutes). First version: the user types
  it. Never from location (needs a permission and is a privacy cost). "Leave now" when
  the time is under 1 minute; the next departure you can still catch is used, never one
  you cannot.

---

## 7. Night, dimming and burn-in

Settings, per setup:
- **Night from / to**: default off; on and 23:00 to 06:00 when the place is Bedside.
- **At night show**: Clock only (default) or Same layout, dimmed.
- **Dim level**: low or very low.

How:
- Android: set the dream window's `screenBrightness` (0.05 to 0.15) during the night
  window, back to the system value after. `isScreenBright` stays true outside night.
- iOS: `UIScreen.main.brightness` while the route is shown; restore the user's value on
  exit. iOS only allows this while the app is in front, which is always true here.
- **Burn-in shift**: every 2 minutes, the whole content moves up to 6 dp in a slow
  circle. Always on, at night and in the day. Costs one tiny draw, no recomposition of
  the boards (offset read in the draw phase only).
- Night colours: amber text drops to a darker amber; no white anywhere.

---

## 8. The designer screens

Entry: Settings > Screensaver (today's `DreamSettingsScreen`), which becomes:

1. **Your screensaver**: a live preview of the current setup at the shape of this screen,
   with buttons **Suggest a layout**, **Change layout**, and **Through the day** (if on).
2. **Change layout** (wireframe 1): the layouts, grouped Landscape and Upright, greyed if
   they do not fit. "Your own" last.
3. **Fill the spaces** (wireframe 2): tap a space, pick Station board (then which
   station), Clock, Weather, Line status, When to leave. Preview updates as you go.
4. **Your own** (wireframe 2): a 4x3 grid. Drag across cells to make a space; tap a space
   to delete it or change what it shows. Simple taps and drags, no free resizing.
5. **Made for you** (wireframe 5): three questions, then the pick (section 9).
6. **Through the day** (wireframe 5): the schedule list (section 11).
7. Options that stay: theme, clock style, platform navigation.

Every screen works with a large font (test at font scale 2.0) and with TalkBack /
VoiceOver: each space reads as "Space 2 of 4, Station board, King's Cross".

Copy rules: short, plain, no dashes, no "AI magic" claims. All copy is served (13).

---

## 9. Made for you: the recommendation

### 9.1 Inputs

Known without asking:
- Screen profile: size in dp, shape, and whether it is a foldable (window posture).
- The user's stations: for each, number of lines, number of platforms/directions, mode,
  and how often it runs (departures in the next hour, from SQL).
- Board limit.

Asked (3 questions, wireframe 5):
1. **Where will it be?** Bedside, Kitchen, By the front door, Desk, Living room.
2. **How far away will you read it?** Arm's length or Across the room.
3. **What matters most?** Any of: Next departures, The time, Weather, Delays, When to leave.

### 9.2 The rules

Step 1, candidates: every layout that passes the fit rule (5.3) on this screen at this
distance and has no more station spaces than the user has stations.

Step 2, score each candidate:

| Rule | Points |
|---|---|
| Shows every station (up to the limit) | +4 per station shown |
| A station is left out | -3 per station |
| Has a clock and "The time" was picked | +3 |
| Has a clock and Bedside | +2 |
| Has weather and "Weather" was picked | +2 |
| Has line status and "Delays" was picked | +2 |
| Has When to leave and it was picked | +3 |
| A space would be empty | -2 per space |
| Across the room and more than 3 spaces | -3 |
| A board space would show fewer than 4 departures | -1 per space |

Step 3, fill the spaces: the busiest station (most lines x platforms, then most
departures in the next hour) gets the biggest space. Then in order.

Step 4, pick: highest score. Ties go to the layout earlier in the table in section 4.
The next two highest become **Also good**.

Same inputs always give the same answer. No network, no wait.

### 9.3 The reasons

Built from the rules that decided it, with the user's own names. Templates (served):

- `{station} has the most going on: {lines} lines and {platforms} platforms. It gets the big space.`
- `{a} and {b} come every few minutes, so {n} departures each is enough.`
- `Read from across the {place}: larger text, so no more than {n} spaces.`
- `You picked the time, so the clock goes across the top.`

At most 3 reasons, most important first.

### 9.4 After the pick

**Use this layout** saves it. **Adjust it** opens Fill the spaces with it loaded.
Picking an alternative shows its reasons too. We keep (locally) which one was chosen,
to tune the rules (section 17).

---

## 10. AI: rules in the app, or an LLM call

**Recommendation: rules (section 9) for the first version.** Why:

| | Rules in the app | LLM call |
|---|---|---|
| Speed | Instant | A second or more |
| Offline | Works | Fails, needs the rules as a fallback anyway |
| Cost | None | Paid per use |
| Same answer each time | Yes | Not always |
| Privacy | Nothing leaves the phone | Stations + place (home/work) sent to another company; privacy policy update |
| Quality | Good: ~11 layouts, clear inputs | Good, but must be checked against the fit rule anyway |

If the owner still wants an LLM, this is the safe design (could be phase 4):
- **Backend only.** `POST /api/v1/dream/recommend`, behind the existing auth, rate
  limited per user. The app never holds a model key.
- **Sends the minimum**: screen shape and size, distance, place, priorities, and per
  station only counts (lines, platforms, departures/hour) plus a short label. Never the
  uid, email, or location.
- **Can only choose from our layouts.** The response must be a layout id from a fixed
  list, a station-to-space mapping, and up to 3 short reasons. Use the model's structured
  output with those enums.
- **The server checks it** with the same fit rule as the app. Anything invalid falls
  back to the rules answer.
- **Cache** by the inputs (same inputs, same answer) to save cost.
- **Flag** `dream.recommend_llm`, off by default; served on staging first.
- **Privacy policy** and the Play/App Store data forms updated before it goes live.
- Model: a small, fast model is enough. Check current prices before turning it on.

---

## 11. Through the day: layouts by time

- Off by default. Turned on in Through the day.
- A list of time ranges, each with a setup. Ranges cover the whole day, no overlaps.
  Default suggestion: 06:00 to 10:00 Morning commute, 10:00 to 17:00 Daytime,
  17:00 to 23:00 Evening, 23:00 to 06:00 Night.
- **Suggested from use**, on the device only: the app counts, per hour, which station
  card the user looks at on the home screen (seen for 3 seconds or more). Kept 14 days,
  stored in the dream prefs, never sent anywhere. The morning range puts the most looked
  at station in the big space.
- The change happens at the minute tick the dream already has. No new timer.

---

## 12. Data model, storage and migration

The app is live (Android 2.0, iOS 1.1). **Old settings must keep working.**

### 12.1 Model (shared Kotlin, `ui/dream/designer/`)

```kotlin
@Serializable data class DreamSetup(
    val version: Int = 1,
    val layoutId: String,                 // "one_board", "clock_and_board", ... "custom"
    val spaces: List<DreamSpace>,         // in layout order
    val custom: CustomGrid? = null,       // only for "custom"
    val distance: Distance = Distance.ARM,
    val night: NightPlan = NightPlan(),
    val schedule: List<TimedSetup> = emptyList(),  // empty = no Through the day
)
@Serializable data class DreamSpace(val kind: SpaceKind, val stationId: String? = null, val walkMinutes: Int? = null)
enum class SpaceKind { BOARD, CLOCK, WEATHER, LINE_STATUS, LEAVE, EMPTY }
@Serializable data class CustomGrid(val wide: List<Rect>, val tall: List<Rect>)   // cell rects
```

Theme, clock style and platform navigation stay where they are (existing keys).

### 12.2 Storage

- One new key `setup_v1` in the existing dream prefs, JSON, account-scoped like the
  others. It survives logout like today.
- **Per device, not synced.** A kitchen tablet and a phone need different setups.
  (Cross-device sync of the setup is not planned. Stations are already synced.)
- Unknown fields are ignored and unknown layout ids fall back to Clock and board, so an
  older app reading a newer setup never crashes.

### 12.3 Migration (first run of the new version)

| Old | New |
|---|---|
| `layout = clock_and_board` | `layoutId = "clock_and_board"`, spaces [CLOCK, BOARD(station_id)] |
| `layout = fullscreen_board` | `layoutId = "one_board"`, spaces [BOARD(station_id)] |
| `station_id` empty | BOARD with `stationId = null` (first station, as today) |

The old keys are **kept and still written** for one version, so a downgrade still works.
Migration is a pure function with unit tests for every row above.

---

## 13. Served config (SDUI) and flags

Add to `docs/CONFIG_KEYS.md` when built.

Flags (central backend feature flags):
- `dream.designer`: the whole feature. Off in prod until tested.
- `dream.recommend`: Made for you.
- `dream.schedule`: Through the day.
- `dream.recommend_llm`: only if section 10's LLM option is chosen.

Strings (SDUI, `dream.*`): layout names and descriptions, the three questions and their
answers, reason templates, "Needs a bigger screen", night labels, space kind names.
Fallbacks are compiled in, as everywhere else.

Numbers (served, with safe min/max):
- `dream.fit.board_min_height_dp` (164), `dream.fit.board_min_width_dp` (260)
- `dream.distance.room_factor` (1.6)
- `dream.burnin.shift_dp` (6), `dream.burnin.period_s` (120)
- `dream.spaces.max` (8)

---

## 14. Platforms: Android, iOS, iPad

- **Android phones and foldables:** `StationlyDreamService` hosts `DreamHost`, as today.
  Shape changes come through `BoxWithConstraints`; no service change needed.
- **Android tablets:** same service. Check the dream shows in Settings on tablets and
  the manifest contract test still passes.
- **Android 9 and older:** no `basicMarquee` (see `BoardMarquee.kt`). Many old docked
  phones run old Android: test text and spaces at API 28 levels of performance where we
  can (no emulator: on a real old phone only, if one is found).
- **iOS iPhone:** in-app route, as today. Same shared Compose code.
- **iPad:** the iOS app is iPhone only today. Adding iPad means `TARGETED_DEVICE_FAMILY
  = 1,2`, iPad launch screen and icons, every app screen checked at iPad sizes, and App
  Store iPad screenshots. That is a separate project; this plan makes the screensaver
  ready for it but does not turn iPad on. (Owner to decide when.)

---

## 15. Performance and battery

- **One load for all spaces.** `loadDreamSnapshot` becomes `loadDreamSnapshots(stationIds)`:
  one SQL pass, one result per station. Still triggered only by `FreshDataNotifier` and
  the minute tick.
- **Each space recomposes alone.** Each station board is keyed by station id with its
  own stable state, so a new train at one station does not redraw the others.
- **Marquees**: up to 4 status strips scroll at once. `boardMarquee` only redraws its own
  text, so this is fine; check frame times on the Fold.
- **Weather**: one fetch for all weather spaces, as today.
- **Screen on for hours**: dimming and Clock-only at night cut power. No new timers
  except the burn-in shift (one per 2 minutes).
- Budget: no frame over 16 ms on the Fold with Clock and four.

---

## 16. Accessibility

- Text sizes respect the system font scale on top of the distance factor; the fit rule
  uses the final size, so big fonts get fewer, larger spaces, not cut text.
- Contrast: dot-matrix amber on black is unchanged.
- Screen readers: each space is one node with a clear label (section 8).
- Animations: the marquee runs at full speed even with animations off (as now); the
  burn-in shift is so small it is not motion for this purpose.
- Every control in the designer is at least 48 dp.

---

## 17. Privacy and analytics

- Recommendation (rules) and Through the day run on the device. Nothing new is sent.
- Analytics, counts only, through the existing event logging, no station names:
  `dream_setup_saved {layoutId, spaces, shape, distance}`,
  `dream_recommend_shown`, `dream_recommend_used {rank: 0|1|2|adjusted}`.
  Used to see if the rules pick well (if people often pick "Also good", tune them).
- If the LLM option is ever used: privacy policy and store data forms first (section 10).

---

## 18. Testing

Owner rules: test on staging builds; **never boot a simulator or emulator**; use the
connected Pixel 10 Pro Fold and iPhone.

Unit tests (commonTest):
- `DreamLayoutsTest`: every layout's three forms have no gaps or overlaps; ids unique.
- `DreamFitTest`: which layouts are offered at phone, square, tablet sizes, at both
  distances and at font scale 2.0.
- `DreamRecommenderTest`: fixed inputs give fixed picks (kitchen tablet with 3 stations,
  bedside phone with 1, front door tall tablet with "When to leave"); ties; no stations.
- `DreamSetupMigrationTest`: every row of 12.3, plus unknown ids and broken JSON.
- `DreamScheduleTest`: ranges across midnight, gaps, the switch at the minute tick.
- `LeaveTimeTest`: walk time vs departures, "Leave now", nothing catchable.

On the Fold (staging):
- Folded (phone) and open (square), switching while the screensaver runs.
- Each layout, both distances, font scale 1.1 (the phone's normal) and 2.0, then reset to 1.1.
- Night window, dim, Clock only, burn-in shift (shorten the period with a served value).
- Animations off (the Fold has them off): the marquee still scrolls.
- 2 hours running: no crash, no memory growth, frame times.

On the iPhone: the same list, in the in-app route.

Gaps to state honestly: no Android tablet and no Android 9 phone here. Tablet layouts
are tested by size in unit tests and on the open Fold only.

Gate before any commit: the usual
`./gradlew :core:testDebugUnitTest :core:verifyCommonMainStationlyDatabaseMigration :composeApp:testDebugUnitTest :android:app:compileStagingDebugKotlin :composeApp:compileDebugKotlinAndroid`
plus `:composeApp:compileKotlinIosArm64`.

---

## 19. Phases and rollout

Each phase is its own branch (`dev_` prefix), reviewed, tested on staging, and committed
only on the owner's go-ahead.

| Phase | What | Needs |
|---|---|---|
| 1 | Model, migration, layouts 1 to 10, fit rule, spaces (board, clock, weather), multi-station loading, designer screens 1 to 3, night and burn-in | D1 to D6 answered |
| 2 | Made for you (rules), reasons, analytics | Phase 1 |
| 3 | Your own grid, line status, When to leave, Through the day (whichever the owner picked) | Phase 1 |
| 4 (optional) | LLM recommendation, backend endpoint | D1 = LLM, privacy update |
| Later | iPad support | Separate plan |

Release: behind `dream.designer`, on staging first, then on in prod for everyone (the
screensaver is not critical, so no staged percentage is needed beyond the Play rollout).
Old setups migrate on first open.

Backend work: only served strings, numbers and flags (phases 1 to 3); the endpoint in
phase 4. Ship backend first, then the app.

---

## 20. Decisions the owner still has to make

| # | Question | My recommendation |
|---|---|---|
| D1 | Recommend with rules in the app, or an LLM call? | Rules now; LLM only if people often reject the pick |
| D2 | "When to leave" (needs a walk time per board): now or later? | Phase 3 |
| D3 | Through the day: first version or later? | Phase 3 |
| D4 | Your own grid: first version or later? | Phase 3 |
| D5 | Line status as a space? | Yes, phase 3 (data already exists) |
| D6 | Follow the board limit (`maxBoards`, default 4)? | Yes: the screensaver can show at most the boards the user has |
| D7 | iPad: when? | After this, as its own project |

---

## 21. Risks

| Risk | What we do |
|---|---|
| Old settings lost on update | Migration with tests; old keys kept for one version |
| Text too small on small screens | The fit rule hides layouts that do not fit |
| Battery and heat on a screen on all night | Night dim, Clock only, event-driven data, frame budget |
| OLED burn-in | Always-on shift, night dim |
| Old phones (Android 9) slow or crashing | No `basicMarquee`; check spaces count vs frame time |
| No tablet to test on | Size-based unit tests; open Fold; ask a tester with a tablet |
| Recommendation feels wrong | Two alternatives, Adjust it, analytics to tune |
| LLM privacy and cost (if chosen) | Backend only, minimum data, validation, cache, flag |

---

## 22. File map (planned)

New, shared (`composeApp/src/commonMain/kotlin/com/stationly/app/ui/dream/designer/`):
- `DreamSetup.kt`: model, JSON, migration from old keys.
- `DreamLayouts.kt`: the layout table, three forms each.
- `DreamFit.kt`: screen shape, distance factor, the fit rule.
- `DreamRecommender.kt`: candidates, scoring, filling, reasons.
- `DreamSchedule.kt`: time ranges and the local per-hour look counts.
- `DreamGrid.kt`: draws a setup (used by the real screensaver and every preview).
- `DesignerScreen.kt`, `LayoutPickerScreen.kt`, `FillSpacesScreen.kt`,
  `CustomGridScreen.kt`, `RecommendScreen.kt`, `ScheduleScreen.kt`.
- `spaces/LineStatusSpace.kt`, `spaces/LeaveSpace.kt`.

Changed:
- `DreamHost.kt`: draws `DreamGrid` for the current setup; night and burn-in.
- `DreamData.kt`: `loadDreamSnapshots(stationIds)`.
- `DreamSettings.kt`: `setup_v1` read/write, migration call.
- `DreamSettingsScreen.kt`: becomes the entry (section 8, screen 1).
- `StationlyDreamService.kt`: window brightness for night.
- iOS: brightness set/restore in the dream route host.
- Home screen: per-hour look counter (only if D3 is yes).

Tests (`composeApp/src/commonTest/`): see section 18.

Docs: this file; `docs/CONFIG_KEYS.md` (new keys); `docs/BOARD_AND_DREAM_UI.md` (new
section on the designer once built).

---

## 23. Build log

### Decisions taken (2026-12-05)

The owner said "go and start working on it" without answering section 20, so the
recommendations stand: D1 rules (no LLM), D2 to D5 in phase 3, D6 yes (a station shows
once, so there can never be more board spaces filled than stations), D7 iPad later.
Any of these can still change; none of phase 1 depends on D1 to D5.

### Phase 1, as built (StationlyUI `dev_dream_designer`)

| Plan item | Where | Notes |
|---|---|---|
| Model, JSON, migration (§12) | `designer/DreamSetup.kt`, `DreamSettings.getSetup/setSetup` | Space kind stored as a string; unknown kind reads as a clock, unknown layout as Clock and board. `setSetup` also writes `layout` and `station_id` (§12.3). Logout clears `setup_v1` too (`UserStateSync.clearDreamSettings`). |
| Layouts 1 to 10 (§4) | `designer/DreamLayouts.kt` | Wide, square and tall form each. 1 and 2 are drawn by their old renderers, so an upgrade changes nothing on screen. |
| Fit rule (§5) | `designer/DreamFit.kt` | 164 x 260 dp per board at text scale 1, times distance and system font size. Served: `dream.fit.board_min_height_dp`, `dream.fit.board_min_width_dp`, `dream.distance.room_factor`. |
| Several stations (§6, §15) | `DreamData.kt`: `resolveBoardStations`, `loadDreamSnapshots` | One read of the boards for all spaces. Chosen stations keep their space; the rest fill in home order; none left shows the clock. |
| Spaces: board, clock (§6) | `designer/DreamGrid.kt` | Board text from `DreamFit.boardTextScale`: grows on big spaces, never past three departures. `DreamBoard(fillHeight)` makes neighbouring boards the same height. The clock always carries the date and weather; there is no separate weather space (owner, 2026-12-05: "overkill"), and a stored `weather` reads as the clock. `WeatherStation` start/stop is counted. |
| Night and burn-in (§7) | `designer/DreamNight.kt`, `DreamScreenBrightness` (Android window / iOS `UIScreen`) | Burn-in steps round 8 points of a 6 dp circle every 2 min, from the minute tick (no new timer), read in the layout phase. Served: `dream.burnin.shift_dp`, `dream.burnin.period_s`. |
| Designer screens 1 to 3 (§8) | `designer/DreamDesigner.kt`, in `DreamSettingsScreen` | Redesigned on the owner's feedback (2026-12-05: the page was too long; the preview must always be visible; swipeable premium cards; haptics, "joyous, not overwhelming"). The preview is fixed at the top (tap a space to edit it), with On its side / Upright. Under it, four tabs: Layout (layout cards that swipe and snap, greyed with "Needs a bigger screen"), Spaces (space chips, Station board or Clock and weather, station cards with "Towards ..." where two stops share a name), Style (clock, theme, read from, platforms), Night. Haptics: a tick as each card passes in a swipe, a tap on press, a buzz on a greyed card, a selection tick on tabs, chips and steppers. Motion: tab content slides from the tab's side; the preview settles in with a small spring on a new layout, turn or night; a picked card springs up. |
| Layout picker, second redesign (§8) | `designer/LayoutDial.kt`, `DreamDesigner.kt` | Owner, 2026-12-05: "still not great", wireframes first ("Settings redesign 1/2" on the wireframe canvas), then build the layout choice and its instant preview. The preview sits in a stage of fixed height on every designer screen and both ways round; turning morphs it inside the stage. Under it, the layout's name and a turn button. A one-thumb dial (a filmstrip of the layouts that suit this screen, plus the chosen one) glides, coasts, snaps to the centre line and clicks per layout; the stage shows the layout under the line at once and it is saved when the dial rests. Dragging the big preview turns the same dial. Stations are kept while dialling (`DreamSetupEdits.withLayoutKeeping`). A wide window puts the stage left and the controls right. Customize opens the old Spaces, Style and Night tabs under the same stage until their sheets (part 2) are built. The designed-for size now counts the status and navigation bars, since the screensaver fills the whole screen. |
| Layout picker, third redesign: carousel and steps (§8) | `designer/LayoutCarousel.kt`, `DreamScaleModel.kt`, `DreamDesigner.kt` | Owner, 2026-12-05: no separate dial; "a full screen layout scroll, like album covers" with Next and Back. The layouts are a cover-flow pager of full previews (neighbours smaller, tipped, veiled; a click per layout; firm snap). Next shrinks the picked preview to the top and walks Shape (own layout only), Stations, Style. Every layout is offered; (superseded by the fourth pass below). Last card is "Design yours" (`custom_rows`, rows of 1 to 3 spaces, 3 rows, 6 spaces at most; `"custom"` stays reserved for the free grid of §12). Previews are the real screensaver made small (`DreamScaleModel`: the same renderers as DreamHost, the user's own stations and live times, laid out at the real screen size in dp and scaled), so station, platforms, departures, mode roundel and status read as on the night. Night dimming dropped (owner: "a lot of the devices already have it"); a setup saved with it still reads. The preview's way round defaults by device size: under 600 dp short side upright, else on its side; the user's turn is kept per size (`preview_turn:phone`, `:large`). |
| Layout picker, fourth pass: fewer layouts, quieter steps, boards that fill (§8) | `designer/DreamLayouts.kt` (`picksFor`), `DreamDesigner.kt`, `LayoutCarousel.kt`, `DreamBoard.kt`, `DreamHost.kt`, `DreamSettingsScreen.kt` | Owner, 2026-12-05. Only the layouts that fit the user's own number of stations are offered (`picksFor`: One board and Clock and board always; Two stacked or side by side at 2; One big, two small at 3; Four at 4; the saved layout replaces its twin), then Design yours, drawn as a dashed blueprint with a pencil so it reads as a different thing; a saved custom layout wears a pencil badge. The dots under the carousel are the layout's place; the step is three bars between a round back arrow (bottom left, from step 2) and a round forward arrow (bottom right; a tick on the last step). The system edge swipe goes back a step. Carousel cards are flat (a tipped card skewed its text) and only the one in focus animates (`LocalStillFrame`), which with the dot texture drawn as one tiled image per strip (it was a circle per dot, re-recorded whenever the status line scrolled) took the carousel from 61 ms to 7 ms a frame, 4% janky. Boards use their panel (`growToFit`): more departures per platform while they fit, worked out from the panel height rather than measured (measuring looped and pinned the CPU); a single board's text grows up to 1.25x when its rows are few (never for a no-departures message, which would cut off); boards in a grid keep one text size; the lines left over are drawn as the sign's own unlit lines, never a black gap. Classic layouts fill to the bottom when the flag is on, and One board clears the camera on its own side only (as the grid does) instead of mirroring a band onto the far edge. The preview follows the phone when it is turned (`seenWide`). Boards place whole rows only (`FitRows`: a row that would be cut is left out, and a platform header left with no trains under it). One board with more room than content keeps two unlit lines and turns the rest into a large board-style clock (`HeroBoardClock`, the clock at the foot of a countdown sign); its small footer clock gives way. The clock glow fades inside its panel (it was a hard tinted box). On a landscape phone the carousel pane fades its side cards out instead of cutting them at mid-screen. Flag off: none of this runs. |
| Boards are signs, not fills (supersedes the fill rules of the fourth pass) | `DreamBoard.kt` (`BOARD_LINES`, `FitRows`), `designer/DreamGrid.kt`, `DreamHost.kt`, `DreamFullscreenBoard.kt` | Owner, 2026-12-05: one board stretched end to end looked wrong; "keep it in the centre with 5 or 6 rows", the same for two boards; "show more when there is space, but don't try to fill everything" (Earl's Court was showing a dozen rows). With the flag on, every board is a fixed number of lines at its own text size (see the line plan row below), then unlit lines, so boards side by side are the same height. The board sits in the middle of its space; One board in the middle of the screen; Clock and board as before. Only on a space too short for six lines does it drop to the whole rows that fit. No text growth, no clock in spare room. |
| No touch, and a line plan per board | `BoardLinePlan.kt` (+ `BoardLinePlanTest`), `DreamBoard.kt`, `DreamHost.kt`, `designer/DreamScaleModel.kt`, `designer/DreamDesigner.kt`, `DreamSettingsScreen.kt` | Owner, 2026-12-05: a touch on a screensaver goes to the lock screen, so nothing may scroll or need a tap; Earl's Court (4 platforms) and King's Cross (4 lines both ways, 8 platforms) must still show everything. Each board has a line budget (6 on a phone, 8 when the screen's short side is 600 dp or more, fewer if its space is shorter; `LocalBoardLines`). A platform costs its name plus 2 trains; platforms pack onto pages in order; one train each when that makes fewer pages (King's Cross: 3 pages of 3 on a phone, 2 of 4 on a tablet); spare lines go round the page's platforms in turn, a short platform handing its line on. Pages turn by themselves every `DREAM_PAGE_DWELL_MS` with a short fade and quiet page dots by the logo; a preview not in view holds still. The designer says under the layout which stations take turns there ("A bigger space shows them all at once"), from `LocalBoardPages`. The Platforms (scroll/step) setting is gone from the designer and the old settings screen, and the older dream path always steps with no arrows. |
| Boards as one group; previews as pictures | `designer/DreamFit.kt` (`pack`, `edgeDp`; `DreamPackTest`), `designer/DreamGrid.kt`, `designer/DreamScaleModel.kt`, `designer/LayoutCarousel.kt` (`BlueprintModel`), `DreamFullscreenBoard.kt` | Owner, 2026-12-05: boards in a layout looked disconnected (each centred in its own half), previews were slow and the designer crashed. The grid now measures each board, closes the rows up around them (a clock-only row is three quarters of a board row) and centres the group, with breathing room at the screen's edges (3.5 percent, 12 to 40 dp) and the 8 or 12 dp gap between boards. One board gets the same edges and is at most 2.4 times as wide as tall, up to 760 dp. A preview is drawn once, captured as a picture, and kept for 60 s (16 kept); nothing in a preview ticks or turns. Your own layout is always the drawing, each space named (station or Clock), tappable. Crashes fixed: the paging note on an empty list, and capturing a card with no size. |
| Fixed lines, no footer, turns with the screen | `DreamBoard.kt` (`FixedLines`), `designer/DreamLayouts.kt`, `designer/DreamGrid.kt`, `designer/DreamFit.kt`, `DreamFullscreenBoard.kt` | Owner, 2026-12-05, from the real screensaver (system preview): a board's line count is decided by its space alone and drawn as that many equal slots, so turning a page changes what fills it, never its size. Growing boards have no footer: the Stationly mark is at the left of the station line, the name is the short one ("Earl's Court"), the times' age shows only once stale (red "N min ago" at the end of the status line, with the page dots); One board keeps its clock line. "Two stacked" goes side by side on a wide or square screen. The group is centred, clear of the camera by the same amount both sides. Gap between boards 14 dp (18 across the room). Every board in a layout uses one text size, the smallest space's (a bigger space shows more lines, never bigger words); a line slot is the rows' own height, measured in the style they are drawn in, so rows never overlap. |
| One board per station, lines that turn over, height when needed | `DreamData.kt` (`dreamStationOptions`, `dreamBoardsFor`, `canonicalStationIds`), `DreamBoard.kt` (`Flip`, `FlipLine`), `designer/DreamFit.kt` (`edgeYDp`) | Owner, 2026-12-05: stations are grouped by hub (`groupingId`) as on the home screen and the widget, so both sides of a bus stop are one board; a stop code saved by an older setup maps to its hub. On a growing board each line is a slot that turns over about its middle (280 ms each half, 110 ms behind the line above) when its train changes, and only the time turns when only the time changes; never in a still preview. Above and below the group the edge is small (2 percent, 6 to 20 dp): boards sit in the middle anyway, and a crowded layout gets another row or two. Board chrome without the footer is estimated at 2.6 lines. |
| Slow split-flap, more lines when needed, one size per row | `DreamBoard.kt` (`Flap`, `FlipLine`), `BoardLinePlan.kt` (`budget`, `RowLines`), `designer/DreamGrid.kt` | Owner, 2026-12-05: a line changes like an old split-flap board, top half falls, bottom half lands, rolling through a blank flap (1100 ms a flap, 240 ms behind the line above); pages turn every 12 s to leave room for the roll. A board takes more than its usual lines (6 phone, 8 large) only when that means fewer pages (and two trains a platform when it can), up to its room and at most 14. Boards in one row (same top and height) show the same number of lines: the shorter one fills them with more trains, then empty lines. |
| Board size settled once; lines shared by need; blanks spread evenly | `BoardLinePlan.kt` (`Slot.blanks`, `need`, `share`, `BoardDemand`, `RowLines`), `designer/DreamFit.kt` (`shareLines`), `designer/DreamGrid.kt`, `DreamBoard.kt` | Owner, 2026-12-05: a board never changes size while it runs, only when the screen, layout or station changes. Each board settles its station's need (name and two trains per platform) from the data it first shows and reports it with its line and strip sizes; the grid then decides once. Boards in a row get the same lines. Rows stacked one above another share the height between them by need, each up to a third over its need (at most 14) and at least a name and two trains; a layout with a space spanning rows keeps each row's own height. On a page, lines left after every train go to the platform with the fewest lines, so empty lines are spread across platforms, not left at the bottom. |
| Settled start, dots on the station row, save on Done, kinder designer | `designer/DreamGrid.kt`, `DreamBoard.kt`, `DreamSettingsScreen.kt`, `designer/DreamDesigner.kt`, `designer/LayoutCarousel.kt` | Owner, 2026-12-05: the screensaver shows nothing until every board has its settled size, then fades in once (no first layout that jumps); lines never roll while a board settles. A board with no trains always shows its message, shrunk to the lines it has. Page dots sit at the right of the station row. The designer works on a draft: nothing is saved until Done on the last step, which saves it all, shows a small "Screensaver saved" pill and closes; leaving early keeps the old screensaver. Tapping Design yours anywhere starts designing it; tapping a shape choice that is not allowed says why for a few seconds (`dream.designer.shape.limit` / `.max`). The station picker treats a stop code from an older setup as its station. |
| Flag | app `FeatureFlags.DREAM_DESIGNER`; backend `dream.designer` (android, ios) | Off: the old screensaver and settings, unchanged. |

Not in phase 1, by design: Made for you (phase 2), Your own grid, line status, when to
leave, through the day (phase 3), served strings in the backend payload (the app's
fallback text is used until they are added).

### Tests

- App: `composeApp/src/commonTest/kotlin/DreamDesignerTest.kt`, 34 tests (layouts cover
  their grids, fit at phone, upright, Fold, tablet, room distance and font 1.3 and 2.0,
  migration rows, JSON from a newer app, edits, the station rule, night, burn-in).
  The full gate and `compileKotlinIosArm64` pass.
- Backend (`dev_dream_designer`, from main): flag registered, test added, 349/349 pass.
  Deployed to staging 2026-12-05. Flag turned ON for staging (android and ios) with the owner's
  OK, 2026-12-05.
- On the Fold (folded, staging build): with the flag off, the old screen and the Clock + Board
  screensaver are unchanged. With it on, every tab, both turns, and the real screensaver with
  four stations at once (live times, platform stepping, scrolling status strips), no crash.

### Still to do for phase 1

1. The rest of section 18 on the Fold (open, font scale 2.0, night window), and the iPhone.
2. Tune the fit numbers on the Fold against what the board really draws.
3. Code review, then commit on the owner's go-ahead.
