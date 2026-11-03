import { fireEvent, render, screen, within } from '@testing-library/svelte';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { page, signIn, stubApi } from '../../testing/api';
import { file, medium } from '../../testing/media';
import { forgetMedia } from './media';
import MediaPicker from './MediaPicker.svelte';

const A = medium({ id: 'aaaaaaaa-0000-4000-8000-000000000001', filename: 'a.jpg' });
const B = medium({ id: 'aaaaaaaa-0000-4000-8000-000000000002', filename: 'b.jpg' });
const C = medium({ id: 'aaaaaaaa-0000-4000-8000-000000000003', filename: 'c.jpg' });

function show(props: { multiple?: boolean; visibility?: 'public' | 'protected' } = {}) {
  const onpick = vi.fn();
  render(MediaPicker, {
    open: true,
    title: 'Bilder auswählen',
    kind: 'image',
    visibility: 'public',
    onpick,
    ...props,
  });
  return onpick;
}

describe('MediaPicker', () => {
  afterEach(() => {
    vi.unstubAllGlobals();
    forgetMedia();
  });

  it('picks several images in the order they were chosen', async () => {
    signIn('contributor');
    const requests = stubApi(() => page([A, B, C]));
    const onpick = show({ multiple: true });

    const dialog = await screen.findByRole('dialog');
    const take = within(dialog).getByRole('button', { name: 'Übernehmen' });
    expect(take).toBeDisabled();
    await fireEvent.click(await within(dialog).findByRole('button', { name: /c\.jpg/ }));
    await fireEvent.click(within(dialog).getByRole('button', { name: /a\.jpg/ }));
    await fireEvent.click(within(dialog).getByRole('button', { name: /b\.jpg/ }));
    await fireEvent.click(within(dialog).getByRole('button', { name: /b\.jpg/ }));
    expect(within(dialog).getByRole('button', { name: /a\.jpg/ })).toHaveAttribute(
      'aria-pressed',
      'true',
    );
    expect(within(dialog).getByText('2 ausgewählt')).toBeInTheDocument();
    await fireEvent.click(take);

    expect(onpick).toHaveBeenCalledWith([C, A]);
    expect(new URL(requests[0]!.url).searchParams.get('kind')).toBe('image');
    // Contributors do not upload.
    expect(within(dialog).queryByText('Dateien auswählen')).toBeNull();
  });

  it('keeps one image when only one may be picked', async () => {
    signIn('editor');
    stubApi(() => page([A, B]));
    const onpick = show();

    const dialog = await screen.findByRole('dialog');
    await fireEvent.click(await within(dialog).findByRole('button', { name: /a\.jpg/ }));
    await fireEvent.click(within(dialog).getByRole('button', { name: /b\.jpg/ }));
    await fireEvent.click(within(dialog).getByRole('button', { name: 'Übernehmen' }));
    expect(onpick).toHaveBeenCalledWith([B]);
  });

  it('selects what was uploaded, with the proposed visibility', async () => {
    signIn('author');
    const requests = stubApi((request) =>
      request.method === 'POST' ? Response.json(C, { status: 201 }) : page([A]),
    );
    const onpick = show({ visibility: 'protected' });

    const dialog = await screen.findByRole('dialog');
    expect(within(dialog).getByLabelText('Sichtbarkeit neuer Dateien')).toHaveValue('protected');
    const input = within(dialog).getByLabelText('Dateien auswählen') as HTMLInputElement;
    Object.defineProperty(input, 'files', { value: [file('c.png')] });
    await fireEvent.change(input);

    await vi.waitFor(() =>
      expect(within(dialog).getByRole('button', { name: 'Übernehmen' })).toBeEnabled(),
    );
    await fireEvent.click(within(dialog).getByRole('button', { name: 'Übernehmen' }));
    expect(onpick).toHaveBeenCalledWith([C]);
    const post = requests.find((r) => r.method === 'POST')!;
    expect((await post.formData()).get('visibility')).toBe('protected');
  });
});
