# National Rail rules in `core` (shared by every surface)

The rules every National Rail surface uses: the home board, the train sheet,
the Android widget, the screensaver, and (as Swift twins) the iPhone widget.
They are pure (data in, data out, no clock unless passed in), so each rule is a
unit test in `core/src/commonTest/kotlin/rail/`. The words they say are served
(`board.rail.*`, `rail.banner.*`); the strings here are compiled defaults.
Whole picture: stationly-backend `docs/national-rail/HANDOVER.md`; the app
doc: `docs/NATIONAL_RAIL.md`.

## Principles

- **A rail board is an ordinary board.** Same `UserSelection`,
  `PredictionEntity`, sync and stream as TfL; rail rows carry a `RailInfo`.
  Every rail field is additive and null on TfL rows, so TfL code never changes.
- **Say only what is known.** No forecasts (the licence: times as Darwin gives
  them); old statuses lose their live words; "No more trains tonight" only
  when the backend says the board is complete.
- **One rule, every surface.** The widget, screensaver and home board ask the
  same function, so they never disagree. iPhone's Swift twins must change in
  the same commit.

## Files

| File | What it does | Why / decisions |
|---|---|---|
| `../model/RailInfo.kt` | The app's side of the wire contract: a train's company, platform, status, stops, splits | Additive on `PredictionEntity`. Clock strings kept as strings because they're only shown. |
| `../repository/RailStation.kt` | A station as stored, for surfaces that read storage themselves | Raw, because which trains to show depends on the time and the widget and screensaver redraw long after they read. |
| `RailBoard.kt` | The "calling at" filter and the rows to show | Asks each train whether it calls at the chosen station, rather than TfL's "terminuses beyond" trick, because every rail train lists its stops. Departed trains leave; cancellations stay; statuses lapse after the served age (`board.rail.statusMaxAgeMs`). Swift twin: `RailTick`. |
| `RailGrouping.kt` | Splits a board by direction ("To London Marylebone") | Only when the split is clear; never by platform, because platforms are announced late and trains would jump between blocks. Leftovers go last as "Other trains". |
| `RailPages.kt` | Cuts a board into pages for the widget and screensaver | One page per company, busiest first (owner, 2026-12-15), because a one-line row has no room for the company; no "All trains" page there (owner, 2026-12-18). One company: pages by direction where clear. |
| `RailPageOrder.kt` | Keeps each station's page order | Pages turn by position (Android's flipper, iPhone's timeline count), so a re-sorted list would skip or repeat a company mid-turn (code review 2026-12-22). New pages go last. |
| `RailQuiet.kt` | What a near-empty board says: a long wait in words, end of service | At 01:10 "04:52 Brighton, On time" read like a train to run for (owner, 2026-12-17). Never promises a service ("Back in the morning" is wrong on Christmas Eve). Swift twin: `RailQuiet`. |
| `RailNotice.kt` | Which station notices are about trains, and lifting one into an empty board | Only notices that say trains aren't running (not "may be delayed", not lifts), because an empty board reads its text as the reason (UX review, 2026-12-25). |
| `RailOperators.kt` | Company names and colours by code | The code matches, never shows (owner, 2026-12-15). Unknown codes get a neutral entry so a new franchise isn't lost. Logos come from the backend list. |
| `RailPush.kt` | When a push needs the full board fetched | A push fits FCM's 4 KB, so it carries only the next trains and no stops; it refreshes the head of the held board and keeps the rest. |
| `RailBanner.kt` | When the "National Rail is new" banner shows and what it says | All served; shown every visit until `rail.banner.until`; hide lasts `snooze_days`; one look per home visit; a cached "show" can't outlive the end date. Tests: `RailBannerTest`. |
| `RailNearbyPlaces.kt` | "National Rail near you" and "National Rail at Paddington" pairing | Worked out on the phone from the downloaded station list, so location is never sent (a server request log keeps query strings). Station names match on whole words ("Bank" never matches "Banking"). |

Tests: `core/src/commonTest/kotlin/rail/` and `core/src/androidUnitTest/kotlin/rail/RailCoreTest.kt`.
Run with `./gradlew :core:allTests`.
