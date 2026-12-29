/**
 * Fills the "London right now" card on the home page. The names and links are in the
 * HTML, so the board still works as a set of links when the feed does not.
 */
import { fetchPublicJson, formatClockTime, lineWebHref } from './web-status-api.js';

const board = document.getElementById('home-lines');
const summary = document.getElementById('home-lines-summary');
const TONE_RANK = { green: 0, amber: 1, red: 2 };

/** One row can stand for several lines (the six Overground lines): show the worst, and count. */
function rowStatus(lines) {
    const disrupted = lines.filter((l) => l.tone !== 'green');
    if (disrupted.length === 0) return { tone: 'green', text: lines[0].displayStatus || 'Good service' };
    const worst = disrupted.reduce((a, b) => ((TONE_RANK[b.tone] ?? 0) > (TONE_RANK[a.tone] ?? 0) ? b : a));
    return {
        tone: worst.tone,
        text: lines.length === 1 ? worst.displayStatus : `${disrupted.length} of ${lines.length} disrupted`,
    };
}

async function refresh() {
    const data = await fetchPublicJson('/api/v1/web/lines/status');
    if (!data || !Array.isArray(data.lines) || data.lines.length === 0) return;

    const byHref = new Map();
    for (const line of data.lines) {
        const href = lineWebHref(line);
        if (href) byHref.set(href, [...(byHref.get(href) || []), line]);
    }
    board.querySelectorAll('.home-line').forEach((row) => {
        const lines = byHref.get(row.getAttribute('href'));
        if (!lines) return;
        const { tone, text } = rowStatus(lines);
        row.dataset.tone = tone;
        row.querySelector('.home-line-status').textContent = text;
    });
    const checked = formatClockTime(data.checkedAt || data.updatedAt);
    summary.textContent = `${data.summary.headline}.${checked ? ` Checked at ${checked}.` : ''}`;
}

if (board && summary) {
    refresh();
    setInterval(() => { if (!document.hidden) refresh(); }, 60_000);
    document.addEventListener('visibilitychange', () => { if (!document.hidden) refresh(); });
}
