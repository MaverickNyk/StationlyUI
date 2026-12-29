/**
 * The live board on /trains/<slug>/ (docs/WEB_RAIL_STATIONS.md).
 *
 * Reads GET /api/v1/web/rail/<CRS>, which serves the same cached board the apps
 * get and never costs a Darwin call per visit. Times are shown exactly as
 * National Rail gives them; the only thing worked out here is "in N min", from
 * that time and the visitor's clock.
 *
 * The page's static text stays if anything here fails.
 */
import { fetchPublicJson, escapeHtml } from './web-status-api.js';
import { statusOf, quietNote, minutesUntil, inOrderSeen, foldPlan, stillToLeave, coachCount, countByCompany, clockOf } from './rail-format.js?v=3';

const POLL_MS = 60_000;
const FIRST_ROWS = 10;

const main = document.querySelector('[data-crs]');
const board = document.querySelector('[data-rail-board]');
const crs = (main?.dataset.crs || '').toUpperCase();

function start() {
    const el = {
        asOf: board.querySelector('[data-asof]'),
        clock: board.querySelector('[data-clock]'),
        notices: board.querySelector('[data-notices]'),
        tabs: board.querySelector('[data-tabs]'),
        note: board.querySelector('[data-note]'),
        rows: board.querySelector('[data-rows]'),
        more: board.querySelector('[data-more]'),
    };
    // `seen`: company codes in the order first shown, so tabs keep their places while the page is open.
    const state = { data: null, company: 'all', expanded: false, open: new Set(), allStops: new Set(), seen: [], lastLoad: 0, loading: false, failed: false };

    el.tabs.addEventListener('click', (e) => {
        const tab = e.target.closest('[data-company]');
        if (!tab) return;
        state.company = tab.dataset.company;
        state.expanded = false;
        render();
    });
    el.more.addEventListener('click', () => {
        state.expanded = !state.expanded;
        render();
    });
    // "4 more stops": show every stop of that train, and keep it so across refreshes.
    el.rows.addEventListener('click', (e) => {
        const fold = e.target.closest('[data-fold]');
        if (!fold) return;
        state.allStops.add(fold.dataset.fold);
        const list = fold.closest('.rr-route');
        const train = fold.closest('details[data-id]');
        // The train can have left in a refresh between drawing and the click:
        // then leave the list as it is rather than wiping it.
        const found = train && state.data.departures.find((t) => trainId(t) === train.dataset.id);
        if (list && found) list.outerHTML = routeOf(found);
        // Focus the first stop that was folded, so a keyboard user lands where they were.
        const landed = train?.querySelector(`.rr-route li:nth-child(${Number(fold.dataset.first) + 1})`);
        if (landed) {
            landed.setAttribute('tabindex', '-1');
            landed.focus({ preventScroll: true });
        }
    });
    // Keep a train's stops open across refreshes.
    el.rows.addEventListener('toggle', (e) => {
        const d = e.target;
        if (!(d instanceof HTMLDetailsElement) || !d.dataset.id) return;
        if (d.open) state.open.add(d.dataset.id); else state.open.delete(d.dataset.id);
    }, true);

    tickClock();
    setInterval(tickClock, 1000);
    // The tabs too: their counts follow the trains that leave on this tick.
    setInterval(() => { if (state.data && !document.hidden) keepFocus(() => { renderTabs(); renderRows(); }); }, 30_000);
    setInterval(() => { if (!document.hidden) load(); }, POLL_MS);
    document.addEventListener('visibilitychange', () => {
        if (!document.hidden && Date.now() - state.lastLoad > POLL_MS / 2) load();
    });
    load();

    async function load() {
        if (state.loading) return;
        state.loading = true;
        const data = await fetchPublicJson(`/api/v1/web/rail/${encodeURIComponent(crs)}`);
        state.loading = false;
        state.lastLoad = Date.now();
        if (!data || !Array.isArray(data.departures)) {
            state.failed = true;
            if (!state.data) renderFailure();
            else renderAsOf();
            return;
        }
        state.failed = false;
        state.data = data;
        // When the board itself was made: its age on arrival, then the clock.
        state.dataAt = Date.now() - Math.max(0, Number(data.ageSeconds) || 0) * 1000;
        if (state.company !== 'all' && !(data.companies || []).some((c) => c.code === state.company)) state.company = 'all';
        render();
    }

    function tickClock() {
        const parts = londonParts(new Date());
        el.clock.innerHTML = `${parts.hh}:${parts.mm}<small>:${parts.ss}</small>`;
    }

    function render() {
        keepFocus(() => {
            renderAsOf();
            renderNotices();
            renderTabs();
            renderRows();
        });
    }

    /**
     * Redrawing replaces the rows and tabs, which would drop keyboard focus
     * every refresh. Put it back on the same train, tab or button.
     */
    function keepFocus(redraw) {
        const a = document.activeElement;
        const inBoard = a && board.contains(a);
        const train = inBoard ? a.closest('details[data-id]')?.dataset.id : null;
        const company = inBoard ? a.closest('[data-company]')?.dataset.company : null;
        const more = inBoard && a === el.more;
        redraw();
        if (!inBoard || board.contains(document.activeElement)) return;
        let target = null;
        if (train) target = [...el.rows.querySelectorAll('details[data-id]')].find((d) => d.dataset.id === train)?.querySelector('summary');
        else if (company) target = [...el.tabs.querySelectorAll('[data-company]')].find((b) => b.dataset.company === company);
        else if (more && !el.more.hidden) target = el.more;
        target?.focus({ preventScroll: true });
    }

    function renderAsOf() {
        const d = state.data;
        if (!d) return;
        const at = clockOf(d.asOf);
        const paused = d.stale || state.failed;
        el.asOf.textContent = paused
            ? (at ? `Live times paused · last updated ${at}` : 'Live times paused')
            : (at ? `Updated ${at}` : '');
        el.asOf.classList.toggle('is-paused', paused);
    }

    function renderNotices() {
        const list = (state.data.messages || []).filter(Boolean);
        if (!list.length) { el.notices.hidden = true; el.notices.innerHTML = ''; return; }
        const [first, ...rest] = list;
        el.notices.hidden = false;
        el.notices.innerHTML = `<div class="rail-notice" role="note">
            <p>${escapeHtml(first)}</p>
            ${rest.length ? `<details><summary>${rest.length === 1 ? '1 more notice' : `${rest.length} more notices`}</summary>
                <ul>${rest.map((m) => `<li>${escapeHtml(m)}</li>`).join('')}</ul></details>` : ''}
        </div>`;
    }

    function renderTabs() {
        for (const c of state.data.companies || []) if (!state.seen.includes(c.code)) state.seen.push(c.code);
        const companies = inOrderSeen(state.data.companies || [], state.seen);
        if (companies.length < 2) { el.tabs.hidden = true; el.tabs.innerHTML = ''; return; }
        // Counted from the trains still to leave, so a train that leaves offline
        // leaves its tab's count too (PR #126 review).
        const left = stillToLeave(state.data.departures, londonMinutes(new Date()), Date.now() - (state.dataAt || Date.now()));
        const counts = countByCompany(left);
        const count = (code) => counts[code] || 0;
        const tab = (code, name, n) => `<button type="button" class="rb-tab" data-company="${escapeHtml(code)}" aria-pressed="${state.company === code}">${escapeHtml(name)}<span class="rb-tab-count">${Number(n) || 0}</span></button>`;
        el.tabs.hidden = false;
        el.tabs.setAttribute('aria-label', 'Show trains by company');
        el.tabs.innerHTML = tab('all', 'All trains', left.length) + companies.map((c) => tab(c.code, c.name, count(c.code))).join('');
    }

    function renderRows() {
        const d = state.data;
        const now = londonMinutes(new Date());
        const all = stillToLeave(d.departures, now, Date.now() - (state.dataAt || Date.now()));
        const shown = state.company === 'all' ? all : all.filter((t) => t.operatorCode === state.company);
        const rows = state.expanded ? shown : shown.slice(0, FIRST_ROWS);

        // Says it in words when the board is empty or the next train is hours away.
        const note = quietNote(d, shown, now);
        el.note.hidden = !note;
        el.note.innerHTML = note || '';

        if (!rows.length) {
            el.rows.innerHTML = unlit(6);
        } else {
            el.rows.innerHTML = rows.map((t) => row(t, now, d.stale)).join('') + (rows.length < 6 ? unlit(6 - rows.length) : '');
        }

        const hidden = shown.length - rows.length;
        el.more.hidden = shown.length <= FIRST_ROWS;
        el.more.textContent = state.expanded ? 'Show fewer trains' : `Show all ${shown.length} trains`;
        el.more.setAttribute('aria-expanded', String(state.expanded));
        if (hidden < 0) el.more.hidden = true;
    }

    function row(t, now, stale) {
        const cancelled = t.status === 'CANCELLED';
        const bus = t.type === 'bus' ? '<span class="rr-tag">BUS</span>' : t.type === 'ferry' ? '<span class="rr-tag">FERRY</span>' : '';
        const sub = [t.via, t.operator].filter(Boolean).join(' · ');
        const status = statusOf(t);
        const mins = !stale && !cancelled && t.status !== 'DELAYED' ? minutesUntil(t.expected || t.time, now) : null;
        // As on the app's board: a hint only while the train is ahead, never "Due" for one still at the platform.
        const inMin = mins === null || mins <= 0 || mins > 59 ? '' : `<span class="rr-in">${mins} min</span>`;
        const id = trainId(t);
        const label = `${t.time} to ${t.destination}${t.platform ? `, platform ${t.platform}` : ''}${status.text ? `, ${status.text}` : ''}`;
        return `<li class="rail-row${cancelled ? ' is-cancelled' : ''}">
            <details data-id="${escapeHtml(id)}"${state.open.has(id) ? ' open' : ''}>
                <summary aria-label="${escapeHtml(label)}">
                    <span class="rr-time">${escapeHtml(t.time)}${inMin}</span>
                    <span class="rr-dest"><span class="rr-name">${escapeHtml(t.destination)}${bus}</span>${sub ? `<span class="rr-sub">${escapeHtml(sub)}</span>` : ''}</span>
                    <span class="rr-plat">${escapeHtml(t.platform || '')}</span>
                    <span class="rr-status${status.news ? ' is-news' : ''}">${escapeHtml(status.text)}</span>
                </summary>
                ${more(t)}
            </details>
        </li>`;
    }

    /**
     * The opened train: why it is late, a line of facts and its coaches, then
     * its calling points on a thin line, this station first. A long route folds
     * its middle into "N more stops" (rail-format.js foldPlan), as the app does.
     */
    function more(t) {
        const cancelled = t.status === 'CANCELLED';
        // A whole, positive number or nothing: anything else is not drawn, and a
        // negative count would throw in repeat() (PR #126 review).
        const n = coachCount(t.coaches);
        const parts = [];
        if (t.reason) parts.push(`<p class="rr-reason">${INFO_ICON}<span>${escapeHtml(t.reason)}</span></p>`);
        const facts = [];
        if (t.type === 'bus') facts.push('Replacement bus');
        if (t.type === 'ferry') facts.push('Ferry');
        if (n) facts.push(n === 1 ? '1 coach' : `${n} coaches`);
        if (t.operator) facts.push(escapeHtml(t.operator));
        if (t.uncertain) facts.push('Time is an estimate');
        if (facts.length || n) {
            const coaches = n && n <= 16 && !cancelled
                ? `<span class="rr-formation" role="img" aria-label="${n === 1 ? '1 coach' : `${n} coaches`}">${'<i></i>'.repeat(n)}</span>` : '';
            parts.push(`<div class="rr-facts">${facts.map((f) => `<span>${f}</span>`).join('')}${coaches}</div>`);
        }
        const route = routeOf(t);
        if (route) parts.push(route);
        if (!parts.length) parts.push('<p class="rr-empty">No more details for this train yet.</p>');
        return `<div class="rr-more">${parts.join('')}</div>`;
    }

    /** The calling points as an ordered list, or '' when the board carried none. */
    function routeOf(t) {
        if (!t || !Array.isArray(t.stops) || !t.stops.length) return '';
        const cancelled = t.status === 'CANCELLED';
        const route = [
            { name: state.data.station?.name || '', time: t.time, expected: t.status === 'EXPECTED' ? t.expected : null, cancelled, note: 'Departs here' },
            ...t.stops.map((s) => ({ name: s.name, time: s.time, expected: s.expected, cancelled: cancelled || !!s.cancelled, dropped: !cancelled && !!s.cancelled })),
        ];
        const id = trainId(t);
        const plan = state.allStops.has(id)
            ? route.map((_, i) => ({ index: i }))
            : foldPlan(route.length, (i) => route[i].dropped);
        const items = plan.map((p) => p.index !== undefined
            ? stopItem(route[p.index], p.index === 0, p.index === route.length - 1)
            : `<li class="rr-r-fold"><button type="button" data-fold="${escapeHtml(id)}" data-first="${p.first}" aria-label="Show ${p.count} more stops">${p.count} more stops</button></li>`);
        return `<ol class="rr-route${cancelled ? ' is-void' : ''}" aria-label="${cancelled ? 'Where this train was to call' : 'Calling points'}">${items.join('')}</ol>`;
    }

    function stopItem(s, first, last) {
        const moved = !s.cancelled && /^\d{1,2}:\d{2}$/.test(s.expected || '') && s.expected !== s.time;
        const cls = [first && 'is-first', last && 'is-last', s.cancelled && 'is-cancelled'].filter(Boolean).join(' ');
        const time = s.dropped ? `<s>${escapeHtml(s.time)}</s>`
            : moved ? `<s aria-label="timetabled ${escapeHtml(s.time)}">${escapeHtml(s.time)}</s> <b aria-label="expected ${escapeHtml(s.expected)}">${escapeHtml(s.expected)}</b>`
            : escapeHtml(s.time);
        const note = s.dropped ? 'No longer stops here' : s.note;
        return `<li${cls ? ` class="${cls}"` : ''}><span class="rr-r-name"><span class="rr-r-text">${escapeHtml(s.name)}</span>${note ? `<span class="rr-r-note">${escapeHtml(note)}</span>` : ''}</span><span class="rr-r-time">${time}</span></li>`;
    }

    function renderFailure() {
        el.asOf.textContent = 'Live times are not available right now';
        el.asOf.classList.add('is-paused');
        el.notices.hidden = true;
        el.tabs.hidden = true;
        el.more.hidden = true;
        el.rows.innerHTML = unlit(6);
        el.note.hidden = false;
        el.note.innerHTML = `They will show here when they are back. <span>National Rail Enquiries has them too: <a href="https://www.nationalrail.co.uk/" target="_blank" rel="noopener noreferrer">nationalrail.co.uk</a>.</span>`;
    }
}

/** A train's key across refreshes. */
function trainId(t) {
    return t.id || `${t.time}-${t.destination}`;
}

const INFO_ICON = '<svg class="rr-reason-icon" viewBox="0 0 16 16" aria-hidden="true"><circle cx="8" cy="8" r="7" fill="none" stroke="currentColor" stroke-width="1.6"/><path d="M8 7.2v4" stroke="currentColor" stroke-width="1.6" stroke-linecap="round"/><circle cx="8" cy="4.9" r="1" fill="currentColor"/></svg>';

const LONDON = new Intl.DateTimeFormat('en-GB', { timeZone: 'Europe/London', hour: '2-digit', minute: '2-digit', second: '2-digit', hourCycle: 'h23' });

function londonParts(date) {
    const p = Object.fromEntries(LONDON.formatToParts(date).map((x) => [x.type, x.value]));
    return { hh: p.hour, mm: p.minute, ss: p.second };
}

function londonMinutes(date) {
    const p = londonParts(date);
    return Number(p.hh) * 60 + Number(p.mm);
}


function unlit(n) {
    return Array.from({ length: Math.max(0, n) }, () =>
        '<li class="rail-row is-unlit" aria-hidden="true"><div class="rr-line"><span class="rr-time">--:--</span><span class="rr-dest"><span class="rr-name">&nbsp;</span></span><span class="rr-plat"></span><span class="rr-status"></span></div></li>').join('');
}

// Last, so every constant above is initialised before the board starts.
if (main && board && /^[A-Z]{3}$/.test(crs)) start();
