import { fireEvent, render, screen } from '@testing-library/svelte';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import App from './App.svelte';

function me(role: string) {
  return { id: 1, username: 'anna', displayName: 'Anna', role, csrfToken: 't' };
}

function renderWith(body: unknown) {
  vi.stubGlobal(
    'fetch',
    // Only the session; the overview's own requests answer 404 (it stays usable without them).
    vi.fn(async (request: Request) =>
      new URL(request.url).pathname === '/api/v1/auth/me'
        ? Response.json(body)
        : new Response(null, { status: 404 }),
    ),
  );
  return render(App);
}

describe('App', () => {
  beforeEach(() => history.replaceState(null, '', '/admin/'));
  afterEach(() => vi.unstubAllGlobals());

  it('shows the shell to editorial roles', async () => {
    await renderWith(me('editor'));
    expect(await screen.findByRole('navigation', { name: 'Hauptnavigation' })).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Übersicht' })).toHaveAttribute('aria-current', 'page');
    expect(await screen.findByText('Willkommen, Anna.')).toBeInTheDocument();
  });

  it('turns members away', async () => {
    await renderWith(me('member'));
    expect(await screen.findByRole('heading', { name: 'Kein Zugang' })).toBeInTheDocument();
    expect(screen.queryByRole('navigation')).toBeNull();
  });

  it('shows unknown admin paths as not found', async () => {
    history.replaceState(null, '', '/admin/gibt-es-nicht');
    await renderWith(me('admin'));
    expect(
      await screen.findByRole('heading', { name: 'Seite nicht gefunden' }),
    ).toBeInTheDocument();
  });

  it('stays and reports when logout fails', async () => {
    const fetch = vi.fn(async (request: Request) =>
      request.method === 'POST' ? new Response(null, { status: 403 }) : Response.json(me('member')),
    );
    vi.stubGlobal('fetch', fetch);
    render(App);
    await fireEvent.click(await screen.findByRole('button', { name: 'Abmelden' }));
    expect(await screen.findByRole('alert')).toHaveTextContent('Abmelden ist fehlgeschlagen');
    expect(fetch.mock.calls[1]![0].headers.get('X-CSRF-Token')).toBe('t');
  });
});
