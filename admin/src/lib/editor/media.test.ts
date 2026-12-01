import { Editor, type JSONContent } from '@tiptap/core';
import { NodeSelection } from '@tiptap/pm/state';
import { fireEvent, render, screen } from '@testing-library/svelte';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { stubApi } from '../../testing/api';
import { medium } from '../../testing/media';
import { forgetMedia, remember } from '../media/media';
import BlockSettings from './BlockSettings.svelte';
import { BLOCKS, selectedBlock, type BlockHost } from './blocks';
import { extensions } from './schema';

const A = 'aaaaaaaa-0000-4000-8000-000000000001';
const B = 'aaaaaaaa-0000-4000-8000-000000000002';
const C = 'aaaaaaaa-0000-4000-8000-000000000003';

let editor: Editor | null = null;

function edit(content: JSONContent[]): Editor {
  editor = new Editor({
    element: document.createElement('div'),
    extensions: extensions(),
    content: { type: 'doc', content },
    injectCSS: false,
  });
  return editor;
}

/** A host whose picker answers at once with `ids`. */
function host(ids: string[]): BlockHost & { calls: (boolean | string)[] } {
  const calls: (boolean | string)[] = [];
  return {
    calls,
    pickImages(multiple, onpick) {
      calls.push(multiple);
      onpick(ids);
    },
    pickPlayable(kind, onpick) {
      calls.push(kind);
      onpick(ids[0]!);
    },
  };
}

function block(id: string) {
  return BLOCKS.find((command) => command.id === id)!;
}

describe('media blocks', () => {
  afterEach(() => {
    editor?.destroy();
    editor = null;
    vi.unstubAllGlobals();
    forgetMedia();
  });

  it('inserts an image and a gallery with what the picker chose', () => {
    const e = edit([{ type: 'paragraph' }]);
    const single = host([A]);
    block('image').run(e, single);
    expect(single.calls).toEqual([false]);
    const gallery = host([B, C]);
    block('gallery').run(e, gallery);
    expect(gallery.calls).toEqual([true]);

    const types = e
      .getJSON()
      .content!.map((node) => [node.type, node.attrs?.mediaId ?? node.attrs?.mediaIds]);
    expect(types).toEqual([
      ['image', A],
      ['gallery', [B, C]],
    ]);
  });

  it('inserts audio and video, names the file and replaces it in the settings', async () => {
    remember([
      medium({ id: A, filename: 'folge.mp3', mimeType: 'audio/mpeg', thumbnailUrl: undefined }),
      medium({ id: B, filename: 'film.mp4', mimeType: 'video/mp4', thumbnailUrl: undefined }),
    ]);
    stubApi(() => undefined);
    const e = edit([{ type: 'paragraph' }]);
    const audio = host([A]);
    block('audio').run(e, audio);
    const video = host([B]);
    block('video').run(e, video);
    expect([audio.calls, video.calls]).toEqual([['audio'], ['video']]);
    await vi.waitFor(() => expect(e.view.dom).toHaveTextContent('Audio: folge.mp3'));
    expect(e.view.dom).toHaveTextContent('Video: film.mp4');

    const other = host([C]);
    render(BlockSettings, {
      editor: e,
      block: selectedBlock(e)!,
      admin: false,
      editable: true,
      host: other,
    });
    await fireEvent.click(screen.getByRole('button', { name: 'Datei austauschen …' }));
    await fireEvent.input(screen.getByLabelText('Beschriftung'), { target: { value: 'Sommer' } });
    expect(other.calls).toEqual(['video']);
    const blocks = e.getJSON().content!;
    expect(blocks.map((node) => node.type)).toEqual(['audio', 'video']);
    expect(blocks[1]!.attrs).toMatchObject({ mediaId: C });
  });

  it('inserts nothing when the picker is cancelled', () => {
    const e = edit([{ type: 'paragraph' }]);
    block('image').run(e, host([]));
    block('gallery').run(e, host([]));
    expect(e.getJSON().content!.map((node) => node.type)).toEqual(['paragraph']);
  });

  it('shows previews from the library and a notice for missing media', async () => {
    remember([medium({ id: A, alt: 'Strand' })]);
    stubApi(() => undefined);
    const e = edit([
      { type: 'image', attrs: { mediaId: A, caption: 'Am Meer' } },
      { type: 'gallery', attrs: { mediaIds: [A, B], columns: 2 } },
    ]);

    await vi.waitFor(() => expect(e.view.dom.querySelectorAll('img')).toHaveLength(2));
    const image = e.view.dom.querySelector('[data-type="image"]')!;
    expect(image.querySelector('img')).toHaveAttribute('src', `/media/${A}/w320.webp`);
    expect(image.querySelector('img')).toHaveAttribute('alt', 'Strand');
    expect(image).toHaveTextContent('Am Meer');
    const gallery = e.view.dom.querySelector('[data-type="gallery"]')!;
    expect(gallery).toHaveAttribute('data-columns', '2');
    await vi.waitFor(() => expect(gallery).toHaveTextContent('Bild nicht verfügbar'));
  });

  it('reorders, removes and adds gallery images in the settings', async () => {
    stubApi(() => undefined);
    const e = edit([{ type: 'gallery', attrs: { mediaIds: [A, B] } }]);
    e.view.dispatch(e.state.tr.setSelection(NodeSelection.create(e.state.doc, 0)));
    const ids = () => e.getJSON().content![0]!.attrs!.mediaIds;
    const settings = () => ({ editor: e, block: selectedBlock(e)!, admin: false, editable: true });
    const view = render(BlockSettings, { ...settings(), host: host([B, C]) });
    const rerender = () => view.rerender({ ...settings(), host: host([B, C]) });

    expect(screen.getByRole('button', { name: 'Bild 1 nach vorne' })).toBeDisabled();
    await fireEvent.click(screen.getByRole('button', { name: 'Bild 1 nach hinten' }));
    expect(ids()).toEqual([B, A]);
    await rerender();
    await fireEvent.click(screen.getByRole('button', { name: 'Bild 2 entfernen' }));
    expect(ids()).toEqual([B]);
    await rerender();
    expect(screen.getByRole('button', { name: 'Bild 1 entfernen' })).toBeDisabled();
    await fireEvent.click(screen.getByRole('button', { name: 'Bilder hinzufügen …' }));
    expect(ids()).toEqual([B, C]);
  });
});
