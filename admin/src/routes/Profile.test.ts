import { cleanup, fireEvent, render, screen, within } from '@testing-library/svelte';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { forgetMedia } from '../lib/media/media';
import { session } from '../lib/session.svelte';
import { page, problem, signIn, stubApi } from '../testing/api';
import { ID, medium } from '../testing/media';
import Profile from './Profile.svelte';

function api(save: (request: Request) => Response | Promise<Response>) {
  return stubApi((request, url) => {
    if (url.pathname === '/api/v1/profile/photo' && request.method === 'PUT') {
      return save(request);
    }
    if (url.pathname === '/api/v1/media') {
      return page([medium()]);
    }
    if (url.pathname === `/api/v1/media/${ID}`) {
      return Response.json(medium());
    }
  });
}

describe('Profile', () => {
  afterEach(() => {
    cleanup();
    vi.unstubAllGlobals();
    forgetMedia();
  });

  it('saves a picked photo at once', async () => {
    signIn('author');
    const requests = api(() => Response.json({ mediaId: ID }));
    render(Profile);

    expect(screen.getByText('Kein Autorenfoto.')).toBeInTheDocument();
    await fireEvent.click(screen.getByRole('button', { name: 'Auswählen …' }));
    const dialog = await screen.findByRole('dialog');
    expect(within(dialog).getByLabelText('Sichtbarkeit neuer Dateien')).toHaveValue('public');
    await fireEvent.click(await within(dialog).findByRole('button', { name: /strand\.jpg/ }));
    await fireEvent.click(within(dialog).getByRole('button', { name: 'Übernehmen' }));

    expect(await screen.findByText('Gespeichert.')).toBeInTheDocument();
    expect(await screen.findByRole('img', { name: 'Ein Strand' })).toBeInTheDocument();
    const put = requests.find((r) => r.method === 'PUT')!;
    expect(await put.json()).toEqual({ mediaId: ID });
    expect(session.me?.photoMediaId).toBe(ID);
  });

  it('removes the photo and shows rule errors at the field', async () => {
    signIn('author');
    session.me!.photoMediaId = ID;
    api(() => problem(422, { errors: [{ field: 'photoMediaId', message: 'must be public' }] }));
    render(Profile);

    await fireEvent.click(await screen.findByRole('button', { name: 'Entfernen' }));

    expect(await screen.findByText('Autorenfoto muss öffentlich sein.')).toBeInTheDocument();
    // The photo stays as it was on the server.
    expect(await screen.findByRole('img', { name: 'Ein Strand' })).toBeInTheDocument();
  });
});
