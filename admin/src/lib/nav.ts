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
export const NAV: NavItem[] = [
  { label: 'nav.overview', path: '/', roles: ['admin', 'editor', 'author', 'contributor'] },
];

export function navFor(role: StaffRole, items: NavItem[] = NAV): NavItem[] {
  return items.filter((item) => item.roles.includes(role));
}
