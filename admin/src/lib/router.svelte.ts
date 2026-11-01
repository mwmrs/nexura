import type { Component } from 'svelte';

/** Base path of the admin; must match `base` in vite.config.ts. */
export const BASE = '/admin';

export interface Route {
  /** Path below {@link BASE}, e.g. `/` or `/posts/:id`. */
  path: string;
  /** Lazy import, so each area becomes its own chunk (SPEC §15). */
  load: () => Promise<{ default: Component<any> }>;
  /** Fixed props for the page, e.g. the content type of a shared list component. */
  props?: Record<string, unknown>;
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
  /** The query string including `?`; list filters live here, so reload and back keep them. */
  search = $state(location.search);

  /**
   * Asked before a link or {@link navigate} leaves the current page, e.g. by the editor with
   * unsaved changes; false stays. Back and forward cannot be stopped (autosave covers them).
   */
  leaveGuard: (() => boolean) | null = null;

  constructor(readonly routes: Route[]) {}

  get current(): Match | null {
    return match(this.routes, this.pathname);
  }

  get query(): URLSearchParams {
    return new URLSearchParams(this.search);
  }

  /**
   * `replace` overwrites the current history entry, e.g. while typing into a search field;
   * `force` skips the {@link leaveGuard}.
   */
  navigate(to: string, { replace = false, force = false } = {}): void {
    const leaving = new URL(to, location.href).pathname !== this.pathname;
    if (leaving && !force && this.leaveGuard !== null && !this.leaveGuard()) {
      return;
    }
    if (to !== location.pathname + location.search) {
      if (replace) {
        history.replaceState(null, '', to);
      } else {
        history.pushState(null, '', to);
      }
    }
    this.sync();
  }

  /**
   * The current page with changed query parameters; empty values are removed. A filter change
   * starts again at the first page unless the patch sets `page` itself.
   */
  hrefWith(patch: Record<string, string | null | undefined>): string {
    const query = this.query;
    for (const [name, value] of Object.entries(patch)) {
      if (value === null || value === undefined || value === '') {
        query.delete(name);
      } else {
        query.set(name, value);
      }
    }
    if (!('page' in patch)) {
      query.delete('page');
    }
    const search = query.toString();
    return this.pathname + (search ? '?' + search : '');
  }

  setQuery(
    patch: Record<string, string | null | undefined>,
    options: { replace?: boolean } = {},
  ): void {
    this.navigate(this.hrefWith(patch), options);
  }

  /** Listens to back/forward and intercepts clicks on admin links. Returns the cleanup. */
  start(): () => void {
    const onPop = () => this.sync();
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

  private sync(): void {
    this.pathname = location.pathname;
    this.search = location.search;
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
