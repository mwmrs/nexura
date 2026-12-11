import { fireEvent, render, screen, within } from '@testing-library/svelte';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { Router } from '$admin/router.svelte';
import { signIn, stubApi } from '../../../admin/src/testing/api';
import Liveblog from './Liveblog.svelte';

const entry = {
  id: 11,
  body: '<b>kein HTML</b>\nzweite Zeile',
  authorName: 'Mia',
  createdAt: '2026-12-11T10:00:00Z',
};

function detail(overrides: Record<string, unknown> = {}) {
  return Response.json({
    id: 5,
    title: 'Wahlabend',
    status: 'published',
    url: '/2026/12/wahlabend',
    closed: false,
    maxLength: 20,
    entries: [entry],
    ...overrides,
  });
}

function open(path: string) {
  history.replaceState(null, '', path);
  return render(Liveblog, { router: new Router([]) });
}

describe('Liveblog', () => {
  beforeEach(() => signIn('author'));
  afterEach(() => vi.unstubAllGlobals());

  it('lists the liveblogs with links to their page', async () => {
    stubApi(() =>
      Response.json([
        {
          id: 5,
          title: 'Wahlabend',
          status: 'published',
          url: '/2026/12/wahlabend',
          closed: true,
          entryCount: 3,
        },
      ]),
    );
    open('/admin/plugin/liveblog/post');

    const link = await screen.findByRole('link', { name: /Wahlabend/ });
    expect(link).toHaveAttribute('href', '/admin/plugin/liveblog/post?id=5');
    expect(link).toHaveTextContent('3 Einträge');
    expect(link).toHaveTextContent('Beendet');
  });

  it('posts an entry and clears the text field', async () => {
    const requests = stubApi((request) =>
      request.method === 'POST' ? Response.json(entry, { status: 201 }) : detail(),
    );
    open('/admin/plugin/liveblog/post?id=5');

    const text = await screen.findByLabelText('Neuer Eintrag');
    await fireEvent.input(text, { target: { value: 'Erste Hochrechnung' } });
    await fireEvent.click(screen.getByRole('button', { name: 'Senden' }));

    expect(await screen.findByText('Eintrag gepostet.')).toBeInTheDocument();
    const post = requests.find((r) => r.method === 'POST')!;
    expect(new URL(post.url).pathname).toBe('/api/v1/plugins/liveblog/blogs/5/entries');
    expect(await post.json()).toEqual({ body: 'Erste Hochrechnung' });
    expect(text).toHaveValue('');
  });

  it('shows entries as text and blocks texts that are too long', async () => {
    stubApi(() => detail());
    open('/admin/plugin/liveblog/post?id=5');

    const item = (await screen.findByText(/kein HTML/)).closest('li')!;
    expect(item.querySelector('b')).toBeNull();
    expect(within(item).getByRole('button', { name: 'Bearbeiten' })).toBeInTheDocument();

    await fireEvent.input(screen.getByLabelText('Neuer Eintrag'), {
      target: { value: 'x'.repeat(21) },
    });
    expect(screen.getByText('Höchstens 20 Zeichen.')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Senden' })).toBeDisabled();
  });

  it('offers no text field for a closed liveblog, only reopening', async () => {
    stubApi(() => detail({ closed: true }));
    open('/admin/plugin/liveblog/post?id=5');

    expect(
      await screen.findByText('Der Liveblog ist beendet und nimmt keine neuen Einträge an.'),
    ).toBeInTheDocument();
    expect(screen.queryByLabelText('Neuer Eintrag')).toBeNull();
    expect(screen.getByRole('button', { name: 'Wieder öffnen' })).toBeInTheDocument();
  });

  it('explains a rejected entry', async () => {
    stubApi((request) =>
      request.method === 'POST' ? new Response(null, { status: 409 }) : detail(),
    );
    open('/admin/plugin/liveblog/post?id=5');

    await fireEvent.input(await screen.findByLabelText('Neuer Eintrag'), {
      target: { value: 'Zu spät' },
    });
    await fireEvent.click(screen.getByRole('button', { name: 'Senden' }));

    expect(
      await screen.findByText('Der Liveblog ist beendet und nimmt keine neuen Einträge an.'),
    ).toBeInTheDocument();
  });
});
