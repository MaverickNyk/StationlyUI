import { fetchPublicJson, escapeHtml, formatClockTime, wireBusChecker } from './web-status-api.js';

const SLUG_TO_LINE_IDS = {
    'bakerloo-line': ['bakerloo'],
    'central-line': ['central'],
    'circle-line': ['circle'],
    'district-line': ['district'],
    'hammersmith-and-city-line': ['hammersmith-city'],
    'jubilee-line': ['jubilee'],
    'metropolitan-line': ['metropolitan'],
    'northern-line': ['northern'],
    'piccadilly-line': ['piccadilly'],
    'victoria-line': ['victoria'],
    'waterloo-and-city-line': ['waterloo-city'],
    'elizabeth-line': ['elizabeth'],
    'dlr': ['dlr'],
    'london-overground': ['lioness', 'mildmay', 'windrush', 'weaver', 'suffragette', 'liberty'],
    'london-trams': ['tram'],
};

const TONE_PRIORITY = { red: 2, amber: 1, green: 0 };

function worstMatch(lines, ids) {
    const matches = lines.filter((l) => ids.includes(l.id));
    if (matches.length === 0) return null;
    return matches.sort((a, b) => TONE_PRIORITY[b.tone] - TONE_PRIORITY[a.tone] || a.rank - b.rank)[0];
}

function updateHeroStatusPanel(main, lines, updatedAt) {
    const slug = main.getAttribute('data-line-slug');
    const panel = main.querySelector('.line-status-panel');
    if (!panel) return;

    if (slug === 'london-buses') {
        const checker = document.getElementById('bus-route-checker');
        wireBusChecker(checker);
        fetchPublicJson('/api/v1/web/bus/status?summary=1').then((busData) => {
            if (!busData) return;
            const sub = checker?.querySelector('.bus-checker-sub');
            if (sub && busData.totalBusRoutes) {
                sub.textContent = `${busData.totalBusRoutes} routes checked · ${busData.disruptedCount} with diversions or notices`;
            }
        });
        return;
    }

    const ids = SLUG_TO_LINE_IDS[slug];
    if (!ids) return;
    const matches = lines.filter((l) => ids.includes(l.id));
    if (matches.length === 0) return;

    const worst = worstMatch(lines, ids);
    const pill = panel.querySelector('.status-pill');
    const pillText = panel.querySelector('[data-status-label]');
    const body = panel.querySelector('.line-status-panel-body');
    const ogList = panel.querySelector('.line-overground-list');
    const timeEl = panel.querySelector('[data-status-updated]');

    if (pill && worst) {
        pill.className = `status-pill status-pill-${worst.tone}`;
        pill.querySelector('.status-pill-dot')?.removeAttribute('hidden');
    }
    if (pillText && worst) {
        pillText.textContent = worst.displayStatus || worst.statusSeverityDescription;
    }
    if (timeEl && updatedAt) {
        timeEl.textContent = `Checked ${formatClockTime(updatedAt)}`;
    }

    if (ogList) {
        ogList.innerHTML = matches
            .sort((a, b) => a.rank - b.rank || a.name.localeCompare(b.name))
            .map((l) => `
                <li class="line-overground-row">
                    <span class="line-overground-name">
                        <span class="line-card-bar" style="background:${escapeHtml(l.color)};height:16px;" aria-hidden="true"></span>
                        ${escapeHtml(l.name)}
                    </span>
                    <span class="status-pill status-pill-${escapeHtml(l.tone)}">
                        <span class="status-pill-dot" aria-hidden="true"></span>
                        ${escapeHtml(l.displayStatus || l.statusSeverityDescription)}
                    </span>
                </li>
            `)
            .join('');

        const disruptedOg = matches.filter((l) => l.tone !== 'green');
        if (body) {
            body.textContent = disruptedOg.length > 0
                ? disruptedOg.map((l) => `${l.name}: ${l.reason || l.displayStatus}`).join(' ')
                : `Yes. Good service on all ${matches.length} London Overground lines right now.`;
        }
        return;
    }

    if (body && worst) {
        // Chosen by tone, never by whether TfL sent a reason: a disrupted line with
        // no reason must not read "no delays".
        if (worst.id === 'tram') {
            body.textContent = worst.tone === 'green'
                ? 'Yes. London Trams are running with no delays or closures reported.'
                : (worst.reason || `${worst.displayStatus} on London Trams. See TfL for details.`);
        } else {
            const lineName = /\bline$/i.test(worst.name) || worst.name === 'DLR' ? worst.name : `${worst.name} line`;
            if (worst.tone === 'green') {
                body.textContent = `Yes. The ${lineName} is running with no delays or closures reported.`;
            } else {
                body.textContent = worst.reason || `${worst.displayStatus} on the ${lineName}. See TfL for details.`;
            }
        }
    }
}

/** The API failed: say so, and point at TfL, rather than leave a placeholder up. */
function showUnavailable(main) {
    const panel = main?.querySelector('.line-status-panel');
    if (!panel || main.getAttribute('data-line-slug') === 'london-buses') return;
    const label = panel.querySelector('[data-status-label]');
    const body = panel.querySelector('.line-status-panel-body');
    const pill = panel.querySelector('.status-pill');
    if (pill) pill.className = 'status-pill status-pill-amber';
    panel.querySelectorAll('.line-overground-row').forEach((row) => row.remove());
    if (label) label.textContent = 'Unavailable';
    if (body) {
        body.innerHTML = 'Live status could not be loaded. <a href="https://tfl.gov.uk/tube-dlr-overground/status/" target="_blank" rel="noopener noreferrer">Check TfL status</a>.';
    }
}

const main = document.querySelector('main[data-line-slug]');

async function refresh() {
    const data = await fetchPublicJson('/api/v1/web/lines/status');
    if (!data || !Array.isArray(data.lines)) {
        showUnavailable(main);
        document.querySelectorAll('.line-live-chip').forEach((chip) => chip.remove());
        return;
    }

    const lines = data.lines;

    if (main && main.getAttribute('data-line-slug') !== 'london-buses') {
        updateHeroStatusPanel(main, lines, data.checkedAt || data.updatedAt);
    }

    document.querySelectorAll('a.line-card-link[data-line-slug]').forEach((card) => {
        const slug = card.getAttribute('data-line-slug');
        const ids = SLUG_TO_LINE_IDS[slug];
        if (!ids) return;

        const matches = lines.filter((l) => ids.includes(l.id));
        if (matches.length === 0) return;

        const worst = matches.sort((a, b) => TONE_PRIORITY[b.tone] - TONE_PRIORITY[a.tone] || a.rank - b.rank)[0];
        const textWrap = card.querySelector('.line-card-text');
        card.querySelector('.line-live-chip')?.remove();

        const chip = document.createElement('span');
        chip.className = `line-live-chip line-live-chip-${worst.tone}`;
        chip.textContent = worst.displayStatus || worst.statusSeverityDescription;

        if (textWrap) {
            textWrap.appendChild(chip);
        } else {
            const titleEl = card.querySelector('.line-card-title');
            if (titleEl) {
                const col = document.createElement('span');
                col.className = 'line-card-text';
                titleEl.parentNode.insertBefore(col, titleEl);
                col.appendChild(titleEl);
                col.appendChild(chip);
            }
        }
    });
}

// The bus page has its own checker, wired once.
if (main?.getAttribute('data-line-slug') === 'london-buses') updateHeroStatusPanel(main, [], null);

// "Yes, it is running" must not outlive the status it came from.
refresh();
setInterval(() => { if (!document.hidden) refresh(); }, 60_000);
document.addEventListener('visibilitychange', () => { if (!document.hidden) refresh(); });
