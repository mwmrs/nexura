import { describe, expect, it, vi } from 'vitest';
import { CSRF_HEADER, loginUrl, sessionMiddleware } from './client';

function call(method: string, token: string | null) {
  const request = new Request('http://localhost/api/v1/x', { method });
  const middleware = sessionMiddleware(
    () => token,
    () => {},
  );
  return middleware.onRequest!({ request } as never) as Request;
}

describe('sessionMiddleware', () => {
  it('sends the CSRF token only with state-changing requests', () => {
    expect(call('GET', 'abc').headers.get(CSRF_HEADER)).toBeNull();
    expect(call('POST', 'abc').headers.get(CSRF_HEADER)).toBe('abc');
    expect(call('DELETE', 'abc').headers.get(CSRF_HEADER)).toBe('abc');
    expect(call('POST', null).headers.get(CSRF_HEADER)).toBeNull();
  });

  it('reports a missing session', () => {
    const onUnauthorized = vi.fn();
    const middleware = sessionMiddleware(() => null, onUnauthorized);
    middleware.onResponse!({ response: new Response(null, { status: 403 }) } as never);
    expect(onUnauthorized).not.toHaveBeenCalled();
    middleware.onResponse!({ response: new Response(null, { status: 401 }) } as never);
    expect(onUnauthorized).toHaveBeenCalledOnce();
  });
});

describe('loginUrl', () => {
  it('leads back to the admin page', () => {
    expect(loginUrl('/admin/posts?page=2')).toBe('/login?next=%2Fadmin%2Fposts%3Fpage%3D2');
  });
});
