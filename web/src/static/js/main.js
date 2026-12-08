window.toggleMenu = function () {
    const header = document.querySelector('.header');
    const open = header.classList.toggle('nav-open');
    const btn = header.querySelector('.hamburger');
    if (btn) btn.setAttribute('aria-expanded', open ? 'true' : 'false');
}
