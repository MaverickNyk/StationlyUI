/**
 * Shared client helper for public web status, bus lookup & strikes endpoints.
 */

const PROD_HOSTS = ['stationly.co.uk', 'www.stationly.co.uk'];
const LOCAL_HOSTS = ['localhost', '127.0.0.1'];

export const API_BASE = PROD_HOSTS.includes(window.location.hostname)
    ? 'https://api.stationly.co.uk'
    : LOCAL_HOSTS.includes(window.location.hostname)
        ? ''
        : 'https://staging-api.stationly.co.uk';

export const MODE_ICON_MAP = {
    tube: { src: '/assets/modes/tube.png', alt: 'London Underground' },
    'elizabeth-line': { src: '/assets/modes/elizabeth.png', alt: 'Elizabeth line' },
    overground: { src: '/assets/modes/overground.png', alt: 'London Overground' },
    dlr: { src: '/assets/modes/dlr.png', alt: 'DLR' },
    tram: { src: '/assets/modes/tram.svg', alt: 'London Tram' },
    bus: { src: '/assets/modes/bus.png', alt: 'London Buses' },
};

export function modeIconHtml(mode, className = 'mode-icon') {
    const info = MODE_ICON_MAP[mode];
    if (!info) return '';
    return `<img src="${info.src}" alt="${escapeHtml(info.alt)}" class="${className}" width="22" height="18" loading="lazy">`;
}

export async function fetchPublicJson(path, timeoutMs = 10_000) {
    const ctrl = new AbortController();
    const timer = setTimeout(() => ctrl.abort(), timeoutMs);
    try {
        const res = await fetch(`${API_BASE}${path}`, {
            signal: ctrl.signal,
            credentials: 'omit',
            // Revalidate every time. Without this, the browser serves its own copy
            // within stale-while-revalidate, so a once-a-minute poll shows data a
            // poll old. Cloudflare still absorbs the load, and an unchanged answer
            // costs a 304.
            cache: 'no-cache',
            referrerPolicy: 'no-referrer',
        });
        if (!res.ok) return null;
        return await res.json();
    } catch {
        return null;
    } finally {
        clearTimeout(timer);
    }
}

export function lineWebHref(line) {
    const slug = line?.webSlug || (line?.id === 'tram' ? 'london-trams' : null);
    return slug ? `/lines/${escapeHtml(slug)}/` : null;
}

export function escapeHtml(str) {
    return String(str ?? '')
        .replace(/&/g, '&amp;')
        .replace(/</g, '&lt;')
        .replace(/>/g, '&gt;')
        .replace(/"/g, '&quot;')
        .replace(/'/g, '&#39;');
}

export function formatClockTime(iso) {
    if (!iso) return '';
    const d = new Date(iso);
    if (Number.isNaN(d.getTime())) return '';
    // London time, like every other time on these pages.
    return d.toLocaleTimeString('en-GB', { hour: '2-digit', minute: '2-digit', timeZone: 'Europe/London' });
}

export function formatDateTime(iso) {
    if (!iso) return '';
    const d = new Date(iso);
    if (Number.isNaN(d.getTime())) return '';
    return d.toLocaleString('en-GB', {
        timeZone: 'Europe/London',
        day: 'numeric',
        month: 'short',
        year: 'numeric',
        hour: '2-digit',
        minute: '2-digit',
    });
}

/**
 * Shared Bus Route Status lookup widget ("is 214 working today?").
 * Used on both /status/ and /lines/london-buses/.
 */
export function wireBusChecker(container) {
    if (!container) return;
    const form = container.querySelector('.bus-checker-form');
    const input = container.querySelector('.bus-checker-input');
    const resultsEl = container.querySelector('.bus-checker-results');
    const subEl = container.querySelector('.bus-checker-sub');

    // Only the latest lookup may write results: two quick taps can come back out of order.
    let latest = 0;

    async function lookup(route) {
        const q = String(route || '').trim();
        const mine = ++latest;
        if (!q) {
            resultsEl.innerHTML = '';
            return;
        }
        resultsEl.innerHTML = '<div class="status-skeleton"></div>';
        const data = await fetchPublicJson(`/api/v1/web/bus/status?route=${encodeURIComponent(q)}`);
        if (mine !== latest) return;
        if (!data) {
            resultsEl.innerHTML = '<p class="status-card-reason">Could not check bus route status right now.</p>';
            return;
        }
        if (subEl && data.totalBusRoutes) {
            subEl.textContent = `${data.totalBusRoutes} routes checked · ${data.disruptedCount} with diversions or notices`;
        }
        if (!data.matches || data.matches.length === 0) {
            resultsEl.innerHTML = `<p class="status-card-reason">No route called "${escapeHtml(q)}". Try a number like 214, 38 or N29.</p>`;
            return;
        }
        resultsEl.innerHTML = data.matches.map((b) => {
            const tone = b.tone === 'red' ? 'red' : b.tone === 'amber' ? 'amber' : 'green';
            const reasonHtml = b.reason
                ? `<p class="status-card-reason">${escapeHtml(b.reason)}</p>`
                : `<p class="status-card-reason status-card-reason-quiet">No diversions or closures reported.</p>`;
            return `
                <article class="status-card" data-tone="${tone}" style="--card-line:#DC241F;">
                    <div class="status-card-top">
                        <div class="status-card-id">
                            ${modeIconHtml('bus', 'mode-icon-sm')}
                            <span class="status-card-name">Bus ${escapeHtml(b.name)}</span>
                        </div>
                        <span class="status-pill status-pill-${tone}">
                            <span class="status-pill-dot" aria-hidden="true"></span>
                            ${escapeHtml(b.displayStatus || b.statusSeverityDescription)}
                        </span>
                    </div>
                    ${reasonHtml}
                </article>
            `;
        }).join('');
    }

    if (form && input) {
        form.addEventListener('submit', (e) => {
            e.preventDefault();
            lookup(input.value);
        });
    }

    container.querySelectorAll('.bus-quick-chip').forEach((btn) => {
        btn.addEventListener('click', () => {
            const route = btn.getAttribute('data-route') || '';
            if (input) input.value = route;
            lookup(route);
        });
    });

    // Support deep-linked ?bus=214 or ?route=214
    const params = new URLSearchParams(window.location.search);
    const initial = params.get('bus') || params.get('route');
    if (initial && input) {
        input.value = initial;
        lookup(initial);
    }
}
