/**
 * After `vite build`: one page per National Rail station, the hub and the sitemap.
 *
 *   npm run build      (runs this after vite build)
 *
 * Vite builds the template (src/static/trains/_station/) once, so its CSS and JS
 * get their hashed names; this copies that page for every station in
 * src/data/rail-stations.json, fills in the hub, writes sitemap-trains.xml and
 * removes the template. See docs/WEB_RAIL_STATIONS.md.
 */
import { mkdirSync, readFileSync, rmSync, writeFileSync, existsSync } from 'node:fs';
import { dirname, join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';
import { hubPage, sitemap, stationPage } from './train-pages-lib.mjs';

const root = resolve(dirname(fileURLToPath(import.meta.url)), '..');
const dist = join(root, 'build', 'dist');
const templatePath = join(dist, 'trains', '_station', 'index.html');
const hubPath = join(dist, 'trains', 'index.html');

if (!existsSync(templatePath) || !existsSync(hubPath)) {
    console.error('train-pages: run vite build first (no built template in build/dist/trains/)');
    process.exit(1);
}

const data = JSON.parse(readFileSync(join(root, 'src', 'data', 'rail-stations.json'), 'utf8'));
const template = readFileSync(templatePath, 'utf8');

const started = Date.now();
let bytes = 0;
for (const s of data.stations) {
    const html = stationPage(template, s, data);
    const out = join(dist, 'trains', s.slug, 'index.html');
    mkdirSync(dirname(out), { recursive: true });
    writeFileSync(out, html);
    bytes += html.length;
}
writeFileSync(hubPath, hubPage(readFileSync(hubPath, 'utf8'), data));
writeFileSync(join(dist, 'sitemap-trains.xml'), sitemap(data, data.made));
rmSync(join(dist, 'trains', '_station'), { recursive: true, force: true });

console.log(`train-pages: ${data.stations.length} station pages (${(bytes / 1048576).toFixed(1)} MB), hub and sitemap-trains.xml in ${Date.now() - started} ms`);
