import { fireEvent, render, screen, within } from '@testing-library/svelte';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { forgetMedia } from '../lib/media/media';
import { Router } from '../lib/router.svelte';
import { page, problem, signIn, stubApi } from '../testing/api';
import { file, ID, medium } from '../testing/media';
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
        ? Response.json({ items: [], total: 0, hidden: 0, photoUsers: 0 })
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

  it('saves alt text and visibility with the version and shows where the medium is used', async () => {
    signIn('editor');
    const requests = stubApi((request, url) => {
      if (url.pathname.endsWith('/usage')) {
        return Response.json({
          items: [{ id: 7, type: 'post', status: 'published', title: 'Sommer', featured: true }],
          total: 1,
          hidden: 2,
          photoUsers: 1,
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
        return Response.json({ items: [], total: 0, hidden: 1, photoUsers: 0 });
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
        ? Response.json({ items: [], total: 0, hidden: 0, photoUsers: 0 })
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
});
