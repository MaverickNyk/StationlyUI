/**
 * Tests for the /trains/ pages (docs/WEB_RAIL_STATIONS.md).
 *
 *   npm test                 (in web/)
 *
 * The generator and the board's wording, with no browser. If a build is present
 * (build/dist/trains/), its pages are checked too.
 */
import assert from 'node:assert/strict';
import { existsSync, readFileSync, readdirSync } from 'node:fs';
import { dirname, join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';
import { andList, distance, esc, fill, hubPage, lineName, sitemap, stationFields, stationPage } from './train-pages-lib.mjs';
import { clockOf, coachCount, countByCompany, foldPlan, formatWait, inOrderSeen, minutesUntil, quietNote, statusOf, stillToLeave } from '../src/static/js/rail-format.js';

const root = resolve(dirname(fileURLToPath(import.meta.url)), '..');
const data = JSON.parse(readFileSync(join(root, 'src', 'data', 'rail-stations.json'), 'utf8'));
const template = readFileSync(join(root, 'src', 'static', 'trains', '_station', 'index.html'), 'utf8');
const hubTemplate = readFileSync(join(root, 'src', 'static', 'trains', 'index.html'), 'utf8');
const crs = (c) => data.stations.find((s) => s.crs === c);

const tests = [];
const test = (name, fn) => tests.push({ name, fn });

// ─── generator ───────────────────────────────────────────────────────

test('board: passed trains leave once the data is old, as on the apps (PR #126 review)', () => {
    const t = (time, status = 'ON_TIME', expected = null) => ({ time, status, expected });
    const trains = [t('21:05'), t('21:05', 'CANCELLED'), t('21:05', 'DELAYED'), t('21:04', 'DELAYED', '21:12'), t('21:20')];
    const now = 21 * 60 + 7; // 21:07
    assert.equal(stillToLeave(trains, now, 60_000).length, 5, 'fresh data: the feed decides');
    const kept = stillToLeave(trains, now, 10 * 60_000).map((x) => `${x.time}${x.status === 'ON_TIME' ? '' : ' ' + x.status}`);
    assert.deepEqual(kept, ['21:05 CANCELLED', '21:05 DELAYED', '21:04 DELAYED', '21:20'], 'the 21:05 has gone; a cancellation, an untimed delay and a later expected time stay');
    assert.equal(stillToLeave([t('21:06')], now, 10 * 60_000).length, 1, 'one minute gone: inside the grace');
    assert.equal(stillToLeave([t('23:59')], 1, 10 * 60_000).length, 0, 'across midnight');
});

test('board: coach counts, tab counts and the clock take bad data quietly (PR #126 review)', () => {
    assert.equal(coachCount(8), 8);
    for (const bad of [0, -3, 2.5, '8', null, undefined, NaN]) assert.equal(coachCount(bad), 0, String(bad));
    assert.deepEqual({ ...countByCompany([{ operatorCode: 'TL' }, { operatorCode: 'TL' }, { operatorCode: 'SN' }, {}]) }, { TL: 2, SN: 1 });
    // PR #126 re-review: a code that is also an object's own word counts from 0.
    const odd = countByCompany([{ operatorCode: 'toString' }, { operatorCode: 'constructor' }, { operatorCode: 'toString' }]);
    assert.equal(odd.toString, 2);
    assert.equal(odd.constructor, 1);
    for (const bad of [null, undefined, '', 0, 'not a time']) assert.equal(clockOf(bad), '', String(bad));
    assert.equal(clockOf('2026-12-27T21:07:30Z'), '21:07');
    assert.equal(clockOf('2026-07-01T20:07:00Z'), '21:07', 'British Summer Time');
});

test('data: one station per code, unique slugs, every near station exists', () => {
    assert.equal(data.count, data.stations.length);
    assert.ok(data.stations.length > 2500);
    assert.equal(new Set(data.stations.map((s) => s.slug)).size, data.stations.length);
    assert.equal(new Set(data.stations.map((s) => s.crs)).size, data.stations.length);
    const codes = new Set(data.stations.map((s) => s.crs));
    for (const s of data.stations) for (const [c] of s.near) assert.ok(codes.has(c), `${s.crs} near ${c}`);
});

test('words: lists, distances, line names', () => {
    assert.equal(andList(['A']), 'A');
    assert.equal(andList(['A', 'B']), 'A and B');
    assert.equal(andList(['A', 'B', 'C']), 'A, B and C');
    assert.equal(distance(340), '340 m');
    assert.equal(distance(1260), '1.3 km');
    assert.equal(lineName({ name: 'Bakerloo' }), 'Bakerloo line');
    assert.equal(lineName({ name: 'Elizabeth line' }), 'Elizabeth line');
    assert.equal(lineName({ name: 'DLR' }), 'DLR');
    assert.equal(esc('<a href="x">&</a>'), '&lt;a href=&quot;x&quot;&gt;&amp;&lt;/a&gt;');
});

test('page: every placeholder filled, nothing left over, the template note dropped', () => {
    for (const c of ['WAT', 'BIT', 'ZFD', 'STP', 'HHY']) {
        const html = stationPage(template, crs(c), data);
        assert.ok(!/@@[A-Z]+@@/.test(html), `${c}: placeholder left`);
        assert.ok(!html.includes('Template:'), `${c}: template note copied`);
        assert.ok(html.includes(`<link rel="canonical" href="https://stationly.co.uk/trains/${crs(c).slug}/">`));
        assert.ok(html.includes(`data-crs="${c}"`));
        assert.ok(html.includes('Powered by National Rail Enquiries'), `${c}: the NRE credit is on every page`);
    }
});

test('page: a missing value is an error, never an empty gap', () => {
    assert.throws(() => fill('<p>@@NOPE@@</p>', {}), /@@NOPE@@/);
});

test('page: Waterloo names its Tube lines and neighbours, with links', () => {
    const f = stationFields(crs('WAT'), data);
    assert.equal(f.TITLE, 'London Waterloo departures: live train times | Stationly');
    assert.ok(f.LEAD.includes('Change here for the Bakerloo line, Jubilee line, Northern line and Waterloo &amp; City line.'));
    assert.ok(f.TFL.includes('<a href="/lines/bakerloo-line/">Bakerloo line</a>'));
    assert.ok(f.NEAR.includes('<a href="/trains/london-waterloo-east/">London Waterloo East'));
    const ld = JSON.parse(f.JSONLD);
    assert.equal(ld['@graph'][1]['@type'], 'TrainStation');
    assert.equal(ld['@graph'][1].name, 'London Waterloo');
    assert.ok(ld['@graph'][1].geo.latitude > 51);
});

test('page: a station with no TfL nearby has no TfL block or sentence', () => {
    const f = stationFields(crs('BIT'), data);
    assert.equal(f.TFL, '');
    assert.ok(!f.LEAD.includes('Change here'));
    assert.ok(f.PLACE.includes('Bicester, England'));
});

test('page: names with "&" and apostrophes are escaped once', () => {
    const f = stationFields(crs('HHY'), data);
    assert.equal(f.NAME, 'Highbury &amp; Islington');
    assert.ok(!f.NAME.includes('&amp;amp;'));
    assert.ok(!JSON.stringify(f.JSONLD).includes('<'), 'JSON-LD cannot close its script element');
});

test('hub: the count, busy stations and every station once', () => {
    const html = hubPage(hubTemplate, data);
    assert.ok(!/@@[A-Z]+@@/.test(html));
    assert.ok(html.includes(`all ${data.stations.length.toLocaleString('en-GB')} National Rail stations`));
    assert.ok(html.includes('<a href="/trains/london-waterloo/">London Waterloo</a>'));
    const links = html.match(/href="\/trains\/[a-z0-9-]+\/" data-crs="/g) ?? [];
    assert.equal(links.length, data.stations.length);
});

test('sitemap: the hub and every station, valid URLs', () => {
    const xml = sitemap(data, '2026-12-19');
    const locs = xml.match(/<loc>[^<]+<\/loc>/g) ?? [];
    assert.equal(locs.length, data.stations.length + 1);
    assert.ok(locs.every((l) => /^<loc>https:\/\/stationly\.co\.uk\/trains\/([a-z0-9-]+\/)?<\/loc>$/.test(l)));
});

// ─── the board's wording ─────────────────────────────────────────────

test('board: last column as a station screen writes it', () => {
    assert.deepEqual(statusOf({ status: 'ON_TIME' }), { text: 'On time', news: false });
    assert.deepEqual(statusOf({ status: 'EXPECTED', expected: '20:31' }), { text: 'Exp 20:31', news: true });
    assert.deepEqual(statusOf({ status: 'DELAYED' }), { text: 'Delayed', news: true });
    assert.deepEqual(statusOf({ status: 'CANCELLED' }), { text: 'Cancelled', news: true });
    assert.deepEqual(statusOf({ status: 'NO_REPORT' }), { text: '', news: false });
});

test('board: minutes across midnight, and long waits in hours', () => {
    assert.equal(minutesUntil('00:10', 23 * 60 + 50), 20);
    assert.equal(minutesUntil('23:50', 10), -20);
    assert.equal(minutesUntil('20:31', 20 * 60 + 15), 16);
    assert.equal(minutesUntil('soon', 0), null);
    assert.equal(formatWait(59), '59 min');
    assert.equal(formatWait(60), '1h');
    assert.equal(formatWait(160), '2h 40m');
});

test('board: a quiet board says so in words, never a bare time', () => {
    const now = 1 * 60 + 25; // 01:25
    const first = { time: '05:05', status: 'ON_TIME' };
    assert.equal(quietNote({ departures: [first] }, [first], now), 'No trains until 05:05 <span>· 3h 40m away</span>');
    assert.equal(quietNote({ departures: [{ time: '01:40' }] }, [{ time: '01:40' }], now), '');
    const nowMs = Date.parse('2026-12-19T01:25:00Z');
    assert.equal(quietNote({ departures: [], coversUntil: '2026-12-19T05:25:00Z' }, [], now, nowMs), 'No trains in the next 4 hours.');
    assert.equal(quietNote({ departures: [], coversUntil: '2026-12-19T02:10:00Z' }, [], now, nowMs), 'No trains in the next hour.');
    assert.equal(quietNote({ departures: [] }, [], now), 'No trains listed right now.');
    assert.equal(quietNote({ departures: [first] }, [], now), 'No trains for this company on the board right now.');
});

test('board: tabs keep the order they were first shown in', () => {
    const now = [{ code: 'XR' }, { code: 'TL' }, { code: 'GN' }];
    assert.deepEqual(inOrderSeen(now, ['TL', 'XR']).map((c) => c.code), ['TL', 'XR', 'GN']);
    assert.deepEqual(inOrderSeen(now, []).map((c) => c.code), ['XR', 'TL', 'GN']);
});

test('board: a long route folds its middle, never the ends, the next stop or a dropped one', () => {
    assert.deepEqual(foldPlan(7), [0, 1, 2, 3, 4, 5, 6].map((index) => ({ index })));
    assert.deepEqual(foldPlan(12, (i) => i === 6), [
        { index: 0 }, { index: 1 }, { first: 2, count: 4 }, { index: 6 }, { first: 7, count: 4 }, { index: 11 },
    ]);
    // A lone hidden stop shows: "1 more stops" saves nothing.
    assert.ok(foldPlan(8, (i) => i === 3 || i === 5).every((p) => p.index !== undefined));
    // The same rule as the app's RouteFold (composeApp RailUiTest).
    const covered = foldPlan(20).reduce((n, p) => n + (p.count ?? 1), 0);
    assert.equal(covered, 20);
});

// ─── the build, when there is one ────────────────────────────────────

test('build: a page per station, none with a placeholder, the template removed', () => {
    const dir = join(root, 'build', 'dist', 'trains');
    if (!existsSync(dir)) return console.log('       (no build: skipped)');
    const pages = readdirSync(dir, { withFileTypes: true }).filter((d) => d.isDirectory()).map((d) => d.name);
    assert.ok(!pages.includes('_station'), 'template left in the build');
    assert.equal(pages.length, data.stations.length);
    for (const s of [crs('WAT'), crs('BIT'), data.stations[0], data.stations.at(-1)]) {
        const html = readFileSync(join(dir, s.slug, 'index.html'), 'utf8');
        assert.ok(!/@@[A-Z]+@@/.test(html), `${s.slug}: placeholder`);
        assert.ok(/<script type="module" crossorigin src="\/js\/[^"]+\.js"><\/script>/.test(html), `${s.slug}: board script`);
        assert.ok(/<link rel="stylesheet" href="\/assets\/style-[^"]+\.css">/.test(html), `${s.slug}: styles`);
    }
    assert.ok(existsSync(join(root, 'build', 'dist', 'sitemap-trains.xml')));
});

let failed = 0;
for (const t of tests) {
    try { await t.fn(); console.log(`  ok  ${t.name}`); }
    catch (e) { failed++; console.log(`  FAIL ${t.name}\n       ${e?.message ?? e}`); }
}
console.log(`${tests.length - failed} passed, ${failed} failed`);
process.exit(failed ? 1 : 0);
