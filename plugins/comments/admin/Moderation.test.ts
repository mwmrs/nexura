import { fireEvent, render, screen, within } from '@testing-library/svelte';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { Router } from '$admin/router.svelte';
import { signIn, stubApi } from '../../../admin/src/testing/api';
import Moderation from './Moderation.svelte';

const comment = {
  id: 7,
  contentId: 3,
  contentTitle: 'Hallo Welt',
  contentType: 'post',
  contentStatus: 'published',
  contentUrl: '/2026/11/hallo-welt',
  depth: 0,
  authorName: 'Mia',
  body: '<b>kein HTML</b>\nzweite Zeile',
  status: 'pending',
  createdAt: '2026-11-06T10:00:00Z',
};

function page(items: unknown[], status = 'pending', canDelete = true) {
  return Response.json({
    items,
    total: items.length,
    page: 1,
    pageSize: 25,
    counts: {
      pending: status === 'pending' ? items.length : 0,
      approved: 4,
      spam: 1,
      trash: 0,
    },
    canDelete,
  });
}

function open(path: string) {
  history.replaceState(null, '', path);
  return render(Moderation, { router: new Router([]) });
}

describe('Moderation', () => {
  beforeEach(() => signIn('editor'));
  afterEach(() => vi.unstubAllGlobals());

  it('lists the waiting comments as text with counts per status', async () => {
    const requests = stubApi(() => page([comment]));
    open('/admin/plugin/comments/moderation');

    const item = (await screen.findByText(/kein HTML/)).closest('li')!;
    expect(item.querySelector('b')).toBeNull();
    expect(within(item).getByRole('link', { name: 'Hallo Welt' })).toHaveAttribute(
      'href',
      '/admin/posts/3',
    );
    expect(screen.getByRole('link', { name: /Freigegeben\s*4/ })).toBeInTheDocument();
    expect(screen.getByRole('link', { name: /Wartend\s*1/ })).toHaveAttribute(
      'aria-current',
      'page',
    );
    expect(within(item).queryByRole('button', { name: /Endgültig löschen/ })).toBeNull();
    const query = new URL(requests[0]!.url).searchParams;
    expect(query.get('status')).toBe('pending');
  });

  it('approves a comment and reloads', async () => {
    const requests = stubApi((request) =>
      request.method === 'PUT'
        ? Response.json({ ...comment, status: 'approved' })
        : page([comment]),
    );
    open('/admin/plugin/comments/moderation');

    await fireEvent.click(
      await screen.findByRole('button', {
        name: 'Freigeben: Kommentar von Mia',
      }),
    );

    expect(await screen.findByText('Ein Kommentar geändert.')).toBeInTheDocument();
    const put = requests.find((r) => r.method === 'PUT')!;
    expect(new URL(put.url).pathname).toBe('/api/v1/plugins/comments/moderation/7');
    expect(put.headers.get('X-CSRF-Token')).toBe('token');
    expect(await put.json()).toEqual({ status: 'approved' });
    expect(requests.filter((r) => r.method === 'GET')).toHaveLength(2);
  });

  it('deletes spam after confirmation, only where allowed', async () => {
    const spam = { ...comment, status: 'spam' };
    const requests = stubApi((request) =>
      request.method === 'DELETE' ? new Response(null, { status: 204 }) : page([spam], 'spam'),
    );
    open('/admin/plugin/comments/moderation?status=spam');

    await fireEvent.click(
      await screen.findByRole('button', {
        name: 'Endgültig löschen: Kommentar von Mia',
      }),
    );
    const dialog = await screen.findByRole('alertdialog');
    expect(
      within(dialog).getByText(/Antworten auf diese Kommentare werden mitgelöscht/),
    ).toBeInTheDocument();
    await fireEvent.click(within(dialog).getByRole('button', { name: 'Endgültig löschen' }));

    expect(await screen.findByText('Ein Kommentar geändert.')).toBeInTheDocument();
    expect(new URL(requests.find((r) => r.method === 'DELETE')!.url).pathname).toBe(
      '/api/v1/plugins/comments/moderation/7',
    );
  });

  it('offers no deleting to authors', async () => {
    stubApi(() => page([{ ...comment, status: 'spam' }], 'spam', false));
    open('/admin/plugin/comments/moderation?status=spam');

    await screen.findByText(/kein HTML/);
    expect(screen.queryByRole('button', { name: /Endgültig löschen/ })).toBeNull();
  });

  it('acts on the selection', async () => {
    const other = { ...comment, id: 8, authorName: 'Ben' };
    const requests = stubApi((request) =>
      request.method === 'PUT'
        ? Response.json({ ...comment, status: 'trash' })
        : page([comment, other]),
    );
    open('/admin/plugin/comments/moderation');

    await fireEvent.click(await screen.findByLabelText('Alle auswählen'));
    await fireEvent.click(screen.getByRole('button', { name: 'Papierkorb (2)' }));

    expect(await screen.findByText('2 Kommentare geändert.')).toBeInTheDocument();
    expect(requests.filter((r) => r.method === 'PUT').map((r) => new URL(r.url).pathname)).toEqual([
      '/api/v1/plugins/comments/moderation/7',
      '/api/v1/plugins/comments/moderation/8',
    ]);
  });
});
