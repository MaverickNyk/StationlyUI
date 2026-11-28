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
| I12-01 | Q5: existing iPhone databases fail to open after the update | **Blocker** | Kotlin iosMain | To do |
| I12-02 | Apple payment check on the server accepts anyone | **Blocker** (security) | Backend | To do |
| I12-03 | App finishes the Apple purchase before the server records it | **Blocker** (money) | Swift | To do |
| I12-04 | Boards dropped by a background sync (AV2-11.33) | Free with build | Shared Kotlin | Fixed, verify on iPhone |
| I12-05 | 2.0 QA fixes and shared improvements | Free with build | Shared Kotlin | Fixed, verify on iPhone |
| I12-06 | Support funnel logging and What's new screen | Free with build | Shared Kotlin | Built, verify on iPhone |
| I12-07 | Board order never syncs from an iPhone (AV2-11.51a) | Gap | Kotlin iosMain | To do |
| I12-08 | Widget pager remembers a position, not a platform | Gap | Swift (widget) | To do |
| I12-09 | "Rate Stationly" prompt at a good moment | New | Swift + shared | To do |
| I12-12 | Verified email accounts saved as "Unverified" (all platforms) | Bug | Backend + shared Kotlin + Swift | To do |
| I12-10 | Turn on the support ask on open for iOS | After release | Backend config | To do (after 1.2 is live) |
| I12-11 | Release: version bump, guard removal, TestFlight, submit | Release | Config + owner | To do |

Owner actions are in §5. Items for 1.3 are in §6.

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
- **Build a real 1.1 database.** Install 1.1 on a simulator or an iPhone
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
- **Served thresholds.** Thresholds come from served config (`review.ask.*`),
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
