import {
    fetchPublicJson,
    escapeHtml,
    formatClockTime,
    formatDateTime,
    modeIconHtml,
    lineWebHref,
    wireBusChecker,
} from './web-status-api.js';
import { packStatusCards } from './pack-cards.js';

const banner = document.getElementById('strikes-live-banner');
const dot = document.getElementById('strikes-banner-dot');
const headline = document.getElementById('strikes-banner-headline');
const sub = document.getElementById('strikes-banner-sub');
const updated = document.getElementById('strikes-updated-time');
const liveDisruptionsEl = document.getElementById('strikes-live-disruptions');
const nextCalloutEl = document.getElementById('strikes-next-callout');
const modeOverviewEl = document.getElementById('strikes-mode-overview');
const tflSummaryEl = document.getElementById('strikes-tfl-summary');
const busCheckerEl = document.getElementById('strikes-bus-checker');

const DAY_FMT = { weekday: 'short', day: 'numeric', month: 'short', timeZone: 'Europe/London' };
const TIME_FMT = { hour: '2-digit', minute: '2-digit', timeZone: 'Europe/London' };

function londonWhen(iso) {
    const d = new Date(iso);
    return `${d.toLocaleTimeString('en-GB', TIME_FMT)} ${d.toLocaleDateString('en-GB', DAY_FMT)}`;
}

/** London calendar date as YYYY-MM-DD. */
function londonDay(ms) {
    return new Date(ms).toLocaleDateString('en-CA', { timeZone: 'Europe/London' });
}

/** Whole London calendar days from today to the day `iso` falls on (0 = today). */
function daysUntil(iso) {
    const a = Date.parse(londonDay(Date.now()));
    const b = Date.parse(londonDay(new Date(iso).getTime()));
    return Math.round((b - a) / 86_400_000);
}

/**
 * The one question most visitors arrive with: is there a Tube strike today?
 * Answered from the parsed TfL windows, against the visitor's own clock.
 */
function strikeAnswer(strikesData) {
    const windows = Array.isArray(strikesData?.windows) ? strikesData.windows : [];
    if (windows.length === 0) return null;
    const now = Date.now();
    const active = windows.find((w) => new Date(w.startsAt).getTime() <= now && now < new Date(w.endsAt).getTime());
    if (active) {
        return {
            tone: 'red',
            headline: 'Tube strike on now',
            sub: `It runs until ${londonWhen(active.endsAt)}. Expect a reduced service on most Tube lines, and some may not run at all.`,
        };
    }
    const upcoming = windows.filter((w) => new Date(w.startsAt).getTime() > now);
    if (upcoming.length === 0) {
        return { tone: 'green', headline: 'No Tube strikes announced', sub: 'TfL lists no upcoming strike dates.' };
    }
    const next = upcoming[0];
    const days = daysUntil(next.startsAt);
    if (days <= 0) {
        // Not started yet, but it is today: the answer people need is "yes".
        return {
            tone: 'amber',
            headline: `Tube strike today from ${new Date(next.startsAt).toLocaleTimeString('en-GB', TIME_FMT)}`,
            sub: `It runs until ${londonWhen(next.endsAt)}. Services start winding down before it begins.`,
        };
    }
    const when = days === 1 ? 'tomorrow' : `in ${days} days`;
    return {
        tone: days <= 2 ? 'amber' : 'green',
        headline: `No Tube strike today. The next one starts ${when}`,
        sub: `${londonWhen(next.startsAt)} to ${londonWhen(next.endsAt)}.`,
    };
}

const MODE_OVERVIEW_CONFIG = [
    { mode: 'tube', label: 'London Underground', href: '/status/?mode=tube', noun: 'Tube lines' },
    { mode: 'elizabeth-line', label: 'Elizabeth line', href: '/lines/elizabeth-line/', noun: 'line' },
    { mode: 'overground', label: 'London Overground', href: '/lines/london-overground/', noun: 'Overground lines' },
    { mode: 'dlr', label: 'DLR', href: '/lines/dlr/', noun: 'network' },
    { mode: 'tram', label: 'London Trams', href: '/status/?mode=tram', noun: 'tram network' },
];

function renderLiveDisruptions(statusData, strikesData) {
    if (!banner || !dot || !headline || !sub || !liveDisruptionsEl) return;

    if (!statusData || !Array.isArray(statusData.lines)) {
        banner.setAttribute('data-tone', 'amber');
        dot.className = 'status-dot status-dot-amber';
        headline.textContent = 'Live status feed unavailable right now';
        sub.textContent = 'Check TfL directly or try refreshing in a moment.';
        liveDisruptionsEl.innerHTML = '';
        return;
    }

    const { summary, lines, updatedAt, checkedAt } = statusData;
    const tone = summary.overallTone || 'green';
    banner.setAttribute('data-tone', tone);
    dot.className = `status-dot status-dot-${tone}`;
    if (updated) {
        const shownAt = checkedAt || updatedAt;
        updated.textContent = shownAt ? `Checked ${formatClockTime(shownAt)}` : '';
    }

    const disrupted = lines.filter((l) => l.tone !== 'green');
    const answer = strikeAnswer(strikesData);
    const liveLine = disrupted.length === 0
        ? `Good service on all ${summary.total} lines right now.`
        : `${disrupted.length} of ${summary.total} lines disrupted right now.`;

    if (answer) {
        // The headline answers "is there a strike?", so the colour does too. The
        // disrupted lines are listed right below with their own colours.
        banner.setAttribute('data-tone', answer.tone);
        dot.className = `status-dot status-dot-${answer.tone}`;
        headline.textContent = answer.headline;
        sub.textContent = `${answer.sub} ${liveLine}`;
    } else {
        headline.textContent = disrupted.length === 0 ? 'Good service on all lines' : summary.headline;
        sub.textContent = liveLine;
    }

    if (disrupted.length === 0) {
        liveDisruptionsEl.innerHTML = '';
        return;
    }

    liveDisruptionsEl.innerHTML = `
        <h2 class="status-group-title strikes-live-title">Disrupted now</h2>
        <div class="status-grid">
            ${disrupted.map((l) => `
                <article class="status-card" data-tone="${escapeHtml(l.tone)}" style="--card-line: ${escapeHtml(l.color || '#DD2C33')};">
                    <div class="status-card-top">
                        <div class="status-card-id">
                            <span class="status-card-bar" aria-hidden="true"></span>
                            ${modeIconHtml(l.mode, 'mode-icon-sm')}
                            ${(() => {
                                const href = lineWebHref(l);
                                return href
                                    ? `<a href="${href}" class="status-card-name">${escapeHtml(l.name)}</a>`
                                    : `<span class="status-card-name">${escapeHtml(l.name)}</span>`;
                            })()}
                        </div>
                        <span class="status-pill status-pill-${escapeHtml(l.tone)}">
                            <span class="status-pill-dot" aria-hidden="true"></span>
                            ${escapeHtml(l.displayStatus || l.statusSeverityDescription)}
                        </span>
                    </div>
                    ${l.reason ? `<p class="status-card-reason">${escapeHtml(l.reason)}</p>` : ''}
                </article>
            `).join('')}
        </div>
    `;
    packStatusCards(liveDisruptionsEl);
}

function renderModeOverview(statusData, busData) {
    if (!modeOverviewEl) return;

    const lines = Array.isArray(statusData?.lines) ? statusData.lines : [];
    const cards = MODE_OVERVIEW_CONFIG.map((cfg) => {
        const subset = lines.filter((l) => l.mode === cfg.mode);
        const disrupted = subset.filter((l) => l.tone !== 'green');
        const hasRed = disrupted.some((l) => l.tone === 'red');
        const tone = disrupted.length === 0 ? 'green' : hasRed ? 'red' : 'amber';

        let statusText = 'Status unavailable';
        let noteText = '';
        if (subset.length > 0) {
            if (disrupted.length === 0) {
                statusText = 'Good service';
                noteText = subset.length === 1
                    ? `${cfg.label} operating normally.`
                    : `All ${subset.length} ${cfg.noun} reporting Good Service.`;
            } else {
                statusText = `${disrupted.length} of ${subset.length} disrupted`;
                noteText = disrupted.slice(0, 2).map((l) => `${l.name}: ${l.displayStatus}`).join(' · ');
            }
        }

        return `
            <a href="${cfg.href}" class="strikes-mode-card">
                <div class="strikes-mode-head">
                    <span class="strikes-mode-id">
                        ${modeIconHtml(cfg.mode, 'mode-icon')}
                        <span>${escapeHtml(cfg.label)}</span>
                    </span>
                    <span class="status-pill status-pill-${tone}">
                        <span class="status-pill-dot" aria-hidden="true"></span>
                        ${escapeHtml(statusText)}
                    </span>
                </div>
                <p class="strikes-mode-note">${escapeHtml(noteText)}</p>
            </a>
        `;
    });

    const busTotal = busData?.totalBusRoutes || 0;
    const busDisrupted = busData?.disruptedCount || 0;
    const busPill = busTotal > 0 ? `${busDisrupted} with notices` : 'Route checker';
    const busNote = busTotal > 0
        ? `${busDisrupted} of ${busTotal} routes have a diversion or notice, mostly local roadworks. Check yours below.`
        : 'Check whether your bus route has diversions or closures today.';

    cards.push(`
        <a href="/lines/london-buses/" class="strikes-mode-card">
            <div class="strikes-mode-head">
                <span class="strikes-mode-id">
                    ${modeIconHtml('bus', 'mode-icon')}
                    <span>London Buses</span>
                </span>
                <span class="status-pill status-pill-neutral">
                    ${escapeHtml(busPill)}
                </span>
            </div>
            <p class="strikes-mode-note">${escapeHtml(busNote)}</p>
        </a>
    `);

    modeOverviewEl.innerHTML = `<div class="strikes-mode-grid">${cards.join('')}</div>`;
}

function renderNextCallout(data) {
    if (!nextCalloutEl || !data || !data.available || !Array.isArray(data.sections)) return;

    const windows = Array.isArray(data.windows) ? data.windows : [];
    const upcoming = windows.filter((w) => new Date(w.endsAt).getTime() > Date.now());
    if (upcoming.length === 0) return;
    const last = upcoming[upcoming.length - 1];
    const lastMonth = new Date(last.startsAt).toLocaleDateString('en-GB', { month: 'long', year: 'numeric', timeZone: 'Europe/London' });

    const href = nextCalloutEl.getAttribute('data-href') || '/strikes/dates/';
    nextCalloutEl.innerHTML = `
        <div class="strikes-callout">
            <div class="strikes-callout-copy">
                <span class="strikes-callout-title">${upcoming.length} Tube strike ${upcoming.length === 1 ? 'date' : 'dates'} announced, up to ${escapeHtml(lastMonth)}</span>
                ${hoursNote(upcoming)}
            </div>
            <a href="${escapeHtml(href)}" class="strikes-callout-link">All strike dates →</a>
        </div>
    `;
}

/** "Each runs midday to midday" only when every listed window really does. */
function hoursNote(windows) {
    const hhmm = (iso) => new Date(iso).toLocaleTimeString('en-GB', TIME_FMT);
    const middayToMidday = windows.every((w) => hhmm(w.startsAt) === '12:00' && hhmm(w.endsAt) === '12:00');
    const text = middayToMidday
        ? 'Each runs midday to midday. Services wind down before and recover the evening after.'
        : 'Services wind down before each strike and take a while to recover after.';
    return `<span class="strikes-callout-detail">${text}</span>`;
}

function sectionMatchesFilter(heading, filter) {
    if (!filter) return true;
    const h = String(heading || '').toLowerCase();
    if (filter === 'dates') return /strike|date/.test(h);
    if (filter === 'alternatives') return /elizabeth|dlr|overground|bus|tram|alternative/.test(h);
    if (filter === 'advice') return /advice|plan|travel/.test(h);
    return true;
}

function renderSectionHtml(sec) {
    const paras = (sec.paragraphs || []).map((p) => `<p>${escapeHtml(p)}</p>`).join('');
    const groups = (sec.groups || []).map((g) => `
        <div class="strikes-group-title">${escapeHtml(g.heading)}</div>
        <ul class="strikes-list">
            ${(g.items || []).map((item) => `<li>${escapeHtml(item)}</li>`).join('')}
        </ul>
    `).join('');
    const items = (sec.items || []).length
        ? `<ul class="strikes-list">${sec.items.map((item) => `<li>${escapeHtml(item)}</li>`).join('')}</ul>`
        : '';

    return `
        <div class="strikes-section">
            <h3>${escapeHtml(sec.heading)}</h3>
            ${paras}
            ${groups}
            ${items}
        </div>
    `;
}

function renderStrikesSummary(data) {
    if (!tflSummaryEl) return;
    if (!data || !data.available || !Array.isArray(data.sections) || data.sections.length === 0) {
        return; // Keep static pre-rendered SEO copy visible when feed is unavailable.
    }

    const filter = tflSummaryEl.getAttribute('data-section-filter') || '';
    const filtered = data.sections.filter((sec) => sectionMatchesFilter(sec.heading, filter));
    // A subpage whose topic TfL does not cover keeps its own written content.
    // Falling back to every TfL section would make the subpages near-duplicates.
    if (filter && filtered.length === 0) return;
    const sectionsToRender = filter ? filtered : data.sections;

    const title = tflSummaryEl.getAttribute('data-heading') || 'Planned strikes &amp; service impact';
    const sourceTime = data.lastEditedAt
        ? `TfL page last updated ${formatDateTime(data.lastEditedAt)}`
        : `Checked ${formatClockTime(data.fetchedAt)}`;

    tflSummaryEl.innerHTML = `
        <h2>${title}</h2>
        ${!filter && data.intro ? `<p style="margin-bottom: 1.1rem;">${escapeHtml(data.intro)}</p>` : ''}
        ${sectionsToRender.map(renderSectionHtml).join('')}
        <div class="strikes-source">
            <span>${escapeHtml(sourceTime)}</span>
            <a href="${escapeHtml(data.sourceUrl)}" target="_blank" rel="noopener noreferrer">Source: TfL Strikes ↗</a>
        </div>
    `;
}

async function init() {
    if (busCheckerEl) wireBusChecker(busCheckerEl);

    const needsBusSummary = Boolean(modeOverviewEl);
    const [statusData, strikesData, busData] = await Promise.all([
        fetchPublicJson('/api/v1/web/lines/status'),
        fetchPublicJson('/api/v1/web/strikes'),
        needsBusSummary ? fetchPublicJson('/api/v1/web/bus/status?summary=1') : Promise.resolve(null),
    ]);

    renderLiveDisruptions(statusData, strikesData);
    renderModeOverview(statusData, busData);
    renderNextCallout(strikesData);
    renderStrikesSummary(strikesData);
}

init();
