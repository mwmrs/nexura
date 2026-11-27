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
  // by the Content-Security-Policy are accepted. Without this script, the link loads the page again
  // with ?embeds=1 and the server renders the players.
  const datawrapper = 'https://datawrapper.dwcdn.net/';
  const allowed = ['https://www.youtube-nocookie.com/embed/', 'https://player.vimeo.com/video/', datawrapper];

  // Datawrapper cannot see the header's light/dark switch, only the system setting. The render
  // flags dark=true|false force the page's scheme, transparent=true lets the chart sit on the theme's
  // surface instead of its own white or black box.
  const chartSrc = (src) => {
    if (!src.startsWith(datawrapper)) return src;
    const url = new URL(src);
    url.searchParams.set('dark', String(document.documentElement.dataset.colorScheme === 'dark'));
    url.searchParams.set('transparent', 'true');
    return url.href;
  };
  const updateCharts = () => {
    for (const frame of document.querySelectorAll('iframe.nx-embed-frame')) {
      const src = chartSrc(frame.src);
      if (src !== frame.src) frame.src = src;
    }
  };
  for (const embed of document.querySelectorAll('.nx-embed[data-nx-embed-src]')) {
    const src = embed.dataset.nxEmbedSrc;
    const button = embed.querySelector('.nx-embed-play');
    if (!button || !allowed.some((prefix) => src.startsWith(prefix))) continue;
    button.addEventListener('click', (event) => {
      event.preventDefault();
      const frame = document.createElement('iframe');
      frame.src = chartSrc(src);
      frame.title = embed.dataset.nxEmbedTitle || 'Eingebetteter Inhalt';
      frame.allow = 'autoplay; fullscreen; picture-in-picture';
      frame.allowFullscreen = true;
      frame.referrerPolicy = 'strict-origin-when-cross-origin';
      frame.className = 'nx-embed-frame';
      if (/^[0-9]{2,4}$/.test(embed.dataset.nxEmbedHeight || '')) {
        frame.height = embed.dataset.nxEmbedHeight;
      }
      embed.replaceChildren(frame);
    }, { once: true });
  }

  // Datawrapper charts report their real height; only messages from Datawrapper and only for one of
  // our frames are accepted. The height is set through CSSOM, which the CSP allows.
  window.addEventListener('message', (event) => {
    if (event.origin !== 'https://datawrapper.dwcdn.net' || !event.data || typeof event.data !== 'object') return;
    const heights = event.data['datawrapper-height'];
    if (!heights || typeof heights !== 'object') return;
    const height = Object.values(heights).find((value) => Number.isFinite(value));
    if (height === undefined || height < 50 || height > 5000) return;
    for (const frame of document.querySelectorAll('iframe.nx-embed-frame')) {
      if (frame.contentWindow === event.source) {
        frame.style.height = `${Math.round(height)}px`;
      }
    }
  });

  // Frames rendered by the server (?embeds=1) get the flags too, and all charts follow the switch.
  updateCharts();
  new MutationObserver(updateCharts).observe(document.documentElement,
    { attributes: true, attributeFilter: ['data-color-scheme'] });
})();
