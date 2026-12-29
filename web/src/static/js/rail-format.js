/**
 * The rail board's wording, kept apart from the page so it can be tested in
 * Node (scripts/test-train-pages.mjs). No DOM, no network.
 */

const esc = (s) => String(s ?? '').replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));

/** What a station screen writes in the last column. "On time" is quiet; news is bright. */
export function statusOf(t) {
    switch (t.status) {
        case 'ON_TIME': return { text: 'On time', news: false };
        case 'EXPECTED': return { text: t.expected ? `Exp ${t.expected}` : 'Delayed', news: true };
        case 'DELAYED': return { text: 'Delayed', news: true };
        case 'CANCELLED': return { text: 'Cancelled', news: true };
        default: return { text: '', news: false };
    }
}

/** A quiet board says so in words, never a bare time that reads as a train (the app's board.rail.* rules). */
export function quietNote(d, shown, now, nowMs = Date.now()) {
    if (!shown.length) {
        if (d.departures.length) return 'No trains for this company on the board right now.';
        const until = d.coversUntil ? Date.parse(d.coversUntil) : NaN;
        if (Number.isFinite(until)) {
            const hours = Math.max(1, Math.round((until - nowMs) / 3_600_000));
            return hours === 1 ? 'No trains in the next hour.' : `No trains in the next ${hours} hours.`;
        }
        return 'No trains listed right now.';
    }
    const first = shown[0];
    const wait = minutesUntil(first.expected || first.time, now);
    if (wait !== null && wait >= 60) return `No trains until ${esc(first.time)} <span>· ${formatWait(wait)} away</span>`;
    return '';
}

/** "59 min", then "1h", "2h 40m": the app's rule for long waits. */
export function formatWait(mins) {
    if (mins < 60) return `${mins} min`;
    const h = Math.floor(mins / 60), m = mins % 60;
    return m ? `${h}h ${m}m` : `${h}h`;
}

/** Minutes from `now` (London minutes of the day) to a London "HH:MM", across midnight. Null if unreadable. */
export function minutesUntil(hhmm, now) {
    const m = /^(\d{1,2}):(\d{2})$/.exec(hhmm || '');
    if (!m) return null;
    let diff = Number(m[1]) * 60 + Number(m[2]) - now;
    if (diff < -720) diff += 1440;
    if (diff > 720) diff -= 1440;
    return diff;
}

/**
 * How long the feed decides what has gone, and the grace after a train's time
 * once the clock decides: core BoardPolicy's railFeedTrustMs (150 s) and
 * railStaleDepartedGraceMs (120 s), the apps' and widgets' rule.
 */
export const FEED_TRUST_MS = 150_000;
export const DEPARTED_GRACE_MIN = 2;

/**
 * The trains still to leave. While the data is fresh (under [FEED_TRUST_MS]
 * old) the feed decides, so all of them. Past that, as on the apps' boards
 * (core RailBoard.rows), a train whose time is [DEPARTED_GRACE_MIN] minutes or
 * more gone leaves; a cancellation stays, and a delay with no time given
 * stays. Without this a page left open with the feed failing kept a 21:05
 * train on the board for good (PR #126 review).
 */
export function stillToLeave(departures, now, dataAgeMs) {
    if (!(dataAgeMs > FEED_TRUST_MS)) return departures;
    return departures.filter((t) => {
        if (t.status === 'CANCELLED') return true;
        if (t.status === 'DELAYED' && !t.expected) return true;
        const m = minutesUntil(t.expected || t.time, now);
        return m === null || m > -DEPARTED_GRACE_MIN;
    });
}

/** Companies in the order their codes were first seen; a new one goes last (core RailOperators.inOrderSeen). */
export function inOrderSeen(companies, seen) {
    const at = (c) => { const i = seen.indexOf(c.code); return i < 0 ? Number.MAX_SAFE_INTEGER : i; };
    return [...companies].sort((a, b) => at(a) - at(b));
}

/**
 * Which of a route's stops show, and which fold into one "N more stops" item
 * (the app's RouteFold). Up to 7 stops show whole. Always shown: the first two,
 * the last, and any `keep(i)`. A lone hidden stop shows rather than fold.
 * Returns [{ index }] for a stop and [{ first, count }] for a fold.
 */
export function foldPlan(size, keep = () => false) {
    if (size <= 7) return Array.from({ length: size }, (_, index) => ({ index }));
    const shown = Array.from({ length: size }, (_, i) => i <= 1 || i === size - 1 || keep(i));
    const out = [];
    for (let i = 0; i < size;) {
        if (shown[i]) { out.push({ index: i }); i++; continue; }
        let j = i;
        while (j < size && !shown[j]) j++;
        out.push(j - i === 1 ? { index: i } : { first: i, count: j - i });
        i = j;
    }
    return out;
}

/** A train's coach count when it is a whole, positive number, else 0 (nothing drawn). */
export function coachCount(coaches) {
    return Number.isInteger(coaches) && coaches > 0 ? coaches : 0;
}

/** How many of [trains] each company runs, by code: the tabs' counts. */
export function countByCompany(trains) {
    const n = Object.create(null); // no inherited keys: a code "toString" counts from 0
    for (const t of trains) if (t.operatorCode) n[t.operatorCode] = (n[t.operatorCode] || 0) + 1;
    return n;
}

const LONDON_HM = new Intl.DateTimeFormat('en-GB', { timeZone: 'Europe/London', hour: '2-digit', minute: '2-digit', hourCycle: 'h23' });

/** "21:07" in London for an ISO time; '' for a missing or bad one (never 1970's "01:00"). */
export function clockOf(iso) {
    if (!iso) return '';
    const d = new Date(iso);
    if (Number.isNaN(d.getTime())) return '';
    const p = Object.fromEntries(LONDON_HM.formatToParts(d).map((x) => [x.type, x.value]));
    return `${p.hour}:${p.minute}`;
}
