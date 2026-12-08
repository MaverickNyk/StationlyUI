# Android 2.0.1: the fixes, and their review

Branch: `dev_android_2_0_fixes`, from `master` at `b040a39`. Not committed yet.
Written 2026-12-04, after a full code review of the branch. Every review
finding is fixed or answered (§7).

## Contents

1. What ships
2. Fix 1: "Add a widget" no longer covers the launcher's dialog
3. Fix 2: the board at large font sizes
4. Fix 3: direction names
5. Fix 4: messages instead of blank picker screens
6. What the backend already does (no app change)
6a. Fix 5: the home board's scroll bar
6b. Fix 6: Android 9 crash in the status strip's scrolling text
7. Code review: every finding, its verdict and its fix
8. How it was tested
9. Before release
10. File list

---

## 1. What ships

| # | Change | User sees | Needs the backend? |
|---|---|---|---|
| 1 | Widget pin flow | The launcher's "Add widget" dialog stays up | No |
| 2 | Hero and board height scale with font size | Platform chip no longer cut; boards always show departures | No |
| 3 | Direction names | H&C, Central, Jubilee, W&C, Piccadilly and others say the right way; old boards rename themselves | Yes, already in prod |
| 4 | Empty states in the picker | A clear message instead of a blank card | Wording yes, already in prod; the app has a fallback |
| 5 | Home board scroll bar | The widget's gradient thumb, brighter and always on, instead of 2.0's thumb on a rail | No |
| 6 | Android 9 crash in the scrolling status text | No more crash; the text scrolls as before | No |

17 app files (2 new tests) and 1 backend line.

Shared code: fixes 2, 3 and 4 are in `commonMain`, so iOS gets them on its next
build. The Q5 rule still stands: no iOS build from `master` until the iOS
database fix lands (release record §12.1).

---

## 2. Fix 1: "Add a widget" no longer covers the launcher's dialog

**Problem.** On the Widgets screen, "Add a widget" did nothing on the Pixel 11
Pro (Android 17). The user landed on the home screen, and no widget was added.

**Cause.** `WidgetConfigureActivity.pinAndFinish` asked the launcher to pin the
widget, then started HOME straight away. The Pixel launcher shows its confirm
dialog as its own activity (`QuickstepAddItemActivity`). HOME arrived 8 ms after
the request and covered that dialog, so the user never saw it.

**Fix.**
- `pinAndFinish` now only calls `finish()`. The dialog shows over the app.
- Going home happens on ACCEPT, in the pin callback (`ACTION_PINNED` →
  `WidgetPinner.showHomeScreen`). Station settings already worked this way.
- Cancel leaves the user in the app they came from.
- `showHomeScreen` only goes home while the app is visible. When the pin came
  from the launcher's own gallery, the launcher is already in front.

**Files.** `WidgetConfigureActivity.kt`, `WidgetPinner.kt` (KDoc only),
`widget/CLAUDE.md` (new gotcha).

**Tested.** Pixel 11 Pro, Android 17: dialog stays, Add places one widget, then
home.

**Risk.** Going home now depends on the launcher sending the pin callback. See
finding R7.

---

## 3. Fix 2: the board at large font sizes

**Problem.** At a large phone font size, the hero's platform chip was cut in
half at the card's bottom edge. At the largest size (2.0), a board showed the
status strip and the clock but not one departure.

**Causes.**
1. The hero's height was a fixed 94dp, but the text inside is in sp and grows
   with the font size. The chip, last in the column, was pushed out.
2. The label and the chip used the theme's 24sp line height for 10 to 11sp
   text. The empty line space made the column taller than the card, padded at
   the top and cramped at the bottom.
3. The board's minimum height (`MIN_BOARD_HEIGHT`) was in dp, so at large
   font sizes the room for rows ran out.

**Fix.**
- `HERO_HEIGHT` is 96dp (was 94). Owner's rule: enough margin, no wasted space.
  At 96dp there is about 15dp above and below the content.
- `HERO_SMALL_LINE = 14.sp` line height for the label and chip.
- `rememberHeroSizes()` measures the hero's tallest column at the current font
  size and at 1.0, and adds only the difference. At the default size nothing
  changes. The height stays the same for every hero state, so switching lines
  never moves the board below it.
- The chip picks the longest wording that fits, from the same list the platform
  headers use: "Platform 2 (Westbound)" → "Plat. 2 (Westbound)" → ... →
  "Plat. 2". The split hero starts one step down, as before. Ellipsis is only a
  last resort on a very narrow screen.
- The hero's row fills the card, so content is centred in the card.
- `minBoardHeight(textScale)` scales the board's minimum by how much text has
  actually grown (Android 14+ grows large text less than the setting says). It
  never goes below the dp floor.
- `MIN_BOARD_HEIGHT` counts the hero as 106dp (96 + 10 spacer).

**Files.** `Board.kt`, `HomeBoardBudget.kt`, `SummaryScreen.kt`.

**Tested.** Pixel 11 Pro at font sizes 1.0, 1.3 and 2.0. Owner checked the
spacing.

**Risks.** Findings R5 and R6.

---

## 4. Fix 3: direction names

**Problem.** Boards and the picker named some directions wrongly. King's Cross
Hammersmith & City said "Eastbound" for the westbound platform.

**Cause.** The backend's old per-line table was wrong for several lines, and
some lines change words along their length. The backend now learns each
station's words from TfL's own platform names (`DirectionSignService`, in prod
since PR #182). The app has two leftovers to fix:
1. Its own mirror of the table (`BoardLabels.compassFallback`), used for boards
   saved before the name was stored.
2. Names already saved on phones, which never change on their own.

**Fix, part A: the mirror table.** Now matches the backend's `fallbackCompass`
row for row (checked against `directionSignService.ts`).

| Line | Inbound | Outbound | Before |
|---|---|---|---|
| Hammersmith & City | Westbound | Eastbound | flipped |
| Central | Westbound | Eastbound | flipped |
| Waterloo & City | Westbound | Eastbound | flipped |
| Piccadilly | Westbound | Eastbound | Southbound / Northbound |
| Circle | Westbound | Eastbound | Clockwise / Anticlockwise |
| Liberty | Westbound | Eastbound | Southbound / Northbound |
| Jubilee | Northbound | Southbound | Eastbound / Westbound |
| Metropolitan | Northbound | Southbound | Westbound / Eastbound |
| District, Suffragette | Westbound | Eastbound | same |
| Victoria, Northern, Bakerloo, Lioness, Weaver | Southbound | Northbound | same |
| DLR, Windrush | Northbound | Southbound | Windrush was Southbound / Northbound |
| Mildmay | Eastbound | Westbound | same |
| Elizabeth, tram, others | Eastbound | Westbound | same |

Lines that change words along their length (Jubilee, Metropolitan, Circle, DLR,
Mildmay, Windrush) are only right in this table where they are signed the
majority way. The backend names every station; this table is only a fallback.

**Fix, part B: old names renamed.**
- New policy value `routeTextValidAfterMs`, from the served key
  `station.route_text.valid_after_ms`. The backend sends the time it last
  changed a direction's name. 0 means never.
- `RouteTextBackfill.isOutdated(board)`: a board resolved before that time.
- The home screen backfill now runs for those boards too, once per process.
  Station settings already re-resolves every board at its station.
- The picker's cached lists (`isDropdownCacheFresh`) and the backfill's own
  cache count as stale if saved before that time.

**Files.** `BoardLabels.kt`, `BoardLabelsTest.kt`, `BoardPolicy.kt`,
`BoardPolicyStore.kt`, `RouteTextBackfill.kt`, `SummaryViewModel.kt`,
`SelectionViewModel.kt`, `Models.kt` (KDoc only).

**Tested.** `BoardLabelsTest` pins all 20 rows. On staging, the picker showed
King's Cross H&C "Westbound towards Euston Square".

**Risks.** Findings R1 to R4.

---

## 5. Fix 4: messages instead of blank picker screens

**Problem.** The backend now hides bus routes you cannot board at a stop, and
answers an empty direction list where a route ends or no longer calls. The app
showed an empty list or a blank card, which read as a fault.

**Fix.** Two empty states in `SelectionScreen.kt`:

| Where | Served key | App fallback |
|---|---|---|
| Line list, nothing leaves here | `screen_line_empty` | "No buses leave from this stop right now. Try a stop nearby." |
| One line's directions, nothing to board | `dir_none_label` | "No buses on this route leave from this stop. It may end here, or no longer call here. Untick it to carry on." |

The words "buses", "route" and "stop" follow the mode. Both keys are in prod
(`sduiService.ts`).

**Small mismatch, fixed (B1).** The backend's `screen_line_empty` text
hard-coded "Try a stop nearby", where the app says "{stop}", so rail read "Try
a stop nearby". The backend now uses `{stop}` (branch `dev_line_empty_wording`).

---

## 6. What the backend already does (no app change)

In prod since 2026-12-04 (backend PR #182, Syncer PR #91). 2.0 users have it now:
- Correct bus destinations from TfL's stop lists, rebuilt weekly.
- Routes you cannot board at a stop are hidden.
- New TfL routes added (10, SL12).
- Group stops fixed (H2 at Golders Green), and a chip for every bus terminus
  (B11).
- Direction words learned from TfL platform signs.

Full record: backend `docs/BUS_DIRECTIONS.md` and `docs/DIRECTION_NAMES.md`.

---

## 6a. Fix 5: the home board's scroll bar

**Problem.** Owner, 2026-12-04: the 2.0 home board's scroll bar (a lit amber
thumb on an always-visible rail, 4dp) was not liked. The widget's thumb, a
soft gradient with no rail, is.

**Fix.** `BoardScrollbar` in `Board.kt` now draws the widget's thumb
(`drawable/scrollbar_thumb.xml`), brighter, and always on:

| | Widget | Home board now | Home board in 2.0 |
|---|---|---|---|
| Width | 3dp | 3dp | 4dp |
| Rail behind the thumb | None | None | Always visible |
| Colour | `#FFD54F` gradient | `#FFD54F` gradient | Board amber `#FFC819` |
| Thumb alpha, centre / ends | 44% / 0% | 90% / 30% | 72 to 95% |
| When shown | On appear and while scrolling, then fades | Always, when the board has more rows than fit | Always, when the board overflows |

**How it got here, same evening.**
1. First it faded like the widget's (600 ms delay, 1500 ms fade). Owner: too
   faint, so the thumb was made brighter (the widget's 44% is almost invisible
   on the black panel).
2. Owner: it did not show when the board opened, only once they scrolled. The
   fade was timed from when the board was first drawn, but its departures load
   a moment later and only then does it overflow, so it had faded unseen.
3. Owner: "don't let the scrollbar disappear ever, it's anyway gradient". A
   fading bar only tells someone who has already scrolled. So it is always on,
   and all fade and timing code was removed.

Only drawn when the rows overflow by at least half a row, so a board that fits
shows no bar.

**Tested.** Pixel 10 Pro Fold, staging, font size 2.0 (to make the board
scroll): bar lit from the moment the board loaded through 12 seconds untouched,
and moved down with the rows when scrolled. Font size restored to 1.1. No
crashes.

---

## 6b. Fix 6: Android 9 crash in the status strip's scrolling text

**Crash.** Play Console, 2.0 build 10: `IllegalStateException: LayoutNode
should be attached to an owner` in `MarqueeModifierNode.draw`. One user,
3 events in 28 days, Samsung Galaxy J7 Prime2, Android 9.

**Cause.** `Modifier.basicMarquee()` (the home board's status strip and the
screensaver's) draws its text into a GraphicsLayer. Below Android 10, Compose
backs that layer with a View, which records the drawing later, in the View's
own draw pass. The home strip swaps lines every 8 s; when the old text leaves,
the late recording can run on a node that is already detached, and Compose
throws. Android 10 and newer record straight away, so only Android 9 and older
can hit it, and only when that timing lines up, which is why it is rare.

**Fix.** New `Modifier.boardMarquee()` (`ui/util/BoardMarquee.kt`) used in
both strips. It draws the text directly in the normal draw pass (twice, for the
loop), with no layer of its own, so nothing runs after the text is gone. Same
look and timing as `basicMarquee`: 30 dp/s, 1.2 s pause, a third of the width
as the gap, 3 passes. Like `basicMarquee`, it runs at full speed even when the
phone's animations are turned off (found on the Fold, whose animation scale is
0: a first version did not move at all).

**Tested.** Pixel 10 Pro Fold, staging: the strip scrolls, no crashes. Not
reproduced on Android 9: no Android 9 phone, and no emulator by the owner's
rule. The fix removes the code path in the stack trace, so the crash cannot
come from there again.

---

## 7. Code review: every finding, its verdict and its fix

Review run 2026-12-04 at high depth over the whole uncommitted diff, then each
finding checked by hand against the code. Nothing blocked the release. At the
owner's request ("let's fix all issues") every finding was then fixed the same
evening.

| ID | Where | Finding | Verdict | Status |
|---|---|---|---|---|
| R1 | `SummaryViewModel.kt` | Rename check can be one launch late | Confirmed | Fixed |
| R2 | `RouteTextBackfill.kt` | Phone clock compared with server time | Confirmed | Fixed |
| R3 | `SelectionViewModel.kt` | One cutoff clears every cache, all modes | Confirmed | Fixed |
| R4 | `RouteTextBackfill.kt` | Some boards always count as out of date | Partly older behaviour | Fixed for the new case |
| R5 | `Board.kt` | Disruption reason uses the 24sp line | Confirmed in code | Fixed |
| R6 | `HomeBoardBudget.kt` | Board minimum scales fixed parts too | Confirmed | Fixed |
| R7 | `WidgetConfigureActivity.kt` | Going home relies on the pin callback | Disproved from Android source | Documented |
| R8 | `widget/CLAUDE.md` | A sentence sat under the wrong bullet | Confirmed | Fixed |
| B1 | backend `sduiService.ts` | `screen_line_empty` said "stop" for rail | Confirmed | Fixed on backend branch `dev_line_empty_wording` |
| C1 | `SummaryViewModel.kt` | Crash on launch, introduced by the first R1 fix | Found on the Fold | Fixed |

### R1. The rename can be one launch late

**Problem.** The home backfill ran once, right after the boards load. The
served policy is adopted in another coroutine (`fetchHomeConfig`: cache first,
then network), and `HomeConfigCache.load()` suspends, so either could finish
first. When the backend moved the cutoff, the first launch could still hold the
old value, and the board kept its old name until the next cold start.

**Fix.**
- The pass is now `backfillRouteText()`, behind a `Mutex`, and records the
  cutoff it ran with (`routeTextCutoffSeen`, -1 until the first pass).
- Every config adoption goes through `adoptHomeConfig()`. If the adopted cutoff
  is newer than the one the last pass used, it runs the pass again.
- Boards the first pass already handled are not asked about twice
  (`oncePerProcess`).

### C1. The crash the first R1 fix caused (found on the phone)

The new fields were first declared BELOW the class's `init` block. `init`
launches `fetchHomeConfig` on `Main.immediate`, which runs at once and reached
the fields before they were set: a null `Mutex` and 0 instead of -1. The app
crashed on launch with a `NullPointerException` in `backfillRouteText`. Unit
tests passed; the Fold caught it. Fixed by declaring the fields above `init`,
with a comment saying why they must stay there. Relaunched cleanly after.

### R2. Phone clock against server time

**Problem.** `routeResolvedAt` and the cache stamps use the phone's clock; the
cutoff is the server's. On a phone whose clock runs behind, a board resolved a
second ago still read as older than the cutoff, so it was asked about on every
launch, and its cached list was never trusted.

**Fix.** New `RouteTextBackfill.stamp(now) = max(now, cutoff)`. Anything
fetched now is newer than the cutoff the app holds, so it is stamped at least
that. Used for:
- the backfill's board stamps and its cache stamp;
- both picker cache stamps in `SelectionViewModel`;
- `routeResolvedAt` when the picker saves a filtered board.

### R3. One cutoff cleared every cache

**Problem.** `isDropdownCacheFresh` covered modes, lines, stations and
directions, and `isOutdated` covered bus boards, though bus names never come
from platform signs.

**Fix.**
- `isOutdated` is never true for a bus board.
- New `RouteTextBackfill.cacheIsCurrent(cachedAt, mode)`: never stale for bus.
- The picker applies the cutoff only to the direction list
  (`wordsDirections = dropdown.id == "direction"`), not to modes, lines or
  stations.

Note: these picker lists are stale-while-revalidate; the network fetch always
runs. The cutoff only decides whether the cached list is shown first.

### R4. Boards that never resolve

**Problem.** A board was only stamped when the backfill found its direction
with some text. One whose direction TfL withdrew was never stamped, so once a
cutoff was served it counted as outdated forever.

**Fix.** When TfL answers and the board's direction is missing or has no words,
the board is stamped anyway (`answeredEmpty`), with no change to its text. It
then waits the normal 14-day max age.

Left as before, on purpose: a board with NO text at all (`lacksText`) is still
retried each launch, as it always was, because that is what fixes "Bus 498"
headings. Unfiltered saves keep `routeResolvedAt = 0` until the first backfill
stamps them, as before.

### R5. Disruption reason line height

**Problem.** The reason text in the hero's lower slot had no `lineHeight`, so
it used the theme's 24sp line, which grows faster than the slot.

**Fix.** `lineHeight = HERO_SMALL_LINE`, like the chip.

### R6. Board minimum scaled fixed parts

**Problem.** `minBoardHeight` multiplied the whole floor by the text scale,
including card chrome and the 44dp nameplate, which do not grow.

**Fix.**
- `FLOOR_TEXT_PARTS`: line pills, platform header, three rows, status strip,
  footer (194dp). Only these scale.
- The hero counts at its real measured height: `rememberHeroSizes()` is now
  `internal`, and `SummaryScreen` passes its height in.
- Fixed parts (chrome 20, nameplate 44, panel padding 16) stay fixed.
- Exactly `MIN_BOARD_HEIGHT` at the default size; never below it.

### R7. Going home relies on the pin callback

**Concern.** The Widgets screen now goes home only on `ACTION_PINNED`. A
launcher that adds the widget without that callback would leave the user in
the app.

**Checked in Android's own source** (`ShortcutRequestPinProcessor`, API 33 in
the local SDK): `PinItemRequestInner.accept()` runs in the system server and
calls `sendResultIntent` itself. The launcher cannot complete a pin any other
way than `PinItemRequest.accept()`. So the callback comes from Android on every
launcher, Samsung and Xiaomi included. The live 2.0 app already relies on the
same callback to bind a new widget to its station (`bindPinned`).

**Done.** Comments added in `WidgetConfigureActivity.pinAndFinish` and the
widget `CLAUDE.md`. No code change needed. A non-Pixel test is still welcome
but no longer a release blocker.

### R8. Widget notes sentence moved

**Fix.** The "To spot one: `dumpsys appwidget` ..." sentence is back at the end
of the duplicate-widget bullet; the new bullet follows it.

### B1. Backend wording

`screen_line_empty` now reads "Try a {stop} nearby." so rail says "station".
Backend branch `dev_line_empty_wording`, one line, not committed.

### Also checked, no finding

- Direction table matches the backend's `fallbackCompass` row for row.
- Prod serves `station.route_text.valid_after_ms`, `screen_line_empty` and
  `dir_none_label`.
- The backend moves the cutoff only when a sign actually changes
  (`changed ? now : this.changedAtMs`).
- `routeTextValidAfterMs` defaults to 0, so a backend without the key changes
  nothing.
- The hero is the same height in every state, so the board below never jumps.

---

## 8. How it was tested

| Check | Result |
|---|---|
| Widget pin, Pixel 11 Pro, Android 17 | Pass |
| Hero at font sizes 1.0, 1.3, 2.0, Pixel 11 Pro | Pass |
| King's Cross H&C in the picker, staging | Pass: Westbound towards Euston Square |
| New unit tests: `RouteTextCutoffTest` (5), `BoardFloorTest` (3) | Pass |
| `BoardLabelsTest` (20 lines, both ways) | Pass |
| App gate after all fixes: core and composeApp unit tests, DB migration check, Android and composeApp compile | Pass: 744 tests, 0 failures |
| Backend: typecheck and tests on `dev_line_empty_wording` | Pass: 348/348, 20, 57 |
| Pixel 10 Pro Fold, staging, after all fixes | Launches, signed in, live bus boards, 0 crashes |
| Fold at font size 2.0 | Board shows its departures and scrolls inside the card; restored to 1.1 after |

Not tested on a phone:
- R1 rerun after a cutoff change: needs a tube board on the account and a
  moved staging cutoff. Covered by reading and by the unit tests of its parts.
- R5: needs a line with a disruption reason and no departures.
- Non-Pixel launchers (R7): covered by Android's source, see above.
- iOS: no iOS build planned (Q5).

---

## 9. Before release

1. Owner's go-ahead to commit the app branch `dev_android_2_0_fixes`.
2. Owner's go-ahead to commit and PR the backend branch `dev_line_empty_wording`.
3. Build 2.0.1 with the next version code (at least 10; `versionName` is already 2.0.1) and upload to internal testing.
4. Smoke check on the Pixel 11 Pro from Play: widget pin, King's Cross H&C
   name, a bus stop with nothing to board.

---

## 10. File list

| File | Change |
|---|---|
| `android/.../widget/WidgetConfigureActivity.kt` | No HOME before the user accepts |
| `android/.../widget/WidgetPinner.kt` | KDoc: both routes rely on the callback |
| `android/.../widget/CLAUDE.md` | New gotcha, bullet order fixed (R8), callback evidence (R7) |
| `composeApp/.../summary/components/Board.kt` | Hero height, line heights, measured growth, chip wording ladder; widget-style gradient scroll bar (Fix 5) |
| `composeApp/.../summary/HomeBoardBudget.kt` | `minBoardHeight` scales text parts only (R6), `FLOOR_TEXT_PARTS`, `HERO_DEFAULT_HEIGHT` |
| `composeApp/.../summary/SummaryScreen.kt` | Uses the scaled floor with the measured hero |
| `composeApp/.../summary/SummaryViewModel.kt` | Backfill renames outdated boards; reruns on a new cutoff (R1, C1) |
| `composeApp/.../station/RouteTextBackfill.kt` | `isOutdated` (not bus), `stamp`, `cacheIsCurrent`, stamps answered-empty boards (R2 to R4) |
| `composeApp/.../selection/SelectionViewModel.kt` | Cutoff on the direction cache only; stamps via `stamp` (R2, R3) |
| `composeApp/.../selection/SelectionScreen.kt` | Two empty states |
| `core/.../config/BoardPolicy.kt` | `routeTextValidAfterMs` and its key |
| `core/.../config/BoardPolicyStore.kt` | Reads the key |
| `core/.../model/Models.kt` | KDoc points at `directionSignService.ts` |
| `core/.../util/BoardLabels.kt` | Fallback table fixed |
| `core/.../util/BoardLabelsTest.kt` | All 20 rows pinned |
| `composeApp/src/commonTest/.../RouteTextCutoffTest.kt` | New: cutoff, bus exemption, slow clock, cache rule |
| `composeApp/src/commonTest/.../BoardFloorTest.kt` | New: floor at default and larger font sizes |
| backend `src/services/sduiService.ts` | `screen_line_empty` uses `{stop}` (branch `dev_line_empty_wording`) |

## 11. Store rating ask (added 2026-12-08)

Neither app asked for a store rating before this; the only way in was "Rate Stationly" on Profile. 2.0.1 adds the store's own rating card (Play In-App Review on Android, StoreKit on iOS). The code is shared, so iOS 1.2 gets it from this branch.

**When:** home screen, 4 seconds after a board shows fresh live times (online, backend answering, updated in the last 3 minutes, at least one real departure). Never on an error, offline or empty board ("Service starting soon" included; caught on the phone).

**Who:** home reached on 4 separate days with at least 1 board. Someone who paid in support skips the days rule, from the day after paying. At most once per app run and once every 60 days; the stores add their own limits on top.

**Never collides with the support ask (owner's rule): one ask per day, of either kind.**
- The rating is not asked on a day the support banner was raised, or while the support banner, amounts sheet, thank-you or What's new is on screen.
- The support banner is not raised on a day the rating was asked for (`askTriggerAt(..., reviewAskedMs)`).
- The rating claims the day in memory before the store is asked, so a support decision later in the same visit sees it.

**Not done, by the store rules:** no "Do you like Stationly?" question first, no reward, no button that calls it.

**Control from the backend.** The app reads four optional keys from `/sdui/app/home-config`, the same map as `home.promo.support_money.*`. A missing or unreadable key uses the app default. Changes apply on the next home-config fetch, with no app release.

| Key | Default | Effect |
|---|---|---|
| `home.promo.review.show` | `true` | `false` turns the ask off (kill switch) |
| `home.promo.review.min_days` | `4` | Separate days of use before the first ask |
| `home.promo.review.min_boards` | `1` | Boards needed (never below 1) |
| `home.promo.review.every_days` | `60` | Least days between asks |

Served by backend `src/services/reviewAskService.ts` (branch `dev_review_ask`), from `.env.defaults`:

| Env | Value | Serves |
|---|---|---|
| `REVIEW_ASK_PLATFORMS` | `android` | `show=true` for listed platforms, `false` for every other client; `none` = off everywhere |
| `REVIEW_ASK_MIN_DAYS` | `4` | `min_days` |
| `REVIEW_ASK_MIN_BOARDS` | `1` | `min_boards` |
| `REVIEW_ASK_EVERY_DAYS` | `60` | `every_days` |

Full operator guide: backend `docs/STORE_RATING_ASK.md`. The app default is ON, so iOS stays quiet only because the backend serves `show=false` to iOS. Add `ios` to `REVIEW_ASK_PLATFORMS` when iOS 1.2 is out and checked. Until that backend change is deployed, the app runs its defaults and has no remote switch.

Logged as `review.requested` with `trigger` (home | after_support) and `result` (requested | unavailable). The store never says whether the card showed, so this counts asks, not ratings.

**Review (2026-12-08), what was checked and fixed:**
- Blocking: nothing on a path the board waits for. Only waits: the 4 s settle delay inside a `LaunchedEffect` (cancelled when home leaves) and Play's async tasks. Storage is one small durable-prefs key. Every failure answers "no".
- Fixed: an empty but fresh board ("Service starting soon") counted as healthy and the ask fired over it (seen on the phone). Now needs at least one real departure.
- Fixed: if the app went to the background during the settle delay, or there is no Play Store, the ask still used up 60 days and held that day's support ask. The claim is now given back when the store could not be asked.
- Removed two unused functions (`askedOnDayOf`, `clear`).
- Fixed (second review): served numbers below 1 are raised to 1, so a mistyped `every_days=0` can never make it ask on every launch. Test added.
- Fixed (second review): the give-back after a failed ask now restores only the ask fields, so a day of use counted meanwhile is kept.
- Backend: `review.requested` added to the admin analytics breakdown (by `trigger`). No event allowlist exists, so nothing else was needed for the event to be stored.
- Checked: Play Billing payments reach `onCheckoutReturned` (via `SupportReturn`), so "after support" works for Android payments, not only Stripe.
- Known and accepted: whichever ask is judged first that day wins, so on the rare day both qualify the rating can take the day from support (rating is at most every 60 days, support every 2). Days are UTC, as for the support ask.

**Tested:** `StoreReviewTest` (16 tests, including both directions of the one-ask-a-day rule); iOS compiles. On the Pixel 10 Pro Fold with the day counter set to 4: Play's ReviewService was reached and the flow finished, and the state recorded the ask. A sideloaded build never shows the card; check the real card from the internal testing track.

| File | Change |
|---|---|
| `composeApp/.../review/StoreReview.kt` (+ `.android.kt`, `.ios.kt`) | New: asks the store |
| `composeApp/.../review/ReviewPrompter.kt` | New: the rule, day counter, saved state |
| `composeApp/.../summary/SummaryScreen.kt` | Trigger after fresh times with real departures |
| `composeApp/.../support/SupportViewModel.kt` | No support ask on a rating day; paying marks the rating as allowed from the next day |
| `core/.../activity/ActivityEvent.kt` | `review.requested` |
| `composeApp/build.gradle.kts` | `com.google.android.play:review:2.0.2` |
| `composeApp/src/commonTest/kotlin/StoreReviewTest.kt` | New |

## 12. PR #111 review (2026-12-08)

A full review of the PR (62 files) found nothing that breaks prod for current users. Every finding was checked against the code; one was rejected.

| # | Finding | Verdict | Fix |
|---|---|---|---|
| P1 | A route-text cutoff served more than a day ahead (or a phone clock a day behind) made every non-bus board due on every launch and no direction cache ever current. `stamp()` capped stamps at now + 1 day, but `isOutdated` and `cacheIsCurrent` compared against the uncapped cutoff. | Confirmed; only on a wrong served value | `RouteTextBackfill.effectiveCutoff(now)`: the same cap on both sides. Test: `a cutoff served far ahead does not make boards and caches stale forever`. |
| P2 | The rating ask stayed recorded as made if the home screen's effect was cancelled while Play was being asked (board went stale, config reloaded): 60 days lost and that day's support ask held, nothing logged. | Confirmed; rare | `ReviewPrompter`: the claim is given back on `CancellationException` too, under `NonCancellable`, then the cancellation is rethrown. One `giveBack` for both paths. |
| P3 | The picker trusted a cached direction list for the full dropdown TTL and stamped the board with the list's age; the backfill only trusts lists younger than min(TTL, max age / 2), so a board could be due again on the next launch. | Confirmed; one extra fetch | `SelectionViewModel.isDropdownCacheFresh`: direction lists use `RouteTextBackfill.listIsYoung`. |
| P4 | Designer: the draft is keyed on the `dream.designer` flag, and the network config adopted after the cached one could flip it mid-edit, throwing the draft away. | Confirmed; flag is off in prod | `DreamSettingsScreen`: the flag is latched once the cached config is adopted, for the life of the screen. |
| P5 | `BoardLinePlan.share` gave 1 line to every row even when there were fewer lines than rows. | Confirmed in the function; both real callers already pass at least 1 per row, so no layout changes | Fewer lines than rows: one each to the rows that need most, never more than `total`. Test: `share_neverGivesMoreLinesThanExist`. |
| R1 | "The health check after the 4 s delay reads values captured at the start." | Rejected | `uiState` and `predictions` are `by` State delegates, so every read inside the effect is the current value. |

Also: `versionName` is now `"2.0.1"`, and the `versionCode` floor is 10 (build 9 was the last 2.0 upload in the release record; the upload still passes its own with `--version-code`).

Tested: composeApp and core unit tests, 853 in all, 0 failures (`RouteTextCutoffTest` 11, `BoardLinePlanTest` 16, `StoreReviewTest` 16). iOS shared code compiles; staging debug app builds.

### Second review of PR #111 (after `881c1d0`)

| # | Finding | Fix |
|---|---|---|
| S1 | P1's fix was wrong: it capped the cutoff at `now + 1 day`, which moves with the clock, while written stamps do not, so a minute later every board was outdated again. | A cutoff more than a day ahead is now ignored everywhere (`effectiveCutoff` returns 0), and `stamp` uses the same rule. Once the clock is within a day, boards are renamed once and stay current. Test checks later clocks too. |
| S2 | P2's fix gave the rating claim back on cancellation even after Play's card could be on screen, so the app could ask again next launch. | The request now runs to its end under `NonCancellable`; only the store's own "could not ask" gives the claim back. |
| S3 | A cancelled Play `requestReviewFlow` task resumed nothing, so the ask could hang. | One complete listener, `isSuccessful` checked. |
| S4 | P4's latch was set a frame late, so a fast network config could still flip the designer flag first. | Latched in the same step that marks the cached config read. |
| S5 | Screensaver hub board: "X ago" and signal-lost used only the first pole's update time. | Newest update time across every board in the hub. |
| S6 | Pre-existing: unfiltered boards were saved with `routeResolvedAt = 0`, so under a cutoff every one was renamed again, and every edit wiped the backfill's stamp. | The stamp follows where the words came from (the direction list), filtered or not. |
| S7 | Designer preview-turn keys survived logout and account deletion. | `DreamSettings.clearPreviewTurns()`, called from `clearDreamSettings`. |
| S8 | "One ask a day" used UTC days, so in BST a support ask at 00:30 and a rating ask at 01:30 could land on the same night. | `sameLondonDay` (Europe/London). The day-of-use counter stays UTC; it only feeds thresholds. |

Tested: 854 composeApp and core unit tests, 0 failures; iOS compiles; staging debug builds.

### Third review of PR #111 (after `a7e1d13`)

| # | Finding | Fix |
|---|---|---|
| T1 | A regular (4+ days) who tipped from Profile or What's new could get the rating card minutes later: no banner was raised, so the one-ask-a-day rule did not see it. | `reviewTriggerAt`: never on the London day of a support payment, for everyone. Test `neverOnTheDayTheyPaidEvenARegular`. |
| T2 | Screensaver: a one-line board showed "Platform 2" with no train. | `BoardLinePlan.plan` counts no name line when there is one line; `DreamBoard` drops the header to match. Test `plan_oneLineShowsTheTrainNotTheName`. |
| T3 | Rating ask spent with no card if the app went to the background while Play prepared. | `StoreReview.android`: the Activity is read again after `requestReviewFlow`. |
| T4 | Days of use counted on UTC days (two in one BST night). | London calendar day; same day numbering, so existing records carry on. |
| T5 | Designer preview cache keyed by a hash string of some inputs: collisions, stale pictures after text or fit changes, 16 bitmaps kept after leaving. | `ShotKey` data class of every input; `clearDesignerPreviews()` when the settings screen leaves. |
| T6 | A wrapping message made every line of a growing board that tall. | Message row is one line, ellipsised. |
| T7 | Saved preview turn read from storage on every recomposition. | Read once per size per screen. |

**Owner, 2026-12-08: no clock and no "ago" on screensaver boards.** With the designer on, boards have no footer at all (One board's bottom-centre clock is gone) and no red "N min ago" in the status line. Old times still fall to the board's stale/signal-lost message. The old screensaver (flag off, what prod users see today) keeps its footer as shipped.

Tested: 856 composeApp and core unit tests, 0 failures; iOS compiles; staging debug builds.

### Final review of PR #111 (after `31610c8`)

| # | Finding | Fix |
|---|---|---|
| F1 | Introduced by this PR: boards restored on a new phone have a saved time but no words (the cloud keeps no text), and `isDue` needed a stamp of 0, so a bus stop read "Bus 498" for up to 14 days. | `isDue`: no words is due whatever the stamp, as on master. A withdrawn direction is asked about once per launch again (home pass is once per process). Test `a board with no words is due whatever its stamp`. |
| F2 | Signed in, saving a designer setup with Auto first REMOVED the account's station key, so the old screensaver fell back to a device-wide station. | `setSetup` writes it empty when signed in. Same fix in `setStationId` (Auto on the old settings screen), found in the self-review. |
| F3 | "Once per run" rating rule could slip when a second call waited on the lock. | `triedThisRun` checked again under the lock. |
| F4 | `ReviewState.lastActiveDay` KDoc still said UTC. | Says London calendar day. |
| F5 | `DreamBoardsForTest` / `DreamStationOptionsTest` claimed poles are separate under the default, which now groups by hub. | The pole tests pass `byHub = false` and say "designer off"; new tests with a shared hub cover the default. |
| F6 | Opening the designer put the first card into the draft, so changing only the theme and tapping Done replaced the saved layout. | Opening only marks the visit; a layout enters the draft when swiped to, tapped, or carried on from. The carousel still opens on the first card (owner, 2026-12-07). |
| R | "A board can be stamped newer than its words when `directionsAt` is unset." | Rejected: `_directionsByLine` is only filled where `directionsAt` is set, and both are cleared together. |

Tested: 858 composeApp and core unit tests, 0 failures; iOS compiles; staging debug builds.

### Last review of PR #111 (after `1252f34`), before `dream.designer` goes on in prod

| # | Finding | Fix |
|---|---|---|
| L1 | Rating ask rarely tried on a cold launch: the board first shows saved times hours old, the check gave up after 4 s, and live times arriving later did not restart it. | `SummaryScreen`: waits up to 60 s for fresh times (`snapshotFlow` over the board state), then the 4 s settle, then asks. |
| L2 | Design yours: removing a row or a space dropped the last spaces in reading order (removing the clock row kept the clock and lost the last station). | `DreamSetupEdits.withCustomRows` edits only the row that changed (count changed, row removed, row added at the end); reading order is the fallback for a setup that is not custom. The editor passes which row it removed (`ShapeEditor.onRows(rows, removedRow)`), since equal rows ([2, 2, 2]) cannot be told apart from the counts; found in the self-review. Test `reshaping changes only the row that changed` (7 cases). |
| L3 | Designer preview padded by the settings phone's own camera notch (grid and One board read the inset directly, so `consumeWindowInsets` did nothing). | `LocalDreamCutout` / `dreamCutout()`; the preview provides zero; `DreamGrid` and `FullscreenBoardLayout` read it. |
| L4 | Grid flickered on start: the clock showed, faded out as boards loaded, then the group faded back in. | `DreamGrid`: not ready while boards are unread and the layout has board spaces. |
| L5 | A running screensaver could swap old and new layouts if the flag changed mid-session. | `DreamHost` latches `dream.designer` when the cached config is adopted, for the session. |
| L6 | A board outdated by the cutoff whose direction TfL withdrew kept its old wrong name, stamped as current. | Backfill clears the words of an outdated board TfL has no answer for; it falls back to the line's own labels. |

Tested: 859 composeApp and core unit tests, 0 failures; iOS compiles; staging debug builds. Not yet checked on the phone.
