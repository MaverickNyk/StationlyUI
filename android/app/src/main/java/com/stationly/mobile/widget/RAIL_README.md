# National Rail on the Android widget

Module map and decisions. The detailed rules (every edge case, with dates)
are in this folder's `CLAUDE.md`, section "National Rail". Shared rules:
`core/src/commonMain/kotlin/util/RAIL_README.md`.

## How it fits

A rail station shares the widget's frame (station row, arrows, flipper,
footer) and none of the TfL pipeline: no platform blocks, no countdowns, no
"Good Service". The board arrives like TfL's (FCM push to `Station_<id>` →
SQLite → widget redraw); a push carries only the next trains, so the widget
keeps the rest from the last full board (`core/util/RailPush.kt`).

| File | What it does | Why / decisions |
|---|---|---|
| `WidgetRail.kt` | Reads the station from storage and hands the widget its rows, pages, strip and paused state | All rules come from core (`RailBoard`, `RailGrouping`, `RailPages`, `RailQuiet`) and all words from `RailCopy`, so the widget never disagrees with home or the screensaver. |
| `res/layout/widget_rail_row.xml`, `widget_rail_row_fill.xml` | One-line rail rows (time, destination, platform, status) | One line, because a widget has no room for a company line; the page heading says the company. Reuses the widget's existing row structure (owner: reuse XML layouts). |
| `WidgetRailTest.kt` (`src/test`) | Unit tests | Run with `./gradlew :android:app:testStagingDebugUnitTest`. |

## Decisions (owner unless noted)

- **Pages by default, turning by themselves**: one page per company, busiest
  first, or per direction where one company runs. No "All trains" page
  (2026-12-18). Order kept per station (`RailPageOrder`) so turns never skip.
- **Page dots and the company mark sit in the existing page bar**, never a new
  row (rows are expensive). Platform and "On time" are shown on every row.
- **Empty or short boards keep their shape**, padded with unlit rows; notes
  ("No trains until 05:05", "No more trains tonight") sit among the trains.
- **Waits and "X ago" in hours from an hour up**; lines 30 characters or fewer.
- **The strip** ends with "Powered by National Rail Enquiries" once the board
  has live data (licence), and names its train's destination when pages share
  one strip.
- **Paused** when the master switch is off: unlit rows, the served paused
  words, "Paused" in grey instead of "X ago"; every widget redraws when the
  flag changes.
