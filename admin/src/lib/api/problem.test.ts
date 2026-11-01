import { afterEach, describe, expect, it, vi } from 'vitest';
import {
  fieldErrors,
  ifMatch,
  problemMessage,
  problemOf,
  reauthUrl,
  REAUTH_REQUIRED,
  send,
  versionOf,
} from './problem';

describe('problemOf', () => {
  it('reads type and field errors', () => {
    const problem = problemOf(new Response(null, { status: 422 }), {
      type: 'about:blank',
      errors: [{ field: 'name', message: 'is already used' }, { field: 1 }, 'x'],
    });
    expect(problem).toEqual({
      status: 422,
      type: 'about:blank',
      errors: [{ field: 'name', message: 'is already used' }],
    });
  });

  it('copes with empty bodies', () => {
    expect(problemOf(new Response(null, { status: 403 }), '')).toEqual({
      status: 403,
      type: 'about:blank',
      errors: [],
    });
  });
});

describe('messages', () => {
  it('translates known rules and keeps unknown ones', () => {
    const errors = fieldErrors({
      status: 422,
      type: 'about:blank',
      errors: [
        { field: 'name', message: 'must have at most 200 characters' },
        { field: 'name', message: 'is already used' },
        { field: 'slug', message: 'something new' },
      ],
    });
    expect(errors).toEqual({
      name: 'darf höchstens 200 Zeichen lang sein.',
      slug: 'something new',
    });
  });

  it('translates the pattern rules for usernames, slugs and parents', () => {
    const errors = fieldErrors({
      status: 422,
      type: 'about:blank',
      errors: [
        {
          field: 'username',
          message:
            'must have 1 to 64 letters, digits, dots, hyphens or underscores and start with a letter or digit',
        },
        {
          field: 'slug',
          message:
            'must consist of lower-case letters, digits and single hyphens (at most 200 characters)',
        },
        {
          field: 'parentId',
          message: 'must not be the category itself or one of its sub-categories',
        },
      ],
    });
    expect(errors.username).toMatch(/^muss 1 bis 64/);
    expect(errors.slug).toMatch(/höchstens 200 Zeichen/);
    expect(errors.parentId).toMatch(/^darf weder/);
  });

  it('names the general cause', () => {
    expect(problemMessage({ status: 409, type: 'about:blank', errors: [] })).toMatch(/inzwischen/);
    expect(problemMessage({ status: 500, type: 'about:blank', errors: [] })).toMatch(
      /fehlgeschlagen/,
    );
  });

  it('formats versions and re-auth links', () => {
    expect(ifMatch(42)).toBe('"42"');
    expect(reauthUrl('/admin/users/3?x=1')).toBe(
      '/account/reauth?next=%2Fadmin%2Fusers%2F3%3Fx%3D1',
    );
  });
});

describe('send', () => {
  afterEach(() => vi.unstubAllGlobals());

  it('sends the browser to the re-auth page when the API asks for it', async () => {
    const assign = vi.fn();
    vi.stubGlobal('location', { ...location, pathname: '/admin/users/3', search: '', assign });
    const outcome = await send(
      Promise.resolve({
        error: { type: REAUTH_REQUIRED },
        response: new Response(null, { status: 403 }),
      }),
    );
    expect(outcome.ok).toBe(false);
    expect(assign).toHaveBeenCalledWith('/account/reauth?next=%2Fadmin%2Fusers%2F3');
  });

  it('passes data through', async () => {
    const response = new Response(null);
    const outcome = await send(Promise.resolve({ data: 1, response }));
    expect(outcome).toEqual({ ok: true, data: 1, response });
  });
});

describe('versionOf', () => {
  it('reads the version from the ETag', () => {
    expect(versionOf(new Response(null, { headers: { ETag: '"7"' } }))).toBe(7);
    expect(versionOf(new Response(null, { headers: { ETag: 'W/"12"' } }))).toBe(12);
    expect(versionOf(new Response(null))).toBeNull();
  });
});
