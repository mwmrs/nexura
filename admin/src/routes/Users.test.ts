import { fireEvent, render, screen, within } from '@testing-library/svelte';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { REAUTH_REQUIRED } from '../lib/api/problem';
import { Router } from '../lib/router.svelte';
import { page, problem, signIn, stubApi, type Handler } from '../testing/api';
import { ID, medium } from '../testing/media';
import UserDetail from './UserDetail.svelte';
import UserList from './UserList.svelte';

function user(id: number, overrides: object = {}) {
  return {
    id,
    username: `user${id}`,
    email: `user${id}@example.org`,
    displayName: `Person ${id}`,
    slug: `person-${id}`,
    role: 'author',
    active: true,
    totpEnabled: true,
    invitationPending: false,
    lockedUntil: null,
    lastLoginAt: null,
    createdAt: '2026-01-01T00:00:00Z',
    version: 3,
    ...overrides,
  };
}

function detail(id: number, overrides: object = {}) {
  return { user: user(id, overrides), groups: [{ id: 9, name: 'Redaktion' }], activeSessions: 2 };
}

/** Like stubApi, but the user page's API token list is always empty. */
function stubUserApi(handler: Handler): Request[] {
  return stubApi((request, url) =>
    url.pathname.endsWith('/api-tokens')
      ? Response.json({ items: [], allowed: false })
      : handler(request, url),
  );
}

function showDetail(id: number) {
  history.replaceState(null, '', `/admin/users/${id}`);
  const router = new Router([]);
  render(UserDetail, { router, params: { id: String(id) } });
  return router;
}

describe('UserList', () => {
  beforeEach(() => signIn('admin'));
  afterEach(() => vi.unstubAllGlobals());

  it('filters by role and state', async () => {
    const requests = stubApi(() =>
      page([user(2, { invitationPending: true, totpEnabled: false })]),
    );
    history.replaceState(null, '', '/admin/users?role=author&state=inactive');
    render(UserList, { router: new Router([]) });

    const link = await screen.findByRole('link', { name: 'Person 2' });
    expect(link).toHaveAttribute('href', '/admin/users/2');
    expect(screen.getByText('Einladung offen')).toBeInTheDocument();
    const query = new URL(requests[0]!.url).searchParams;
    expect(query.get('role')).toBe('author');
    expect(query.get('active')).toBe('false');
  });

  it('invites a user', async () => {
    const requests = stubApi((request) =>
      request.method === 'POST' ? Response.json(detail(5)) : page([]),
    );
    history.replaceState(null, '', '/admin/users');
    render(UserList, { router: new Router([]) });

    await fireEvent.click(await screen.findByRole('button', { name: 'Einladen' }));
    const dialog = await screen.findByRole('dialog');
    await fireEvent.input(within(dialog).getByLabelText('E-Mail'), {
      target: { value: 'neu@example.org' },
    });
    await fireEvent.input(within(dialog).getByLabelText('Anzeigename'), {
      target: { value: 'Neu' },
    });
    await fireEvent.change(within(dialog).getByLabelText('Rolle'), { target: { value: 'editor' } });
    await fireEvent.click(within(dialog).getByRole('button', { name: 'Einladen' }));

    expect(await screen.findByRole('status')).toHaveTextContent('Die Einladung wurde verschickt.');
    const post = requests.find((r) => r.method === 'POST')!;
    expect(await post.json()).toEqual({
      email: 'neu@example.org',
      displayName: 'Neu',
      role: 'editor',
    });
  });
});

describe('UserDetail', () => {
  beforeEach(() => signIn('admin'));
  afterEach(() => vi.unstubAllGlobals());

  it('saves the account with its version', async () => {
    const requests = stubUserApi((request) =>
      request.method === 'PUT'
        ? Response.json(detail(2, { displayName: 'Neuer Name', version: 4 }))
        : Response.json(detail(2)),
    );
    showDetail(2);

    const name = await screen.findByLabelText('Anzeigename');
    expect(screen.getByRole('link', { name: 'Redaktion' })).toHaveAttribute(
      'href',
      '/admin/groups/9',
    );
    await fireEvent.input(name, { target: { value: 'Neuer Name' } });
    await fireEvent.click(screen.getByRole('button', { name: 'Speichern' }));

    expect(await screen.findByRole('heading', { name: 'Neuer Name' })).toBeInTheDocument();
    const put = requests.find((r) => r.method === 'PUT')!;
    expect(put.headers.get('If-Match')).toBe('"3"');
    expect(await put.json()).toMatchObject({
      displayName: 'Neuer Name',
      role: 'author',
      active: true,
    });
  });

  it('saves the author photo with the account', async () => {
    const requests = stubUserApi((request, url) => {
      if (url.pathname === '/api/v1/media') {
        return page([medium()]);
      }
      if (url.pathname === `/api/v1/media/${ID}`) {
        return Response.json(medium());
      }
      return request.method === 'PUT'
        ? Response.json({ ...detail(2, { version: 4 }), photoMediaId: ID })
        : Response.json(detail(2));
    });
    showDetail(2);

    await screen.findByLabelText('Anzeigename');
    await fireEvent.click(screen.getByRole('button', { name: 'Auswählen …' }));
    const dialog = await screen.findByRole('dialog');
    await fireEvent.click(await within(dialog).findByRole('button', { name: /strand\.jpg/ }));
    await fireEvent.click(within(dialog).getByRole('button', { name: 'Übernehmen' }));
    expect(requests.some((r) => r.method === 'PUT')).toBe(false);
    await fireEvent.click(screen.getByRole('button', { name: 'Speichern' }));

    expect(await screen.findByText('Gespeichert.')).toBeInTheDocument();
    const put = requests.find((r) => r.method === 'PUT')!;
    expect(await put.json()).toMatchObject({ photoMediaId: ID });
  });

  it('sends the browser to the re-authentication when the API asks for it', async () => {
    const assign = vi.fn();
    vi.stubGlobal('location', { ...location, pathname: '/admin/users/2', search: '', assign });
    stubUserApi((request) =>
      request.method === 'DELETE'
        ? problem(403, { type: REAUTH_REQUIRED })
        : Response.json(detail(2)),
    );
    showDetail(2);

    await fireEvent.click(await screen.findByRole('button', { name: 'Alle Sitzungen beenden' }));
    const dialog = await screen.findByRole('alertdialog');
    await fireEvent.click(within(dialog).getByRole('button', { name: 'Alle Sitzungen beenden' }));

    await vi.waitFor(() =>
      expect(assign).toHaveBeenCalledWith('/account/reauth?next=%2Fadmin%2Fusers%2F2'),
    );
  });

  it('asks for a new owner when the account still owns content', async () => {
    const deletes: Request[] = [];
    stubUserApi((request, url) => {
      if (request.method === 'DELETE') {
        deletes.push(request);
        return url.searchParams.has('reassignTo')
          ? new Response(null, { status: 204 })
          : problem(422, {
              errors: [
                { field: 'reassignTo', message: 'is required, the user still owns content' },
              ],
            });
      }
      if (url.pathname === '/api/v1/principals') {
        return Response.json([
          { type: 'user', id: 2, name: 'Person 2', readOnly: false },
          { type: 'user', id: 7, name: 'Bert', readOnly: false },
        ]);
      }
      return Response.json(detail(2));
    });
    const router = showDetail(2);

    await fireEvent.click(await screen.findByRole('button', { name: 'Löschen' }));
    await fireEvent.click(
      within(await screen.findByRole('alertdialog')).getByRole('button', { name: 'Löschen' }),
    );
    const dialog = await screen.findByRole('dialog');
    await fireEvent.focus(within(dialog).getByRole('searchbox', { name: 'Person suchen' }));
    // The account itself is not offered.
    await within(dialog).findByRole('button', { name: 'Bert' });
    expect(within(dialog).queryByRole('button', { name: 'Person 2' })).toBeNull();
    await fireEvent.click(within(dialog).getByRole('button', { name: 'Bert' }));
    await fireEvent.click(within(dialog).getByRole('button', { name: 'Löschen' }));

    await vi.waitFor(() => expect(router.pathname).toBe('/admin/users'));
    expect(new URL(deletes[1]!.url).searchParams.get('reassignTo')).toBe('7');
    expect(deletes[1]!.headers.get('If-Match')).toBe('"3"');
  });

  it('keeps admins from locking themselves out', async () => {
    signIn('admin', 2);
    stubUserApi(() => Response.json(detail(2)));
    showDetail(2);

    expect(await screen.findByLabelText('Rolle')).toBeDisabled();
    expect(screen.getByLabelText('Aktiv')).toBeDisabled();
    expect(screen.queryByRole('button', { name: 'Löschen' })).toBeNull();
    expect(screen.queryByRole('button', { name: '2FA zurücksetzen' })).toBeNull();
  });
});

describe('UserApiTokens', () => {
  beforeEach(() => signIn('admin'));
  afterEach(() => vi.unstubAllGlobals());

  it('issues a token, shows it once and revokes it', async () => {
    const summary = {
      id: 4,
      name: 'n8n',
      createdAt: '2026-12-01T00:00:00Z',
      expiresAt: '2027-12-01T00:00:00Z',
      lastUsedAt: null,
    };
    let items: object[] = [];
    const requests = stubApi((request) => {
      const path = new URL(request.url).pathname;
      if (path.endsWith('/api-tokens') && request.method === 'POST') {
        items = [summary];
        return Response.json({ token: 'nx_geheim', summary }, { status: 201 });
      }
      if (path.endsWith('/api-tokens/4')) {
        items = [];
        return new Response(null, { status: 204 });
      }
      if (path.endsWith('/api-tokens')) {
        return Response.json({ items, allowed: true });
      }
      return Response.json(detail(7, { role: 'contributor' }));
    });
    showDetail(7);

    expect(await screen.findByText('Keine API-Tokens.')).toBeInTheDocument();
    await fireEvent.click(screen.getByRole('button', { name: 'API-Token erstellen' }));
    const dialog = await screen.findByRole('dialog');
    await fireEvent.input(within(dialog).getByLabelText('Wofür?'), { target: { value: ' n8n ' } });
    await fireEvent.change(within(dialog).getByLabelText('Gültigkeit'), {
      target: { value: '90' },
    });
    await fireEvent.click(within(dialog).getByRole('button', { name: 'Erstellen' }));

    expect(await screen.findByDisplayValue('nx_geheim')).toBeInTheDocument();
    expect(await screen.findByText('n8n')).toBeInTheDocument();
    const post = requests.find((r) => r.method === 'POST')!;
    expect(await post.json()).toEqual({ name: 'n8n', days: 90 });

    await fireEvent.click(screen.getByRole('button', { name: 'Ausblenden' }));
    expect(screen.queryByDisplayValue('nx_geheim')).not.toBeInTheDocument();
    await fireEvent.click(screen.getByRole('button', { name: 'Widerrufen' }));
    const confirm = await screen.findByRole('alertdialog');
    await fireEvent.click(within(confirm).getByRole('button', { name: 'Widerrufen' }));
    expect(await screen.findByText('Keine API-Tokens.')).toBeInTheDocument();
    expect(requests.some((r) => r.method === 'DELETE')).toBe(true);
  });

  it('is hidden for roles that cannot have tokens', async () => {
    stubApi((request) =>
      new URL(request.url).pathname.endsWith('/api-tokens')
        ? Response.json({ items: [], allowed: false })
        : Response.json(detail(8, { role: 'editor' })),
    );
    showDetail(8);
    expect(await screen.findByRole('heading', { name: 'Person 8' })).toBeInTheDocument();
    expect(screen.queryByText('API-Tokens')).not.toBeInTheDocument();
  });
});
