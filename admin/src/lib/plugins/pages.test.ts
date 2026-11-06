import { render, screen } from '@testing-library/svelte';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import App from '../../App.svelte';
import { activePath, isActive, NAV, PLUGIN_PAGE_ROUTE, pluginNav } from '../nav';
import { pluginComponent } from './pages';

/** The descriptors of the built-in plugins, as the server reads them. */
const DESCRIPTORS = import.meta.glob<string>(
  '../../../../plugins/*/src/main/resources/META-INF/nexura-plugin.json',
  {
    eager: true,
    query: '?raw',
    import: 'default',
  },
);

interface Descriptor {
  id: string;
  adminPages?: { path: string; title: string; component: string; tile?: string }[];
}

const moderation = {
  plugin: 'comments',
  path: 'moderation',
  title: 'Kommentare',
  component: 'Moderation',
  tile: 'ModerationTile',
};

function me(pluginPages: unknown[]) {
  return {
    id: 1,
    username: 'anna',
    displayName: 'Anna',
    role: 'editor',
    csrfToken: 't',
    pluginPages,
  };
}

function start(path: string, pluginPages: unknown[]) {
  history.replaceState(null, '', path);
  vi.stubGlobal(
    'fetch',
    vi.fn(async (request: Request) => {
      const url = new URL(request.url);
      if (url.pathname === '/api/v1/auth/me') {
        return Response.json(me(pluginPages));
      }
      if (url.pathname === '/api/v1/plugins/comments/moderation') {
        return Response.json({
          items: [],
          total: 0,
          page: 1,
          pageSize: 25,
          counts: { pending: 2, approved: 0, spam: 0, trash: 0 },
          canDelete: true,
        });
      }
      return new Response(null, { status: 404 });
    }),
  );
  return render(App);
}

describe('admin pages of plugins', () => {
  afterEach(() => vi.unstubAllGlobals());

  it('has a component for every page and tile that a descriptor declares', () => {
    const descriptors = Object.values(DESCRIPTORS).map((raw) => JSON.parse(raw) as Descriptor);
    expect(descriptors.map((d) => d.id)).toContain('comments');
    for (const descriptor of descriptors) {
      for (const page of descriptor.adminPages ?? []) {
        expect(pluginComponent(descriptor.id, page.component), page.component).toBeDefined();
        if (page.tile) {
          expect(pluginComponent(descriptor.id, page.tile), page.tile).toBeDefined();
        }
      }
    }
  });

  it('builds menu entries below /plugin, apart from the plugin management', () => {
    const [entry] = pluginNav([moderation]);
    expect(entry).toMatchObject({ text: 'Kommentare', path: '/plugin/comments/moderation' });
    const management = NAV.find((item) => item.path === '/plugins')!;
    expect(
      isActive(
        management,
        activePath({
          route: { path: PLUGIN_PAGE_ROUTE },
          params: { plugin: 'comments', page: 'moderation' },
        }),
      ),
    ).toBe(false);
  });

  describe('in the app', () => {
    beforeEach(() => history.replaceState(null, '', '/admin/'));

    it('shows the page with its menu entry', async () => {
      start('/admin/plugin/comments/moderation', [moderation]);
      expect(
        await screen.findByRole('heading', { name: 'Kommentare', level: 1 }),
      ).toBeInTheDocument();
      expect(screen.getByRole('link', { name: 'Kommentare' })).toHaveAttribute(
        'aria-current',
        'page',
      );
    });

    it('treats pages the server did not list as not found', async () => {
      start('/admin/plugin/comments/moderation', []);
      expect(
        await screen.findByRole('heading', { name: 'Seite nicht gefunden' }),
      ).toBeInTheDocument();
      expect(screen.queryByRole('link', { name: 'Kommentare' })).toBeNull();
    });

    it('shows the tiles on the overview', async () => {
      start('/admin/', [moderation]);
      expect(await screen.findByText('2 Kommentare warten auf Freigabe.')).toBeInTheDocument();
      expect(screen.getByRole('link', { name: 'Zur Moderation' })).toHaveAttribute(
        'href',
        '/admin/plugin/comments/moderation',
      );
    });
  });
});
