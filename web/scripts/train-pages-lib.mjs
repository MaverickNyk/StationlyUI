/**
 * Builds the /trains/ pages from src/data/rail-stations.json (docs/WEB_RAIL_STATIONS.md).
 *
 * Pure string work, shared by the post-build step (scripts/train-pages.mjs)
 * and the dev server (vite.config.js), so both make the same page.
 */

export const SITE = 'https://stationly.co.uk';

/** The busy stations the hub lists first, by station code. Missing codes are skipped. */
export const POPULAR = [
    'WAT', 'VIC', 'LBG', 'LST', 'KGX', 'STP', 'EUS', 'PAD', 'CHX', 'CST', 'MYB', 'FST',
    'CLJ', 'SRA', 'ECR', 'GTW', 'BHM', 'MAN', 'LDS', 'LIV', 'BRI', 'RDG', 'CBG', 'OXF',
    'BTN', 'YRK', 'NCL', 'SHF', 'NOT', 'CDF', 'EDB', 'GLC',
];

const COUNTRY = { england: 'England', scotland: 'Scotland', wales: 'Wales' };

export function esc(s) {
    return String(s ?? '')
        .replace(/&/g, '&amp;')
        .replace(/</g, '&lt;')
        .replace(/>/g, '&gt;')
        .replace(/"/g, '&quot;')
        .replace(/'/g, '&#39;');
}

/** JSON safe inside a <script> element. */
function jsonForScript(value) {
    return JSON.stringify(value).replace(/</g, '\\u003c').replace(/>/g, '\\u003e').replace(/&/g, '\\u0026');
}

export function stationUrl(slug) {
    return `${SITE}/trains/${slug}/`;
}

/** 340 → "340 m", 1260 → "1.3 km". */
export function distance(m) {
    return m < 1000 ? `${m} m` : `${(m / 1000).toFixed(1)} km`;
}

/** "Bakerloo" → "Bakerloo line"; "DLR" and "Elizabeth line" stay as they are. */
export function lineName(info) {
    const n = String(info?.name ?? '').trim();
    return /\bline$/i.test(n) || /^DLR$/i.test(n) ? n : `${n} line`;
}

/** ["A"] → "A"; ["A", "B", "C"] → "A, B and C". */
export function andList(items) {
    return items.length < 2 ? items.join('') : `${items.slice(0, -1).join(', ')} and ${items[items.length - 1]}`;
}

/** Every value a station page fills in, already escaped for HTML. */
export function stationFields(s, data) {
    const byCrs = data.byCrs ?? (data.byCrs = new Map(data.stations.map((x) => [x.crs, x])));
    const name = s.name;
    const country = COUNTRY[s.country] ?? '';
    const place = [s.locality && s.locality.toLowerCase() !== name.toLowerCase() ? s.locality : null, country].filter(Boolean).join(', ');
    const title = `${name} departures: live train times | Stationly`;
    const description = `Live departures from ${name} (${s.crs}): the next trains, platforms, delays and cancellations from National Rail Enquiries. Free on iPhone and Android with Stationly.`;
    const url = stationUrl(s.slug);

    const near = (s.near ?? []).map(([crs, m]) => ({ st: byCrs.get(crs), m })).filter((x) => x.st);
    const nearHtml = near.length ? `<section class="line-section" aria-labelledby="near-heading">
            <div class="container">
                <div class="line-directory-head">
                    <h2 id="near-heading">Nearest stations</h2>
                </div>
                <ul class="rail-near">
${near.map(({ st, m }) => `                    <li><a href="/trains/${esc(st.slug)}/">${esc(st.name)}<span class="rail-near-dist">${distance(m)}</span></a></li>`).join('\n')}
                </ul>
            </div>
        </section>` : '';

    const tfl = s.tfl ?? [];
    const tflHtml = tfl.length ? `<div class="rail-tfl-block">
                            <h3>Change for TfL</h3>
                            <ul class="rail-tfl">
${tfl.map((t) => {
        const lines = t.lines.map((id) => {
            const info = data.lines?.[id];
            if (!info) return null;
            return info.page ? `<a href="/lines/${esc(info.page)}/">${esc(lineName(info))}</a>` : esc(lineName(info));
        }).filter(Boolean).join(', ');
        return `                                <li><span class="rail-tfl-name">${esc(t.name)} <span class="rail-tfl-walk">${distance(t.m)}</span></span><span class="rail-tfl-lines">${lines}</span></li>`;
    }).join('\n')}
                            </ul>
                        </div>` : '';

    const tflLines = [...new Set(tfl.flatMap((t) => t.lines).map((id) => data.lines?.[id]).filter(Boolean).map(lineName))];
    const tflWords = tflLines.length ? ` Change here for the ${andList(tflLines)}.` : '';
    const lead = `The next trains from ${name}, with platforms, delays and cancellations from National Rail Enquiries. The board updates every minute.${tflWords}`;

    const jsonld = {
        '@context': 'https://schema.org',
        '@graph': [
            {
                '@type': 'BreadcrumbList',
                itemListElement: [
                    { '@type': 'ListItem', position: 1, name: 'Home', item: `${SITE}/` },
                    { '@type': 'ListItem', position: 2, name: 'Train times', item: `${SITE}/trains/` },
                    { '@type': 'ListItem', position: 3, name, item: url },
                ],
            },
            {
                '@type': 'TrainStation',
                name,
                url,
                ...(s.lat !== undefined && s.lon !== undefined ? { geo: { '@type': 'GeoCoordinates', latitude: s.lat, longitude: s.lon } } : {}),
                address: { '@type': 'PostalAddress', ...(s.locality ? { addressLocality: s.locality } : {}), addressCountry: 'GB' },
            },
        ],
    };

    return {
        TITLE: esc(title),
        DESCRIPTION: esc(description),
        SLUG: esc(s.slug),
        URL: esc(url),
        JSONLD: jsonForScript(jsonld),
        CRS: esc(s.crs),
        NAME: esc(name),
        LEAD: esc(lead),
        PLACE: place ? `<div><dt>Area</dt><dd>${esc(place)}</dd></div>` : '',
        TFL: tflHtml,
        NEAR: nearHtml,
    };
}

/** Replace every @@KEY@@; a key the template has but the fields lack is an error, never shipped. */
export function fill(template, fields) {
    const out = template.replace(/@@([A-Z]+)@@/g, (whole, key) => {
        if (!(key in fields)) throw new Error(`No value for ${whole}`);
        return fields[key];
    });
    return out;
}

/** The template's own note to developers is not copied into 2,605 pages. */
const TEMPLATE_NOTE = /[ \t]*<!-- Template:[\s\S]*?-->\n?/;

export function stationPage(template, s, data) {
    return fill(template.replace(TEMPLATE_NOTE, ''), stationFields(s, data));
}

export function hubFields(data) {
    const byCrs = new Map(data.stations.map((x) => [x.crs, x]));
    const popular = POPULAR.map((c) => byCrs.get(c)).filter(Boolean)
        .map((s) => `                    <li><a href="/trains/${esc(s.slug)}/">${esc(s.name)}</a></li>`).join('\n');

    const sorted = [...data.stations].sort((a, b) => a.name.localeCompare(b.name, 'en-GB'));
    const groups = new Map();
    for (const s of sorted) {
        const letter = s.name[0].toUpperCase();
        if (!groups.has(letter)) groups.set(letter, []);
        groups.get(letter).push(s);
    }
    const letters = [...groups.keys()];
    const nav = letters.map((l) => `                    <a href="#letter-${l.toLowerCase()}">${l}</a>`).join('\n');
    const az = letters.map((l) => `                    <section class="rail-az-group" id="letter-${l.toLowerCase()}" aria-label="Stations beginning with ${l}">
                        <h3>${l}</h3>
                        <ul class="rail-az-list">
${groups.get(l).map((s) => `<li><a href="/trains/${esc(s.slug)}/" data-crs="${esc(s.crs)}">${esc(s.name)}</a><span class="rail-az-crs">${esc(s.crs)}</span></li>`).join('\n')}
                        </ul>
                    </section>`).join('\n');

    return { COUNT: String(data.stations.length.toLocaleString('en-GB')), POPULAR: popular, AZNAV: nav, AZ: az };
}

export function hubPage(template, data) {
    return fill(template, hubFields(data));
}

export function sitemap(data, lastmod) {
    const urls = [`${SITE}/trains/`, ...data.stations.map((s) => stationUrl(s.slug))];
    return `<?xml version="1.0" encoding="UTF-8"?>
<urlset xmlns="http://www.sitemaps.org/schemas/sitemap/0.9">
${urls.map((u) => `  <url><loc>${esc(u)}</loc><lastmod>${lastmod}</lastmod></url>`).join('\n')}
</urlset>
`;
}
