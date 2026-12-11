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
  // entry, so it replaces the one with the same ID or is inserted by its time. Without this script,
  // reloading the page shows the news.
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
        return data && Number.isInteger(data.id) ? data : null;
      } catch {
        return null;
      }
    };
    const element = (tag, className, text) => {
      const node = document.createElement(tag);
      if (className) node.className = className;
      if (text !== undefined) node.textContent = String(text);
      return node;
    };
    const render = (entry) => {
      const anchor = `eintrag-${entry.id}`;
      const item = element('li', 'nx-liveblog-entry');
      item.id = anchor;
      item.dataset.created = String(Date.parse(entry.createdIso) || 0);
      const article = element('article');
      const meta = element('header', 'nx-liveblog-meta');
      const link = element('a', 'nx-liveblog-time');
      link.href = `#${anchor}`;
      const time = element('time', null, entry.timeLabel);
      time.dateTime = String(entry.createdIso);
      link.append(time);
      meta.append(link, ' ', element('span', 'nx-liveblog-date', entry.dateLabel), ' ',
        element('span', 'nx-liveblog-author', entry.authorName));
      if (entry.edited) meta.append(' ', element('span', 'nx-liveblog-edited', 'bearbeitet'));
      const text = element('div', 'nx-liveblog-text');
      for (const paragraph of entry.paragraphs || []) {
        const p = element('p');
        (paragraph.lines || []).forEach((line, index) => {
          if (index > 0) p.append(element('br'));
          for (const segment of line.segments || []) {
            if (segment.href && /^https?:\/\//i.test(segment.href)) {
              const a = element('a', null, segment.text);
              a.href = segment.href;
              a.rel = 'noopener';
              p.append(a);
            } else {
              p.append(String(segment.text ?? ''));
            }
          }
        });
        text.append(p);
      }
      article.append(meta, text);
      item.append(article);
      return item;
    };
    const created = (item) => Number(item.dataset.created
      || Date.parse(item.querySelector('time')?.getAttribute('datetime') ?? '') || 0);
    const refresh = () => {
      const any = entries.children.length > 0;
      entries.hidden = !any;
      if (empty) empty.hidden = any;
    };
    source.addEventListener('entry', (event) => {
      const entry = read(event);
      if (!entry) return;
      const item = render(entry);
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
      const existing = entry && document.getElementById(`eintrag-${entry.id}`);
      if (existing && existing.parentElement === entries) existing.remove();
      refresh();
    });
    source.addEventListener('closed', () => {
      source.close();
      liveblog.classList.add('is-closed');
      if (status) status.hidden = false;
    });
  }
})();
