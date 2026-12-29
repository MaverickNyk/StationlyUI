import { fetchPublicJson, escapeHtml, formatClockTime, modeIconHtml, lineWebHref, wireBusChecker } from './web-status-api.js';
import { packStatusCards } from './pack-cards.js';

const MODE_ORDER = ['tube', 'elizabeth-line', 'overground', 'dlr', 'tram'];

const MODE_LABELS = {
    tube: 'London Underground',
    'elizabeth-line': 'Elizabeth line',
    overground: 'London Overground',
    dlr: 'DLR',
    tram: 'London Tram',
    bus: 'London Buses',
};

let state = {
    data: null,
    busData: null,
    mode: 'all',
    disruptedOnly: false,
    loading: true,
};

const els = {
    banner: document.getElementById('status-banner'),
    dot: document.getElementById('status-banner-dot'),
    headline: document.getElementById('status-banner-headline'),
    sub: document.getElementById('status-banner-sub'),
    time: document.getElementById('status-updated-time'),
    refresh: document.getElementById('status-refresh-btn'),
    tabs: document.getElementById('status-mode-tabs'),
    disruptedToggle: document.getElementById('status-disrupted-toggle'),
    content: document.getElementById('status-content'),
    busChecker: document.getElementById('bus-route-checker'),
};

function toneClass(tone) {
    if (tone === 'red') return 'red';
    if (tone === 'amber') return 'amber';
    return 'green';
}

function renderCard(line, { grouped = false } = {}) {
    const tone = toneClass(line.tone);
    const href = lineWebHref(line);
    const titleHtml = href && line.mode !== 'bus'
        ? `<a href="${href}" class="status-card-name">${escapeHtml(line.name)}</a>`
        : `<span class="status-card-name">${escapeHtml(line.mode === 'bus' ? `Bus ${line.name}` : line.name)}</span>`;

    const reasonHtml = line.reason
        ? `<p class="status-card-reason">${escapeHtml(line.reason)}</p>`
        : '';

    // Inside a mode group the heading already names the mode, so the card does not repeat it.
    const modeLabel = grouped ? '' : `<span>${escapeHtml(line.modeLabel)}</span>`;
    const footHtml = href
        ? `<div class="status-card-foot">
               ${modeLabel}
               <a href="${href}" class="status-card-link">${line.mode === 'bus' ? 'Bus departures' : 'Departures'}</a>
           </div>`
        : (modeLabel ? `<div class="status-card-foot">${modeLabel}</div>` : '');

    return `
        <article class="status-card" data-tone="${tone}" style="--card-line: ${escapeHtml(line.color || '#DD2C33')};">
            <div class="status-card-top">
                <div class="status-card-id">
                    <span class="status-card-bar" aria-hidden="true"></span>
                    ${grouped ? '' : modeIconHtml(line.mode, 'mode-icon-sm')}
                    ${titleHtml}
                </div>
                <span class="status-pill status-pill-${tone}">
                    <span class="status-pill-dot" aria-hidden="true"></span>
                    ${escapeHtml(line.displayStatus || line.statusSeverityDescription)}
                </span>
            </div>
            ${reasonHtml}
            ${footHtml}
        </article>
    `;
}

function renderBusTab() {
    if (!state.busData && state.busFailed) {
        els.content.innerHTML = `
            <div class="status-empty">
                <h3>Could not load bus route status</h3>
                <p>Try Refresh in a moment, or check a single route with the search below.</p>
            </div>`;
        return;
    }
    if (!state.busData) {
        els.content.innerHTML = `
            <div class="status-grid" aria-busy="true">
                ${Array.from({ length: 6 }).map(() => '<div class="status-skeleton"></div>').join('')}
            </div>`;
        return;
    }

    const routes = state.busData.disrupted || [];
    if (routes.length === 0) {
        els.content.innerHTML = `
            <div class="status-empty">
                <h3>No bus diversions or closures reported</h3>
                <p>Use the bus route checker above to check any specific London bus number.</p>
            </div>`;
        return;
    }

    els.content.innerHTML = `
        <section class="status-group" aria-labelledby="group-bus-disrupted">
            <div class="status-group-head">
                <h2 id="group-bus-disrupted" class="status-group-title" style="display:inline-flex;align-items:center;gap:0.5rem;">
                    ${modeIconHtml('bus', 'mode-icon-sm')}
                    Bus routes with diversions or notices (${routes.length < state.busData.disruptedCount ? `showing ${routes.length} of ${state.busData.disruptedCount}` : state.busData.disruptedCount})
                </h2>
            </div>
            <div class="status-grid">
                ${routes.map((l) => renderCard(l, { grouped: true })).join('')}
            </div>
        </section>
    `;
    packStatusCards(els.content);
}

function renderBanner() {
    if (!state.data || !Array.isArray(state.data.lines)) {
        if (state.loading) return;
        els.banner.setAttribute('data-tone', 'amber');
        els.dot.className = 'status-dot status-dot-amber';
        els.headline.textContent = 'Live status feed unavailable right now';
        els.sub.textContent = 'Could not reach the Stationly status API. Try refreshing in a moment.';
        return;
    }
    const { summary, lines, updatedAt, checkedAt } = state.data;
    const tone = toneClass(summary.overallTone);
    const disruptedAll = lines.filter((l) => l.tone !== 'green');
    els.banner.setAttribute('data-tone', tone);
    els.dot.className = `status-dot status-dot-${tone}`;
    els.headline.textContent = summary.headline;
    els.sub.textContent = summary.disruptedCount === 0
        ? `All ${summary.total} Tube, Elizabeth line, Overground, DLR and Tram lines are running normally.`
        : disruptedAll.map((l) => `${l.name} (${l.displayStatus})`).join(' · ');
    const shownAt = checkedAt || updatedAt;
    els.time.textContent = shownAt ? `Checked ${formatClockTime(shownAt)}` : '';
}

/** How many lines are disrupted, on each mode's filter button. */
function renderTabCounts() {
    if (!state.data || !Array.isArray(state.data.lines)) return;
    els.tabs.querySelectorAll('[data-mode]').forEach((btn) => {
        btn.querySelector('.status-tab-count')?.remove();
        const mode = btn.getAttribute('data-mode');
        const disrupted = state.data.lines.filter((l) => l.mode === mode && l.tone !== 'green');
        const n = disrupted.length;
        const tone = disrupted.some((l) => l.tone === 'red') ? 'red' : 'amber';
        if (n > 0) btn.insertAdjacentHTML('beforeend', `<span class="status-tab-count" data-tone="${tone}">${n}<span class="sr-only"> disrupted</span></span>`);
    });
}

function render() {
    renderBanner();
    renderTabCounts();
    if (state.mode === 'bus') {
        renderBusTab();
        return;
    }

    if (state.loading && !state.data) {
        els.content.innerHTML = `
            <div class="status-grid" aria-busy="true">
                ${Array.from({ length: 12 }).map(() => '<div class="status-skeleton"></div>').join('')}
            </div>`;
        return;
    }

    if (!state.data || !Array.isArray(state.data.lines)) {
        els.content.innerHTML = `
            <div class="status-empty">
                <h3>Could not load live line status</h3>
                <p>Check your connection and click Refresh, or visit <a href="https://tfl.gov.uk/tube-dlr-overground/status/" target="_blank" rel="noopener noreferrer" style="color: var(--amber);">TfL Status Updates</a>.</p>
            </div>`;
        return;
    }

    const { lines } = state.data;

    let filtered = lines;
    if (state.mode !== 'all') {
        filtered = filtered.filter((l) => l.mode === state.mode);
    }
    if (state.disruptedOnly) {
        filtered = filtered.filter((l) => l.tone !== 'green');
    }

    if (filtered.length === 0) {
        els.content.innerHTML = `
            <div class="status-empty">
                <h3>${state.disruptedOnly ? 'No active disruptions for this filter' : 'No lines matched'}</h3>
                <p>${state.disruptedOnly ? 'Every line in this view is currently reporting Good service.' : 'Try selecting another mode above.'}</p>
            </div>`;
        return;
    }

    const sections = [];

    for (const mode of MODE_ORDER) {
        if (state.mode !== 'all' && state.mode !== mode) continue;
        const modeLines = filtered
            .filter((l) => l.mode === mode)
            .sort((a, b) => a.rank - b.rank || a.name.localeCompare(b.name));
        if (modeLines.length === 0) continue;

        const label = MODE_LABELS[mode] || mode;
        sections.push(`
            <section class="status-group" aria-labelledby="group-${escapeHtml(mode)}">
                <div class="status-group-head">
                    <h2 id="group-${escapeHtml(mode)}" class="status-group-title" style="display:inline-flex;align-items:center;gap:0.5rem;">
                        ${modeIconHtml(mode, 'mode-icon-sm')}
                        ${escapeHtml(label)}
                    </h2>
                </div>
                <div class="status-grid">
                    ${modeLines.map((l) => renderCard(l, { grouped: true })).join('')}
                </div>
            </section>
        `);
    }

    els.content.innerHTML = sections.join('');
    packStatusCards(els.content);
}

function showBusCounts(busData) {
    const sub = els.busChecker?.querySelector('.bus-checker-sub');
    if (sub && busData?.totalBusRoutes) {
        sub.textContent = `${busData.totalBusRoutes} routes checked · ${busData.disruptedCount} with diversions or notices`;
    }
}

// The full bus list is ~60 KB, so it loads only when someone opens the Buses tab.
// Everyone else gets the counts endpoint, which is a few hundred bytes.
async function loadBuses() {
    const full = state.mode === 'bus';
    const busData = await fetchPublicJson(full ? '/api/v1/web/bus/status' : '/api/v1/web/bus/status?summary=1');
    if (busData) {
        if (full) state.busData = busData;
        state.busFailed = false;
        showBusCounts(busData);
    } else if (full) {
        state.busFailed = true;
    }
    if (state.mode === 'bus') render();
}

let lastRefreshAt = 0;

async function refresh() {
    lastRefreshAt = Date.now();
    state.loading = true;
    els.refresh.disabled = true;
    render();
    const [data] = await Promise.all([
        fetchPublicJson('/api/v1/web/lines/status'),
        loadBuses(),
    ]);
    if (data) state.data = data;
    state.loading = false;
    els.refresh.disabled = false;
    render();
}

const VALID_MODES = ['all', 'tube', 'elizabeth-line', 'overground', 'dlr', 'tram', 'bus'];

function selectMode(mode, { updateUrl = true } = {}) {
    state.mode = VALID_MODES.includes(mode) ? mode : 'all';
    els.tabs.querySelectorAll('[data-mode]').forEach((el) => {
        el.setAttribute('aria-pressed', el.getAttribute('data-mode') === state.mode ? 'true' : 'false');
    });
    if (updateUrl) {
        // Shareable links like /status/?mode=dlr. The canonical stays /status/.
        const url = new URL(window.location.href);
        if (state.mode === 'all') url.searchParams.delete('mode');
        else url.searchParams.set('mode', state.mode);
        history.replaceState(null, '', url);
    }
}

els.tabs.addEventListener('click', (e) => {
    const btn = e.target.closest('[data-mode]');
    if (!btn) return;
    selectMode(btn.getAttribute('data-mode'));
    if (state.mode === 'bus' && !state.busData) loadBuses();
    render();
});

els.disruptedToggle.addEventListener('click', () => {
    state.disruptedOnly = !state.disruptedOnly;
    els.disruptedToggle.setAttribute('aria-pressed', state.disruptedOnly ? 'true' : 'false');
    render();
});

els.refresh.addEventListener('click', refresh);

wireBusChecker(els.busChecker);
selectMode(new URLSearchParams(window.location.search).get('mode') || 'all', { updateUrl: false });
refresh();

// Poll once a minute while the tab is visible. A tab left in the background
// makes no requests, and catches up as soon as it is looked at again.
const REFRESH_MS = 60_000;
setInterval(() => {
    if (!document.hidden) refresh();
}, REFRESH_MS);
document.addEventListener('visibilitychange', () => {
    if (!document.hidden && Date.now() - lastRefreshAt > REFRESH_MS) refresh();
});
