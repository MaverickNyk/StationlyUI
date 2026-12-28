/**
 * /trains/: filter the A to Z as you type, and go straight to a station on
 * Enter. Works on the list already in the page, so it needs no data file and
 * the page works without it.
 */

const form = document.querySelector('[data-hub-search]');
const input = form?.querySelector('input');
const result = form?.querySelector('[data-hub-result]');
const list = document.querySelector('[data-hub-list]');

if (form && input && list) {
    const groups = [...list.querySelectorAll('.rail-az-group')];
    const items = [...list.querySelectorAll('li')].map((li) => {
        const a = li.querySelector('a');
        const name = fold(a?.dataset.name || a?.textContent || '');
        const crs = (a?.dataset.crs || '').toLowerCase();
        return { li, a, name, crs };
    });

    const apply = () => {
        const q = fold(input.value);
        let shown = 0;
        let best = null;
        for (const it of items) {
            const hit = !q || it.crs === q || it.name.startsWith(q) || ` ${it.name}`.includes(` ${q}`);
            it.li.hidden = !hit;
            if (hit) {
                shown++;
                const rank = it.crs === q ? 0 : it.name.startsWith(q) ? 1 : 2;
                if (!best || rank < best.rank) best = { rank, it };
            }
        }
        for (const g of groups) g.hidden = !g.querySelector('li:not([hidden])');
        if (!q) result.textContent = '';
        else if (!shown) result.textContent = 'No station matches. Try part of the name, like "pancras".';
        else result.textContent = shown === 1 ? '1 station. Press Enter to open it.' : `${shown} stations`;
        return best?.it;
    };

    input.addEventListener('input', apply);
    form.addEventListener('submit', (e) => {
        e.preventDefault();
        // An empty search matches every station; Enter must not open the first.
        if (!fold(input.value)) return;
        const best = apply();
        if (best?.a) window.location.href = best.a.href;
    });
}

/** Lower case, accents, apostrophes and full stops gone, "&" as "and", "saint" as "st". */
function fold(s) {
    return String(s || '')
        .toLowerCase()
        .normalize('NFKD').replace(/[̀-ͯ]/g, '')
        .replace(/['’`.]/g, '')
        .replace(/&/g, ' and ')
        .replace(/\bsaint\b/g, 'st')
        .replace(/[^a-z0-9]+/g, ' ')
        .trim();
}
