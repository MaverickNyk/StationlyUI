# Stationly for iOS 1.2: the plan

**Branch:** `dev_ios_1_2` (StationlyUI, from `master` @ `b040a39`).
**Backend branch:** `dev_iap_verify_auth` (stationly-backend, from `main`), to be
created when item I12-02 starts. It can ship before the app.
**Written:** 2026-11-27. **Owner:** Nikhil.

**Version:** `MARKETING_VERSION = 1.2`, `CURRENT_PROJECT_VERSION = 4` in
`iosApp/Config/Base.xcconfig` (1.1 shipped as build 3).

**Live today:** iOS 1.1 (build 3), built from `fab76d6`. `master` is 116 commits
ahead of it, almost all of them shared Kotlin that iOS picks up on its next
XCFramework build.

**Goal of 1.2:** a stability, sync and payments release. It makes the iPhone
app safe to update, records every payment, gives iOS the 2.0 fixes Android
got, and lets us see the iOS support funnel for the first time.

Read with: [`ANDROID_2.0_RELEASE_RECORD.md`](ANDROID_2.0_RELEASE_RECORD.md) §12
(what iOS needs to know), [`QA_2026-11-23_ANDROID_SWEEP.md`](QA_2026-11-23_ANDROID_SWEEP.md)
(the iOS column), [`IOS_PRODUCTION_RELEASE.md`](IOS_PRODUCTION_RELEASE.md)
(how to cut a release), [`IOS_NOTIFICATIONS.md`](IOS_NOTIFICATIONS.md) (for 1.3).

---

## Status board

| ID | Item | Kind | Where | Status |
|---|---|---|---|---|
| I12-01 | Q5: existing iPhone databases fail to open after the update | **Blocker** | Kotlin iosMain | **Device-verified 2026-11-30** (1.1 → 1.2 in place, iPhone 11) |
| I12-02 | Apple payment check on the server accepts anyone | **Blocker** (security) | Backend | **In production 2026-12-08** (backend PR #198). Owner's real £4 purchase check still to do |
| I12-03 | App finishes the Apple purchase before the server records it (+ multi-tap Pay bug) | **Blocker** (money) | Swift + shared Kotlin | **Device-verified 2026-11-30** (sandbox: credit once, offline kept then resent, no double credit) |
| I12-04 | Boards dropped by a background sync (AV2-11.33) | Free with build | Shared Kotlin | Fixed, verify on iPhone |
| I12-05 | 2.0 QA fixes and shared improvements | Free with build | Shared Kotlin | Fixed, verify on iPhone |
| I12-06 | Support funnel logging and What's new screen | Parity | Shared Kotlin + iOS marker + iPhone copy | **Device-verified 2026-11-30**. Screen **off for 1.2** (owner, 2026-12-08: too small an update): backend `WHATS_NEW_IOS_ENABLED=false`, shown only when `true`. The marker stays pending, so switching it on later shows it to 1.2 users once. Funnel logging unaffected |
| I12-07 | Board order never syncs from an iPhone (AV2-11.51a) | Gap | Kotlin iosMain | Built (local), device test to do |
| I12-08 | Widget pager remembers a position, not a platform | Gap | Swift (widget) | Built (local), device test to do |
| I12-09 | "Rate Stationly" prompt at a good moment | New | Shared + backend | Now the shared `ReviewPrompter` (Android 2.0.1); on for iOS in backend defaults. **Device-verified 2026-12-08** (`prompts` suite) |
| I12-15 | Screensaver designer on iPhone | Parity (2.0.1) | Shared + backend flag | `dream.designer` targets `ios`, on for iOS on staging. **Owner checked on the iPhone 2026-12-08**; one panel heading may be cut off (to check) |
| I12-16 | Blank screen after a fast Back (both platforms) | Bug | Shared Kotlin | **Fixed and device-verified 2026-12-08** (`navigation` suite) |
| I12-17 | Text missing when the app opens after a night in the background (iOS only) | Bug | Swift + iosMain | Upstream CMP-5978 (open, no fix). **Workaround built 2026-12-08**: rebuild the Compose host with fresh Skia caches (below). Rebuild path device-checked; the bug itself never reproduced on demand |
| I12-12 | Verified email accounts saved as "Unverified" (all platforms) | Bug | Backend + shared Kotlin | Built (local); backfill script ready for the owner |
| I12-13 | Station closures on iOS (widget in Swift, flag for `ios`, live updates without FCM) | Parity (2.0) | Swift widget + shared Kotlin + backend | **Device-verified 2026-11-30** (board + widget at Penton Street, a real closure; live over the socket at Bow Church DLR via the `closure` UI suite, no REST call in between) |
| I12-14 | Support prices in the buyer's currency (StoreKit `displayPrice`) | Parity (2.0 list) | Swift + shared | **Device-verified 2026-11-30** by the UI test suite (`SupportTests`: every tier shows an App Store price) |
| I12-10 | Turn on the support ask on open for iOS | Parity | Backend default | Done (default `android,ios`, staging live) |
| I12-11 | Release: version bump, guard removal, TestFlight, submit | Release | Config + owner | Version **1.2 (build 4)** set 2026-12-08; production guard already gone (replaced by archive checks in `ios-testflight.sh`). TestFlight + submit: owner |

Owner actions are in §5. Items for 1.3 are in §6.

**Deferred to when closures are switched on (PR #115 review, 2026-12-09):**
the widget does not switch by itself when a closure starts or ends. Past a
notice's `validUntil` it drops the notice until the app writes again, so a
"Closes 23:35" board can show trains after 23:35 if the app has not run. A
hand-over chain was built and taken out again (three reviews, each finding new
problems: refresh loops, chain truncation, closed trains drawn until a refresh).
Design it with a real closure to test against.

### Progress log (newest first)

**2026-12-08, rebased on master and tested on the iPhone (staging).**
Both `dev_ios_1_2` branches rebased (app on `master`, backend on `main`). The
iOS-only rating ask was removed for the shared one (I12-09). Owner: the
screensaver designer ships in 1.2 (I12-15), and the rating ask is on for iOS.
Backend `dev_ios_1_2` deployed to staging with its normal script.
- **Device suites, all green:** `regression` 10/10 (with `navigation`, 16),
  `closure` 1/1, `prompts` 2/2, `badge` 1/1, and `stations`+`smoke` again on a
  full account (spare station path, §4b of the UI test guide).
- **I12-16 blank screen (owner found it, Android too):** Back on Profile, then a
  second tap within ~0.2 s, popped home itself (the start destination) while
  Profile slid away, leaving the NavHost empty. `AppNavigation.popFrom(route)`
  now pops only while that route is on top; every Back uses it, and every push
  from a screen goes through `navigateFrom`. The `navigation` suite reproduced
  it before the fix and passes after. Not yet checked on an Android phone.
- **Collapsed station with no departures** (owner): the card showed only its
  name. It now says why under the name, in the board's own served words, as
  an alert row: grey for calm states (night, early morning, offline), red
  "no entry" for "Nothing departing right now", amber for disruption or
  paused updates, red warning for a closure (with TfL's advice). Home reserves
  a row for it, so nothing below jumps. Shared, so Android too.
- **I12-17 text missing on open (owner, iOS only):** after a night in the
  background every glyph is missing while icons and shapes draw, until a
  force quit. It is Compose Multiplatform's open CMP-5978 (iOS, 1.7 to at
  least 1.13, cause unknown upstream; JetBrains suspect Skia internals or
  the Metal shader cache). NOT CMP-9488 (fixed in 1.10.1): that bug drew
  while in the background, and 1.8.0's MetalRedrawer pauses its display
  link whenever the app is not active. Upgrading Compose would not fix it.
  Not reproducible on demand: plain backgrounding x3, 25 s held awake in
  the background x3 (no "Insufficient Permission" GPU error in the device
  log), and a Metal shader cache overwritten with random bytes (iOS
  recompiled it) all came back with text.
  **Workaround** (`RenderRecovery` in ContentView.swift, and
  `resetGraphicsCaches()` in MainViewController.kt): on return to the front,
  purge Skia's caches and rebuild the Compose host (the force quit's effect)
  when the host was built in the background (never seen, free), or when
  signed in and away 30 minutes or more (lands on home). Never for a
  signed-out user: a sign-up waiting on an email link keeps its screen.
  Each step is logged to the App Group key `render_trace` (60 entries) for
  the next sighting. Device-checked with the DEBUG-only
  `-StationlyRebuildAfter 10`: 4 s away no rebuild, 15 s away rebuilt to a
  live home with text.
- **Code review (2026-12-08), fixed:** an App Store purchase could play the
  thank-you twice (once at purchase, again when a failed first verify was
  resent): `StoreKitBridge.thankOnce` now remembers thanked transaction ids
  durably, and shows the amount only for a buyer charged in pounds (the
  sheet shows Apple's price, I12-14). The widget's per-page platform key
  (I12-08) is now removed with its station. Home's collapsed-height budget
  matches a station closed on every line. The widget build reads each
  board's predictions once and the notices from one snapshot. Built for the
  iPhone; not device-tested (owner: no more tests for now).
- **Second code review (2026-12-08), fixed:** the I12-17 rebuild could loop
  (a host rebuilt while the state still read background counted as a
  background build); a re-saved board kept the newer row and could drop its
  hub id (`parentStationId`), splitting a bus stop's poles (test in
  `ColdProcessSaveTest`); the collapsed card now shows the most serious
  line's state, not the first; the App Store thank-you shows an amount only
  when it equals the store price (£3.99 is not thanked as £4); quiet test
  mode skips What's new before it is logged; two temp files per UI test run.
  **Third review (of those fixes), fixed:** a host counts as background-built
  only after 60 s (a cold launch never rebuilds; device logs show state 1 at
  cold launch anyway); a rebuild decided but not yet built is cleared on the
  way back out; the collapsed card ranks offline/connecting above "nothing
  departing" (never claims nothing departs while data is missing); board
  identity back to exact match (case-insensitive created a new mismatch);
  the hub test reads the raw table (fails without the fix, checked);
  `poundsMinor` reads "4,00 £". Kept: `saveSelection` cannot clear a hub
  (same rule as the read side).
  **Left for later (owner to decide):** a widget closure notice sent ahead
  of time expires at its `from` instead of carrying the after-`from`
  decision (`WidgetNoticeBuilder`); `IosV1Restamp` writes the What's new
  marker inside the migration transaction, before commit. **Release
  dependency:** the supporter-badge fallback needs `activeUntilMs` from
  backend `dev_ios_1_2` (not on `main` yet), so the 1.2 backend must be in
  prod before iOS 1.2.
- New in the test framework: `NavigationTests`, the spare-station path
  (`homeWithRoom`), and `scripts/uitest/post_test_closure.sh` for `closure`.

**2026-11-30, supporter badge survives a failed profile request (owner: "I
want it fixed").** Found by the UI tests: a 429 (or any failed fetch) left
`server` null and hid an active supporter's badge for the session; the same
weakness as the badge missing after the earlier Apple sign-in. Fix, both sides:
- Backend (`dev_iap_verify_auth`, on staging): the profile's `supportMoney`
  carries `activeUntilMs`, the end of the badge as the server computed it (the
  app still never learns the window). Additive. 333/333 tests.
- App (shared Kotlin, so Android 2.0 too): `SupportState.serverActiveUntilMs`
  remembers the last answer per account; with no fresh answer the badge shows
  only while now < that instant (late, never longer). A fresh answer always
  wins, "no" included, and a fresh "yes" lapses at its own end in-session. A
  failed fetch retries at 5 s, 20 s, 60 s, 120 s. 6 new tests (core 666,
  composeApp 112 green; Android compiles).
- Device: regression 10/10 on the new build; the phone remembers 30 Dec
  16:24 IST (30 days after the latest entry); `badge` UI suite pushed the
  account into 429s and the badge stayed (server log: 14 profile GETs, all 429).
- Production needs the backend deploy for the remembered answer to exist; an
  app without it behaves as before plus the retries.

**2026-11-30, device UI test framework built (owner: "build it as a big
corporation would").** XCUITest target `StationlyUITests` driving the real app
on the iPhone, staging only, never a simulator. Guide:
[`IOS_UI_TESTS.md`](IOS_UI_TESTS.md); runner `scripts/ios-uitest.sh <suite>`.
Layers: identifier contract (`TestTags.kt` → generated `A11yID.swift`, checked
before every run) → screen robots → flows (`StationSetupFlow`, `AccountFlow`,
`SupportFlow`) → suites (`smoke`, `stations`, `profile`, `support`, `account`,
groups `regression`/`full`). Quiet mode (`-StationlyUITestQuiet`, DEBUG only)
holds back the rating prompt, What's new and the support ask during tests.
App change: test tags on ~35 controls in 13 shared screens (no visible effect;
Android unaffected, gate green). First full regression on the iPhone: 10/10
(one rerun: a phone call landed mid-test, seen in the run's screen recording).
Findings from building it:
- Staging's `/user/*` limit is 60 per account per 15 minutes; one launch per
  test exceeded it, the profile fetch got 429 and the app hid the supporter
  badge. The framework now reuses the app between tests (5 launches a run).
  App weakness exposed (same one as the post-sign-in missing badge): one failed
  profile fetch hides a real supporter's badge for that session. Fix offered,
  not made.
- `build-for-testing` + `test-without-building` cannot launch the app on this
  setup (CoreDeviceError 10004); the runner uses incremental `xcodebuild test`.
Not run yet: `account` suite (needs a staging email test account in
`uitest.local`, and signs the phone out).

Same day, follow-up: release configs carry no `DEBUG` (quiet mode compiles
out); `prompts` suite proved quiet mode against a due rating prompt and
verified I12-09 (Apple's prompt shown); `closure` suite verified I12-13's
socket path live; `regression --kotlin --retry 1` 10/10 first time. Creating a
staging email test account (Firebase Admin, `@example.com`) was held for the
owner's approval, so `account` is still not run.

**2026-11-30, Sign in with Apple and supporter badge (iPhone, staging).** One
Apple sign-in failed, with 401s "missing Authorization header" on GET and POST
`/user/sync/profile`. That attempt overlapped a `ios-dev.sh` install, which
kills the running app. The supporter fetch (`SupportViewModel.syncAccount`)
was in the same 401 window, so the badge was missing even though the server
had the account as an active supporter (`sPFxF8…`, latest entry 10:54Z).
Profile → Home refetched it and the badge came back. A clean sign-out and
Apple sign-in with nothing installing: every `/user/sync/profile` call 200,
badge and account state restored. Not a code bug. Possible hardening, not
done: `syncAccount` stamps `lastFetchMs` before the request, so a failed
fetch waits a minute for its retry.

**2026-11-30, I12-07, 08, 09, 12, 14 built (local).**
- **I12-07** `UserSyncBridge`: after a reconcile that applied the account, or
  when the rev gate says nothing moved, `UserStateSync.publishOrderIfPending()`
  (Android's two moments), on both iOS paths (push/socket signal, foreground).
- **I12-08** Swift widget remembers the platform KEY beside the index
  (`widget_page_key_<id>#<section>`), resolves by key first
  (`WidgetBoardPage.resolve` = core `PlatformPages.resolve`), and the arrows
  step from the page SHOWN (intent carries `shown` and the section's keys;
  old archived intents fall back to the stored index).
- **I12-09** Replaced on 2026-12-08 by the shared `ReviewPrompter` from Android
  2.0.1 (`home.promo.review.*`); the iOS-only `ReviewPrompt` was removed. The
  backend default is now `REVIEW_ASK_PLATFORMS=android,ios` (owner,
  2026-12-08); iOS 1.1 ignores the keys.
- **I12-12** Backend `UserController.verifiedNow`: a "not verified" token for
  an email/password account is checked with `auth.getUser` (tested). App:
  `LoginViewModel` forces a fresh token after a reload shows verified, before
  the sync (shared, both platforms). Backfill:
  `stationly-backend/src/scripts/backfill_email_verified.cjs --key=<sa>`
  predicts, `--write` applies (marks welcomeSent so nobody gets a late
  welcome; or `--send-welcome`). **Owner runs it on prod BEFORE the backend
  deploy** (PR #198 review: after it, an affected user's next sync gets a
  welcome email weeks late).
- **I12-14** `StorePrices` (shared): the sheet, tier chips and banner show the
  store's own price label when known; iOS fills it from StoreKit
  `displayPrice` at preload. Android unchanged (empty map, served figure).

**2026-11-30, I12-13 verified on the iPhone** at Penton Street / Chapel Market
(`490010928W`, real closure until 18:00): stored closure on the phone; widget
board written with no departures and `notice` = "Bus stop closed", strip "Stop
closed", wide line "Use the next or previous stop", narrow split in two, all
four routes hidden. Owner: "working as expected". Not yet watched live: a
closure arriving over the socket while the board is open (backend test covers
the frames; the Arsenal run was posted while Arsenal was no longer a board).

**2026-11-30, I12-13 device test found two iOS-only closure bugs (fixed).**
1. `StreamBackedTflApiService` (iOS's socket-first wrapper) never passed
   `getStationNotices` through; the interface's "for test doubles" default
   answered empty, so every iPhone closure request saved `[]` (Penton Street
   closed on staging, phone said nothing). Passed through, and the default
   removed so a wrapper that forgets cannot compile.
2. Closures were asked only at launch/resume; the flag often arrives just
   after the launch ask, and adding a board never asked. `SummaryViewModel` now
   asks whenever the flag turns on or the set of stops changes (shared, so
   Android too).
Alice Lane was a poor test: one pole closed, the other open, so the board
rightly shows buses. Penton Street / Chapel Market (both poles closed) is the
real test.

**2026-11-30, I12-13 station closures on iOS.** Board and screensaver were
already shared. Built:
- **Widget.** `WidgetNoticeBuilder` (core commonMain, 7 tests) decides, by
  Android's rules, what the widget is told: which boards a notice hides, the
  strip, and the message lines for two widths. `buildBoard` (iosMain) leaves
  hidden boards' departures out and writes `notice` beside the board. Swift
  (`WidgetNotice`) draws: strip with an amber warning sign; a closed station's
  title between signs, then TfL's words or the short details. `validUntil`
  stops a closure that ended while the app slept staying on screen. The
  extension's own refresh skips hidden feeds, and a closed station entirely.
  Every widget write loads the cached config first, so a background write can
  never see the flag off and put a closed station's trains back.
- **Live updates without FCM.** Backend: on every Syncer post,
  `StationStatusService.stream` compares each WATCHED stop before/after and
  sends changed ones as a `station_status` WebSocket frame in the REST
  answer's shape (ended closures too; unsure answers never). App:
  `LiveStreamManager` adopts it through `StationNoticeStore.adopt` and rewrites
  the widget. REST stays the floor: every board refresh (foreground, pull,
  background app refresh) asks `/stations/status`.
- **Flag.** `stationStatus.show` now allows `ios` (default off). Staging:
  `{android: true, ios: true}` (set 2026-11-30, history record kept).
  Production: owner turns it on for iOS once 1.2 is out.

**2026-11-30, second device run (iPhone 11, staging app reinstalled; App
Store app untouched).** 1.1 from `fab76d6`, owner signed in (Google), 4
stations / 22 boards / 7 queued events, then 1.2 installed over it. Staging
`SUPPORT_MONEY_ASK_MIN_DAYS` set to 1 for the run and put back to 7.
- Upgrade again clean: v1 → v3, all 7 old events kept.
- **What's new shown on iOS** (`whats_new.shown`, iPhone copy), "Got it"
  (`whats_new.dismissed via=button`).
- **Ask on reaching home shown** (`support.asked trigger=on_open`).
- **No duplicate boards:** sign-out, then Sign in with Apple; the same
  reconcile-then-restore overlap happened (11:14:46 / 11:14:49) and the table
  holds 10 rows for 10 boards (was 20 before the fix). Supporter badge shown.

**2026-11-30, support-prompt parity audit (owner: "the same prompts as
Android 2.0").** Every support surface (banner after a new board, ask on
reaching home, sheet, costs line, profile card, supporter mark, thank-you,
What's new) is shared Compose with no platform branch. Three things kept iOS
from getting them, all fixed (local, staging-deployed):
1. **What's new never triggered on iOS**: only Android's `V1Upgrade.mark` set
   `WhatsNewMarker`. Now `IosV1Restamp.wrap(onUpgradedFromV1)` sets it in the
   App Group suite after a 1.x database migrates; fresh installs never get it
   (3 new tests in `IosV1RestampTest`).
2. **What's new copy was Android's** ("Up to four stations"... things iPhone
   users had in 1.1). Backend `WhatsNewService` serves iPhone copy for
   `platform=ios` (same keys; Android byte-identical, tested; switch
   `WHATS_NEW_IOS_ENABLED`). **Draft copy, owner to read.**
3. **Ask on open was Android-only**: `SUPPORT_MONEY_ASK_ON_OPEN_PLATFORMS`
   default (code and `.env.defaults`) is now `android,ios`; iOS 1.1 ignores
   the key. Staging `.env` line changed to match (backup
   `~/backup_pre_ios_parity_20261130`). This replaces I12-10.

Also found and fixed on the device: **boards stored twice after sign-in**.
A `profile` reconcile and the login restore both set up the same boards;
`saveSelection` only de-duplicated on edits. Now a save replaces any row with
the same (station, line, direction). Shared code: Android gets it too. The
read side already folded duplicates (`SelectionDedupeTest`), so screens looked
right while cache and disk were wrong. Tests in `ColdProcessSaveTest`.

**2026-11-30, staging deploy (owner approved; staging only).** I12-02 backend
deployed to staging from the uncommitted local tree (`dev_iap_verify_auth`
over `main` 4a3c26d): code synced, staging `.env` deliberately NOT rebuilt
(unchanged, keeps `SUPPORT_MONEY_MONTHLY_COST_MINOR=60000` and Android
support on). Backup on the host: `~/backup_pre_iap_verify_20261130` (dist +
.env). Live checks: `verify-iap` with no token 401, forged token 401;
home-config for iOS serves the £600 costs line.

**2026-11-30, on the iPhone 11 (staging app only; the App Store 1.1 app was
not touched).** Built 1.1 staging from `fab76d6` (worktree), owner signed in
and added 4 stations, then installed this branch over it.
- **I12-01 passed.** Before: `user_version` 1, 10 boards (ids 69 to 78), 24
  unsent activity events. After: `user_version` 3, the same 10 boards in the
  same order with the same ids, all 24 old events still queued, and the
  PredictionEntity key now ends in `targetEpochMs` (so `2.sqm` ran and `1.sqm`
  did not). Owner: boards all there, app working.
- **Multi-tap passed.** Bursts of 3 and 4 "Pay" taps each produced ONE
  `support.purchase` row (`result=cancelled, store=apple`), i.e. one App Store
  sheet per burst. Owner confirmed.
- Running-costs line (served, platform-neutral) shows on iOS.
- Trap: a fresh worktree has no `composeApp/build/XCFrameworks/current`
  symlink and Xcode fails before the select phase can create it; `ln -sfn
  debug current` once.

**2026-11-30.** Blockers built, nothing committed (owner: keep it local).
- **I12-02** (stationly-backend, local branch `dev_iap_verify_auth`):
  route needs the token + strict rate limit; uid from the token only; no
  unsigned fallback. Verifiers per environment: production server takes
  `Production` + `Sandbox` (App Review and TestFlight are Sandbox and must keep
  working), staging takes `Sandbox` + `Xcode`. Refusals say `final` (app may
  finish) or not; 503 when we cannot check. New: `claimedByOther` stops one
  store payment being credited to two accounts (any rail), and
  `appAccountToken` binding (`appleAccountToken(uid)`, lockstep with Swift).
  Also fixed `APP_APPLE_ID` (was 6814210173, ours is 6799715716). Response
  gains `recorded`. 328 + 20 + 57 tests pass. **Deploy before 1.2 ships**:
  1.2 sends no uid in the body, so against today's prod server its verify
  call is a 401 (kept, retried, not lost, but not credited until deploy).
- **I12-01**: `IosV1Restamp` (core commonMain) wraps the iOS driver's schema;
  a version 1 database with the full version 2 shape migrates from 2. Probes
  every column, because August TestFlight databases had the activity table but
  older columns. `IosV1RestampTest` upgrades a database built from the exact
  DDL 1.1 shipped (`docs/ios-1.2/fixtures/schema-ios-1.1.sql`). Guard script
  and its `source` lines removed; `1.sqm` comment corrected.
- **I12-03**: `StoreKitManager.swift` rewritten: finish only when
  `StoreKitBridge.verify` says so (`AppleVerifyOutcome.mayFinish`);
  `resumeNativePurchases()` now walks `Transaction.unfinished` on iOS (called
  on every Home entry, incl. after sign-in); `Transaction.updates` takes the
  same path; signed-out purchases kept until sign-in; purchases stamped with
  `appAccountToken`. The verify call moved into shared Kotlin
  (`SduiApiService.verifyApplePurchase`, bearer added to `needsUserToken`),
  with `support.purchase` / `support.verified` rows (`store=apple`). StoreKit's
  hard-coded alerts replaced by `StoreNotices` (served copy,
  `support_money.store.*`). **Multi-tap bug** (owner, 2026-11-30: tapping
  "Pay £4" repeatedly opened several App Store sheets): one purchase at a
  time, later taps absorbed, as Android does.


---

## 1. Blockers (no release without these)

### I12-01 Q5: the iPhone database

**Problem.** iOS 1.0 and 1.1 shipped a database stamped version 1 that already
holds the current tables. `master` now has `migrations/1.sqm` and `2.sqm`.
When 1.2 opens a 1.1 database, SQLDelight sees version 1 and runs `1.sqm`,
whose first statement creates `ActivityEventEntity`, which already exists. The
migration throws, rolls back, and the same thing happens on every launch. The
only way out for the user would be to delete and reinstall.

Full background: `ANDROID_2.0_RELEASE_RECORD.md` §12.1,
`android-v2/analysis/MIGRATION.md` §1.4b, BOARD Q5.

**Fix.** In `core/src/iosMain/kotlin/platform/Database.ios.kt`, before the driver
migrates, on iOS only:
- If `PRAGMA user_version` is 1 and the table `ActivityEventEntity` exists,
  the database is a 1.x iPhone database with the current shape. Set
  `PRAGMA user_version = 2`, so only `2.sqm` runs.
- Any other database migrates normally.
- Add the marker comment `Q5_FIXED` beside the fix.
- Correct the header comment in `migrations/1.sqm`, which still says iOS
  "has never shipped publicly".

**Then:**
- The guard in `scripts/ios-q5-guard.sh` lifts by itself once the marker exists.
- Delete the guard and its two `source` lines in `scripts/ios-testflight.sh`
  and `scripts/ios-dev.sh`.

**Test (must pass).**
- **Build a real 1.1 database.** Install 1.1 on the connected iPhone (never a simulator: owner rule)
  (build from `fab76d6`), sign in, and add 3 stations with filters.
- **Make it awkward.** Leave the activity queue with unsent events.
- **Upgrade in place.** Install this branch over the top, without deleting.
- **Check what survived.** Boards, filters, order, settings and the queued
  events are all still there, and there's no error in the log.
- **Check it again.** Repeat with a fresh 1.2 install (no old database) and
  with a second launch after the upgrade.
- **Add a unit test** in `core` iosTest if the driver can be faked; otherwise
  document the device run in this file.

### I12-02 Apple payment check on the server (stationly-backend)

**Problem (confirmed in code, 2026-11-27).** `POST /api/v1/support-money/verify-iap`
(`src/routes/apiRoutes.ts:60`):
- **No sign-in check.** It has no `AuthMiddleware.validateUserToken` and takes
  `uid` from the request body (`supportMoneyController.verifyIAP`:
  `user?.uid || req.body.uid`).
- **No rate limit.**
- **Credits a receipt whose Apple signature fails.** It falls back to decoding
  it anyway (`appleIAPService.ts`, "fallback decode", AV2-11.52).

So anyone could mark any account a supporter. The Android route
(`verify-play`) already does this properly: token, strict rate limit, account
taken from the token only.

**Fix.**
- **Require sign-in.** Add `AuthMiddleware.validateUserToken` and
  `RateLimitMiddleware.strict` to the route. Take the account only from the
  token and ignore `req.body.uid`.
- **Stop crediting unsigned receipts.** Credit only when Apple's signature
  checks out. Sandbox (TestFlight, App Review) receipts are signed by Apple
  too and must still pass. The fallback decode is only for Xcode's local
  StoreKit test file; allow it only on staging, never in production.
- **Keep the test-purchase rule.** Keep `countInTotal` excluding sandbox
  purchases from the public total.

**Compatibility with the live 1.1 app.** 1.1 already sends
`Authorization: Bearer <Firebase ID token>` when it can get one
(`StoreKitManager.swift`, `verifyWithBackend`), so requiring the token doesn't
break it. A 1.1 purchase whose token fetch failed would be refused instead of
credited by body uid. That is the right trade, and I12-03 makes 1.2 retry.

**Test.**
- Backend unit tests: no token gives 401; a token for account A with a body
  uid of B credits A; an unsigned payload is refused in production config;
  a sandbox payload is accepted and kept out of the total.
- Staging: one TestFlight purchase is credited.

Ships on its own PR. Merge and deploy can happen before 1.2.

### I12-03 The app finishes the purchase before the server records it

**Problem (`iosApp/iosApp/StoreKitManager.swift`).**
- **Finished too early.** On a successful purchase the app calls
  `transaction.finish()` straight away, then sends the receipt to the server
  in a detached `Task`. If that request fails (no signal, server down, token
  fetch fails), the error is only logged. Apple will never deliver that
  transaction again, so the payment is never recorded and the supporter mark
  vanishes after the device's own short window.
- **Signed-out purchases are dropped.** If nobody is signed in, the app
  returns without sending anything at all.
- **Background purchases are never recorded.** `startTransactionListener`
  (Ask to Buy approvals, offer codes, purchases finished on another device)
  calls `finish()` and never tells the server.

**Fix.**
- **Finish only after the server has recorded it.** Call `finish()` only after
  a 2xx from `verify-iap`, or after a definite refusal that will never succeed
  (for example 400 "not our product").
- **Pick up anything left over.** On launch and on sign-in, walk
  `Transaction.unfinished` and send each one to the server, then finish it.
  This covers failed requests, signed-out purchases and app kills.
- **Background purchases go through the same path.** In the
  `Transaction.updates` listener, run the same verify-then-finish step instead
  of finishing straight away.
- **Always send a token.** Send the Firebase token every time; stop sending
  `uid` in the body (I12-02 ignores it anyway).
- **Log the outcome.** Log `support.verify_ok` / `support.verify_failed` with
  the HTTP status through the shared activity log, so the funnel shows it.

**Test.**
- **Network fails mid-check.** With a TestFlight sandbox account, buy the
  £4 tier with the network off just after Apple's sheet closes. Turn it back
  on and relaunch. The purchase is credited once, with no double credit.
- **Signed out.** Buy while signed out, then sign in. It's credited to that
  account.
- **Normal purchase.** Look for `Credited(newlyRecorded=true)` in the server
  log, exactly once.

---

## 2. Already fixed in shared code (comes with the new build)

These need no new code. They do need checking on an iPhone, because nobody has
run them on iOS yet.

### I12-04 Boards dropped by a background sync (AV2-11.33)

**Problem.** In 1.1, a background sync that adds a board drops the iPhone's
other boards.

**Fix (already made).** `loadIfEmpty` in `saveSelection` and
`updateSelectionsInPlace`. The replay test is `BackgroundSyncReplayTest`.

**Verify.** Add a board on another device while the iPhone app is in the
background, then open the iPhone app. All its boards are still there.
Detail: `QA_2026-11-23_ANDROID_SWEEP.md`, "iOS: boards lost by a background sync".

### I12-05 2.0 QA fixes and shared improvements

All in shared Kotlin (see the iOS column of the QA sweep):
- **Bus headings** that say where each side goes ("Bus 39 → Putney Bridge
  Station", or "towards" the next stop). This covers the iOS widget feeds too,
  through `Platform.ios.kt`.
- **Platforms ordered by name**, so the board and widget stop reshuffling.
- **"Nearby" errors** worded for their actual cause: no location, none
  nearby, or can't reach the server.
- **Served timing rules** (`board.tick.*`) and the departed grace period.
- **The DLR label**, station closures (the flag is still off in production),
  and "an Overground" wording.
- **Board list kept in home order on the account** (AV2-11.47), and the board
  quota on sign-in.

**Verify:** run the iOS rows of `RELEASE_REGRESSION.md` on an iPhone, and
compare timings with TfL using `scripts/qa/tfl_next.py`.

### I12-06 Support funnel logging and What's new

- **What's new.** `ui/whatsnew/WhatsNew.kt` shows once after the update, with
  "Support Stationly" filled on top and "Got it" below.
- **Funnel events.** `support.*` and `whats_new.*` (`ActivityEvent.kt`,
  `SupportViewModel.kt`) are now logged from iOS too. Read them with
  `stationly-backend/src/scripts/support_funnel.cjs`.
- **Running-costs line** on the support sheet, from served config.

**Verify:**
- What's new shows once and never again.
- Tapping Support opens the sheet, and a sandbox purchase appears in the
  funnel as ask, open, pay, credited.
- The served copy for iOS says "App Store", not "Play".

---

## 2b. Android 2.0 parity: what iOS 1.2 gets, and what it doesn't yet

Owner, 2026-11-30: everything Android 2.0 added (payments, station closures and
the rest) must reach iOS. Checked feature by feature against the code; the
shared Compose UI is both apps, so most of it is free, but every Swift-owned
surface (widget, StoreKit, push) needs its own work.

| 2.0 feature | iOS 1.2 | Work |
|---|---|---|
| Up to four stations, filters, carousel/list, drag order | Free (shared) | Verify (I12-05) |
| Same boards on both phones, order follows | Partly | I12-07 (iPhone never publishes a pending order) |
| **Station closures on the board** | Free (shared `Board.kt`, notices refreshed with every departure refresh) | Flag `stationStatus.show` for `ios` (backend, `{ "ios": true }`) |
| **Station closures on the widget** | **Missing** | **I12-13**: the iOS widget is Swift and has no closure state at all. Android hides departures and shows the red card + amber signs (`DepartureWidgetProvider.noticesFor`) |
| Station closures on the screensaver | Free (shared `DreamData`) | Verify |
| Closure arriving live | **Slower** | Syncer pushes closures on the FCM `Station_<id>` topic; iOS subscribes to no topics (APNs signals only), so an iPhone sees a closure at its next refresh, not at once. Acceptable for 1.2; a backend APNs signal would close it |
| Widget remembers the platform it was paged to | Missing | I12-08 |
| Widget for each station, placed from the app | n/a | iOS has no API to place a widget; the in-app widget guide covers it |
| **Support: StoreKit purchase recorded every time** | Built (I12-03) | Sandbox tests |
| Support: running-costs line, Supporter mark, sheet | Free (shared) | Verify (I12-06) |
| Support: funnel logging | Built (I12-03 adds `support.purchase` / `support.verified` from Swift) | Verify with `support_funnel.cjs` |
| Support: ask when reaching home | Free (shared), served off for iOS | I12-10 after release |
| Support: What's new screen | Free (shared) | I12-06 (decide copy for iPhone 1.1 → 1.2) |
| Support: price in the buyer's currency | Missing on both (2.0 list AV2-11.1x) | I12-14: StoreKit knows `displayPrice`; the sheet shows the served £ figure |
| Line alerts | Missing | 1.3 (needs a backend-decided design, `IOS_NOTIFICATIONS.md`) |
| Update prompt when a build is too old, dark mode, served copy | Free (shared) | Verify |

### I12-13 Station closures on the iOS widget

**Problem.** The in-app board shows a closure on iOS as soon as the flag is on,
but the home-screen widget (Swift, WidgetKit) shows departures and "Good
Service" at a closed station, the exact thing the feature exists to stop.

**Fix.**
- **Feed.** The iosMain widget feed (`Platform.ios.kt`) writes each station's
  notice beside its departures, using `StationNoticeStore.forBoard` exactly as
  Android's `noticesFor` does, and only when `FeatureFlags.STATION_STATUS` is on.
- **Widget.** `WidgetViews.swift` renders it with the owner-approved look
  (red card with the warning icon and no "NEXT DEPARTURE"; amber warning signs
  round the title; TfL's own words on the rows when they fit), hiding
  departures only when the notice `hides`, as Android does.
- **Copy.** Served (`widget.state.*` / station-status keys for `ios`), with
  compiled fallbacks; same wording as Android ("Station closed", "Exit only",
  "Closes 23:35").
- **Flag.** Set `stationStatus.show` for `ios` once 1.2 is out (1.1 ignores it).

**Verify.** On staging with the flag on for `ios`, a board at a station with a
live closure: app, widget (small, medium, large) and screensaver all agree.

---

## 3. Gaps that need iOS code

### I12-07 Board order never syncs from an iPhone (AV2-11.51a)

**Problem.** Android sends a pending board reorder to the account after a
reconcile is applied (`UserStateSync.publishOrderIfPending`,
`composeApp/.../sync/UserStateSync.kt:148`). iOS never calls it. A reorder made
on an iPhone while it was behind is lost, and boards a reconcile brings in
land on top.

**Fix.** In `composeApp/src/iosMain/.../platform/UserSyncBridge.kt`, after a
reconcile that applied (`UserSyncRepository.lastReconcileApplied`), call
`publishOrderIfPending()`, the same as Android. This is Kotlin (iosMain), not
Swift.

**Verify.** Reorder on the iPhone while it's offline, then go back online. The
order arrives on an Android phone signed in to the same account.

### I12-08 Widget pager remembers a position, not a platform

**Problem.** The iOS widget stores an integer page per station and section
(`WidgetPageIntent.swift`, `AppGroupKeys.page`). Platforms re-sort as buses
move, so "Bus 39 2/2" can show a different stop after a refresh, under the same
title. Android was fixed (QA sweep #5): it remembers the block's key and
resolves by key first.

**Fix.**
- **Store the key too.** Store the platform header key (platform name, or the
  bus pole naptan) beside the page index.
- **Resolve by key first.** On render, find the page by key, falling back to
  the index only when that platform has gone. This matches
  `PlatformPages.resolve` in shared code.

**Verify.** On a large widget at a two-pole bus stop, page to the second pole
and wait for two refreshes. It's still the same pole.

### I12-09 "Rate Stationly" prompt

Neither app asks for a rating today. Ratings drive App Store ranking, which
drives installs.

**Plan.**
- **Use Apple's prompt.** Use StoreKit's `requestReview` (Apple decides
  whether to show it, at most 3 times a year).
- **Ask after the app has been useful.** For example, on the third day the
  app has been opened with a board, after a board has loaded with live
  times. Never on the same day as a support ask, and never on first launch.
- **Served thresholds.** Thresholds come from served config (`home.promo.review.*`),
  so they can be tuned without a release.
- **Log it.** Log `review.asked` for the funnel.
- **Keep the existing row.** The Profile "Rate Stationly" row stays as it is
  (the App Store write-review link).

Shared Kotlin decides when to ask; a small `expect`/`actual` calls StoreKit on
iOS (and could call Play's in-app review on Android later).

### I12-12 Verified email accounts saved as "Unverified" (all platforms)

**Not iOS only.** This happens on iOS, on Android 2.0 (same shared code) and
on any client that uses the "I've verified" path. It's parked here so it gets
fixed alongside 1.2; the backend half can ship on its own before the app.

**Found.** 2026-11-27, on the prod admin Users page with the "Email verified:
No" filter. Email signups that are signed in, and some with boards, show as
"Unverified". The app won't reach home while an email account is unverified
(`composeApp/.../navigation/AppNavigation.kt:102`), so these people did verify.
Every one of them was last seen on the day they joined.

**Cause.** A stale sign-in token.
1. After the user clicks the link, "I've verified" (`LoginViewModel.confirmEmailVerified`,
   `LoginViewModel.kt:629`) and the check on reopen (`silentlyCheckEmailVerified`,
   `:658`) call `reloadUser()`. That updates the local user, so the app sees
   verified and lets them in.
2. Neither forces a new ID token. iOS `reloadUser` in `AuthBridge.swift:324`
   only calls `user.reload()`; Android `reloadUser` in
   `AndroidPlatformAuthProvider.kt:288` is the same.
3. `syncUserAndSetupData` then calls `/user/sync/profile` with the cached token
   (valid up to an hour), which still carries `email_verified: false`.
4. The backend trusts the token, not the body (`stationly-backend`
   `src/controllers/userController.ts:58`), and saves `emailVerified = false`.

It heals only if the user opens the app again after the token expires (the
home screen re-syncs the profile, `SummaryViewModel.registerDeviceSession`).
One-day users stay "Unverified" for good. Android's deep-link path
(`applyEmailVerificationCode`, `AndroidPlatformAuthProvider.kt:325`) already
forces the refresh; the button path doesn't.

**Effects.**
- **No welcome email.** The welcome email fires only when `emailVerified` flips
  true (`userService.ts:1158`), so these users never got one.
- **Wrong admin data.** The admin Users page shows them as "Unverified".
- **Left out of verified-only email sends.** The Email studio's "Email
  verified: yes" filter excludes them.

**Fix (three parts).**
1. **Backend, can ship first, no app release.** In `syncProfile`, when the token
   says not verified and the account signs in with a password, read the real
   record with `auth.getUser(uid)` and use its `emailVerified`. One Auth lookup,
   only for those accounts, no Firestore reads. Fixes every client version,
   including iOS 1.1 and Android 1.0.
2. **Backfill.** One-off script (owner runs on prod): for users stored with
   `emailVerified: false`, check Firebase Auth and correct the flag. Decide
   before running whether old accounts should get the welcome email (default:
   no, set `welcomeSent: true` with the fix).
3. **Clients.** After a reload shows verified, force a new token before the
   sync: `getIdToken(true)` on Android, `getIDToken(forcingRefresh: true)` in
   the iOS `reloadUser` bridge command (or a forced refresh through
   `IosAuthTokenAuthority.forceRefresh`). Shared Kotlin change, so Android
   picks it up in its next build too.

**Verify.** On staging: sign up with a new email, click the link, tap "I've
verified". The staging admin shows "Verified" straight away (today it shows
"Unverified" until the user reopens the app an hour later), and the welcome
email arrives.

**Also check.** Three prod rows are "Signed out, Unverified" with no device
(joined Aug to Oct). They look like accounts that never got past the verify
screen, or junk signups. How their user record got created wasn't traced.

---

## 4. After 1.2 is live

### I12-10 Support ask on open for iOS

Add `ios` to `SUPPORT_MONEY_ASK_ON_OPEN_PLATFORMS` in production config once
1.2 has a meaningful share of iPhone users. 1.1 ignores the key, so this is
safe to do at any point after release.

Then read the funnel weekly with `support_funnel.cjs` to see where iOS users
stop.

### I12-11 Release steps

1. **Version.** `MARKETING_VERSION = 1.2`, `CURRENT_PROJECT_VERSION = 4`
   (`iosApp/Config/Base.xcconfig`).
2. **Guard.** Confirm I12-01 is done, the guard is gone, and
   `STATIONLY_IGNORE_Q5` isn't set anywhere.
3. **Build.** Run `scripts/ios-testflight.sh` (production config); see
   `IOS_PRODUCTION_RELEASE.md`.
4. **Upgrade test.** On TestFlight, upgrade over the App Store's 1.1 on a real
   iPhone (not a fresh install) and run the regression list.
5. **Submit.** The owner submits for review with the What's New text and new
   screenshots.
6. **After approval.** Release in phases (App Store "phased release" over 7
   days). Watch Crashlytics and the funnel.
7. **Back to master.** Merge `dev_ios_1_2` into `master` the usual way
   (`dev_*` to `master` to `release_staging` to `release_prod`).

---

## 5. Owner actions (App Store Connect)

- [ ] **Sales and Trends:** filter to in-app purchases, last 30 days. Any units?
- [ ] **Payments and Financial Reports:** anything owed and not yet paid?
- [ ] **In-App Purchases:** every support product is **Approved**. Sandbox sells
  products that aren't approved; the real App Store doesn't.
- [ ] **One real £4 purchase** on the App Store 1.1 build (not TestFlight, which
  is sandbox), to prove the live path. Expect it in Sales and Trends the next day.
- [ ] **What's New text** for 1.2 and fresh 2.0 screenshots (`App Release/`).
- [ ] **App Privacy answers.** Check they still match, now that iOS logs the
  support funnel events.
- [ ] **Don't use the promo video as the App Store preview.** Apple wants
  previews to show the app itself, and the ad has text overlays. Use it on
  YouTube and social instead.

---

## 6. For 1.3 (not in this release)

- **Lock Screen widgets.** The widget only offers `.systemSmall`,
  `.systemMedium` and `.systemLarge` (`StationlyWidget.swift:643`). Add
  `.accessoryRectangular` ("Victoria 3 min, 7 min") and `.accessoryInline`.
  StandBy already uses the small widget; check how it looks there.
- **Live Activities and Dynamic Island** for "my next train". These need
  ActivityKit in the app and server-sent Live Activity pushes over APNs
  (`apnsService.ts` has the transport). The biggest iPhone-only feature
  available, and a good headline for 1.3.
- **Line alert notifications.** Not built on iOS. The backend has to decide
  what to send, because iOS can't drop a visible push on the phone. Design:
  `IOS_NOTIFICATIONS.md`.
- **Monthly supporter** (both platforms). It's half-built. Do NOT turn on
  `recurring.enabled` until renewal and cancel are finished, or a subscriber's
  badge lapses on day 31.
- **Smaller items:** system Back swipe into the Compose flow (QA sweep #3);
  AV2-11.51's other parts (served-limit race, notice when a session ends
  elsewhere).

---

## 7. Rules for this branch

- **Keep the live 1.1 app working.** Backend and SDUI changes are additive
  only. Before any backend change ships, render
  `SduiService.getHomeConfig('ios')` before and after and diff it (method in
  the release record).
- **The test before every commit (gate):**
  `./gradlew :core:testDebugUnitTest :core:verifyCommonMainStationlyDatabaseMigration :composeApp:testDebugUnitTest :composeApp:compileKotlinIosSimulatorArm64 :android:app:compileStagingDebugKotlin`.
  When commonMain changes, also run
  `:composeApp:assembleComposeAppDebugXCFramework`.
- **Android isn't affected.** Shared changes still have to keep Android 2.0
  working. Run the Android gate too.
- **Ask first.** Commit or push only with the owner's go-ahead.
