import { vi } from 'vitest';
import { setCsrfToken } from '../lib/api/client';
import { session, type Me } from '../lib/session.svelte';

export type Handler = (
  request: Request,
  url: URL,
) => Response | undefined | Promise<Response | undefined>;

/** Stubs fetch for the API client; unhandled requests answer 404. Returns the recorded requests. */
export function stubApi(handler: Handler): Request[] {
  const requests: Request[] = [];
  vi.stubGlobal(
    'fetch',
    vi.fn(async (request: Request) => {
      requests.push(request.clone());
      return (await handler(request, new URL(request.url))) ?? new Response(null, { status: 404 });
    }),
  );
  return requests;
}

/** Signs in a staff user for component tests. */
export function signIn(role: string, id = 1, pluginPages: Me['pluginPages'] = []): Me {
  const me: Me = {
    id,
    username: 'anna',
    displayName: 'Anna',
    role,
    csrfToken: 'token',
    pluginPages,
    defaultVisibility: 'members',
    defaultMediaVisibility: 'protected',
    ai: { key: true, model: true },
  };
  session.me = me;
  setCsrfToken(me.csrfToken);
  return me;
}

export function problem(status: number, body: object = {}): Response {
  return new Response(JSON.stringify({ type: 'about:blank', title: 'x', status, ...body }), {
    status,
    headers: { 'Content-Type': 'application/problem+json' },
  });
}

export function page<T>(items: T[], total = items.length, page = 1, size = 20) {
  return Response.json({ items, total, page, size });
}
