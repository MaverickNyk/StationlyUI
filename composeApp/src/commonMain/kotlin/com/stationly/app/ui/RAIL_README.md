# National Rail screens in `composeApp/ui`

The shared (Android and iOS) Compose screens for National Rail. The rules
they draw come from `core` (`core/src/commonMain/kotlin/util/RAIL_README.md`);
this file is what each screen does and the design decisions behind it. Every
surface in detail: `docs/NATIONAL_RAIL.md`. Whole picture: stationly-backend
`docs/national-rail/HANDOVER.md`.

## Design decisions that apply everywhere (owner)

- Amber on black like TfL's board; rows like TfL's; no two-letter codes ever.
- The company shows as its one-colour lettering (logo outline) where it reads
  small, else its name; the same style on the board, widget and screensaver.
- Keep "On time" (quiet), "Exp 06:52" bold, "Cancelled" standing out.
- Empty boards keep their fixed rows; waits read in hours from an hour up.
- No coach counts on boards; no "All trains" page on widget or screensaver;
  deep filters only in station settings.
- Next train large by default (`BoardConfig.railLead = true`).
- Page dots only inside an existing row, never a new row; no progress bars.
- Everything behind a backend flag; every word served; both themes checked;
  Reduce Motion respected; no dashes in copy, no gradients.

## Files

| File | What it does | Why / decisions |
|---|---|---|
| `summary/components/RailBoardCard.kt` | The home board (`RailStationBoard`): header, company tabs or auto-switching pages, direction sections, quiet and night lines, the strip, footer; and `TrainDetailSheet`, the train view | One file because the board, its columns and the sheet share measurements. The company sits on the destination's line (owner); the strip credits National Rail Enquiries only once live data is there (licence). At large text sizes the lamps shrink to fit the board's own width (`LEAST_ACROSS`, `LedBoard(fitWidth)`), never at usual sizes (2026-12-26). |
| `summary/components/RailOperatorLogos.kt` | Logos and whether one can be drawn as an outline | Only transparent logos with no white detail can; others show their name. Cached on the device (`platform/RailLogoDisk.kt`) so they're instant and offline. |
| `summary/components/RailText.kt` | Equal-width figures and text measuring | So times line up digit under digit and columns size to their widest word. |
| `summary/components/RailStatusSheet.kt` | What the status card opens for rail-only accounts | Worst station first, with National Rail's words in full; the twin of the TfL line sheet. |
| `summary/components/RailFares.kt` | Peak and off-peak card for rail | No national rule exists, so it says only what's true almost everywhere (weekday mornings to 09:30; evenings 16:00 to 19:00 from London) and links to National Rail. |
| `util/RailCopy.kt` | Every phrase on the board and train sheet | Pure, so each phrase is a unit test; plain English, no dashes. |
| `util/RailNetwork.kt` | The home status card for rail stations | Judged from the trains at your own stations (one in ten late counts), because a company can run well everywhere but here. |
| `selection/RailSelection.kt`, `selection/RailRowMarks.kt` | Picker rules and what a station row shows | Roundels for TfL services at the same place, airport and ferry marks, company logos (owner, 2026-12-25); unreachable destinations greyed with "No direct trains" only when the backend is confident. |
| `station/StationSettingsScreen.kt` | Station settings | The preview shrinks smoothly as you scroll and is whole again at the top, no button (owner); Done pinned; widget row first on Android; "Trains to show" as company chips with logos, offered only where more than one company runs; "Auto switch" between companies instead of "pages". |
| `common/RailBanners.kt` | The "National Rail is new" banner, five quiet looks (tucked default, row, nearby, caption, capsule) and per-board "National Rail at Paddington" cards | Owner chose quiet, Apple-like looks (2026-12-26 final). One look per home visit; a small ✕ on the caption; Reduce Motion fades. Rules in `core/util/RailBanner.kt`. |
| `common/RailNearby.kt` | The phone's copy of the station list for "near you" and pairing | Downloaded once a week (an hour when it has no pairs), measured on the phone, so home never asks for or sends location. Cleared on sign-out. |
| `dream/DreamRail.kt` | The screensaver's rail rows | One line per train in shared columns; platform and status flip over on their own when only they change. |

## Tests

`composeApp/src/commonTest/kotlin/` (`RailUiTest`, `RailNetworkTest`,
`RailFaresTest`, `RailOperatorPlatesTest`, `RailBannerAttributionTest`,
`RailInsightTest`, `DreamRailTest`): `./gradlew :composeApp:testDebugUnitTest`.
iPhone screenshots: `iosApp/StationlyUITests/Diagnostics/RailShotsTests.swift`.
