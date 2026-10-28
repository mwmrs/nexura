import { api, setCsrfToken } from './api/client';
import type { components } from './api/schema';

export type Me = components['schemas']['Me'];

/** Roles that may use the admin (SPEC §15); members are turned away. */
export const STAFF_ROLES = ['admin', 'editor', 'author', 'contributor'] as const;

export type StaffRole = (typeof STAFF_ROLES)[number];

export function isStaff(role: string): role is StaffRole {
  return (STAFF_ROLES as readonly string[]).includes(role);
}

/** The signed-in user; null while loading or after a 401 (then the login page is loading). */
export const session = $state<{ me: Me | null; logoutFailed: boolean }>({
  me: null,
  logoutFailed: false,
});

export async function loadSession(): Promise<Me | null> {
  const { data } = await api.GET('/api/v1/auth/me');
  session.me = data ?? null;
  setCsrfToken(data?.csrfToken ?? null);
  return session.me;
}

/** Ends the session; on failure (e.g. a stale token) the user stays and sees {@link LogoutError}. */
export async function logout(): Promise<void> {
  const { response } = await api.POST('/api/v1/auth/logout');
  session.logoutFailed = !response.ok;
  if (response.ok) {
    setCsrfToken(null);
    location.assign('/');
  }
}
