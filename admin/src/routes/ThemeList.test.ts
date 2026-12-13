import { fireEvent, render, screen, within } from '@testing-library/svelte';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { forgetMedia } from '../lib/media/media';
import { page, problem, signIn, stubApi } from '../testing/api';
import { ID, medium } from '../testing/media';
import ThemeList from './ThemeList.svelte';

const standard = {
  name: 'default',
  title: 'Nexura Default',
  themeVersion: '1.0.0',
  builtIn: true,
  active: true,
  errors: [],
  settings: { showAuthorBox: true },
  settingsSchema: {
    type: 'object',
    properties: { showAuthorBox: { type: 'boolean', default: true, title: 'Autorenbox anzeigen' } },
    additionalProperties: false,
  },
  version: 0,
};
const plain = {
  name: 'plain',
  title: 'Nexura Plain',
  themeVersion: '1.0.0',
  builtIn: false,
  active: false,
  errors: [],
  settings: { accent: 'green' },
  settingsSchema: {
    type: 'object',
    properties: {
      accent: {
        type: 'string',
        enum: ['blue', 'green', 'red'],
        default: 'green',
        title: 'Akzentfarbe',
      },
    },
    additionalProperties: false,
  },
  version: 2,
};
const broken = {
  name: 'broken',
  title: 'broken',
  builtIn: false,
  active: false,
  errors: ['templates/index.html is missing'],
  settings: {},
  settingsSchema: {},
  version: 0,
};

describe('ThemeList', () => {
  beforeEach(() => signIn('admin'));
  afterEach(() => {
    vi.unstubAllGlobals();
    forgetMedia();
  });

  it('shows every theme collapsed with its state in the summary', async () => {
    stubApi(() => Response.json({ items: [standard, plain, broken] }));
    render(ThemeList);

    const heading = await screen.findByRole('heading', { name: /Nexura Default/ });
    const details = heading.closest('details')!;
    const summary = heading.closest('summary')!;
    expect(details).not.toHaveAttribute('open');
    expect(within(summary).getByText('Aktiv')).toBeInTheDocument();
    const invalid = screen.getByRole('heading', { name: /broken/ }).closest('summary')!;
    expect(within(invalid).getByText('Fehlerhaft')).toBeInTheDocument();

    await fireEvent.click(summary);
    expect(details).toHaveAttribute('open');
  });

  it('lists themes with their state, settings and errors', async () => {
    stubApi(() => Response.json({ items: [standard, plain, broken] }));
    render(ThemeList);

    const active = (await screen.findByRole('heading', { name: /Nexura Default/ })).closest(
      'details',
    )!;
    expect(within(active).getByText('Aktiv')).toBeInTheDocument();
    expect(within(active).queryByRole('button', { name: /Aktivieren/ })).toBeNull();
    expect(within(active).getByLabelText('Autorenbox anzeigen')).toBeChecked();

    const installed = screen.getByRole('heading', { name: /Nexura Plain/ }).closest('details')!;
    expect(within(installed).getByText('plain · Installiert')).toBeInTheDocument();
    expect(within(installed).getByLabelText('Akzentfarbe')).toHaveValue('green');
    expect(within(installed).getByText(/sobald das Theme aktiv ist/)).toBeInTheDocument();

    const invalid = screen.getByRole('heading', { name: /broken/ }).closest('details')!;
    expect(within(invalid).getByText('templates/index.html is missing')).toBeInTheDocument();
    expect(within(invalid).queryByRole('button')).toBeNull();
  });

  it('activates a theme and marks it as the active one', async () => {
    const requests = stubApi((request) =>
      request.method === 'PUT'
        ? Response.json({ ...plain, active: true })
        : Response.json({ items: [standard, plain] }),
    );
    render(ThemeList);

    await fireEvent.click(await screen.findByRole('button', { name: 'Aktivieren: Nexura Plain' }));

    expect(
      await screen.findByText('„Nexura Plain“ ist jetzt das aktive Theme.'),
    ).toBeInTheDocument();
    const put = requests.find((r) => r.method === 'PUT')!;
    expect(new URL(put.url).pathname).toBe('/api/v1/themes/active');
    expect(await put.json()).toEqual({ name: 'plain' });
    const previous = screen.getByRole('heading', { name: /Nexura Default/ }).closest('details')!;
    expect(
      within(previous).getByRole('button', { name: 'Aktivieren: Nexura Default' }),
    ).toBeInTheDocument();
  });

  it('sends a missing re-authentication to the confirmation page', async () => {
    const assign = vi.fn();
    vi.stubGlobal('location', { ...location, assign, pathname: '/admin/themes', search: '' });
    stubApi((request) =>
      request.method === 'PUT'
        ? problem(403, { type: 'urn:nexura:problem:reauth-required' })
        : Response.json({ items: [standard, plain] }),
    );
    render(ThemeList);

    await fireEvent.click(await screen.findByRole('button', { name: 'Aktivieren: Nexura Plain' }));

    await vi.waitFor(() =>
      expect(assign).toHaveBeenCalledWith('/account/reauth?next=%2Fadmin%2Fthemes'),
    );
  });

  it('saves settings with the version and shows field errors', async () => {
    const requests = stubApi((request) =>
      request.method === 'PUT'
        ? problem(422, {
            errors: [{ field: 'settings.accent', message: 'must be one of blue, green, red' }],
          })
        : Response.json({ items: [plain] }),
    );
    render(ThemeList);

    await fireEvent.change(await screen.findByLabelText('Akzentfarbe'), {
      target: { value: 'red' },
    });
    await fireEvent.click(
      screen.getByRole('button', { name: 'Einstellungen speichern: Nexura Plain' }),
    );

    await vi.waitFor(() => expect(requests.some((r) => r.method === 'PUT')).toBe(true));
    const put = requests.find((r) => r.method === 'PUT')!;
    expect(new URL(put.url).pathname).toBe('/api/v1/themes/plain/settings');
    expect(put.headers.get('If-Match')).toBe('"2"');
    expect(await put.json()).toEqual({ settings: { accent: 'red' } });
    expect(await screen.findByRole('alert')).toBeInTheDocument();
  });

  /** The design page with a site icon (or none); {@code save} answers the PUT. */
  function withIcon(mediaId: string | undefined, save: () => Response) {
    return stubApi((request, url) => {
      if (url.pathname === '/api/v1/site-icon') {
        return request.method === 'PUT' ? save() : Response.json({ mediaId });
      }
      if (url.pathname === '/api/v1/media') {
        return page([medium()]);
      }
      if (url.pathname === `/api/v1/media/${ID}`) {
        return Response.json(medium());
      }
      return Response.json({ items: [standard] });
    });
  }

  it('saves a picked site icon at once', async () => {
    const requests = withIcon(undefined, () => Response.json({ mediaId: ID }));
    render(ThemeList);

    expect(await screen.findByText('Kein Website-Symbol.')).toBeInTheDocument();
    await fireEvent.click(screen.getByRole('button', { name: 'Auswählen oder hochladen …' }));
    const dialog = await screen.findByRole('dialog');
    expect(within(dialog).getByLabelText('Sichtbarkeit neuer Dateien')).toHaveValue('public');
    await fireEvent.click(await within(dialog).findByRole('button', { name: /strand\.jpg/ }));
    await fireEvent.click(within(dialog).getByRole('button', { name: 'Übernehmen' }));

    expect(await screen.findByText('Gespeichert.')).toBeInTheDocument();
    expect(await screen.findByRole('img', { name: 'Ein Strand' })).toBeInTheDocument();
    const put = requests.find((r) => r.method === 'PUT')!;
    expect(new URL(put.url).pathname).toBe('/api/v1/site-icon');
    expect(await put.json()).toEqual({ mediaId: ID });
  });

  it('keeps the site icon and explains the rule when a change is refused', async () => {
    withIcon(ID, () =>
      problem(422, {
        errors: [
          { field: 'mediaId', message: 'must be between 180 and 1024 pixels wide and high' },
        ],
      }),
    );
    render(ThemeList);

    await fireEvent.click(await screen.findByRole('button', { name: 'Entfernen' }));

    expect(
      await screen.findByText(
        'Website-Symbol muss zwischen 180 und 1024 Pixel breit und hoch sein.',
      ),
    ).toBeInTheDocument();
    expect(await screen.findByRole('img', { name: 'Ein Strand' })).toBeInTheDocument();
  });
});
