import { fireEvent, render, screen, within } from '@testing-library/svelte';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { Router } from '../lib/router.svelte';
import { page, problem, signIn, stubApi } from '../testing/api';
import TermList from './TermList.svelte';

const news = {
  id: 3,
  taxonomy: 'category',
  name: 'News',
  slug: 'news',
  description: '',
  parentId: null,
  posts: 4,
  version: 5,
};

function show(taxonomy: 'category' | 'tag' = 'category') {
  history.replaceState(null, '', '/admin/categories');
  render(TermList, { router: new Router([]), taxonomy });
}

describe('TermList', () => {
  afterEach(() => vi.unstubAllGlobals());

  it('hides the write actions from authors', async () => {
    signIn('author');
    stubApi(() => page([news]));
    show();
    expect(await screen.findByText('News')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Neu' })).toBeNull();
    expect(screen.queryByRole('button', { name: 'Bearbeiten: News' })).toBeNull();
  });

  it('creates a category and shows field errors in German', async () => {
    signIn('editor');
    let attempts = 0;
    const requests = stubApi((request) => {
      if (request.method === 'POST') {
        attempts++;
        return attempts === 1
          ? problem(422, { errors: [{ field: 'name', message: 'is already used' }] })
          : Response.json({ ...news, id: 4, name: 'Neu' });
      }
      return page([news]);
    });
    show();

    await fireEvent.click(await screen.findByRole('button', { name: 'Neu' }));
    const dialog = await screen.findByRole('dialog');
    await fireEvent.input(within(dialog).getByLabelText('Name'), { target: { value: ' News ' } });
    await fireEvent.change(within(dialog).getByLabelText('Übergeordnete Kategorie'), {
      target: { value: '3' },
    });
    await fireEvent.click(within(dialog).getByRole('button', { name: 'Anlegen' }));

    expect(await within(dialog).findByText('Name ist bereits vergeben.')).toBeInTheDocument();
    const body = await requests.find((r) => r.method === 'POST')!.json();
    expect(body).toEqual({ taxonomy: 'category', name: 'News', parentId: 3 });

    await fireEvent.click(within(dialog).getByRole('button', { name: 'Anlegen' }));
    expect(await screen.findByRole('status')).toHaveTextContent('Gespeichert.');
    await vi.waitFor(() => expect(screen.queryByRole('dialog')).toBeNull());
  });

  it('updates with the version and reports conflicts', async () => {
    signIn('admin');
    const requests = stubApi((request) => (request.method === 'PUT' ? problem(409) : page([news])));
    show();

    await fireEvent.click(await screen.findByRole('button', { name: 'Bearbeiten: News' }));
    const dialog = await screen.findByRole('dialog');
    expect(within(dialog).getByLabelText('Name')).toHaveValue('News');
    await fireEvent.click(within(dialog).getByRole('button', { name: 'Speichern' }));

    expect(await within(dialog).findByRole('alert')).toHaveTextContent('inzwischen geändert');
    const put = requests.find((r) => r.method === 'PUT')!;
    expect(new URL(put.url).pathname).toBe('/api/v1/terms/3');
    expect(put.headers.get('If-Match')).toBe('"5"');
  });
});
