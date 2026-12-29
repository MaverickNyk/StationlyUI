/**
 * Places each status card in the shortest column, so one long TfL notice does not
 * leave a hole beside it. Only grid positions change: the HTML order, and so the
 * reading and tab order, stays by severity. Without it the plain grid still works.
 */
function pack(grid) {
    grid.style.gridAutoRows = '';
    grid.style.rowGap = '';
    const cards = [...grid.children];
    cards.forEach((card) => { card.style.gridArea = ''; });

    const style = getComputedStyle(grid);
    const gap = parseFloat(style.columnGap) || 0;
    const columns = style.gridTemplateColumns.split(' ').filter((w) => parseFloat(w) > 0).length;
    if (columns < 2) return;

    const heights = cards.map((card) => card.getBoundingClientRect().height);
    const ends = new Array(columns).fill(0);
    grid.style.gridAutoRows = '1px';
    grid.style.rowGap = '0';
    cards.forEach((card, i) => {
        const col = ends.indexOf(Math.min(...ends));
        const rows = Math.ceil(heights[i]);
        // The gap sits between cards, so the grid ends level with its last card.
        const start = ends[col] === 0 ? 1 : ends[col] + Math.round(gap) + 1;
        card.style.gridArea = `${start} / ${col + 1} / span ${rows} / auto`;
        ends[col] = start - 1 + rows;
    });
}

// Runs once when cards are first watched, then when their size changes (window, fonts).
const observer = 'ResizeObserver' in window
    ? new ResizeObserver((entries) => {
        new Set(entries.map((e) => e.target.parentElement)).forEach((grid) => grid && pack(grid));
    })
    : null;

/** Call after rendering `.status-grid` markup into `root`. */
export function packStatusCards(root) {
    if (!observer || !root) return;
    root.querySelectorAll('.status-grid').forEach((grid) => {
        [...grid.children].forEach((card) => observer.observe(card));
    });
}
