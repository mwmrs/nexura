import type { Component } from 'svelte';

/** Base path of the admin; must match `base` in vite.config.ts. */
export const BASE = '/admin';

export interface Route {
  /** Path below {@link BASE}, e.g. `/` or `/posts/:id`. */
  path: string;
  /** Lazy import, so each area becomes its own chunk (SPEC §15). */
  load: () => Promise<{ default: Component<any> }>;
}

export interface Match {
  route: Route;
  params: Record<string, string>;
}

/** Finds the route for a full location path such as `/admin/posts/42`. */
export function match(routes: Route[], pathname: string): Match | null {
  if (pathname !== BASE && !pathname.startsWith(BASE + '/')) {
    return null;
  }
  const parts = split(pathname.slice(BASE.length));
  for (const route of routes) {
    const pattern = split(route.path);
    if (pattern.length !== parts.length) {
      continue;
    }
    const params: Record<string, string> = {};
    const matches = pattern.every((segment, i) => {
      const part = parts[i]!;
      if (segment.startsWith(':')) {
        params[segment.slice(1)] = decodeURIComponent(part);
        return true;
      }
      return segment === part;
    });
    if (matches) {
      return { route, params };
    }
  }
  return null;
}

function split(path: string): string[] {
  return path.split('/').filter((segment) => segment !== '');
}

/** Client-side navigation with the History API; links inside the admin do not reload the page. */
export class Router {
  pathname = $state(location.pathname);

  constructor(readonly routes: Route[]) {}

  get current(): Match | null {
    return match(this.routes, this.pathname);
  }

  navigate(to: string): void {
    if (to !== location.pathname + location.search) {
      history.pushState(null, '', to);
    }
    this.pathname = location.pathname;
  }

  /** Listens to back/forward and intercepts clicks on admin links. Returns the cleanup. */
  start(): () => void {
    const onPop = () => (this.pathname = location.pathname);
    const onClick = (event: MouseEvent) => {
      const href = internalHref(event);
      if (href !== null) {
        event.preventDefault();
        this.navigate(href);
      }
    };
    addEventListener('popstate', onPop);
    document.addEventListener('click', onClick);
    return () => {
      removeEventListener('popstate', onPop);
      document.removeEventListener('click', onClick);
    };
  }
}

/** The path of a plain left click on a same-origin link into the admin, else null. */
function internalHref(event: MouseEvent): string | null {
  if (
    event.defaultPrevented ||
    event.button !== 0 ||
    event.metaKey ||
    event.ctrlKey ||
    event.shiftKey ||
    event.altKey
  ) {
    return null;
  }
  const anchor = (event.target as Element | null)?.closest('a');
  if (!anchor || anchor.target || anchor.hasAttribute('download')) {
    return null;
  }
  const url = new URL(anchor.href, location.href);
  if (
    url.origin !== location.origin ||
    (url.pathname !== BASE && !url.pathname.startsWith(BASE + '/'))
  ) {
    return null;
  }
  return url.pathname + url.search;
}
