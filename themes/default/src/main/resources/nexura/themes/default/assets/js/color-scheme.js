// Light/dark switch (progressive enhancement). Loaded in <head> without defer, so that the stored
// choice is applied before the first paint. Without this file the site follows the system setting
// (prefers-color-scheme) and the switch stays hidden.
(() => {
  'use strict';
  const KEY = 'nexura-color-scheme';
  const root = document.documentElement;
  const system = window.matchMedia('(prefers-color-scheme: dark)');

  const stored = () => {
    try {
      const value = localStorage.getItem(KEY);
      return value === 'light' || value === 'dark' ? value : null;
    } catch {
      return null;
    }
  };
  const effective = () => stored() ?? (system.matches ? 'dark' : 'light');
  const toggles = () => document.querySelectorAll('.nx-color-scheme-toggle');
  const apply = (scheme) => {
    root.dataset.colorScheme = scheme;
    for (const toggle of toggles()) toggle.setAttribute('aria-pressed', String(scheme === 'dark'));
  };

  apply(effective());
  system.addEventListener('change', () => {
    if (!stored()) apply(effective());
  });

  document.addEventListener('DOMContentLoaded', () => {
    for (const toggle of toggles()) {
      toggle.hidden = false;
      toggle.addEventListener('click', () => {
        const next = root.dataset.colorScheme === 'dark' ? 'light' : 'dark';
        try {
          localStorage.setItem(KEY, next);
        } catch {
          // Storage blocked: the choice holds for this page only.
        }
        apply(next);
      });
    }
    apply(effective());
  });
})();
