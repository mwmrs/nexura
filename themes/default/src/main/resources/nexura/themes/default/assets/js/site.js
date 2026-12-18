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

  // Liveblog (plugin liveblog): new, changed and deleted entries without reloading, for signed-in
  // readers (the server renders the stream's address only for them). Each event carries the whole
  // entry as HTML, so it replaces the one with the same ID or is inserted by its time; the box
  // "Das Wichtigste in Kürze" follows. Without this script, reloading the page shows the news.
  const liveblog = document.querySelector('.nx-liveblog[data-liveblog-stream]');
  if (liveblog && 'EventSource' in window) {
    const entries = liveblog.querySelector('.nx-liveblog-entries');
    const empty = liveblog.querySelector('.nx-liveblog-empty');
    const status = liveblog.querySelector('.nx-liveblog-status');
    const after = Number(liveblog.dataset.liveblogAfter) || 0;
    const source = new EventSource(`${liveblog.dataset.liveblogStream}?after=${after}`);
    const read = (event) => {
      try {
        const data = JSON.parse(event.data);
        return data && typeof data === 'object' ? data : null;
      } catch {
        return null;
      }
    };
    // The server renders entries and the box with the theme's partials (liveblog-entry,
    // liveblog-highlights) and escapes every value; a template element never runs scripts.
    const parse = (html) => {
      const template = document.createElement('template');
      template.innerHTML = String(html ?? '');
      return template.content.firstElementChild;
    };
    const created = (item) => Date.parse(item.querySelector('time')?.getAttribute('datetime') ?? '') || 0;
    const refresh = () => {
      const any = entries.children.length > 0;
      entries.hidden = !any;
      if (empty) empty.hidden = any;
    };
    source.addEventListener('entry', (event) => {
      const entry = read(event);
      if (!entry || !Number.isInteger(entry.id)) return;
      const item = parse(entry.html);
      if (!item || item.id !== `eintrag-${entry.id}`) return;
      const existing = document.getElementById(item.id);
      if (existing && existing.parentElement === entries) {
        existing.replaceWith(item);
      } else {
        const when = created(item);
        const later = [...entries.children].find((other) => created(other) < when);
        entries.insertBefore(item, later ?? null);
      }
      refresh();
    });
    source.addEventListener('delete', (event) => {
      const entry = read(event);
      const existing = entry && Number.isInteger(entry.id) && document.getElementById(`eintrag-${entry.id}`);
      if (existing && existing.parentElement === entries) existing.remove();
      refresh();
    });
    source.addEventListener('highlights', (event) => {
      const data = read(event);
      const box = data && parse(data.html);
      const current = liveblog.querySelector('.nx-liveblog-highlights');
      if (box && current && box.classList.contains('nx-liveblog-highlights')) current.replaceWith(box);
    });
    source.addEventListener('closed', () => {
      source.close();
      liveblog.classList.add('is-closed');
      if (status) status.hidden = false;
    });
  }
})();
