import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { problem, signIn, stubApi } from '../../testing/api';
import { ContentDraft } from './draft.svelte';

const DOC = {
  type: 'doc',
  content: [{ type: 'paragraph', content: [{ type: 'text', text: 'Hallo' }] }],
};

function detail(overrides: Record<string, unknown> = {}) {
  return {
    id: 7,
    type: 'post',
    status: 'published',
    visibility: 'public',
    aclInherit: false,
    title: 'Titel',
    slug: 'titel',
    excerpt: 'Kurz',
    body: DOC,
    legacyBody: false,
    authorId: 1,
    authorName: 'Anna',
    menuOrder: 0,
    layout: 'wide-hero',
    format: 'analysis',
    commentsEnabled: true,
    seo: { title: 'SEO' },
    publishedAt: '2026-10-01T10:15:30.500Z',
    createdAt: '2026-10-01T10:00:00Z',
    updatedAt: '2026-10-01T10:00:00Z',
    termIds: [3],
    version: 4,
    permissions: { write: true, delete: true, publish: true, manageAccess: true },
    ...overrides,
  };
}

function withTag(body: object, version: number): Response {
  return Response.json(body, { headers: { ETag: `"${version}"` } });
}

describe('ContentDraft', () => {
  beforeEach(() => {
    signIn('editor');
  });

  afterEach(() => {
    vi.useRealTimers();
  });

  it('loads the content and saves every field with If-Match', async () => {
    const requests = stubApi((request, url) => {
      if (url.pathname === '/api/v1/contents/7' && request.method === 'GET') {
        return withTag(detail(), 4);
      }
      if (url.pathname === '/api/v1/contents/7/autosave') {
        return new Response(null, { status: 204 });
      }
      if (request.method === 'PUT') {
        return withTag(detail({ title: 'Neu', version: 5 }), 5);
      }
    });
    const draft = new ContentDraft('post', false);
    await draft.load(7);
    expect(draft.dirty).toBe(false);
    expect(draft.form.status).toBe('published');

    draft.form.title = 'Neu';
    expect(draft.dirty).toBe(true);
    expect(await draft.save()).toBe(true);

    const put = requests.find((r) => r.method === 'PUT')!;
    expect(put.headers.get('If-Match')).toBe('"4"');
    expect(await put.json()).toEqual({
      type: 'post',
      title: 'Neu',
      slug: 'titel',
      excerpt: 'Kurz',
      body: DOC,
      status: 'published',
      visibility: 'public',
      menuOrder: 0,
      layout: 'wide-hero',
      format: 'analysis',
      commentsEnabled: true,
      seo: { title: 'SEO', noindex: false },
      // Unchanged: keeps its seconds although the input has minutes only.
      publishedAt: '2026-10-01T10:15:30.500Z',
      termIds: [3],
    });
    expect(draft.version).toBe(5);
    expect(draft.dirty).toBe(false);
  });

  it("takes the editor's form of the loaded text as unchanged", async () => {
    stubApi((request, url) =>
      url.pathname === '/api/v1/contents/7'
        ? withTag(
            detail({
              body: { ...DOC, content: [{ type: 'paragraph', attrs: { textAlign: null } }] },
            }),
            4,
          )
        : new Response(null, { status: 204 }),
    );
    const draft = new ContentDraft('post', false);
    await draft.load(7);
    draft.adopt({ type: 'doc', content: [{ type: 'paragraph' }] });
    expect(draft.dirty).toBe(false);
    draft.changed();
    expect(await draft.autosave()).toBeUndefined();

    draft.form.body = DOC;
    expect(draft.dirty).toBe(true);
  });

  it('creates new content without If-Match', async () => {
    const requests = stubApi((request) =>
      request.method === 'POST' ? withTag(detail({ id: 9, status: 'draft' }), 0) : undefined,
    );
    const draft = new ContentDraft('page', false);
    draft.form.title = 'Seite';
    expect(await draft.save()).toBe(true);
    expect(draft.id).toBe(9);
    expect(requests[0]!.headers.get('If-Match')).toBeNull();
    const body = await requests[0]!.json();
    expect(body).toMatchObject({
      type: 'page',
      title: 'Seite',
      aclInherit: false,
      status: 'draft',
    });
    expect(body).not.toHaveProperty('body');
  });

  it('keeps the text as autosave when the version is stale', async () => {
    const requests = stubApi((request, url) => {
      if (url.pathname === '/api/v1/contents/7' && request.method === 'GET') {
        return withTag(detail(), 4);
      }
      if (url.pathname === '/api/v1/contents/7/autosave' && request.method === 'GET') {
        return new Response(null, { status: 204 });
      }
      if (url.pathname === '/api/v1/contents/7/autosave') {
        return Response.json({ title: 'Mein Stand', body: DOC, updatedAt: '2026-10-02T08:00:00Z' });
      }
      if (request.method === 'PUT') {
        return problem(409);
      }
    });
    const draft = new ContentDraft('post', false);
    await draft.load(7);
    draft.form.title = 'Mein Stand';

    expect(await draft.save()).toBe(false);
    expect(draft.conflict).toBe(true);
    const autosave = requests.find((r) => r.url.endsWith('/autosave') && r.method === 'PUT')!;
    expect(await autosave.json()).toMatchObject({ title: 'Mein Stand' });
    expect(draft.autosavedAt).toBe('2026-10-02T08:00:00Z');
  });

  it('autosaves after a pause and offers a differing autosave on load', async () => {
    vi.useFakeTimers();
    let stored: unknown = null;
    const requests = stubApi(async (request, url) => {
      if (url.pathname === '/api/v1/contents/7') {
        return withTag(detail(), 4);
      }
      if (request.method === 'GET') {
        return stored ? Response.json(stored) : new Response(null, { status: 204 });
      }
      if (request.method === 'PUT') {
        stored = { ...(await request.json()), updatedAt: '2026-10-02T08:00:00Z' };
        return Response.json(stored);
      }
      if (request.method === 'DELETE') {
        stored = null;
        return new Response(null, { status: 204 });
      }
    });
    const draft = new ContentDraft('post', false, 1000);
    await draft.load(7);
    draft.form.title = 'Zwischenstand';
    draft.changed();
    draft.changed();
    await vi.advanceTimersByTimeAsync(1000);
    expect(requests.filter((r) => r.method === 'PUT')).toHaveLength(1);

    // Unchanged since: no second request.
    draft.changed();
    await vi.advanceTimersByTimeAsync(1000);
    expect(requests.filter((r) => r.method === 'PUT')).toHaveLength(1);

    const again = new ContentDraft('post', false);
    await again.load(7);
    expect(again.offer?.title).toBe('Zwischenstand');
    again.restore();
    expect(again.form.title).toBe('Zwischenstand');
    expect(again.dirty).toBe(true);
    expect(again.offer).toBeNull();

    const third = new ContentDraft('post', false);
    await third.load(7);
    await third.discard();
    expect(requests.at(-1)!.method).toBe('DELETE');
  });

  it('waits for a running autosave before saving', async () => {
    let release: () => void = () => {};
    const order: string[] = [];
    stubApi(async (request, url) => {
      if (url.pathname === '/api/v1/contents/7' && request.method === 'GET') {
        return withTag(detail(), 4);
      }
      if (url.pathname === '/api/v1/contents/7/autosave' && request.method === 'GET') {
        return new Response(null, { status: 204 });
      }
      if (url.pathname.endsWith('/autosave')) {
        await new Promise<void>((resolve) => (release = resolve));
        order.push('autosave');
        return Response.json({ title: 'x', updatedAt: '2026-10-02T08:00:00Z' });
      }
      order.push('save');
      return withTag(detail({ version: 5 }), 5);
    });
    const draft = new ContentDraft('post', false);
    await draft.load(7);
    draft.form.title = 'Neu';
    const autosave = draft.autosave();
    const saved = draft.save();
    await new Promise((resolve) => setTimeout(resolve, 0));
    release();
    await Promise.all([autosave, saved]);
    expect(order).toEqual(['autosave', 'save']);
  });

  it('blocks saving an html block for non-admins and invalid blocks for everyone', async () => {
    const html = { type: 'doc', content: [{ type: 'html', attrs: { html: '<b>x</b>' } }] };
    stubApi((request, url) =>
      url.pathname === '/api/v1/contents/7'
        ? withTag(detail({ body: html }), 4)
        : new Response(null, { status: 204 }),
    );
    const editor = new ContentDraft('post', false);
    await editor.load(7);
    expect(editor.htmlBlocked).toBe(true);
    expect(editor.canSave).toBe(false);
    expect(await editor.save()).toBe(false);

    const admin = new ContentDraft('post', true);
    await admin.load(7);
    expect(admin.canSave).toBe(true);
    admin.form.body = {
      type: 'doc',
      content: [{ type: 'embed', attrs: { url: 'https://example.org' } }],
    };
    expect(admin.issues).toEqual(['embedUrl']);
    expect(admin.canSave).toBe(false);
  });

  it('is read-only without write permission or in the trash', async () => {
    stubApi((request, url) =>
      url.pathname === '/api/v1/contents/7'
        ? withTag(detail({ status: 'trash' }), 4)
        : new Response(null, { status: 403 }),
    );
    const draft = new ContentDraft('post', true);
    await draft.load(7);
    expect(draft.readOnly).toBe(true);
    expect(draft.offer).toBeNull();
  });

  it('previews only without an open autosave offer and with the right to edit', async () => {
    let autosave: Response = Response.json({ title: 'Anders', updatedAt: '2026-10-02T08:00:00Z' });
    let write = true;
    stubApi((request, url) => {
      if (url.pathname === '/api/v1/contents/7') {
        return withTag(detail({ permissions: { write, delete: true, publish: true } }), 4);
      }
      if (url.pathname === '/api/v1/contents/7/autosave') {
        return request.method === 'DELETE' ? new Response(null, { status: 204 }) : autosave;
      }
      if (url.pathname === '/api/v1/contents/7/preview-token') {
        return Response.json({ url: '/preview/abc', expiresAt: '2026-10-02T08:30:00Z' });
      }
    });
    const draft = new ContentDraft('post', false);
    expect(draft.canPreview).toBe(false);
    await draft.load(7);
    expect(draft.offer).not.toBeNull();
    expect(draft.canPreview).toBe(false);
    expect(await draft.previewUrl()).toBeNull();
    await draft.discard();
    expect(draft.canPreview).toBe(true);
    expect(await draft.previewUrl()).toBe('/preview/abc');

    autosave = new Response(null, { status: 204 });
    write = false;
    await draft.load(7);
    expect(draft.canPreview).toBe(false);
  });
});
