import {
    fetchPublicJson,
    escapeHtml,
    formatClockTime,
    modeIconHtml,
    lineWebHref,
    wireBusChecker,
} from './web-status-api.js';
import { packStatusCards } from './pack-cards.js';
import { nightTubeTonight } from './night-tube.js';

const TONE_PRIORITY = { red: 2, amber: 1, green: 0 };

function renderCard(line) {
    const tone = escapeHtml(line.tone || 'green');
    const color = escapeHtml(line.color || '#DD2C33');
    const statusText = escapeHtml(line.displayStatus || line.statusSeverityDescription || 'Good Service');
    const href = lineWebHref(line) || '/status/';
    return `
        <article class="status-card" data-tone="${tone}" style="--card-line: ${color};">
            <div class="status-card-top">
                <div class="status-card-id">
                    <span class="status-card-bar" aria-hidden="true"></span>
                    ${modeIconHtml(line.mode, 'mode-icon-sm')}
                    <a href="${href}" class="status-card-name">${escapeHtml(line.name)}</a>
                </div>
                <span class="status-pill status-pill-${tone}">
                    <span class="status-pill-dot" aria-hidden="true"></span>
                    ${statusText}
                </span>
            </div>
            ${line.reason ? `<p class="status-card-reason">${escapeHtml(line.reason)}</p>` : ''}
        </article>
    `;
}

function setBanner(tone, title, subText, updatedIso) {
    const banner = document.getElementById('hub-live-banner');
    const dot = document.getElementById('hub-banner-dot');
    const headline = document.getElementById('hub-banner-headline');
    const sub = document.getElementById('hub-banner-sub');
    const updated = document.getElementById('hub-updated-time');
    if (!banner || !dot || !headline || !sub) return;

    banner.setAttribute('data-tone', tone);
    dot.className = `status-dot status-dot-${tone}`;
    headline.textContent = title;
    sub.textContent = subText;
    if (updated && updatedIso) {
        updated.textContent = `Checked ${formatClockTime(updatedIso)}`;
    }
}

function activeOrImminentStrike(strikesData) {
    const windows = Array.isArray(strikesData?.windows) ? strikesData.windows : [];
    const now = Date.now();
    const active = windows.find((w) => new Date(w.startsAt).getTime() <= now && now < new Date(w.endsAt).getTime());
    if (active) return { type: 'active', window: active };
    const next = windows.find((w) => {
        const start = new Date(w.startsAt).getTime();
        return start > now && (start - now) <= 72 * 3_600_000;
    });
    if (next) return { type: 'soon', window: next };
    return null;
}

async function refresh() {
    const banner = document.getElementById('hub-live-banner');
    const gridEl = document.getElementById('hub-line-cards');
    if (!banner || !gridEl) return;

    const hubMode = banner.getAttribute('data-hub-mode') || 'lines';
    const hubName = banner.getAttribute('data-hub-name') || 'these lines';
    const rawIds = banner.getAttribute('data-line-ids') || '';
    const lineIds = rawIds.split(',').map((s) => s.trim()).filter(Boolean);

    const needStrikes = hubMode === 'night-tube' || hubMode === 'weekend';
    const [statusData, strikesData] = await Promise.all([
        fetchPublicJson('/api/v1/web/lines/status'),
        needStrikes ? fetchPublicJson('/api/v1/web/strikes') : Promise.resolve(null),
    ]);

    if (!statusData || !Array.isArray(statusData.lines)) {
        setBanner('amber', 'Live status feed unavailable right now', 'Check TfL directly or try refreshing in a moment.', null);
        gridEl.innerHTML = '<p class="status-card-reason">Live TfL status could not be loaded. <a href="https://tfl.gov.uk/tube-dlr-overground/status/" target="_blank" rel="noopener noreferrer" style="color:var(--amber);">Check TfL status ↗</a></p>';
        return;
    }

    const updatedIso = statusData.checkedAt || statusData.updatedAt;
    const allLines = statusData.lines;
    const selected = lineIds.length > 0
        ? allLines.filter((l) => lineIds.includes(l.id))
        : allLines;

    if (selected.length === 0) {
        setBanner('amber', 'Live status feed unavailable right now', 'No matching TfL lines returned. Check TfL directly.', updatedIso);
        gridEl.innerHTML = '';
        return;
    }

    const sorted = [...selected].sort(
        (a, b) => (TONE_PRIORITY[b.tone] ?? 0) - (TONE_PRIORITY[a.tone] ?? 0) || (a.rank ?? 99) - (b.rank ?? 99) || a.name.localeCompare(b.name),
    );
    const disrupted = sorted.filter((l) => l.tone !== 'green');
    const hasRed = disrupted.some((l) => l.tone === 'red');
    const worstTone = disrupted.length === 0 ? 'green' : hasRed ? 'red' : 'amber';
    const strike = activeOrImminentStrike(strikesData);

    if (hubMode === 'weekend') {
        const strikeSuffix = strike
            ? ` Tube strike ${strike.type === 'active' ? 'on now' : 'scheduled within 72 hours'} (${strike.window.label}).`
            : '';
        if (disrupted.length === 0) {
            setBanner(
                strike ? 'amber' : 'green',
                strike ? 'Upcoming Tube strike notice' : 'Good service across all TfL lines right now',
                `All ${allLines.length} Tube, Overground, Elizabeth line, DLR and Tram lines reporting Good Service.${strikeSuffix}`,
                updatedIso,
            );
            gridEl.innerHTML = '';
        } else {
            setBanner(
                worstTone,
                `${disrupted.length} of ${allLines.length} lines disrupted or altered right now`,
                `Showing live TfL delays, part closures and planned works.${strikeSuffix}`,
                updatedIso,
            );
            gridEl.innerHTML = `
                <h2 class="status-group-title" style="margin-top:0;">Disrupted or altered right now</h2>
                <div class="status-grid">${disrupted.map(renderCard).join('')}</div>
            `;
            packStatusCards(gridEl);
        }
        return;
    }

    if (hubMode === 'night-tube') {
        // The question people arrive with is about tonight; the lines follow it.
        const windows = strikesData?.available && Array.isArray(strikesData.windows) ? strikesData.windows : null;
        const tonight = nightTubeTonight(new Date(), windows, { tone: worstTone, disrupted: disrupted.length, total: sorted.length });
        setBanner(
            tonight.tone,
            tonight.headline,
            disrupted.length === 0
                ? `Good service on all ${sorted.length} Night Tube and Night Overground lines right now.`
                : `Right now: ${disrupted.map((l) => `${l.name} (${l.displayStatus})`).join(', ')}.`,
            updatedIso,
        );
        gridEl.innerHTML = `<div class="status-grid">${sorted.map(renderCard).join('')}</div>`;
        packStatusCards(gridEl);
        return;
    }

    const strikeNote = strike
        ? ` Note: TfL lists a Tube strike (${strike.window.label}) that may suspend or alter overnight services.`
        : '';
    if (disrupted.length === 0) {
        setBanner(
            strike ? 'amber' : 'green',
            `Good service on all ${sorted.length} ${hubName} lines right now`,
            `Live from TfL Open Data.${strikeNote}`,
            updatedIso,
        );
    } else {
        setBanner(
            worstTone,
            `${disrupted.length} of ${sorted.length} ${hubName} lines disrupted right now`,
            `Live delays or closures reported by TfL.${strikeNote}`,
            updatedIso,
        );
    }

    gridEl.innerHTML = `<div class="status-grid">${sorted.map(renderCard).join('')}</div>`;
    packStatusCards(gridEl);
}

wireBusChecker(document.getElementById('hub-bus-checker'));
refresh();
setInterval(() => {
    if (!document.hidden) refresh();
}, 60_000);
document.addEventListener('visibilitychange', () => {
    if (!document.hidden) refresh();
});
