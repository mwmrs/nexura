import type { components } from './api/schema';
import type { MessageKey } from './i18n/de';
import type { StaffRole } from './session.svelte';

type PluginPage = components['schemas']['PluginPage'];

export interface NavItem {
  label: MessageKey;
  /** Fixed text instead of `label`, for admin pages of plugins (from their descriptor). */
  text?: string;
  /** Path below /admin. */
  path: string;
  /** Who sees the entry; the backend checks again on every request. */
  roles: readonly StaffRole[];
}

/** Areas of SPEC §15; each milestone adds its entries. */
const STAFF: readonly StaffRole[] = ['admin', 'editor', 'author', 'contributor'];

export const NAV: NavItem[] = [
  { label: 'nav.overview', path: '/', roles: STAFF },
  { label: 'nav.posts', path: '/posts', roles: STAFF },
  { label: 'nav.pages', path: '/pages', roles: STAFF },
  { label: 'nav.media', path: '/media', roles: STAFF },
  { label: 'nav.categories', path: '/categories', roles: STAFF },
  { label: 'nav.tags', path: '/tags', roles: STAFF },
  { label: 'nav.menus', path: '/menus', roles: ['admin', 'editor'] },
  { label: 'nav.redirects', path: '/redirects', roles: ['admin', 'editor'] },
  { label: 'nav.users', path: '/users', roles: ['admin'] },
  { label: 'nav.groups', path: '/groups', roles: ['admin'] },
  { label: 'nav.themes', path: '/themes', roles: ['admin'] },
  { label: 'nav.plugins', path: '/plugins', roles: ['admin'] },
];

/** Whether the entry belongs to the current route, including its detail pages. */
export function isActive(item: NavItem, routePath: string | undefined): boolean {
  if (routePath === undefined) {
    return false;
  }
  return routePath === item.path || (item.path !== '/' && routePath.startsWith(item.path + '/'));
}

export function navFor(role: StaffRole, items: NavItem[] = NAV): NavItem[] {
  return items.filter((item) => item.roles.includes(role));
}

/** Route pattern of the plugins' admin pages (routes.ts). */
export const PLUGIN_PAGE_ROUTE = '/plugin/:plugin/:page';

/**
 * The path that {@link isActive} compares with: the route pattern, except for admin pages of
 * plugins, which share one route but have an entry each.
 */
export function activePath(
  match: { route: { path: string }; params: Record<string, string> } | null,
): string | undefined {
  if (match?.route.path === PLUGIN_PAGE_ROUTE) {
    return `/plugin/${match.params.plugin}/${match.params.page}`;
  }
  return match?.route.path;
}

/** Route of a plugin's admin page below /admin. */
export function pluginPagePath(page: PluginPage): string {
  return `/plugin/${page.plugin}/${page.path}`;
}

/**
 * Menu entries for the admin pages of enabled plugins; the server lists only those for the
 * user's role (GET /api/v1/auth/me).
 */
export function pluginNav(pages: readonly PluginPage[]): NavItem[] {
  return pages.map((page) => ({
    label: 'nav.plugins',
    text: page.title,
    path: pluginPagePath(page),
    roles: [],
  }));
}
