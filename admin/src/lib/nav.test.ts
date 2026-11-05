import { describe, expect, it } from 'vitest';
import { isActive, NAV, navFor, type NavItem } from './nav';

describe('navFor', () => {
  it('shows each role only its entries', () => {
    const items: NavItem[] = [
      { label: 'nav.overview', path: '/', roles: ['admin', 'editor', 'author', 'contributor'] },
      { label: 'nav.overview', path: '/users', roles: ['admin'] },
    ];
    expect(navFor('admin', items).map((item) => item.path)).toEqual(['/', '/users']);
    expect(navFor('contributor', items).map((item) => item.path)).toEqual(['/']);
  });

  it('shows user and group management only to admins', () => {
    expect(navFor('admin').map((item) => item.path)).toContain('/users');
    expect(navFor('editor').map((item) => item.path)).not.toContain('/users');
    expect(navFor('editor').map((item) => item.path)).not.toContain('/groups');
    expect(navFor('contributor').map((item) => item.path)).toContain('/posts');
  });

  it('shows menus and redirects to editors and admins', () => {
    for (const role of ['admin', 'editor'] as const) {
      expect(navFor(role).map((item) => item.path)).toEqual(
        expect.arrayContaining(['/menus', '/redirects']),
      );
    }
    for (const role of ['author', 'contributor'] as const) {
      expect(navFor(role).map((item) => item.path)).not.toContain('/menus');
      expect(navFor(role).map((item) => item.path)).not.toContain('/redirects');
    }
  });

  it('shows the media library to every staff role', () => {
    for (const role of ['admin', 'editor', 'author', 'contributor'] as const) {
      expect(navFor(role).map((item) => item.path)).toContain('/media');
    }
  });
});

describe('isActive', () => {
  const users = NAV.find((item) => item.path === '/users')!;
  const overview = NAV.find((item) => item.path === '/')!;

  it('marks the entry for its list and detail pages', () => {
    expect(isActive(users, '/users')).toBe(true);
    expect(isActive(users, '/users/:id')).toBe(true);
    expect(isActive(users, '/groups')).toBe(false);
    expect(isActive(overview, '/users')).toBe(false);
    expect(isActive(overview, '/')).toBe(true);
  });
});
