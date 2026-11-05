import { fireEvent, render, screen, within } from '@testing-library/svelte';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { Router } from '../lib/router.svelte';
import { page, problem, signIn, stubApi } from '../testing/api';
import MenuDetail from './MenuDetail.svelte';
import MenuList from './MenuList.svelte';

const theme = {
  name: 'default',
  title: 'Standard',
  postLayouts: [],
  pageLayouts: [],
  menuLocations: [
    { name: 'primary', label: 'Hauptmenü' },
    { name: 'footer', label: 'Fußzeile' },
  ],
};

const url = (label: string, target: string, children: unknown[] = []) => ({
  label,
  targetType: 'url',
  url: target,
  openInNewTab: false,
  children,
});

const hauptmenue = {
  id: 3,
  name: 'Hauptmenü',
  location: 'primary',
  version: 2,
  items: [
    url('Start', '/'),
    {
      label: 'Über uns',
      targetType: 'content',
      targetId: 11,
      openInNewTab: false,
      target: { title: 'Über uns', kind: 'page', status: 'published', missing: false },
      children: [url('Team', '/team')],
    },
    {
      label: 'Intern',
      targetType: 'content',
      targetId: 12,
      openInNewTab: false,
      target: { missing: true },
      children: [],
    },
  ],
};

function api(handler?: (request: Request, url: URL) => Response | undefined) {
  return stubApi((request, url) => {
    const answer = handler?.(request, url);
    if (answer) {
      return answer;
    }
    if (url.pathname === '/api/v1/themes/active') {
      return Response.json(theme);
    }
    if (url.pathname === '/api/v1/menus/3') {
      return Response.json(hauptmenue);
    }
    return undefined;
  });
}

describe('Menus', () => {
  beforeEach(() => signIn('editor'));
  afterEach(() => vi.unstubAllGlobals());

  it('lists menus with the label of their location and creates one', async () => {
    const requests = api((request, url) => {
      if (url.pathname !== '/api/v1/menus') {
        return undefined;
      }
      return request.method === 'POST'
        ? Response.json({ id: 14, name: 'Service', items: [], version: 0 })
        : page([{ id: 3, name: 'Hauptmenü', location: 'primary', items: 5, version: 2 }]);
    });
    history.replaceState(null, '', '/admin/menus');
    const router = new Router([]);
    render(MenuList, { router });

    const row = (await screen.findByRole('link', { name: 'Hauptmenü' })).closest('tr')!;
    expect(row).toHaveTextContent('Hauptmenü');
    expect(await within(row).findByText('Hauptmenü', { selector: 'td' })).toBeInTheDocument();
    await fireEvent.click(screen.getByRole('button', { name: 'Neu' }));
    const dialog = await screen.findByRole('dialog');
    await fireEvent.input(within(dialog).getByLabelText('Name'), { target: { value: 'Service' } });
    await fireEvent.change(within(dialog).getByLabelText('Ort'), { target: { value: 'footer' } });
    await fireEvent.click(within(dialog).getByRole('button', { name: 'Anlegen' }));

    await vi.waitFor(() => expect(router.pathname).toBe('/admin/menus/14'));
    const post = requests.find((r) => r.method === 'POST')!;
    expect(await post.json()).toEqual({ name: 'Service', location: 'footer', items: [] });
  });

  it('shows the tree and marks targets that are missing', async () => {
    api();
    history.replaceState(null, '', '/admin/menus/3');
    render(MenuDetail, { router: new Router([]), params: { id: '3' } });

    expect(await screen.findByText('Seite: Über uns')).toBeInTheDocument();
    expect(screen.getByText('Ziel fehlt oder nicht sichtbar')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: '„Start“ nach oben' })).toBeDisabled();
    expect(screen.getByRole('button', { name: '„Team“ ausrücken' })).toBeEnabled();
    expect(screen.getByRole('button', { name: '„Start“ einrücken' })).toBeDisabled();
  });

  it('rearranges items and saves the whole tree with its version', async () => {
    const requests = api((request) =>
      request.method === 'PUT' ? Response.json({ ...hauptmenue, version: 3 }) : undefined,
    );
    history.replaceState(null, '', '/admin/menus/3');
    render(MenuDetail, { router: new Router([]), params: { id: '3' } });

    await fireEvent.click(await screen.findByRole('button', { name: '„Team“ ausrücken' }));
    await fireEvent.click(screen.getByRole('button', { name: '„Start“ nach unten' }));
    expect(screen.getByText('Es gibt ungespeicherte Änderungen.')).toBeInTheDocument();
    await fireEvent.click(screen.getByRole('button', { name: '„Intern“ entfernen' }));
    await fireEvent.click(screen.getByRole('button', { name: 'Speichern' }));

    expect(await screen.findByText('Gespeichert.')).toBeInTheDocument();
    const put = requests.find((r) => r.method === 'PUT')!;
    expect(put.headers.get('If-Match')).toBe('"2"');
    const body = await put.json();
    expect(body.name).toBe('Hauptmenü');
    expect(body.location).toBe('primary');
    expect(
      body.items.map((i: { label: string; children: unknown[] }) => [i.label, i.children.length]),
    ).toEqual([
      ['Über uns', 0],
      ['Start', 0],
      ['Team', 0],
    ]);
    expect(body.items[0]).toEqual({
      label: 'Über uns',
      targetType: 'content',
      targetId: 11,
      openInNewTab: false,
      children: [],
    });
  });

  it('adds an item for a page found by search', async () => {
    const requests = api((request, url) => {
      if (url.pathname === '/api/v1/contents') {
        return page([{ id: 21, type: 'page', status: 'draft', title: 'Kontakt' }]);
      }
      return request.method === 'PUT' ? Response.json(hauptmenue) : undefined;
    });
    history.replaceState(null, '', '/admin/menus/3');
    render(MenuDetail, { router: new Router([]), params: { id: '3' } });

    await fireEvent.click(await screen.findByRole('button', { name: 'Eintrag hinzufügen' }));
    const dialog = await screen.findByRole('dialog');
    await fireEvent.focus(within(dialog).getByLabelText('Beitrag oder Seite suchen'));
    await fireEvent.click(await within(dialog).findByRole('button', { name: /Kontakt/ }));
    // The label is taken from the title.
    expect(within(dialog).getByLabelText('Beschriftung')).toHaveValue('Kontakt');
    await fireEvent.click(within(dialog).getByRole('button', { name: 'Anlegen' }));

    expect(
      await screen.findByText('Seite: Kontakt (erscheint erst nach der Veröffentlichung)'),
    ).toBeInTheDocument();
    await fireEvent.click(screen.getByRole('button', { name: 'Speichern' }));
    const put = requests.find((r) => r.method === 'PUT')!;
    const body = await put.json();
    expect(body.items.at(-1)).toEqual({
      label: 'Kontakt',
      targetType: 'content',
      targetId: 21,
      openInNewTab: false,
      children: [],
    });
  });

  it('asks for a target before adding a link', async () => {
    api();
    history.replaceState(null, '', '/admin/menus/3');
    render(MenuDetail, { router: new Router([]), params: { id: '3' } });

    await fireEvent.click(await screen.findByRole('button', { name: 'Eintrag hinzufügen' }));
    const dialog = await screen.findByRole('dialog');
    await fireEvent.input(within(dialog).getByLabelText('Beschriftung'), {
      target: { value: 'Extern' },
    });
    await fireEvent.change(within(dialog).getByLabelText('Ziel'), { target: { value: 'url' } });
    await fireEvent.click(within(dialog).getByRole('button', { name: 'Anlegen' }));
    expect(await within(dialog).findByText('Bitte ein Ziel auswählen.')).toBeInTheDocument();
  });

  it('shows server errors at the item they belong to', async () => {
    api((request) =>
      request.method === 'PUT'
        ? problem(422, {
            errors: [{ field: 'items[1].children[0].url', message: 'must not be empty' }],
          })
        : undefined,
    );
    history.replaceState(null, '', '/admin/menus/3');
    render(MenuDetail, { router: new Router([]), params: { id: '3' } });

    await fireEvent.click(await screen.findByRole('button', { name: 'Speichern' }));
    const team = (await screen.findByText('Adresse darf nicht leer sein.')).closest('li')!;
    expect(team).toHaveTextContent('Team');
    expect(screen.getByText('Bitte die markierten Angaben prüfen.')).toBeInTheDocument();

    // After rearranging, the positions no longer match and the errors go.
    await fireEvent.click(screen.getByRole('button', { name: '„Team“ ausrücken' }));
    expect(screen.queryByText('Adresse darf nicht leer sein.')).toBeNull();
    expect(screen.queryByText('Bitte die markierten Angaben prüfen.')).toBeNull();
  });

  it('keeps working after an edited item moves away', async () => {
    api();
    history.replaceState(null, '', '/admin/menus/3');
    render(MenuDetail, { router: new Router([]), params: { id: '3' } });

    await fireEvent.click(await screen.findByRole('button', { name: '„Team“ bearbeiten' }));
    const dialog = await screen.findByRole('dialog');
    await fireEvent.input(within(dialog).getByLabelText('Beschriftung'), {
      target: { value: 'Das Team' },
    });
    await fireEvent.click(within(dialog).getByRole('button', { name: 'Speichern' }));
    await vi.waitFor(() => expect(screen.queryByRole('dialog')).toBeNull());

    await fireEvent.click(screen.getByRole('button', { name: '„Das Team“ ausrücken' }));
    await fireEvent.click(screen.getByRole('button', { name: '„Über uns“ entfernen' }));
    await fireEvent.click(screen.getByRole('button', { name: '„Das Team“ entfernen' }));
    expect(screen.queryByText('Das Team')).toBeNull();
    expect(screen.getByText('Start')).toBeInTheDocument();
  });

  it('reports a conflict', async () => {
    api((request) => (request.method === 'PUT' ? problem(409) : undefined));
    history.replaceState(null, '', '/admin/menus/3');
    render(MenuDetail, { router: new Router([]), params: { id: '3' } });

    await fireEvent.click(await screen.findByRole('button', { name: 'Speichern' }));
    expect(await screen.findByText(/inzwischen geändert/)).toBeInTheDocument();
  });
});
