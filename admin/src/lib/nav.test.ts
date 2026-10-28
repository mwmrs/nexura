import { describe, expect, it } from 'vitest';
import { navFor, type NavItem } from './nav';

describe('navFor', () => {
  it('shows each role only its entries', () => {
    const items: NavItem[] = [
      { label: 'nav.overview', path: '/', roles: ['admin', 'editor', 'author', 'contributor'] },
      { label: 'nav.overview', path: '/users', roles: ['admin'] },
    ];
    expect(navFor('admin', items).map((item) => item.path)).toEqual(['/', '/users']);
    expect(navFor('contributor', items).map((item) => item.path)).toEqual(['/']);
  });
});
