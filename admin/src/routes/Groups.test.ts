import { fireEvent, render, screen, within } from '@testing-library/svelte';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { Router } from '../lib/router.svelte';
import { page, problem, signIn, stubApi } from '../testing/api';
import GroupDetail from './GroupDetail.svelte';
import GroupList from './GroupList.svelte';

const redaktion = {
  id: 9,
  name: 'Redaktion',
  description: 'Alle Redakteure',
  members: [{ id: 2, username: 'bert', displayName: 'Bert', role: 'editor', active: true }],
  version: 4,
};

describe('Groups', () => {
  beforeEach(() => signIn('admin'));
  afterEach(() => vi.unstubAllGlobals());

  it('creates a group and opens it', async () => {
    const requests = stubApi((request) =>
      request.method === 'POST'
        ? Response.json({ ...redaktion, id: 12, members: [] })
        : page([{ id: 9, name: 'Redaktion', description: '', members: 1, version: 4 }]),
    );
    history.replaceState(null, '', '/admin/groups');
    const router = new Router([]);
    render(GroupList, { router });

    expect(await screen.findByRole('link', { name: 'Redaktion' })).toHaveAttribute(
      'href',
      '/admin/groups/9',
    );
    await fireEvent.click(screen.getByRole('button', { name: 'Neu' }));
    const dialog = await screen.findByRole('dialog');
    await fireEvent.input(within(dialog).getByLabelText('Name'), { target: { value: 'Vorstand' } });
    await fireEvent.click(within(dialog).getByRole('button', { name: 'Anlegen' }));

    await vi.waitFor(() => expect(router.pathname).toBe('/admin/groups/12'));
    const post = requests.find((r) => r.method === 'POST')!;
    expect(await post.json()).toEqual({ name: 'Vorstand', memberIds: [] });
  });

  it('adds and removes members', async () => {
    const requests = stubApi((request, url) => {
      if (url.pathname === '/api/v1/principals') {
        return Response.json([
          { type: 'user', id: 2, name: 'Bert', readOnly: false },
          { type: 'user', id: 5, name: 'Clara', readOnly: true },
        ]);
      }
      if (request.method === 'PUT') {
        return problem(422, { errors: [{ field: 'name', message: 'is already used' }] });
      }
      return Response.json(redaktion);
    });
    history.replaceState(null, '', '/admin/groups/9');
    render(GroupDetail, { router: new Router([]), params: { id: '9' } });

    const search = await screen.findByRole('searchbox', { name: 'Mitglied hinzufügen' });
    await fireEvent.focus(search);
    await fireEvent.click(await screen.findByRole('button', { name: /Clara/ }));
    // Bert is already a member and not offered again.
    expect(screen.queryByRole('button', { name: 'Bert' })).toBeNull();
    await fireEvent.click(screen.getByRole('button', { name: '„Bert“ entfernen' }));
    await fireEvent.click(screen.getByRole('button', { name: 'Speichern' }));

    expect(await screen.findByText('Name ist bereits vergeben.')).toBeInTheDocument();
    const put = requests.find((r) => r.method === 'PUT')!;
    expect(put.headers.get('If-Match')).toBe('"4"');
    expect(await put.json()).toEqual({
      name: 'Redaktion',
      description: 'Alle Redakteure',
      memberIds: [5],
    });
  });
});
