# Screensaver designer: release record

The single record of what the screensaver designer changes, how existing users carry
over, why prod users are not affected, how it was reviewed and tested, and what is
still open. Built on `dev_dream_designer`; on 2026-12-07 the StationlyUI work was folded
into `dev_android_2_0_fixes` (the Android lane), so it ships with Android 2.0.1, flag off.
The backend change is in prod (stationly-backend PR #185).

Related: `SCREENSAVER_DESIGNER_PLAN.md` (the design and owner decisions),
`SCREENSAVER_UX_REGRESSION.md` (the step-by-step UX checklist and its results),
backend `docs/FEATURE_FLAGS.md`.

---

## 1. What ships, and behind what

Everything new is behind the feature flag **`dream.designer`**:

- Served by the backend (`featureFlagService.ts`) as `flag.dream.designer` in the home
  config. **Off by default.** On only through `FLAG_DREAM_DESIGNER=true` or a live
  admin edit.
- **Android only.** The flag's only target is `android`. The iOS app always receives
  `false`, even when the flag is turned on, until the designer has been tested on an
  iPhone (backend test: "the screensaver designer is served to Android only").
- The app reads it through `FeatureFlags.DREAM_DESIGNER`. With no config (fresh
  install, offline, older backend) the flag is off.

With the flag **off** the app shows the old screensaver and the old settings screen
(section 3). With it **on** it shows the designer and the new screensaver.

## 2. Existing users: how their screensaver carries over (flag on)

The old screensaver stored, on the device only (not synced; `DreamSettings`):
`layout` (Fullscreen board, or Clock and board), `station_id` (one stop's code, or
empty for Auto), `theme`, `clock_style`, `platform_nav`.

| They had | They get with the designer on |
|---|---|
| Fullscreen board | One board (the same layout, `DreamLayouts.ONE_BOARD`) |
| Clock and board | Clock and board (`CLOCK_AND_BOARD`) |
| A stop on one side of the road, one direction (e.g. Smithwood Close, 39 inbound) | **The whole station**: every line and direction they follow at that hub, both sides of the road, on one board |
| A tube or rail station | That station, every line and direction they follow there (unchanged: its code is its own hub) |
| Auto (no station chosen) | Auto: the top station on their home screen, all of it |
| A station they have since deleted | The top station, as before (never an empty board) |
| Theme, clock style | Kept |

How: `DreamSettings.getSetup()` returns `DreamSetup.fromLegacy(layout, station_id)`
until the user saves a design, so nothing is rewritten on upgrade. The stored stop code
is resolved through `dreamBoardsFor(..., byHub = true)`: it finds the stop, then shows
every board whose `groupingId` (hub) matches. The picker shows the same station chosen
(`canonicalStationIds` maps the stop code to its hub). The screensaver shows only boards
the user follows: a direction they never added has no data to show.

A user with fewer stations than their layout has boards gets a smaller layout, never a
spare clock in a board's place (`DreamSetupEdits.fitToStations`; see
`SCREENSAVER_UX_REGRESSION.md`). A migrated one-board setup is never changed by this.

When they finish the designer (Done), the setup is saved (`setup_v1`), and the old keys
are kept in step: `layout` gets the nearest old layout, `station_id` gets a real **stop
code** (the hub's first stop), so the old screensaver and older app versions still find
the station.

Tests: `DreamMigrationTest` (old layouts carry over; one side of the road opens on the
whole station; stations with no hub unchanged; Auto and deleted stations; a broken saved
setup reads as the old keys; one-board setups are never stepped down).

## 3. Prod users (flag off): nothing changes

Every change was checked against the committed code (`bc6ffc5`) for the flag-off path.

| Area | Flag off |
|---|---|
| Layouts | The two old layouts, drawn by the old renderers (`growToFit = false` everywhere) |
| Station | The stop the setting names, and only it (`byHub = false`, the old rule exactly). A hub id written by the designer finds its first stop rather than the top station |
| Station picker (old settings screen) | One row per stop, as before (`dreamStationOptions(byHub = false)`) |
| Platforms | The Platforms choice (Scroll, Step) is on the old settings screen; Step shows the chevrons; 8 s per page (`DREAM_PAGE_DWELL_LEGACY_MS`) |
| Board look | Footer with the Stationly logo, old line heights, old marquee |
| Clock glow | Old fixed radius (`ClockAmbientGlow(fitToPanel = false)`) |
| Burn-in shift, Stationly mark at the bottom, layout step-down | Designer only |
| Settings screen | The old screen. It now waits for the cached config before its first frame (a few ms), so a designer user never sees the old screen flash |
| Old setters | `setLayout`/`setStationId` also forget a saved designer setup, so the latest choice wins if the flag comes back on |
| Logout | Also clears the designer setup (`setup_v1`) |
| Shared code with no flag | `LocalStillFrame` (default false: no effect), the weather poller counts its users (one caller, paired start/stop), date and weather helpers made `internal` |

Not touched: `android/` (the dream service, widget), `iosApp/` (Swift), the database,
sync, any other screen. iOS shares the Kotlin code; with the flag never on for iOS, it
runs the flag-off path above. iOS compiles (`:composeApp:compileKotlinIosArm64`).

## 4. Code review

Two passes of `/code-review` at high effort, over all uncommitted screensaver work in
StationlyUI and the backend flag.

**Pass 1 (2026-12-07), 10 findings, all fixed:**

1. Flag off had changed: the board stepped through platforms with no arrows whatever the
   setting, 12 s dwell, the Platforms choice gone, a new clock glow. Restored exactly.
2. A split-flap line cut short mid-roll could stay blank or half turned all night.
   `Flap` now resets to its settled face first.
3. A board whose first read had no trains kept its smallest size all day. It now takes
   its size again, once, when trains first show.
4. Choices on the old settings screen were lost when the flag came back on. The old
   setters now forget the designer setup.
5. The reload effect kept a stale flag value; now keyed on it.
6. The settings screen could flash the old screen before the designer; now waits for
   the cached config.
7. Two success haptics on Done; now one, as the check draws.
8. A burn-in period under 60 s skipped positions; the floor is now 60 s.
9. Stale comments (stop grouping, chevrons) corrected.
10. Old keys written around the `write()` funnel; now through it.

**Pass 2 (2026-12-07), 6 findings, all fixed:**

1. A designer board's page rotation went back to page 1 whenever a train left (the page
   count follows live trains). The page now carries on, clamped; it resets only on a
   new station. The old screensaver keeps its reset-on-new-count rule.
2. Picking a station for one space did not clear it from a space that still held the
   old stop code (every upgraded setup), so the screensaver showed a different station
   there than the picker. The draft's stations are now made the picker's (hub) ids as
   soon as the user's stations load (`canonicalSetup`).
3. Back on a step the layout no longer has (Shape, after the setup stopped being
   custom) could index `steps[-1]` and crash. Guarded, and such a step moves on.
4. Outside the screensaver, on the branch's Android 2.0.1 commits: a board whose
   direction TfL withdrew was fetched again on every launch. Now one that was answered
   (stamped) waits the max age like the rest (`RouteTextBackfill`).
5. Same area: a board renamed from a cached direction list was stamped "now", so a
   cutoff served moments later did not rename it again. Boards are now stamped with the
   list's own time, the launch pass's "tried" set is forgotten when the cutoff moves, and
   a cached list nearly as old as the max age is fetched again.
6. `LocalStillFrame` sat between `boardMarquee` and its doc (which warns about the
   Android 9 crash). Moved below the function.

**Pass 3 (2026-12-07), 7 findings: 5 fixed, 2 recorded:**

1. Signed in, forgetting the designer setup removed only the account's key, and the read
   fell back to a device-wide setup saved while signed out. It is now set empty, which
   reads as none (`DreamSettings.clearSetup`).
2. Direction names: the "ask again" reset ran outside the lock, so a pass still running
   could re-add a board after it. Now under the lock (`SummaryViewModel`).
3. Direction names: a board saved in the picker was stamped "now" even when its words
   came from a cached list or its last save. Now the list's own time, or the last
   save's (`SelectionViewModel.directionsAt`).
4. Direction names: a cutoff served in the future stamped lists and boards in the
   future. Stamps are now at most a day ahead of the phone (`RouteTextBackfill.stamp`).
5. Doc comments in `RouteTextBackfill` put back with their functions.
6. Recorded, not changed: `boardMarquee` restarts on a change of width, not of text, so
   a new status reason exactly as wide as the last keeps its scroll. Behaviour already
   in prod (shared with the old screensaver and the home board); left as it is so prod
   is untouched.
7. Recorded, not changed: the home board's floor measures the hero with the screen's
   text style, the board draws it with its own. They are the same today; a hypothetical
   divergence only.

Pass 2 also flagged the old picker comparing hub ids with stored stop codes; that was
already fixed by the `byHub` change below when it re-checked.

**Found while checking migration and prod safety (2026-12-07):**

- Hub grouping applied to flag-off users too (a bus stop would have shown both sides of
  the road on the old screensaver). Now designer only (`byHub`).
- After a designer save, the old `station_id` key held a hub id, which the old rule
  could not match (it fell back to the top station). The key now holds a stop code, and
  the old rule also accepts a hub id.
- The flag reached iOS when turned on. Now Android only.

## 4b. Changes asked for after the reviews

- **Customising opens on the first layout** (owner, 2026-12-07: it opened at the end,
  on Design yours). The carousel starts on One board and the draft follows it; nothing is
  saved until Done; the user's own design is kept at the end to swipe back to. Once per
  visit: turning the preview or coming back to the step keeps the card in the middle.
  Seen on the phone: opens on One board; Design yours still shows the saved clock over
  two rows of two; turning sideways and back stays on Four; leaving saves nothing.
- The animation and paging rules were made pure functions (`FlapPlan`,
  `BoardLinePlan.nextPage`, `BoardLinePlan.hasTrains`, `RouteTextBackfill.isDue`,
  `RouteTextBackfill.listIsYoung`) so they are unit tested, not only seen.

## 5. Tests

Gate (all green): `./gradlew :core:testDebugUnitTest
:core:verifyCommonMainStationlyDatabaseMigration :composeApp:testDebugUnitTest
:android:app:compileStagingDebugKotlin`, plus `:composeApp:compileKotlinIosArm64` and the
backend `npm test` (349 passing) and `tsc --noEmit`.

| Test | Covers |
|---|---|
| `DreamMigrationTest` | Section 2 and the flag-off station rule; a carried-over station moves between spaces, never shows twice |
| `DreamDesignerOpenTest` | Customising opens on the first layout (One board) on every screen and station count; the user's own design is kept to swipe back to |
| `FlapPlanTest` | A line's split-flap (rolls through the blank face; a roll cut short goes back to its settled face); the page carries on, clamped, when the page count changes; a board with no trains yet is not a shape to keep |
| `RouteTextCutoffTest` (extended) | Direction names: a board answered empty waits the max age; due when outdated or old; cached lists answered from only while young; a board stamped from an older list is outdated under a newer cutoff |
| `DreamStationCountTest` | 0 to 6 stations on every layout and custom shapes; the mark's size |
| `DreamScreenSweepTest` | 8 screens x 5 font sizes x every layout and distance: on screen, no overlap, rows match, a name and two trains at least |
| `DreamLayoutDrawingTest` | Design yours drawn as the screensaver lays it out; how many fit across |
| `DreamDesignerTest`, `DreamPackTest`, `BoardLinePlanTest` | Setup edits, packing, line plan and sharing |
| `DreamBoardsForTest` (existing) | The whole station reaches the board |
| Backend `run.ts` | The flag: off by default, Android only |

## 6. On the phone (Pixel Fold, staging)

See `SCREENSAVER_UX_REGRESSION.md` for the designer flows. Section 7 holds the
flag-off comparison against the committed build.

## 7. Results of this pass

All on the connected Pixel Fold (outer screen), staging, 2026-12-07. The owner's
screensaver settings were backed up first (`run-as ... StationlyDreamPrefs.xml`) and
restored byte for byte at the end.

**Prod users (flag off), side by side.** Two builds installed in turn over the same
app data: (A) the committed code `bc6ffc5`, (B) this branch with the designer forced
off (`designerOn = false`, a throwaway copy only).

| Check | A (release code) | B (this branch, flag off) |
|---|---|---|
| Settings screen: preview, Clock + Board / Fullscreen Board, theme tiles, clock style | as shipped | identical |
| Platforms section (Scroll, Buttons) and its help line | present | identical |
| Station picker: one row per stop, both Smithwood Close stops listed | yes | identical |
| Real screensaver (system preview), Clock and board, analog, King's Cross | as shipped | identical layout; only live times differ |
| Crashes | none | none |
| Saved settings after both | unchanged | unchanged |

**Existing user migrating (flag on).** The phone was set up as a user from before the
designer: `layout = clock_and_board`, `station_id = 490012211N` (Smithwood Close, ONE
stop, outbound side), no `setup_v1`.

| Check | Result |
|---|---|
| Designer opens on | Clock and board, "1 station, clock" |
| Board in the preview | Smithwood Close, both directions (towards Clapham Junction and towards Putney Bridge) |
| Stations step | Smithwood Close chosen, one station, "39 · 639" |
| Leaving without Done | nothing saved: still the old keys, no `setup_v1` |
| Real screensaver | Clock and board, the whole station (both directions), Stationly mark at the bottom, same size over 14 s, no crash |

**Fixes seen on the phone.**

| Check | Result |
|---|---|
| Earl's Court on Clock and board, sideways (the reported line gap) | no gap: status line straight under the last train, pages turning with the dots |
| Earl's Court upright | every platform name has its trains, no gap |
| One Stationly mark | small, quiet, bottom centre, on the screensaver and in every preview; no mark on the boards |

**Staging backend (2026-12-07).** `stationly-backend` `33a70fe` deployed to staging.
`GET /api/v1/sdui/app/home-config` serves `flag.dream.designer` as `true` to Android and
`false` to iOS.

**Inner (unfolded) screen:** tested by the owner on the Pixel Fold, 2026-12-07.

**Tablets:** no physical tablet tested. `DreamScreenSweepTest` lays out every layout and
several Design yours shapes at 5 font sizes on small (600 x 960 dp), 10-inch (800 x 1280
dp) and 12-inch (1024 x 1366 dp) tablets, upright and sideways: on screen, no overlap,
boards side by side matching, a name and two trains at least. The unfolded Fold inner
screen (about 840 x 880 dp) is the nearest real device tested.

**Not checked:** the iOS app (compile-checked only; the flag is never on for iOS), and
a real tablet.

## 8. Before release

- Committed and pushed (done). App: on `dev_android_2_0_fixes`. Backend: in prod, PR #185;
  the flag is off for everyone in prod, on for Android staging only.
- Unfolded screen: tested by the owner (done). Tablet: layout tests only, no real tablet.
- Ships in Android 2.0.1 with the flag off. Turn it on in prod only after that release is
  out, ideally for a staged rollout.
- iOS: ships in iOS 1.2 (owner, 2026-12-08). `ios` is a target of the flag; on for iOS on
  staging, off in prod until turned on. Test on the iPhone before turning it on in prod.
- A later version may stop writing the old keys (§12.3 of the plan), once every live
  app reads `setup_v1`.
