import createClient, { type Middleware } from 'openapi-fetch';
import type { paths } from './schema';

/** Header that carries the session's CSRF token (ApiCsrfFilter). */
export const CSRF_HEADER = 'X-CSRF-Token';

const SAFE_METHODS = new Set(['GET', 'HEAD', 'OPTIONS']);

/**
 * Adds the CSRF token to state-changing requests and sends the user to the server-rendered
 * login when the session is missing or ended (401). Login, 2FA and re-auth stay on those pages.
 */
export function sessionMiddleware(
  token: () => string | null,
  onUnauthorized: () => void,
): Middleware {
  return {
    onRequest({ request }) {
      const value = token();
      if (!SAFE_METHODS.has(request.method) && value !== null) {
        request.headers.set(CSRF_HEADER, value);
      }
      return request;
    },
    onResponse({ response }) {
      if (response.status === 401) {
        onUnauthorized();
      }
      return response;
    },
  };
}

/** The login page that leads back to {@code path} afterwards. */
export function loginUrl(path: string): string {
  return '/login?next=' + encodeURIComponent(path);
}

let csrfToken: string | null = null;

export function setCsrfToken(token: string | null): void {
  csrfToken = token;
}

// fetch is looked up per call, so tests can stub it.
export const api = createClient<paths>({
  baseUrl: location.origin,
  fetch: (request) => fetch(request),
});

api.use(
  sessionMiddleware(
    () => csrfToken,
    () => location.assign(loginUrl(location.pathname + location.search)),
  ),
);
