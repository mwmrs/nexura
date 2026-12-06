import { cleanup, render, screen, within } from '@testing-library/svelte';
import { afterEach, describe, expect, it, vi } from 'vitest';
import type { components } from '../lib/api/schema';
import { page, problem, signIn, stubApi } from '../testing/api';
import Overview from './Overview.svelte';

type Data = components['schemas']['Overview'];

const COUNTS = { published: 12, scheduled: 1, pending: 0, draft: 3, trash: 2 };

function overview(extra: Partial<Data> = {}): Data {
  return {
    posts: COUNTS,
    pages: { ...COUNTS, published: 4 },
    media: { image: 1234, audio: 2, video: 0, pdf: 5 },
    terms: { categories: 3, tags: 17 },
    ...extra,
  };
}

const SYSTEM: Data['system'] = {
  version: '1.0.1-SNAPSHOT',
  commit: '6120851',
  builtAt: '2026-12-04T12:00:00Z',
  startedAt: '2026-12-04T12:05:00Z',
  java: '25.0.1+8',
  postgres: '18.1',
  schemaVersion: '26',
  storage: { endpoint: 'http://garage:3900', bucket: 'media', reachable: true },
  theme: { name: 'magazin', title: 'Magazin', version: '1.2.0' },
  pluginsEnabled: 1,
  pluginsInstalled: 2,
};

function api(data: Data | Response, servedEntry = '/admin/assets/index-AAA.js') {
  return stubApi((_request, url) => {
    if (url.pathname === '/admin/') {
      return new Response(`<script type="module" src="${servedEntry}"></script>`);
    }
    if (url.pathname === '/api/v1/overview') {
      return data instanceof Response ? data : Response.json(data);
    }
    if (url.pathname === '/api/v1/contents') {
      return url.searchParams.get('status') === 'draft'
        ? page([])
        : page([
            {
              id: 7,
              type: 'page',
              status: 'published',
              title: 'Über uns',
              updatedAt: '2026-12-03T10:00:00Z',
            },
          ]);
    }
  });
}

describe('Overview', () => {
  afterEach(() => {
    cleanup();
    vi.unstubAllGlobals();
  });

  it('shows content counts linked to the filtered lists', async () => {
    signIn('author', 5);
    const requests = api(overview());
    render(Overview);

    const table = within(await screen.findByRole('region', { name: 'Inhalte' }));
    expect(table.getByRole('link', { name: '12' })).toHaveAttribute(
      'href',
      '/admin/posts?status=published',
    );
    expect(table.getByRole('link', { name: '4' })).toHaveAttribute(
      'href',
      '/admin/pages?status=published',
    );
    const media = within(screen.getByRole('region', { name: 'Medien' }));
    expect(media.getByText('1.234')).toBeInTheDocument();
    expect(media.queryByText('Belegter Speicher')).not.toBeInTheDocument();
    expect(media.queryByText('KI-Alternativtexte')).not.toBeInTheDocument();

    const recent = within(await screen.findByRole('region', { name: 'Zuletzt bearbeitet' }));
    expect(await recent.findByRole('link', { name: 'Über uns' })).toHaveAttribute(
      'href',
      '/admin/pages/7',
    );
    expect(await screen.findByText('Keine offenen Entwürfe.')).toBeInTheDocument();
    const drafts = requests
      .map((r) => new URL(r.url))
      .find((u) => u.searchParams.get('status') === 'draft')!;
    expect(drafts.searchParams.get('author')).toBe('5');

    expect(screen.queryByRole('region', { name: 'Benutzer' })).not.toBeInTheDocument();
    expect(screen.queryByRole('region', { name: 'System' })).not.toBeInTheDocument();
  });

  it('shows accounts, storage and the system to admins', async () => {
    signIn('admin');
    api(
      overview({
        media: { image: 3, audio: 0, video: 0, pdf: 0, bytes: 2_500_000, missingAlt: 2 },
        redirects: 9,
        users: {
          admin: 1,
          editor: 2,
          author: 3,
          contributor: 0,
          member: 40,
          inactive: 1,
          locked: 0,
          invited: 2,
          groups: 4,
        },
        system: SYSTEM,
      }),
    );
    render(Overview);

    const media = within(await screen.findByRole('region', { name: 'Medien' }));
    expect(media.getByText('2,5 MB')).toBeInTheDocument();
    expect(media.getByRole('link', { name: 'Bilder ohne Alternativtext' })).toHaveAttribute(
      'href',
      '/admin/media?kind=image&alt=missing',
    );
    const users = within(screen.getByRole('region', { name: 'Benutzer' }));
    expect(users.getByRole('link', { name: 'Mitglied' })).toHaveAttribute(
      'href',
      '/admin/users?role=member&state=active',
    );
    const system = within(screen.getByRole('region', { name: 'System' }));
    expect(system.getByText('PostgreSQL 18.1 · Schema 26')).toBeInTheDocument();
    expect(system.getByText(/Garage http:\/\/garage:3900 · Bucket media/)).toBeInTheDocument();
    expect(system.getByText('erreichbar')).toBeInTheDocument();
    expect(system.getByText('Magazin 1.2.0')).toBeInTheDocument();
    expect(system.getByText('1 von 2 aktiviert')).toBeInTheDocument();
  });

  it('marks an unreachable object storage', async () => {
    signIn('admin');
    api(overview({ system: { ...SYSTEM, storage: { ...SYSTEM!.storage, reachable: false } } }));
    render(Overview);
    const system = within(await screen.findByRole('region', { name: 'System' }));
    expect(system.getByText('nicht erreichbar')).toHaveClass('text-red-700');
  });

  it('tells whether this tab runs the admin of the server build', async () => {
    const script = document.createElement('script');
    script.type = 'module';
    script.src = '/admin/assets/index-AAA.js';
    document.head.append(script);
    try {
      signIn('admin');
      api(overview({ system: SYSTEM }));
      render(Overview);
      const system = within(await screen.findByRole('region', { name: 'System' }));
      expect(system.getByText('6120851')).toBeInTheDocument();
      expect(await system.findByText('Aus demselben Build wie der Server.')).toBeInTheDocument();
      cleanup();

      api(overview({ system: SYSTEM }), '/admin/assets/index-BBB.js');
      render(Overview);
      const outdated = within(await screen.findByRole('region', { name: 'System' }));
      expect(await outdated.findByText(/Älter als der Server/)).toBeInTheDocument();
    } finally {
      script.remove();
    }
  });

  it('stays usable when the figures fail', async () => {
    signIn('contributor');
    api(problem(500));
    render(Overview);

    expect(await screen.findByRole('alert')).toHaveTextContent(
      'Die Zahlen konnten nicht geladen werden.',
    );
    expect(await screen.findByRole('region', { name: 'Zuletzt bearbeitet' })).toBeInTheDocument();
  });
});
