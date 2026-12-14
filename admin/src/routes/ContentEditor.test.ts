import { cleanup, fireEvent, render, screen, within } from '@testing-library/svelte';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { Router } from '../lib/router.svelte';
import { forgetMedia } from '../lib/media/media';
import { page, problem, signIn, stubApi } from '../testing/api';
import { ID, medium } from '../testing/media';
import ContentEditor from './ContentEditor.svelte';

const DOC = {
  type: 'doc',
  content: [{ type: 'paragraph', content: [{ type: 'text', text: 'Hallo Welt' }] }],
};

function detail(overrides: object = {}) {
  return {
    id: 7,
    type: 'post',
    status: 'draft',
    visibility: 'public',
    aclInherit: false,
    title: 'Mein Beitrag',
    slug: 'mein-beitrag',
    body: DOC,
    legacyBody: false,
    authorId: 1,
    authorName: 'Anna',
    menuOrder: 0,
    commentsEnabled: true,
    seo: {},
    createdAt: '2026-10-01T10:00:00Z',
    updatedAt: '2026-10-01T10:00:00Z',
    termIds: [],
    version: 4,
    permissions: { write: true, delete: true, publish: true, manageAccess: true },
    ...overrides,
  };
}

/** Answers the editor's side requests; `content` handles the content item itself. */
function api(
  content: (request: Request) => Response | Promise<Response>,
  preview: () => Response = () =>
    Response.json({ url: '/preview/abc', expiresAt: '2026-10-02T08:30:00Z' }),
) {
  return stubApi((request, url) => {
    if (url.pathname === '/api/v1/contents/7/preview-token') {
      return preview();
    }
    if (
      url.pathname === '/api/v1/contents/7' ||
      (url.pathname === '/api/v1/contents' && request.method === 'POST')
    ) {
      return content(request);
    }
    if (url.pathname === '/api/v1/contents/7/autosave') {
      return request.method === 'PUT'
        ? Response.json({ title: 'x', updatedAt: '2026-10-02T08:00:00Z' })
        : new Response(null, { status: 204 });
    }
    if (url.pathname === '/api/v1/themes/active') {
      return Response.json({
        name: 'default',
        title: 'Default',
        postLayouts: [{ name: 'wide-hero', label: 'Großes Titelbild' }],
        pageLayouts: [],
      });
    }
    if (url.pathname === '/api/v1/terms') {
      return page([]);
    }
    if (url.pathname === '/api/v1/media') {
      return page([medium()]);
    }
    if (url.pathname === `/api/v1/media/${ID}`) {
      return Response.json(medium());
    }
  });
}

function show(path: string, params: { id?: string }) {
  history.replaceState(null, '', path);
  const router = new Router([]);
  render(ContentEditor, { router, params, type: 'post' });
  return router;
}

describe('ContentEditor', () => {
  // Unmount first: leaving the page autosaves (after the requests before it), which must
  // still hit the stub.
  afterEach(async () => {
    cleanup();
    await new Promise((resolve) => setTimeout(resolve, 0));
    vi.unstubAllGlobals();
    forgetMedia();
  });

  it('picks the featured image and saves it', async () => {
    signIn('editor');
    const requests = api((request) =>
      request.method === 'PUT'
        ? Response.json(detail({ featuredMediaId: ID, version: 5 }))
        : Response.json(detail()),
    );
    show('/admin/posts/7', { id: '7' });

    const section = await screen.findByRole('region', { name: 'Beitragsbild' });
    expect(within(section).getByText('Kein Beitragsbild.')).toBeInTheDocument();
    await fireEvent.click(within(section).getByRole('button', { name: 'Auswählen …' }));
    const dialog = await screen.findByRole('dialog');
    // Public content: uploads are public too.
    expect(within(dialog).getByLabelText('Sichtbarkeit neuer Dateien')).toHaveValue('public');
    await fireEvent.click(await within(dialog).findByRole('button', { name: /strand\.jpg/ }));
    await fireEvent.click(within(dialog).getByRole('button', { name: 'Übernehmen' }));

    expect(await within(section).findByRole('img', { name: 'Ein Strand' })).toHaveAttribute(
      'src',
      `/media/${ID}/w320.webp`,
    );
    await fireEvent.click(screen.getByRole('button', { name: 'Speichern' }));
    expect(await screen.findByText('Gespeichert.')).toBeInTheDocument();
    const put = requests.find((r) => r.method === 'PUT')!;
    expect(await put.json()).toMatchObject({ featuredMediaId: ID });
  });

  it('proposes protected uploads for content that is not public', async () => {
    signIn('editor');
    api(() => Response.json(detail({ visibility: 'members', featuredMediaId: ID })));
    show('/admin/posts/7', { id: '7' });

    const section = await screen.findByRole('region', { name: 'Beitragsbild' });
    await within(section).findByRole('img', { name: 'Ein Strand' });
    await fireEvent.click(within(section).getByRole('button', { name: 'Ändern …' }));
    const dialog = await screen.findByRole('dialog');
    expect(within(dialog).getByLabelText('Sichtbarkeit neuer Dateien')).toHaveValue('protected');
  });

  it('warns about public media in content that is not public', async () => {
    signIn('editor');
    api(() => Response.json(detail({ visibility: 'members', featuredMediaId: ID })));
    show('/admin/posts/7', { id: '7' });

    expect(await screen.findByText(/sehen auch Gäste.*strand\.jpg/)).toBeInTheDocument();
    await fireEvent.change(screen.getByLabelText('Sichtbarkeit'), { target: { value: 'public' } });
    await vi.waitFor(() => expect(screen.queryByText(/sehen auch Gäste/)).not.toBeInTheDocument());
  });

  it('starts new content with the default visibility', async () => {
    signIn('author');
    api(() => page([]));
    show('/admin/posts/new', {});

    expect(await screen.findByLabelText('Sichtbarkeit')).toHaveValue('members');
  });

  it('loads the content and saves it with its version', async () => {
    signIn('editor');
    const requests = api((request) =>
      request.method === 'PUT'
        ? Response.json(detail({ title: 'Neuer Titel', version: 5 }))
        : Response.json(detail()),
    );
    const router = show('/admin/posts/7', { id: '7' });

    const title = await screen.findByLabelText('Titel');
    expect(title).toHaveValue('Mein Beitrag');
    expect(await screen.findByText('Hallo Welt')).toBeInTheDocument();
    expect(screen.getByRole('option', { name: 'Großes Titelbild' })).toBeInTheDocument();

    await fireEvent.input(title, { target: { value: 'Neuer Titel' } });
    const confirm = vi.fn(() => false);
    vi.stubGlobal('confirm', confirm);
    expect(router.leaveGuard?.()).toBe(false);
    expect(confirm).toHaveBeenCalledOnce();
    await fireEvent.click(screen.getByRole('button', { name: 'Speichern' }));

    expect(await screen.findByText('Gespeichert.')).toBeInTheDocument();
    const put = requests.find((r) => r.method === 'PUT')!;
    expect(put.headers.get('If-Match')).toBe('"4"');
    expect(await put.json()).toMatchObject({ title: 'Neuer Titel', body: DOC, status: 'draft' });
  });

  it('has no unsaved changes after saving although the server reorders the JSON', async () => {
    signIn('editor');
    // Like jsonb: shorter keys first, so "text" comes before "type".
    const stored = {
      type: 'doc',
      content: [{ type: 'paragraph', content: [{ text: 'Hallo Welt', type: 'text' }] }],
    };
    const requests = api((request) =>
      request.method === 'PUT'
        ? Response.json(detail({ title: 'Neuer Titel', body: stored, version: 5 }))
        : Response.json(detail({ body: stored })),
    );
    const router = show('/admin/posts/7', { id: '7' });
    const title = await screen.findByLabelText('Titel');
    await screen.findByText('Hallo Welt');

    await fireEvent.input(title, { target: { value: 'Neuer Titel' } });
    await fireEvent.click(screen.getByRole('button', { name: 'Speichern' }));
    expect(await screen.findByText('Gespeichert.')).toBeInTheDocument();
    await new Promise((resolve) => setTimeout(resolve, 50));

    const confirm = vi.fn(() => false);
    vi.stubGlobal('confirm', confirm);
    expect(router.leaveGuard?.()).toBe(true);
    expect(confirm).not.toHaveBeenCalled();
    expect(screen.queryByText('Ungespeicherte Änderungen')).toBeNull();

    // Still noticed: a change after the save.
    await fireEvent.input(title, { target: { value: 'Noch neuer' } });
    expect(router.leaveGuard?.()).toBe(false);
    // Leaving the page must not autosave an unchanged text.
    await fireEvent.input(title, { target: { value: 'Neuer Titel' } });
    cleanup();
    await new Promise((resolve) => setTimeout(resolve, 0));
    expect(requests.filter((r) => r.url.endsWith('/autosave') && r.method === 'PUT')).toEqual([]);
  });

  it('saves the format of a post', async () => {
    signIn('editor');
    const requests = api((request) =>
      request.method === 'PUT'
        ? Response.json(detail({ format: 'commentary', version: 5 }))
        : Response.json(detail()),
    );
    show('/admin/posts/7', { id: '7' });

    const format = await screen.findByLabelText('Format');
    expect(format).toHaveValue('');
    await fireEvent.change(format, { target: { value: 'commentary' } });
    await fireEvent.click(screen.getByRole('button', { name: 'Speichern' }));

    expect(await screen.findByText('Gespeichert.')).toBeInTheDocument();
    const put = requests.find((r) => r.method === 'PUT')!;
    expect(await put.json()).toMatchObject({ format: 'commentary' });
  });

  it('offers no format for pages', async () => {
    signIn('editor');
    api(() => Response.json(detail({ type: 'page' })));
    history.replaceState(null, '', '/admin/pages/7');
    render(ContentEditor, { router: new Router([]), params: { id: '7' }, type: 'page' });

    expect(await screen.findByLabelText('Titel')).toHaveValue('Mein Beitrag');
    expect(screen.queryByLabelText('Format')).not.toBeInTheDocument();
  });

  it('has no unsaved changes right after loading', async () => {
    signIn('editor');
    const requests = api(() => Response.json(detail()));
    const router = show('/admin/posts/7', { id: '7' });

    expect(await screen.findByText('Hallo Welt')).toBeInTheDocument();
    await new Promise((resolve) => setTimeout(resolve, 50));
    const confirm = vi.fn(() => false);
    vi.stubGlobal('confirm', confirm);
    expect(screen.queryByText('Ungespeicherte Änderungen')).toBeNull();
    expect(router.leaveGuard?.()).toBe(true);
    expect(confirm).not.toHaveBeenCalled();
    expect(requests.filter((r) => r.method !== 'GET')).toEqual([]);
  });

  it('shows a conflict and offers to reload', async () => {
    signIn('editor');
    api((request) => (request.method === 'PUT' ? problem(409) : Response.json(detail())));
    show('/admin/posts/7', { id: '7' });

    await fireEvent.input(await screen.findByLabelText('Titel'), { target: { value: 'Anders' } });
    await fireEvent.click(screen.getByRole('button', { name: 'Speichern' }));

    expect(await screen.findByText(/inzwischen an anderer Stelle geändert/)).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Neu laden' })).toBeInTheDocument();
  });

  it('shows field errors from the server', async () => {
    signIn('editor');
    api((request) =>
      request.method === 'PUT'
        ? problem(422, { errors: [{ field: 'slug', message: 'is already used' }] })
        : Response.json(detail()),
    );
    show('/admin/posts/7', { id: '7' });

    await fireEvent.input(await screen.findByLabelText('Slug'), { target: { value: 'belegt' } });
    await fireEvent.click(screen.getByRole('button', { name: 'Speichern' }));

    expect(await screen.findByText('Slug ist bereits vergeben.')).toBeInTheDocument();
  });

  it('keeps an html block read-only for editors', async () => {
    signIn('editor');
    api(() =>
      Response.json(
        detail({ body: { type: 'doc', content: [{ type: 'html', attrs: { html: '<b>x</b>' } }] } }),
      ),
    );
    show('/admin/posts/7', { id: '7' });

    expect(await screen.findByText(/enthält einen HTML-Block/)).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Speichern' })).toBeDisabled();
    expect(screen.queryByRole('button', { name: 'Block einfügen' })).toBeNull();
  });

  it('hides access settings from those who may not change them', async () => {
    signIn('author');
    api(() =>
      Response.json(
        detail({
          permissions: { write: true, delete: true, publish: true, manageAccess: false },
        }),
      ),
    );
    show('/admin/posts/7', { id: '7' });

    expect(await screen.findByLabelText('Sichtbarkeit')).toBeDisabled();
    expect(screen.queryByRole('button', { name: 'Berechtigungen bearbeiten …' })).toBeNull();
  });

  it('creates new content and opens it', async () => {
    signIn('contributor');
    const requests = api(() => Response.json(detail()));
    const router = show('/admin/posts/new', {});

    expect(screen.getByRole('heading', { name: 'Neuer Beitrag' })).toBeInTheDocument();
    expect(screen.getByRole('option', { name: 'Veröffentlicht' })).toBeDisabled();
    expect(screen.queryByLabelText('Veröffentlichungszeitpunkt')).toBeNull();
    await fireEvent.input(screen.getByLabelText('Titel'), { target: { value: 'Entwurf' } });
    await fireEvent.click(screen.getByRole('button', { name: 'Speichern' }));

    await vi.waitFor(() => expect(router.pathname).toBe('/admin/posts/7'));
    const post = requests.find((r) => r.method === 'POST')!;
    expect(new URL(post.url).pathname).toBe('/api/v1/contents');
  });

  it('autosaves the latest text and then opens the preview in the new tab', async () => {
    signIn('author');
    const requests = api(() => Response.json(detail()));
    const tab = { opener: {}, location: { href: '' }, close: vi.fn() };
    const open = vi.fn(() => tab);
    vi.stubGlobal('open', open);
    show('/admin/posts/7', { id: '7' });

    const title = await screen.findByLabelText('Titel');
    await fireEvent.input(title, { target: { value: 'Noch nicht gesichert' } });
    await fireEvent.click(screen.getByRole('button', { name: 'Vorschau' }));

    await vi.waitFor(() => expect(tab.location.href).toBe('/preview/abc'));
    // The tab opens on the click itself; the address follows once the token is there.
    expect(open).toHaveBeenCalledOnce();
    expect(tab.opener).toBeNull();
    const writes = requests.filter((r) => r.method !== 'GET');
    expect(writes.map((r) => `${r.method} ${new URL(r.url).pathname}`)).toEqual([
      'PUT /api/v1/contents/7/autosave',
      'POST /api/v1/contents/7/preview-token',
    ]);
    expect(await writes[0]!.json()).toMatchObject({ title: 'Noch nicht gesichert' });
  });

  it('closes the tab again if there is no preview', async () => {
    signIn('author');
    api(
      () => Response.json(detail()),
      () => problem(404),
    );
    const tab = { opener: {}, location: { href: '' }, close: vi.fn() };
    vi.stubGlobal(
      'open',
      vi.fn(() => tab),
    );
    show('/admin/posts/7', { id: '7' });

    await fireEvent.click(await screen.findByRole('button', { name: 'Vorschau' }));
    expect(
      await screen.findByText('Die Vorschau konnte nicht geöffnet werden.'),
    ).toBeInTheDocument();
    expect(tab.close).toHaveBeenCalledOnce();
    expect(tab.location.href).toBe('');
  });

  it('offers no preview before the first save', async () => {
    signIn('author');
    api(() => Response.json(detail()));
    show('/admin/posts/new', {});
    expect(screen.getByLabelText('Titel')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Vorschau' })).toBeNull();
  });
});
