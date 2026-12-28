# Website: live train times for every National Rail station

A page per National Rail station on stationly.co.uk, with a live departure board.
Built 2026-12-19 on `dev_national_rail_integration` as Phase 6 of
`stationly-backend/docs/national-rail/PROJECT_PLAN.md`. The API behind it is in
`stationly-backend/docs/WEB_STATUS_API.md` ("rail/:crs").

## What is there

| Path | What |
|---|---|
| `/trains/` | Search, busy stations, and all 2,605 stations A to Z |
| `/trains/<slug>/` | One station: live board, station code and area, TfL lines a short walk away, the six nearest stations |
| `/sitemap-trains.xml` | The hub and every station page; listed in `robots.txt` |

The slug comes from the station's short name: `london-waterloo`,
`highbury-and-islington`, `newport-s-wales`. No two stations share one (tested).

**Why `/trains/` and not `/stations/`:** `master` already has TfL station pages
at `/stations/<name>/` (13 London hubs, commit 7b813c0, not on this branch). The
rail pages stay out of that path so the two never collide. Linking the two (for
example `/stations/waterloo/` to `/trains/london-waterloo/`) is a later step,
once both are on one branch.

## How a page is made

1. **Station facts** are a snapshot, `web/src/data/rail-stations.json`, checked in.
   It is written by the backend, because the station list and the TfL data live
   there:
   ```bash
   cd stationly-backend && npx ts-node src/scripts/exportWebRailStations.ts
   ```
   It reads `src/data/nationalRail/stations.json` and the local SQLite replica
   (TfL stations and lines), and writes straight into this repo. Run it again
   when the station list changes. About 590 KB, one station per line.
2. **The template**, `web/src/static/trains/_station/index.html`, is a normal
   Vite page with `@@KEY@@` placeholders. Vite builds it once, so its CSS and JS
   get hashed names.
3. **After the build**, `web/scripts/train-pages.mjs` copies the built template
   for every station, fills it (`scripts/train-pages-lib.mjs`), fills the hub,
   writes the sitemap and deletes the template. `npm run build` does both steps;
   the prod workflow already runs `npm run build`, so it needs no change.
   2,605 pages, about 42 MB, in under a second.
4. **In the browser**, `js/rail-board.js` fetches
   `/api/v1/web/rail/<CRS>` and draws the board. It polls once a minute while
   the tab is visible, and refetches when the tab comes back.

`npm run dev` serves `/trains/` and `/trains/<slug>/` from the same template and
data (a small plugin in `vite.config.js`), so they can be worked on live.

## The board

It is the app's rail board on a page (owner's rules in memory
`feedback_rail_board_design`): amber on black, one row per train, the company
under the destination, company tabs at busy stations, "On time" quiet and news
(Exp, Delayed, Cancelled) bright, cancellations struck through. A train opens to
show its stops, the reason for a delay, and its coaches.

- **Station notices**: the first in full, the rest behind "N more notices".
- **Quiet boards** say it in words, never a bare time: "No trains until 05:05 ·
  3h 40m away", "No trains in the next 4 hours" (from `coversUntil`).
- **Paused**: when the board is more than 5 minutes old the API drops the live
  words and the page says "Live times paused · last updated 20:14".
- **Failure**: unlit rows keep the board's shape, and it says live times are not
  available, with a link to National Rail Enquiries. The page's own text (name,
  code, nearby stations) is always there, with or without JavaScript.
- "In N min" is the only thing worked out in the browser, from Darwin's time and
  the visitor's clock. It shows only while the train is ahead.

## The licence

From NRE's Terms v3.0 and Developer Guidelines v06.01 (read 2026-12-19 at
nationalrail.co.uk/developers):

- **Credit:** where the feed is the main thing on the page, "Powered by National
  Rail Enquiries" goes directly alongside, above or under it, with a link to
  the NRE website. It sits in the board's footer, and in the site footer.
- **The logo:** the guidelines ask for the "Powered by National Rail Enquiries"
  logo too. It comes in NRE's brand pack, whose use is subject to their
  permission, so the pages use the words until the owner has it. Swap it into
  `.rail-credit` in the template.
- **Content:** times, platforms and notices are shown as Darwin gives them. We
  change their layout, never what they say. Company names use the apps' served
  names (GET /rail/operators), which is formatting.
- **Endorsement:** nothing on the pages may suggest NRE endorses Stationly or
  that the pages are official.
- **Cost:** see WEB_STATUS_API.md. Page views never cost a Darwin call each.

## Copy rules

Same as the other website pages (WEB_STATUS_AND_STRIKES.md): plain sentences, no
en or em dashes, no "donate". Station pages tell visitors to add the station in
the app, so **they go to production with, or after, the rail-aware app release**,
never before.

## Tests

```bash
cd web && npm run build && npm test
```

`scripts/test-train-pages.mjs`: the data (unique slugs and codes), every
placeholder filled on sample pages, escaping (`Highbury & Islington`), the hub
lists every station once, the sitemap, the board's wording (status column,
minutes across midnight, waits in hours, quiet boards, tab order), and, when
there is a build, a page per station with its script and styles. The backend side
is `src/tests/webRail.test.ts`.

## Staging

The staging site carries `master`'s newer pages, so a full deploy of this branch
would put older copies of shared pages over them. Only the new files went up
(2026-12-19, after a backup to `/tmp/stationly-web-backup-<ts>.tgz` on the host):

```bash
cd web && npm run build && npm test
K=~/workspace/Projects/Stationly/Env/Staging/ssh/staging_main_key
COPYFILE_DISABLE=1 rsync -az -e "ssh -i $K" build/dist/trains build/dist/sitemap-trains.xml build/dist/assets build/dist/js ubuntu@79.72.94.209:/tmp/stationly-web-trains/
ssh -i $K ubuntu@79.72.94.209 'cd /tmp/stationly-web-trains && sudo rsync -a trains sitemap-trains.xml /var/www/stationly-web/ \
  && sudo rsync -a --ignore-existing assets/ /var/www/stationly-web/assets/ \
  && sudo rsync -a --ignore-existing js/ /var/www/stationly-web/js/ \
  && sudo chown -R www-data:www-data /var/www/stationly-web && rm -rf /tmp/stationly-web-trains'
```

Hashed CSS and JS get new names on any change, so `--ignore-existing` never
leaves a page with old code, and the other pages keep the files they use. The
staging site asks for its password: https://staging.stationly.co.uk/trains/.
The backend on staging runs with `FLAG_NATIONAL_RAIL_WEB=true`.

## Owner steps before production

1. Ship the rail-aware app first (or together): the pages invite people to add
   the station in the app.
2. Turn on `nationalRail.web` for production (PUT /admin/flags).
3. The Cloudflare cache rule for `api.stationly.co.uk/api/v1/web/*`
   (WEB_STATUS_API.md) also covers this endpoint.
4. Ask NRE for the "Powered by National Rail Enquiries" logo files, or confirm
   the words are enough.
5. Link `/trains/` from the site: top menu, footer or home page. The pages only
   link out to each other and to `/lines/` for now, so the sitemap is their only
   way in.
6. Search Console: submit `sitemap-trains.xml`.
