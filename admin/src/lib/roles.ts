import type { components } from './api/schema';

export type Role = components['schemas']['Role'];

/** All roles, highest first (SPEC §6.1). */
export const ROLES: readonly Role[] = ['admin', 'editor', 'author', 'contributor', 'member'];
