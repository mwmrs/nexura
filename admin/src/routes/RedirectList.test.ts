import { fireEvent, render, screen, within } from '@testing-library/svelte';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { Router } from '../lib/router.svelte';
import { page, problem, signIn, stubApi } from '../testing/api';
import RedirectList from './RedirectList.svelte';

const alt = {
  id: 4,
  sourcePath: '/alter-pfad',
  targetPath: '/ueber-uns',
  statusCode: 301,
  hits: 12,
  createdAt: '2026-11-01T10:00:00Z',
  version: 1,
};
const weg = { ...alt, id: 5, sourcePath: '/geloescht', targetPath: undefined, statusCode: 410 };

describe('RedirectList', () => {
  beforeEach(() => signIn('editor'));
  afterEach(() => vi.unstubAllGlobals());

  it('lists redirects with their hits and searches in the query string', async () => {
    const requests = stubApi(() => page([alt, weg]));
    history.replaceState(null, '', '/admin/redirects?q=pfad');
    render(RedirectList, { router: new Router([]) });

    const row = (await screen.findByText('/alter-pfad')).closest('tr')!;
    expect(row).toHaveTextContent('/ueber-uns');
    expect(row).toHaveTextContent('12');
    expect(screen.getByText('(entfernt)')).toBeInTheDocument();
    expect(new URL(requests[0]!.url).searchParams.get('q')).toBe('pfad');
  });

  it('creates a 410 without target', async () => {
    const requests = stubApi((request) =>
      request.method === 'POST' ? Response.json(weg, { status: 201 }) : page([]),
    );
    history.replaceState(null, '', '/admin/redirects');
    render(RedirectList, { router: new Router([]) });

    await fireEvent.click(await screen.findByRole('button', { name: 'Neu' }));
    const dialog = await screen.findByRole('dialog');
    await fireEvent.input(within(dialog).getByLabelText('Alter Pfad'), {
      target: { value: ' /geloescht ' },
    });
    await fireEvent.input(within(dialog).getByLabelText('Ziel'), { target: { value: '/x' } });
    await fireEvent.change(within(dialog).getByLabelText('Art'), { target: { value: '410' } });
    expect(within(dialog).queryByLabelText('Ziel')).toBeNull();
    await fireEvent.click(within(dialog).getByRole('button', { name: 'Anlegen' }));

    expect(await screen.findByText('Gespeichert.')).toBeInTheDocument();
    const post = requests.find((r) => r.method === 'POST')!;
    expect(await post.json()).toEqual({ sourcePath: '/geloescht', statusCode: 410 });
  });

  it('edits with the version and shows field errors in German', async () => {
    const requests = stubApi((request) =>
      request.method === 'PUT'
        ? problem(422, { errors: [{ field: 'sourcePath', message: 'is a system path' }] })
        : page([alt]),
    );
    history.replaceState(null, '', '/admin/redirects');
    render(RedirectList, { router: new Router([]) });

    await fireEvent.click(await screen.findByRole('button', { name: 'Bearbeiten: /alter-pfad' }));
    const dialog = await screen.findByRole('dialog');
    await fireEvent.input(within(dialog).getByLabelText('Alter Pfad'), {
      target: { value: '/login' },
    });
    await fireEvent.click(within(dialog).getByRole('button', { name: 'Speichern' }));

    expect(
      await within(dialog).findByText(
        'Alter Pfad ist ein Pfad des Systems und kann nicht umgeleitet werden.',
      ),
    ).toBeInTheDocument();
    const put = requests.find((r) => r.method === 'PUT')!;
    expect(put.headers.get('If-Match')).toBe('"1"');
    expect(await put.json()).toEqual({
      sourcePath: '/login',
      targetPath: '/ueber-uns',
      statusCode: 301,
    });
  });

  it('keeps the content of a redirect to content', async () => {
    const inhalt = {
      ...alt,
      id: 6,
      sourcePath: '/index.php/alt',
      targetPath: '/2024/05/neu',
      contentId: 77,
      contentTitle: 'Neuer Beitrag',
    };
    const requests = stubApi((request) =>
      request.method === 'PUT' ? Response.json(inhalt) : page([inhalt]),
    );
    history.replaceState(null, '', '/admin/redirects');
    render(RedirectList, { router: new Router([]) });

    const row = (await screen.findByText('/index.php/alt')).closest('tr')!;
    expect(row).toHaveTextContent('Inhalt: Neuer Beitrag');
    expect(row).toHaveTextContent('/2024/05/neu');
    await fireEvent.click(screen.getByRole('button', { name: 'Bearbeiten: /index.php/alt' }));
    const dialog = await screen.findByRole('dialog');
    expect(within(dialog).getByLabelText('Ziel')).toHaveAttribute('readonly');
    await fireEvent.click(within(dialog).getByRole('button', { name: 'Speichern' }));

    expect(await screen.findByText('Gespeichert.')).toBeInTheDocument();
    const put = requests.find((r) => r.method === 'PUT')!;
    expect(await put.json()).toEqual({
      sourcePath: '/index.php/alt',
      contentId: 77,
      statusCode: 301,
    });
  });

  it('deletes after confirmation', async () => {
    const requests = stubApi((request) =>
      request.method === 'DELETE' ? new Response(null, { status: 204 }) : page([alt]),
    );
    history.replaceState(null, '', '/admin/redirects');
    render(RedirectList, { router: new Router([]) });

    await fireEvent.click(await screen.findByRole('button', { name: 'Löschen: /alter-pfad' }));
    const dialog = await screen.findByRole('alertdialog');
    await fireEvent.click(within(dialog).getByRole('button', { name: 'Löschen' }));
    await vi.waitFor(() => expect(requests.some((r) => r.method === 'DELETE')).toBe(true));
    const remove = requests.find((r) => r.method === 'DELETE')!;
    expect(remove.headers.get('If-Match')).toBe('"1"');
  });
});
