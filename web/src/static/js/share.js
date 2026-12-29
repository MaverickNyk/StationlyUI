/**
 * Share buttons: any <button data-share hidden>. The phone's own share sheet
 * where there is one, otherwise the link is copied. The button stays hidden
 * when the browser can do neither.
 *
 * Shares the page's canonical link, so nothing from the address bar (a searched
 * bus route, a campaign tag) goes with it. data-share-url and data-share-title override.
 */
const canShare = typeof navigator.share === 'function';
const canCopy = Boolean(navigator.clipboard?.writeText);

export function wireShareButton(btn) {
    if (!canShare && !canCopy) return;
    const label = btn.textContent;
    btn.setAttribute('aria-live', 'polite');
    btn.hidden = false;
    btn.addEventListener('click', async () => {
        const url = btn.dataset.shareUrl
            || document.querySelector('link[rel="canonical"]')?.href
            || window.location.origin + window.location.pathname;
        const title = btn.dataset.shareTitle || document.title.replace(/ \| Stationly$/, '');
        try {
            if (canShare) {
                await navigator.share({ title, url });
                return;
            }
            await navigator.clipboard.writeText(url);
            btn.textContent = 'Link copied';
        } catch (e) {
            if (e?.name === 'AbortError') return;   // they closed the share sheet
            btn.textContent = 'Could not share';
        }
        setTimeout(() => { btn.textContent = label; }, 2500);
    });
}

document.querySelectorAll('[data-share]').forEach(wireShareButton);
