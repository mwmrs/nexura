import { afterEach, describe, expect, it } from 'vitest';
import { match, Router, type Route } from './router.svelte';

const page = () => Promise.resolve({ default: (() => {}) as never });
const routes: Route[] = [
  { path: '/', load: page },
  { path: '/posts', load: page },
  { path: '/posts/:id', load: page },
];

describe('match', () => {
  it('maps paths below /admin to routes', () => {
    expect(match(routes, '/admin')?.route.path).toBe('/');
    expect(match(routes, '/admin/')?.route.path).toBe('/');
    expect(match(routes, '/admin/posts')?.route.path).toBe('/posts');
    expect(match(routes, '/admin/posts/42')).toEqual({ route: routes[2], params: { id: '42' } });
  });

  it('decodes parameters', () => {
    expect(match(routes, '/admin/posts/a%20b')?.params).toEqual({ id: 'a b' });
  });

  it('finds nothing outside the admin or for unknown paths', () => {
    expect(match(routes, '/administration')).toBeNull();
    expect(match(routes, '/posts/42')).toBeNull();
    expect(match(routes, '/admin/posts/42/edit')).toBeNull();
  });
});

describe('Router', () => {
  let stop: (() => void) | undefined;

  afterEach(() => {
    stop?.();
    document.body.innerHTML = '';
    history.replaceState(null, '', '/');
  });

  function click(href: string, init: MouseEventInit = {}): MouseEvent {
    const link = document.createElement('a');
    link.href = href;
    document.body.append(link);
    const event = new MouseEvent('click', { bubbles: true, cancelable: true, button: 0, ...init });
    link.dispatchEvent(event);
    return event;
  }

  it('navigates admin links without reloading', () => {
    history.replaceState(null, '', '/admin/');
    const router = new Router(routes);
    stop = router.start();

    expect(click('/admin/posts/7').defaultPrevented).toBe(true);
    expect(location.pathname).toBe('/admin/posts/7');
    expect(router.current?.params).toEqual({ id: '7' });
  });

  it('leaves other links and modified clicks to the browser', () => {
    history.replaceState(null, '', '/admin/');
    const router = new Router(routes);
    stop = router.start();

    expect(click('/').defaultPrevented).toBe(false);
    expect(click('https://example.org/admin/posts').defaultPrevented).toBe(false);
    expect(click('/admin/posts', { ctrlKey: true }).defaultPrevented).toBe(false);
    expect(router.pathname).toBe('/admin/');
  });

  it('follows back and forward', () => {
    history.replaceState(null, '', '/admin/');
    const router = new Router(routes);
    stop = router.start();
    router.navigate('/admin/posts');

    history.replaceState(null, '', '/admin/');
    dispatchEvent(new PopStateEvent('popstate'));
    expect(router.pathname).toBe('/admin/');
  });

  it('keeps the query string and changes it', () => {
    history.replaceState(null, '', '/admin/posts?status=draft&page=3');
    const router = new Router(routes);
    stop = router.start();
    expect(router.query.get('status')).toBe('draft');

    router.setQuery({ q: 'katze' });
    expect(location.search).toBe('?status=draft&q=katze');
    router.setQuery({ page: '2' });
    expect(router.search).toBe('?status=draft&q=katze&page=2');
    router.setQuery({ status: '', q: null, page: null });
    expect(location.pathname + location.search).toBe('/admin/posts');
    expect(router.search).toBe('');
  });

  it('replaces the history entry on request', () => {
    history.replaceState(null, '', '/admin/posts');
    const router = new Router(routes);
    const length = history.length;
    router.setQuery({ q: 'a' }, { replace: true });
    router.setQuery({ q: 'ab' }, { replace: true });
    expect(history.length).toBe(length);
    expect(location.search).toBe('?q=ab');
  });

  it('asks the leave guard before leaving the page, not for query changes', () => {
    history.replaceState(null, '', '/admin/posts/7');
    const router = new Router(routes);
    stop = router.start();
    let allow = false;
    router.leaveGuard = () => allow;

    expect(click('/admin/posts').defaultPrevented).toBe(true);
    expect(location.pathname).toBe('/admin/posts/7');
    router.setQuery({ tab: 'seo' });
    expect(location.search).toBe('?tab=seo');
    router.navigate('/admin/posts/8', { force: true });
    expect(location.pathname).toBe('/admin/posts/8');
    allow = true;
    click('/admin/posts');
    expect(location.pathname).toBe('/admin/posts');
  });
});
