// Progressive enhancement for the default theme. The site works without this file.
(() => {
  'use strict';
  document.documentElement.classList.add('js');

  // Collapsible header menu on small screens.
  for (const toggle of document.querySelectorAll('.site-header .nx-menu-toggle')) {
    const list = document.getElementById(toggle.getAttribute('aria-controls'));
    if (!list) continue;
    toggle.hidden = false;
    toggle.addEventListener('click', () => {
      const open = toggle.getAttribute('aria-expanded') !== 'true';
      toggle.setAttribute('aria-expanded', String(open));
      list.classList.toggle('is-open', open);
    });
  }

  // Video and chart embeds: load the player only after a click (SPEC §7.2). Only the hosts allowed
  // by the Content-Security-Policy are accepted.
  const allowed = ['https://www.youtube-nocookie.com/embed/', 'https://player.vimeo.com/video/',
    'https://datawrapper.dwcdn.net/'];
  for (const embed of document.querySelectorAll('.nx-embed[data-nx-embed-src]')) {
    const src = embed.dataset.nxEmbedSrc;
    const button = embed.querySelector('.nx-embed-play');
    if (!button || !allowed.some((prefix) => src.startsWith(prefix))) continue;
    // Without this script, the link loads the page again with ?embeds=1 (players rendered by the server).
    button.addEventListener('click', (event) => {
      event.preventDefault();
      const frame = document.createElement('iframe');
      frame.src = src;
      frame.title = embed.dataset.nxEmbedTitle || 'Eingebetteter Inhalt';
      frame.allow = 'autoplay; fullscreen; picture-in-picture';
      frame.allowFullscreen = true;
      frame.referrerPolicy = 'strict-origin-when-cross-origin';
      frame.className = 'nx-embed-frame';
      embed.replaceChildren(frame);
    }, { once: true });
  }
})();
