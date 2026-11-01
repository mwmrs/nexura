import { fireEvent, render, screen, within } from '@testing-library/svelte';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { Router } from '../lib/router.svelte';
import { page, problem, signIn, stubApi } from '../testing/api';
import ContentList from './ContentList.svelte';

function summary(id: number, overrides: object = {}) {
  return {
    id,
    type: 'post',
    status: 'draft',
    visibility: 'public',
    title: `Beitrag ${id}`,
    slug: `beitrag-${id}`,
    authorId: 7,
    authorName: 'Bert',
    publishedAt: null,
    updatedAt: '2026-10-01T10:00:00Z',
    version: id * 10,
    permissions: { write: true, delete: true, publish: true, manageAccess: true },
    ...overrides,
  };
}

function show(path: string) {
  history.replaceState(null, '', path);
  const router = new Router([]);
  render(ContentList, { router, type: 'post' });
  return router;
}

describe('ContentList', () => {
  beforeEach(() => signIn('editor'));
  afterEach(() => vi.unstubAllGlobals());

  it('loads the filters from the address and sends them to the API', async () => {
    const requests = stubApi((request, url) =>
      url.pathname === '/api/v1/contents' ? page([summary(1)]) : page([]),
    );
    show('/admin/posts?status=draft&q=katze&sort=title&dir=asc&page=2&bogus=1');

    expect(await screen.findByText('Beitrag 1')).toBeInTheDocument();
    const list = new URL(requests.find((r) => r.url.includes('/contents'))!.url);
    expect(Object.fromEntries(list.searchParams)).toEqual({
      type: 'post',
      status: 'draft',
      q: 'katze',
      sort: 'title',
      dir: 'asc',
      page: '2',
      size: '20',
    });
    expect(screen.getByRole('columnheader', { name: /Titel/ })).toHaveAttribute(
      'aria-sort',
      'ascending',
    );
  });

  it('changes the address when a filter changes', async () => {
    stubApi(() => page([summary(1)]));
    const router = show('/admin/posts?page=3');
    await screen.findByText('Beitrag 1');

    await fireEvent.change(screen.getByRole('combobox', { name: 'Sichtbarkeit' }), {
      target: { value: 'members' },
    });
    expect(location.search).toBe('?visibility=members');
    expect(router.query.get('visibility')).toBe('members');
  });

  it('moves a post to the trash with its version', async () => {
    const requests = stubApi((request) =>
      request.method === 'DELETE' ? new Response(null, { status: 204 }) : page([summary(1)]),
    );
    show('/admin/posts');

    await fireEvent.click(
      await screen.findByRole('button', { name: 'In den Papierkorb: Beitrag 1' }),
    );
    const dialog = await screen.findByRole('alertdialog');
    expect(dialog).toHaveTextContent('„Beitrag 1“ in den Papierkorb legen?');
    await fireEvent.click(within(dialog).getByRole('button', { name: 'In den Papierkorb' }));

    await vi.waitFor(() => expect(requests.some((r) => r.method === 'DELETE')).toBe(true));
    const trash = requests.find((r) => r.method === 'DELETE')!;
    expect(new URL(trash.url).pathname).toBe('/api/v1/contents/1');
    expect(trash.headers.get('If-Match')).toBe('"10"');
    expect(trash.headers.get('X-CSRF-Token')).toBe('token');
  });

  it('offers only the actions the viewer may take', async () => {
    stubApi(() =>
      page([
        summary(1, {
          permissions: { write: true, delete: false, publish: false, manageAccess: false },
        }),
        summary(2, { status: 'trash' }),
      ]),
    );
    show('/admin/posts?status=trash');

    await screen.findByText('Beitrag 1');
    expect(screen.queryByRole('button', { name: 'In den Papierkorb: Beitrag 1' })).toBeNull();
    expect(screen.getByRole('button', { name: 'Wiederherstellen: Beitrag 2' })).toBeInTheDocument();
    // Deleting for good is for admins only.
    expect(screen.queryByRole('button', { name: 'Endgültig löschen: Beitrag 2' })).toBeNull();
  });

  it('reports which entries a bulk action could not handle', async () => {
    const requests = stubApi((request, url) => {
      if (request.method === 'POST') {
        return url.pathname.endsWith('/2/restore') ? problem(409) : Response.json(summary(1));
      }
      return page([summary(1, { status: 'trash' }), summary(2, { status: 'trash' })]);
    });
    show('/admin/posts?status=trash');

    await fireEvent.click(
      await screen.findByRole('checkbox', { name: 'Alle auf dieser Seite auswählen' }),
    );
    const bulk = screen.getByRole('group', { name: 'Aktionen' });
    await fireEvent.click(within(bulk).getByRole('button', { name: 'Wiederherstellen' }));
    const dialog = await screen.findByRole('alertdialog');
    expect(dialog).toHaveTextContent('„Wiederherstellen“ für 2 Einträge');
    await fireEvent.click(within(dialog).getByRole('button', { name: 'Wiederherstellen' }));

    expect(await screen.findByText('1 Einträge erledigt.')).toBeInTheDocument();
    expect(screen.getByRole('alert')).toHaveTextContent(
      'Beitrag 2: Der Eintrag wurde inzwischen geändert',
    );
    const restores = requests.filter((r) => r.method === 'POST');
    expect(restores.map((r) => r.headers.get('If-Match'))).toEqual(['"10"', '"20"']);
  });

  it('shows a failed load', async () => {
    stubApi(() => problem(500));
    show('/admin/posts');
    expect(await screen.findByRole('alert')).toHaveTextContent(
      'Die Liste konnte nicht geladen werden.',
    );
  });
});
