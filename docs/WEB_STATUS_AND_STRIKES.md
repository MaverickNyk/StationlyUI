# Website: live status and strike pages

Record of the SEO pages added to stationly.co.uk in December 2026. Written
2026-12-09. The API behind them is documented in
`stationly-backend/docs/WEB_STATUS_API.md`.

## The goal

Get people searching for London travel information onto the site, give them a
useful answer straight away, then ask them to install the app. Target searches:

| Search | Page |
|---|---|
| tube status, tfl status today, district line status | `/status/`, `/lines/<line>/` |
| is there a tube strike today, tube strike dates | `/strikes/`, `/strikes/dates/` |
| how to get around during a tube strike | `/strikes/alternatives/`, `/strikes/travel-advice/` |
| is the 214 bus running | `/status/?bus=214`, `/lines/london-buses/` |

Every page ends with the App Store and Google Play badges. On Android, Play is
shown first.

## Pages and files

| Path | HTML | Script |
|---|---|---|
| `/status/` | `web/src/static/status/index.html` | `js/status.js` |
| `/strikes/` | `strikes/index.html` | `js/strikes.js` |
| `/strikes/dates/`, `/alternatives/`, `/travel-advice/` | `strikes/<name>/index.html` | `js/strikes.js` (filtered by `data-section-filter`) |
| `/lines/<line>/` (14 pages) | `lines/<slug>/index.html` | `js/line-status-badge.js` |

Shared code is in `js/web-status-api.js`: the API base per host, fetch with a
timeout, HTML escaping, mode icons and the bus route checker. The styles are
`css/status.css` and `css/lines.css`. The mode icons are in `public/assets/modes/`.
They must stay in `public/`: the scripts build `/assets/modes/tube.png` as a plain
string, which Vite does not rewrite. When the icons were under `assets/`, the
build only produced hashed copies, and every icon drawn by script was broken in
production.

All pages are Vite inputs in `web/vite.config.js`. A new page must be added there,
or it is missing from the build.

## How a page loads

1. **Static HTML first.** Every page ships real text in its HTML: headings, what
   each line or mode is, FAQs, and on the strike pages the strike dates as they
   were when the page was written. This is what search engines index for sure,
   and what people see if the API is down.
2. **Then live data.** The script fetches the API and replaces the placeholders.
   If a fetch fails, the static text stays and the banner says the feed is
   unavailable, with a link to TfL.

The API host is picked by page host: stationly.co.uk uses
`https://api.stationly.co.uk`, localhost goes through the Vite proxy (staging by
default, or `VITE_API_TARGET`), and anything else uses staging.

## Status page details

- The order is: lines first, then the bus checker. People searching "tube status"
  want the lines.
- Mode tabs. `?mode=dlr` opens a tab directly and the URL follows the tab, so
  links can be shared. The canonical URL stays `/status/`.
- `?bus=214` or `?route=214` runs the bus checker on load.
- It polls once a minute while the tab is visible. A background tab does nothing
  and refreshes when it comes back into view.
- Bus counts come from `?summary=1`, a few hundred bytes. The full disrupted bus
  list (about 60 KB) loads only when the Buses tab is opened.
- Inside a mode group, cards do not repeat the mode name or icon. The colour bar
  shows the line.

## Strikes page details

The banner answers the question directly, using the parsed `windows` from the API:

- During a strike: "Tube strike on now" and when it ends (red).
- Otherwise: "No Tube strike today. The next one starts in N days", with the
  London start and end times. It is amber when the strike is 2 days away or
  closer, green otherwise.
- No dates listed: "No Tube strikes announced".
- If `windows` is missing (an older API, or TfL changed its wording), it falls
  back to the live disruption headline.

Below the banner, every line disrupted right now is shown under "Disrupted now",
strike related or not. On 2026-12-09 we tried showing only strike related lines
and decided against it: visitors on a strikes page still want to know what is
running, and an empty section on a normal day helps nobody.

Then come a summary for each mode, the bus checker, and TfL's own text, linked to
its source with the "last updated" time.

## SEO checklist (what is in place)

- A unique `<title>`, meta description and canonical on every page. Open Graph
  and Twitter tags. `lang="en-GB"`.
- JSON-LD on each page: a BreadcrumbList and a FAQPage. Keep the FAQ answers
  true. Google penalises FAQ markup that the visible page does not back up.
- All pages are in `public/sitemap.xml`. robots.txt points to the sitemap.
- Pages link to each other: nav, strike sub-nav, line grid, and line pages back
  to status.
- No `Event` markup for strike dates. Strikes are not events people attend,
  and misusing the markup risks a manual action.

## Copy rules for these pages

- Plain, specific sentences. Say what is running, not "seamless real-time insights".
- No en or em dashes in our own copy: write "12:00 to 11:59". Text quoted from
  TfL is shown as TfL wrote it.
- Do not say a mode is "running normally" unless the data says so. The bus card
  shows a count, not a verdict.
- No "donate" or "buy me a coffee". The support link is "Support Stationly".

## Failure states (every live panel has one)

- Status page: the banner says the feed is unavailable and links to TfL. The Buses
  tab says it could not load, instead of showing loading placeholders forever.
- Line pages: the pill starts neutral ("Live status", never a green guess). If the
  API fails, it reads "Unavailable" with a link to TfL.
- Strikes pages: the strike dates written into the HTML stay in place.
- Bus checker: only the latest search may write results, so two quick taps cannot
  show route 214 under "38".

## Maintenance

- **When TfL changes the strike dates,** the live parts update within an hour on
  their own. The dates written into `strikes/index.html` and
  `strikes/dates/index.html` (with the line "As listed by TfL on 9 December 2026")
  do not, and that is what search engines index for sure. Update those lists, the
  as-of date and the sitemap `lastmod`, and redeploy.
- **If the banner stops saying "next strike",** TfL's wording has changed. Check
  `curl -s https://api.stationly.co.uk/api/v1/web/strikes | jq '.windows|length'`.
  If it is 0 while dates are listed, update `parseStrikeWindow` and its tests.
- **Line colours** come from the API (`LinePaletteService.darkHex`). The static
  line grid uses the same values, written into the HTML.

- **"London right now" on the home page**: names and links are in `index.html`,
  `js/home-status.js` adds the status. Overground is one row for its six lines.
- **Night Tube page**: the banner answers "is it running tonight?" from the date
  (`js/night-tube.js`, tests in `scripts/test-night-tube.mjs`). Christmas and New
  Year exceptions are a list in that file: check them against TfL each December.
- **Line page titles** lead with "status today", the words people search for. The
  live panel is headed "Is the ... line running?" and answers it.
- **Support and share card** (`.keep-free-page`): one per page, in the HTML. The
  share button is `js/share.js`: any `<button data-share hidden>` works, and it
  shares the page's canonical link.

## Owner steps before or at launch

0. See "Going to production" below for the full order. In short:
1. **Website nginx redirects.** `vite.config.js` sends `/tube-strikes`,
   `/tfl-strikes`, `/strike-dates`, `/disruptions` and `/closures` to the right
   pages, but only in dev. The production website server block is not in any
   repo. Add the same 301s there, for example:
   ```nginx
   location ~ ^/(tube-strikes|tfl-strikes)/?$ { return 301 /strikes/; }
   location ~ ^/strike-dates/?$             { return 301 /strikes/dates/; }
   location ~ ^/(disruptions|closures)/?$   { return 301 /status/; }
   ```
2. **Deploy the backend first.** Production returns 401 on `/api/v1/web/*` today,
   because the routes are not live there. If the website goes out first, every
   live panel shows "unavailable".
3. **Cloudflare Cache Rule** for `api.stationly.co.uk/api/v1/web/*` (see the API
   doc). It is optional, but it is what keeps a traffic spike off the server.
4. **Search Console:** submit the sitemap again, and request indexing for
   `/status/` and `/strikes/`.

## Staging

The marketing site is served at https://staging.stationly.co.uk (password
protected) from `/var/www/stationly-web` on the staging server. That folder also
holds `wasmJs/` and an old `css/` that are not part of this build, so deploy
without `--delete`:

```bash
cd web && npx vite build
K=~/workspace/Projects/Stationly/Env/Staging/ssh/staging_main_key
COPYFILE_DISABLE=1 rsync -az --delete -e "ssh -i $K" build/dist/ ubuntu@79.72.94.209:/tmp/stationly-web-upload/
ssh -i $K ubuntu@79.72.94.209 'sudo rsync -a /tmp/stationly-web-upload/ /var/www/stationly-web/ && sudo chown -R www-data:www-data /var/www/stationly-web && rm -rf /tmp/stationly-web-upload'
```

nginx sends images, JS and CSS with `Cache-Control: public, immutable` for a year.
That is fine for Vite's hashed files. The mode icons in `public/assets/modes/` are
not hashed, so if an icon is ever changed, give it a new file name, or browsers
keep the old one.

## Going to production

The order matters: backend, then nginx, then the website. The website needs the
backend's `/api/v1/web/*` routes, which production does not have yet (it
returns 401 on them).

### 1. Commit both repos on dev_ branches

- `stationly-backend`: branch `dev_web_status` from `main`. Files: the web
  controller, the strikes service, the rate limiter, `server.ts`, the line
  palette and severity services, `src/tests/webStatus.test.ts`, `package.json`
  (test script) and `docs/WEB_STATUS_API.md`.
- `StationlyUI`: branch `dev_web_status` from `master`. Files: everything under
  `web/` and this doc.
- Run `npm test` in the backend and `npx vite build` in `web/` before pushing.

### 2. Backend to production

The chain is `dev_web_status` → `main` → `release_staging` → `release_prod`.
`auto-pr.yml` opens each promotion PR, and a push to `release_prod` runs
`deploy-prod.yml`. Merge each PR yourself.

Check it after the deploy:

```bash
B=https://api.stationly.co.uk/api/v1/web
curl -s -o /dev/null -w "%{http_code}\n" $B/lines/status          # 200
curl -s $B/strikes | jq '.windows | length'                       # same count as TfL lists
curl -s "$B/bus/status?summary=1"                                  # totalBusRoutes > 600
curl -sI $B/lines/status | grep -i -E "cache-control|ratelimit-limit"  # s-maxage, 1500
```

### 3. Production nginx for stationly.co.uk (server, by hand)

**Done 2026-12-09.** `/etc/nginx/sites-enabled/stationly.co.uk` now has
`try_files $uri $uri/ =404`, `error_page 404 /404.html` and the five short-link
301s. Checked: unknown URLs return 404 with the site's 404 page, the short links
redirect, and all 27 sitemap URLs return 200.

The website's server block is not in any repo (see `Env/Prod/SERVER.md`). Two
changes, made in one edit:

a. **Real 404s.** Today `try_files $uri $uri/ /index.html` answers every unknown
   URL with the home page and status 200. Search engines count that as soft 404s
   and duplicate content. This is a static multi-page site, not a single-page
   app, so it does not need that fallback:

   ```nginx
   location / {
       try_files $uri $uri/ =404;
       error_page 404 /404.html;
       add_header Cache-Control "no-store" always;
       # keep the existing security headers here
   }
   ```

b. **The short links** (inside the same server block, above `location /`):

   ```nginx
   location ~ ^/(tube-strikes|tfl-strikes)/?$ { return 301 /strikes/; }
   location ~ ^/strike-dates/?$             { return 301 /strikes/dates/; }
   location ~ ^/(disruptions|closures)/?$   { return 301 /status/; }
   ```

Then `sudo nginx -t && sudo systemctl reload nginx`, and check:

```bash
curl -s -o /dev/null -w "%{http_code}\n" https://stationly.co.uk/no-such-page   # 404
curl -sI https://stationly.co.uk/tube-strikes | grep -i location                # /strikes/
```

Make this change before or with the website deploy. Old links to pages that no
longer exist will start returning 404, which is correct.

### 4. Website to production

Same chain in StationlyUI: `dev_web_status` → `master` → `release_staging` →
`release_prod`. The deploy workflow builds `web/` and rsyncs it with `--delete`.

Check it:

- Open `/status/`, `/strikes/`, `/strikes/dates/` and `/lines/district-line/`.
  Every panel fills in and every icon shows.
- `curl -s https://stationly.co.uk/strikes/dates/ | grep -c "11:59"` is more
  than 0, so the dates are in the HTML.
- `curl -s https://stationly.co.uk/sitemap.xml | grep -c "<loc>"` lists every page.

### 5. Cloudflare Cache Rule for the API

**Done 2026-12-09.** The rule is named "Cache public web status API". Checked:
`lines/status`, `bus/status`, `strikes` and route lookups return HIT on repeat
requests, while app routes (`/api/v1/modes`) and `/api/v1/webhooks/stripe` stay
DYNAMIC (never cached).

In Cloudflare, under Caching, then Cache Rules, add a rule:

- If: hostname equals `api.stationly.co.uk` AND URI path starts with `/api/v1/web/`
- Then: eligible for cache. Edge TTL: use the cache-control header from the origin.
  Browser TTL: respect origin.
- Cache key: keep the query string. `?route=`, `?summary=` and `?mode=` are
  different answers.

Check with `curl -sI https://api.stationly.co.uk/api/v1/web/lines/status | grep
cf-cache-status` twice: the first shows MISS, the second HIT.

### 6. Search engines

**Done 2026-12-09:** indexing requested in Google Search Console. The prod nginx
backup was deleted the same day.

1. **Google Search Console** (search.google.com/search-console):
   - If the site is not a property yet, add `stationly.co.uk` as a Domain
     property and verify it with the DNS TXT record in Cloudflare.
   - Under Sitemaps, submit `https://stationly.co.uk/sitemap.xml`.
   - Under URL Inspection, request indexing for `/status/`, `/strikes/`,
     `/strikes/dates/` and `/lines/`. The line pages get found through the sitemap.
   - Use "Test live URL", then "View tested page", on `/strikes/dates/` to see
     what Google renders. The strike dates and the live banner should both show.
2. **Bing Webmaster Tools** (bing.com/webmasters): import from Search Console,
   which is one click. That also covers DuckDuckGo and Yahoo.
3. **Rich results:** run `/status/` and `/strikes/` through
   search.google.com/test/rich-results. Expect Breadcrumb and FAQ to show as valid.
   Google shows FAQ snippets mostly for government and health sites now, so the
   breadcrumb is the part that matters.
4. **Give it time.** New pages usually appear in 2 to 14 days. Watch Search
   Console, under Performance, for searches like "tube strike" and "tube status".
   Strike weeks are when traffic arrives, so the deploy should go out well
   before 17 December.

### 7. After launch

- Every time TfL changes the strike dates, update the dates written into the
  strike pages (see Maintenance).
- If Search Console shows "Crawled, currently not indexed" for a line page, give
  that page more written content. Thin pages are the usual cause.

## Ads (planned, not enabled)

Decided 2026-12-09: no ads yet. If they are turned on later:

- **Where:** only `/status/`, `/strikes/*` and `/lines/*`. These are the pages
  people come back to. Never the home page, which is where the app install pitch lives.
- **Code:** Google AdSense, publisher `ca-pub-7359568730329900`. Add this to the
  `<head>` of those pages only, not to a shared template:
  ```html
  <script async src="https://pagead2.googlesyndication.com/pagead/js/adsbygoogle.js?client=ca-pub-7359568730329900" crossorigin="anonymous"></script>
  ```
  Also add `public/ads.txt` containing
  `google.com, pub-7359568730329900, DIRECT, f08c47fec0942fa0`.
- **Consent first:** in the UK, personalised ads need consent through a
  Google-certified consent tool (CMP), such as Google's own "Privacy & messaging"
  in AdSense. The current cookie banner covers analytics only, so it is not
  enough. Update the privacy policy at the same time.
- **Placement:** one unit below the live content, never between the banner and
  the line cards, and none inside the status grid. Reserve the unit's height in
  CSS so the page does not jump when the ad loads (layout shift hurts rankings).
- **Watch:** Search Console Core Web Vitals, and app install clicks. If installs
  drop, the ads cost more than they earn.

## Known, not fixed

- `cssCodeSplit: false` in `vite.config.js` (an older choice) merges `status.css`
  and `lines.css` into the one stylesheet every page loads, including the home
  page. It is about 1,400 extra lines of CSS. Turn on code splitting if page speed
  scores need it.

## How it was checked (2026-12-09)

- Backend: `npx tsc --noEmit` passes, and `src/tests/webStatus.test.ts` has 8 tests,
  all passing.
- Website: `npx vite build` passes. Pages were viewed in headless Chrome against
  the staging API, at 1366px and 500px wide.
- Not yet seen: the new strike banner against real data. Staging does not have
  the `windows` field until this backend change is deployed there.
