import { fireEvent, render, screen, within } from '@testing-library/svelte';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { forgetMedia } from '../lib/media/media';
import { Router } from '../lib/router.svelte';
import { page, problem, signIn, stubApi } from '../testing/api';
import { file, ID, largeFile, medium } from '../testing/media';
import MediaLibrary from './MediaLibrary.svelte';

function show(path = '/admin/media') {
  history.replaceState(null, '', path);
  const router = new Router([]);
  render(MediaLibrary, { router });
  return router;
}

describe('MediaLibrary', () => {
  afterEach(() => {
    vi.unstubAllGlobals();
    forgetMedia();
  });

  it('lists media with the filters from the query string', async () => {
    signIn('contributor');
    const requests = stubApi(() => page([medium({ visibility: 'protected' })]));
    show('/admin/media?kind=image&visibility=protected&q=strand');

    const tile = await screen.findByRole('button', { name: /strand\.jpg/ });
    expect(within(tile).getByText('Geschützt')).toBeInTheDocument();
    expect(tile.querySelector('img')).toHaveAttribute('src', `/media/${ID}/w320.webp`);
    const query = new URL(requests[0]!.url).searchParams;
    expect(query.get('kind')).toBe('image');
    expect(query.get('visibility')).toBe('protected');
    expect(query.get('q')).toBe('strand');
    // Contributors do not upload.
    expect(screen.queryByText('Dateien auswählen')).toBeNull();
  });

  it('uploads several files one after another and reports each', async () => {
    signIn('author');
    let open = 0;
    let most = 0;
    let call = 0;
    const requests = stubApi(async (request) => {
      if (request.method !== 'POST') {
        return page([]);
      }
      open++;
      most = Math.max(most, open);
      await new Promise((resolve) => setTimeout(resolve, 5));
      open--;
      call++;
      if (call === 1) {
        return Response.json(medium(), { status: 201 });
      }
      if (call === 2) {
        return Response.json(medium(), { status: 200 });
      }
      return problem(422, {
        errors: [
          {
            field: 'file',
            message: 'must be a JPEG, PNG, GIF, WebP, PDF, MP3, M4A, MP4 or WebM file',
          },
        ],
      });
    });
    show();

    const input = (await screen.findByLabelText('Dateien auswählen')) as HTMLInputElement;
    Object.defineProperty(input, 'files', {
      value: [file('eins.png'), file('zwei.png'), file('drei.svg')],
    });
    await fireEvent.change(input);

    expect(await screen.findByText(/Erlaubt sind nur JPEG/)).toBeInTheDocument();
    expect(screen.getByText(/hochgeladen$/)).toBeInTheDocument();
    expect(screen.getByText(/war schon in der Mediathek/)).toBeInTheDocument();
    expect(most).toBe(1);
    const posts = requests.filter((r) => r.method === 'POST');
    expect(posts).toHaveLength(3);
    expect(posts[0]!.headers.get('X-CSRF-Token')).toBe('token');
    const form = await posts[0]!.formData();
    expect(form.get('visibility')).toBe('protected');
    expect(form.has('file')).toBe(true);
  });

  it('filters audio and plays it in the dialog', async () => {
    signIn('contributor');
    const url = `/media/${ID}/original.mp3`;
    const requests = stubApi((_request, path) =>
      path.pathname.endsWith('/usage')
        ? Response.json({ items: [], total: 0, hidden: 0, photoUsers: 0, siteIcon: false })
        : page([
            medium({
              filename: 'folge.mp3',
              mimeType: 'audio/mpeg',
              url,
              thumbnailUrl: undefined,
              width: undefined,
              height: undefined,
            }),
          ]),
    );
    show('/admin/media?kind=audio');

    const tile = await screen.findByRole('button', { name: /folge\.mp3/ });
    expect(new URL(requests[0]!.url).searchParams.get('kind')).toBe('audio');
    expect(within(tile).getByText('Audio')).toBeInTheDocument();
    await fireEvent.click(tile);
    const dialog = await screen.findByRole('dialog');
    const player = dialog.querySelector('audio')!;
    expect(player).toHaveAttribute('src', url);
    expect(player).toHaveAttribute('preload', 'none');
    expect(within(dialog).queryByLabelText('Alternativtext')).toBeNull();
  });

  it('stops after the upload limit', async () => {
    signIn('author');
    const requests = stubApi((request) => (request.method === 'POST' ? problem(429) : page([])));
    show();

    const input = (await screen.findByLabelText('Dateien auswählen')) as HTMLInputElement;
    Object.defineProperty(input, 'files', { value: [file('eins.png'), file('zwei.png')] });
    await fireEvent.change(input);

    expect(await screen.findAllByText(/Zu viele Uploads/)).toHaveLength(2);
    expect(requests.filter((r) => r.method === 'POST')).toHaveLength(1);
  });

  const MIB = 1024 * 1024;
  const UPLOAD = '9c1d5c2e-1a3d-4c8e-9f00-000000000009';
  const UPLOADS = '/api/v1/media/uploads';

  async function choose(...files: File[]) {
    const input = (await screen.findByLabelText('Dateien auswählen')) as HTMLInputElement;
    Object.defineProperty(input, 'files', { value: files });
    await fireEvent.change(input);
  }

  /** Answers like the server; `part` can answer a part differently. */
  function stubParts(
    part: (number: number, call: number) => Response | null | Promise<Response | null>,
  ) {
    let call = 0;
    return stubApi(async (request, url) => {
      if (request.method === 'POST' && url.pathname === UPLOADS) {
        return Response.json({ id: UPLOAD, partSize: 8 * MIB }, { status: 201 });
      }
      const number = /\/parts\/(\d+)$/.exec(url.pathname)?.[1];
      if (number !== undefined) {
        return (await part(Number(number), ++call)) ?? new Response(null, { status: 204 });
      }
      if (url.pathname.endsWith('/complete')) {
        return Response.json(medium({ filename: 'film.mp4', mimeType: 'video/mp4' }), {
          status: 201,
        });
      }
      return request.method === 'DELETE' ? new Response(null, { status: 204 }) : page([]);
    });
  }

  const sent = (requests: Request[]) =>
    requests
      .filter((r) => r.method !== 'GET')
      .map((r) => `${r.method} ${new URL(r.url).pathname.replace(`${UPLOADS}/${UPLOAD}`, '…')}`);

  it('uploads large audio and video in parts and shows the progress', async () => {
    signIn('author');
    let release = () => {};
    const held = new Promise<void>((resolve) => (release = resolve));
    const requests = stubParts(async (number) => {
      if (number === 2) {
        await held;
      }
      return null;
    });
    show();
    await choose(largeFile('film.mp4', 'video/mp4', 20 * MIB));

    expect(await screen.findByText('33 %')).toBeInTheDocument();
    expect(screen.getByRole('progressbar', { name: 'film.mp4' })).toHaveValue(33);
    release();
    expect(await screen.findByText(/hochgeladen$/)).toBeInTheDocument();
    expect(sent(requests)).toEqual([
      `POST ${UPLOADS}`,
      'PUT …/parts/1',
      'PUT …/parts/2',
      'PUT …/parts/3',
      'POST …/complete',
    ]);
    const start = requests.find((r) => r.method === 'POST')!;
    expect(await start.json()).toEqual({
      filename: 'film.mp4',
      sizeBytes: 20 * MIB,
      visibility: 'protected',
    });
    const parts = requests.filter((r) => r.method === 'PUT');
    expect(parts[0]!.headers.get('Content-Type')).toBe('application/octet-stream');
    expect(parts[0]!.headers.get('X-CSRF-Token')).toBe('token');
    expect(await parts[2]!.text()).toBe(`${16 * MIB}-${20 * MIB}`);
  });

  it('sends images and small files as a whole', async () => {
    signIn('author');
    const requests = stubApi((request) =>
      request.method === 'POST' ? Response.json(medium(), { status: 201 }) : page([]),
    );
    show();
    await choose(
      largeFile('foto.jpg', 'image/jpeg', 11 * MIB),
      largeFile('plan.pdf', 'application/pdf', 11 * MIB),
      largeFile('folge.mp3', 'audio/mpeg', 10 * MIB),
    );
    await vi.waitFor(() => expect(screen.getAllByText(/hochgeladen$/)).toHaveLength(3));
    expect(sent(requests)).toEqual(Array(3).fill('POST /api/v1/media'));
  });

  it('sends a part again after a server error', async () => {
    vi.useFakeTimers({ shouldAdvanceTime: true });
    try {
      signIn('author');
      const requests = stubParts((_number, call) => (call <= 2 ? problem(503) : null));
      show();
      await choose(largeFile('folge.mp3', 'audio/mpeg', 11 * MIB));
      await vi.advanceTimersByTimeAsync(1000);
      await vi.advanceTimersByTimeAsync(4000);
      expect(await screen.findByText(/hochgeladen$/)).toBeInTheDocument();
      expect(sent(requests).filter((r) => r === 'PUT …/parts/1')).toHaveLength(3);
      expect(sent(requests)).not.toContain('DELETE …');
    } finally {
      vi.useRealTimers();
    }
  });

  it('discards a rejected upload at once', async () => {
    signIn('author');
    const requests = stubParts(() =>
      problem(422, {
        errors: [{ field: 'file', message: 'must be an MP3, M4A, MP4 or WebM file' }],
      }),
    );
    show();
    await choose(largeFile('film.mov', 'video/quicktime', 11 * MIB));
    expect(await screen.findByText(/dürfen nur MP3/)).toBeInTheDocument();
    expect(sent(requests)).toEqual([`POST ${UPLOADS}`, 'PUT …/parts/1', 'DELETE …']);
  });

  it('aborts a large upload and goes on with the next file', async () => {
    signIn('author');
    let release = () => {};
    const held = new Promise<void>((resolve) => (release = resolve));
    const requests = stubApi(async (request, url) => {
      if (url.pathname === UPLOADS) {
        return Response.json({ id: UPLOAD, partSize: 8 * MIB }, { status: 201 });
      }
      if (request.method === 'PUT') {
        await held;
        return new Response(null, { status: 204 });
      }
      if (request.method === 'DELETE') {
        return new Response(null, { status: 204 });
      }
      return request.method === 'POST' ? Response.json(medium(), { status: 201 }) : page([]);
    });
    show();
    await choose(largeFile('film.mp4', 'video/mp4', 20 * MIB), file('eins.png'));
    await fireEvent.click(await screen.findByRole('button', { name: 'Abbrechen' }));
    release();

    expect(await screen.findByText(/abgebrochen/)).toBeInTheDocument();
    expect(await screen.findByText(/hochgeladen$/)).toBeInTheDocument();
    expect(sent(requests)).toContain('DELETE …');
    expect(sent(requests)).not.toContain('POST …/complete');
  });

  it('stops after too many unfinished uploads', async () => {
    signIn('author');
    const requests = stubApi((request) => (request.method === 'POST' ? problem(429) : page([])));
    show();
    await choose(largeFile('film.mp4', 'video/mp4', 20 * MIB), file('eins.png'));
    expect(await screen.findAllByText(/Zu viele Uploads/)).toHaveLength(2);
    expect(sent(requests)).toEqual([`POST ${UPLOADS}`]);
  });

  it('saves alt text and visibility with the version and shows where the medium is used', async () => {
    signIn('editor');
    const requests = stubApi((request, url) => {
      if (url.pathname.endsWith('/usage')) {
        return Response.json({
          items: [{ id: 7, type: 'post', status: 'published', title: 'Sommer', featured: true }],
          total: 1,
          hidden: 2,
          photoUsers: 1,
          siteIcon: true,
        });
      }
      if (request.method === 'PUT') {
        return Response.json(medium({ version: 3 }));
      }
      return page([medium()]);
    });
    show();

    await fireEvent.click(await screen.findByRole('button', { name: /strand\.jpg/ }));
    const dialog = await screen.findByRole('dialog');
    const link = await within(dialog).findByRole('link', { name: 'Sommer' });
    expect(link).toHaveAttribute('href', '/admin/posts/7');
    expect(within(dialog).getByText(/Beitragsbild/)).toBeInTheDocument();
    expect(within(dialog).getByText(/Dazu kommen 2 weitere Inhalte/)).toBeInTheDocument();
    expect(within(dialog).getByText('Autorenfoto eines Benutzers.')).toBeInTheDocument();
    expect(within(dialog).getByText('Website-Symbol.')).toBeInTheDocument();

    await fireEvent.input(within(dialog).getByLabelText('Alternativtext'), {
      target: { value: ' Möwen am Strand ' },
    });
    await fireEvent.change(within(dialog).getByLabelText('Sichtbarkeit'), {
      target: { value: 'protected' },
    });
    await fireEvent.click(within(dialog).getByRole('button', { name: 'Speichern' }));

    expect(await screen.findByRole('status')).toHaveTextContent('Gespeichert.');
    const put = requests.find((r) => r.method === 'PUT')!;
    expect(new URL(put.url).pathname).toBe(`/api/v1/media/${ID}`);
    expect(put.headers.get('If-Match')).toBe('"2"');
    expect(await put.json()).toEqual({ alt: 'Möwen am Strand', visibility: 'protected' });
  });

  it('explains why a medium in use cannot be deleted', async () => {
    signIn('editor');
    const requests = stubApi((request, url) => {
      if (url.pathname.endsWith('/usage')) {
        return Response.json({ items: [], total: 0, hidden: 1, photoUsers: 0, siteIcon: false });
      }
      if (request.method === 'DELETE') {
        return problem(409, { type: 'urn:nexura:problem:media-in-use' });
      }
      return page([medium()]);
    });
    show();

    await fireEvent.click(await screen.findByRole('button', { name: /strand\.jpg/ }));
    const dialog = await screen.findByRole('dialog');
    await fireEvent.click(within(dialog).getByRole('button', { name: 'Löschen' }));
    expect(
      within(dialog).getByText('Verwendet in einem Inhalt, den Sie nicht sehen können.'),
    ).toBeInTheDocument();
    const confirm = await screen.findByRole('alertdialog');
    await fireEvent.click(within(confirm).getByRole('button', { name: 'Löschen' }));

    expect(await screen.findByText(/wird noch verwendet/)).toBeInTheDocument();
    expect(requests.find((r) => r.method === 'DELETE')!.headers.get('If-Match')).toBe('"2"');
  });

  it('shows others media read-only to authors', async () => {
    signIn('author');
    stubApi((_, url) =>
      url.pathname.endsWith('/usage')
        ? Response.json({ items: [], total: 0, hidden: 0, photoUsers: 0, siteIcon: false })
        : page([medium({ permissions: { write: false, delete: false } })]),
    );
    show();

    await fireEvent.click(await screen.findByRole('button', { name: /strand\.jpg/ }));
    const dialog = await screen.findByRole('dialog');
    expect(await within(dialog).findByText('Wird nirgends verwendet.')).toBeInTheDocument();
    expect(within(dialog).getByLabelText('Alternativtext')).toBeDisabled();
    expect(within(dialog).queryByRole('button', { name: 'Speichern' })).toBeNull();
    expect(within(dialog).queryByRole('button', { name: 'Löschen' })).toBeNull();
  });
  it('filters by AI processing, alt text and stock names', async () => {
    signIn('contributor');
    const requests = stubApi(() => page([medium({ altAi: true })]));
    show('/admin/media?ai=denied&alt=missing&stock=1');

    const tile = await screen.findByRole('button', { name: /strand\.jpg/ });
    expect(within(tile).getByText('KI-Text')).toBeInTheDocument();
    const query = new URL(requests[0]!.url).searchParams;
    expect(query.get('aiAllowed')).toBe('false');
    expect(query.get('altMissing')).toBe('true');
    expect(query.get('stock')).toBe('true');
    expect(query.has('altAi')).toBe(false);
    // Only admins and editors change the flag.
    expect(screen.queryByRole('button', { name: 'Auswählen' })).toBeNull();
  });

  it('allows AI processing for chosen media and for all matches', async () => {
    signIn('editor');
    const second = '0b6f5c2e-1a3d-4c8e-9f00-000000000002';
    const requests = stubApi((request) =>
      request.method === 'PUT'
        ? Response.json({ changed: 1 })
        : page([medium(), medium({ id: second, filename: 'wald.jpg' })], 7),
    );
    show('/admin/media?alt=missing');

    await fireEvent.click(await screen.findByRole('button', { name: 'Auswählen' }));
    await fireEvent.click(screen.getByRole('button', { name: /wald\.jpg/ }));
    await fireEvent.click(screen.getByRole('button', { name: 'KI erlauben' }));
    expect(await screen.findByText('Bei einem Bild geändert.')).toBeInTheDocument();
    const chosen = requests.find((r) => r.method === 'PUT')!;
    expect(new URL(chosen.url).pathname).toBe('/api/v1/media/ai-allowed');
    expect(chosen.headers.get('X-CSRF-Token')).toBe('token');
    expect(await chosen.json()).toEqual({ allowed: true, ids: [second] });

    await fireEvent.click(screen.getByRole('button', { name: 'KI für alle Treffer verbieten' }));
    expect(
      await screen.findByText('KI-Verarbeitung für alle 7 Treffer verbieten?'),
    ).toBeInTheDocument();
    const confirm = screen.getByRole('alertdialog');
    await fireEvent.click(within(confirm).getByRole('button', { name: 'KI verbieten' }));
    await vi.waitFor(() => expect(requests.filter((r) => r.method === 'PUT')).toHaveLength(2));
    const all = requests.filter((r) => r.method === 'PUT')[1]!;
    expect(new URL(all.url).searchParams.get('altMissing')).toBe('true');
    expect(await all.json()).toEqual({ allowed: false, all: true });
  });

  it('switches AI processing in the dialog and marks AI text', async () => {
    signIn('admin');
    const requests = stubApi((request, path) => {
      if (path.pathname.endsWith('/usage')) {
        return Response.json({ items: [], total: 0, hidden: 0, photoUsers: 0, siteIcon: false });
      }
      return request.method === 'PUT'
        ? Response.json({ changed: 1 })
        : page([medium({ altAi: true })]);
    });
    show();

    await fireEvent.click(await screen.findByRole('button', { name: /strand\.jpg/ }));
    const dialog = await screen.findByRole('dialog');
    expect(within(dialog).getByText('Alternativtext von KI')).toBeInTheDocument();
    const box = within(dialog).getByLabelText('KI-Verarbeitung erlaubt');
    expect(box).not.toBeChecked();
    await fireEvent.click(box);
    await vi.waitFor(() => expect(requests.some((r) => r.method === 'PUT')).toBe(true));
    const put = requests.find((r) => r.method === 'PUT')!;
    expect(await put.json()).toEqual({ allowed: true, ids: [ID] });
    expect(box).toBeChecked();

    // Once the text is changed, it is no longer marked.
    await fireEvent.input(within(dialog).getByLabelText('Alternativtext'), {
      target: { value: 'Ein Strand am Abend' },
    });
    expect(within(dialog).queryByText('Alternativtext von KI')).toBeNull();
  });
  it('suggests an alt text and saves it as AI text only while unchanged', async () => {
    signIn('admin');
    const requests = stubApi((request, path) => {
      if (path.pathname.endsWith('/usage')) {
        return Response.json({ items: [], total: 0, hidden: 0, photoUsers: 0, siteIcon: false });
      }
      if (path.pathname.endsWith('/alt-suggestion')) {
        return Response.json({ alt: 'Junge mit Torte' });
      }
      return request.method === 'PUT'
        ? Response.json(medium())
        : page([medium({ alt: undefined, aiAllowed: true })]);
    });
    show();

    await fireEvent.click(await screen.findByRole('button', { name: /strand\.jpg/ }));
    const dialog = await screen.findByRole('dialog');
    await fireEvent.click(
      within(dialog).getByRole('button', { name: 'Alternativtext vorschlagen' }),
    );
    const field = within(dialog).getByLabelText('Alternativtext') as HTMLInputElement;
    await vi.waitFor(() => expect(field.value).toBe('Junge mit Torte'));
    expect(within(dialog).getByText('Vorschlag der KI')).toBeInTheDocument();
    await fireEvent.click(within(dialog).getByRole('button', { name: 'Speichern' }));
    await vi.waitFor(() => expect(requests.some((r) => r.method === 'PUT')).toBe(true));
    expect(await requests.find((r) => r.method === 'PUT')!.json()).toMatchObject({
      alt: 'Junge mit Torte',
      altAi: true,
    });
  });

  it('does not claim an edited suggestion for the AI', async () => {
    signIn('admin');
    const requests = stubApi((request, path) => {
      if (path.pathname.endsWith('/usage')) {
        return Response.json({ items: [], total: 0, hidden: 0, photoUsers: 0, siteIcon: false });
      }
      if (path.pathname.endsWith('/alt-suggestion')) {
        return Response.json({ alt: 'Junge mit Torte' });
      }
      return request.method === 'PUT'
        ? Response.json(medium())
        : page([medium({ alt: undefined, aiAllowed: true })]);
    });
    show();

    await fireEvent.click(await screen.findByRole('button', { name: /strand\.jpg/ }));
    const dialog = await screen.findByRole('dialog');
    await fireEvent.click(
      within(dialog).getByRole('button', { name: 'Alternativtext vorschlagen' }),
    );
    const field = within(dialog).getByLabelText('Alternativtext') as HTMLInputElement;
    await vi.waitFor(() => expect(field.value).toBe('Junge mit Torte'));
    await fireEvent.input(field, { target: { value: 'Julian mit Torte' } });
    expect(within(dialog).getByText('KI-Vorschlag, bearbeitet')).toBeInTheDocument();
    await fireEvent.click(within(dialog).getByRole('button', { name: 'Speichern' }));
    await vi.waitFor(() => expect(requests.some((r) => r.method === 'PUT')).toBe(true));
    const body = await requests.find((r) => r.method === 'PUT')!.json();
    expect(body.alt).toBe('Julian mit Torte');
    expect(body.altAi).toBeUndefined();
  });

  it('explains why no suggestion is possible', async () => {
    const me = signIn('admin');
    me.ai = { key: false, model: false };
    stubApi((_request, path) =>
      path.pathname.endsWith('/usage')
        ? Response.json({ items: [], total: 0, hidden: 0, photoUsers: 0, siteIcon: false })
        : page([medium({ aiAllowed: true })]),
    );
    show();

    await fireEvent.click(await screen.findByRole('button', { name: /strand\.jpg/ }));
    const dialog = await screen.findByRole('dialog');
    expect(
      within(dialog).getByRole('button', { name: 'Alternativtext vorschlagen' }),
    ).toBeDisabled();
    expect(within(dialog).getByText('Kein OpenRouter-API-Key hinterlegt.')).toBeInTheDocument();
  });

  it('shows the provider error', async () => {
    signIn('admin');
    stubApi((_request, path) => {
      if (path.pathname.endsWith('/usage')) {
        return Response.json({ items: [], total: 0, hidden: 0, photoUsers: 0, siteIcon: false });
      }
      if (path.pathname.endsWith('/alt-suggestion')) {
        return problem(502, { type: 'urn:nexura:problem:ai-no-credits' });
      }
      return page([medium({ alt: undefined, aiAllowed: true })]);
    });
    show();

    await fireEvent.click(await screen.findByRole('button', { name: /strand\.jpg/ }));
    const dialog = await screen.findByRole('dialog');
    await fireEvent.click(
      within(dialog).getByRole('button', { name: 'Alternativtext vorschlagen' }),
    );
    expect(
      await within(dialog).findByText('Das OpenRouter-Guthaben ist aufgebraucht.'),
    ).toBeInTheDocument();
  });

  it('offers suggestions only to admins', async () => {
    signIn('editor');
    stubApi((_request, path) =>
      path.pathname.endsWith('/usage')
        ? Response.json({ items: [], total: 0, hidden: 0, photoUsers: 0, siteIcon: false })
        : page([medium({ aiAllowed: true, alt: undefined })]),
    );
    show();

    await fireEvent.click(await screen.findByRole('button', { name: /strand\.jpg/ }));
    const dialog = await screen.findByRole('dialog');
    expect(within(dialog).queryByRole('button', { name: 'Alternativtext vorschlagen' })).toBeNull();
  });
});
