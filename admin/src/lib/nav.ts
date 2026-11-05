import type { MessageKey } from './i18n/de';
import type { StaffRole } from './session.svelte';

export interface NavItem {
  label: MessageKey;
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
