import { fireEvent, render, screen, within } from '@testing-library/svelte';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { session } from '../lib/session.svelte';
import { problem, signIn, stubApi } from '../testing/api';
import AltTextRun from './AltTextRun.svelte';

const run = {
  id: 3,
  status: 'running',
  model: 'google/gemini-2.5-flash',
  costLimit: 1,
  costSpent: 0.0123,
  total: 40,
  processed: 10,
  written: 9,
  failed: 1,
  startedAt: '2026-12-04T08:00:00Z',
};

function state(over: object = {}) {
  return Response.json({ configured: true, candidates: 30, ...over });
}

describe('AltTextRun', () => {
  beforeEach(() => signIn('admin'));
  afterEach(() => {
    vi.unstubAllGlobals();
    vi.useRealTimers();
  });

  it('starts a run when none is open', async () => {
    const requests = stubApi((request) =>
      request.method === 'POST' ? state({ candidates: 30, run }) : state(),
    );
    render(AltTextRun);

    expect(await screen.findByText('30 Bilder warten auf einen Alternativtext.')).toBeInTheDocument();
    await fireEvent.click(screen.getByRole('button', { name: 'Lauf starten' }));

    expect(await screen.findByTestId('run-status')).toHaveTextContent('Läuft');
    expect(screen.getByText('10 von 40 Bildern')).toBeInTheDocument();
    expect(screen.getByText(/0,0123\s\$ von 1,00\s\$/)).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Lauf starten' })).toBeNull();
    const post = requests.find((r) => r.method === 'POST')!;
    expect(new URL(post.url).pathname).toBe('/api/v1/ai/alt-text/run');
  });

  it('shows why a run paused and resumes it', async () => {
    const paused = { ...run, status: 'paused', pauseReason: 'no_credits' };
    const requests = stubApi((request) =>
      request.method === 'POST' ? state({ run }) : state({ run: paused }),
    );
    render(AltTextRun);

    expect(await screen.findByTestId('run-status')).toHaveTextContent(
      'Pausiert: das OpenRouter-Guthaben ist aufgebraucht',
    );
    await fireEvent.click(screen.getByRole('button', { name: 'Fortsetzen' }));
    expect(await screen.findByRole('button', { name: 'Pausieren' })).toBeInTheDocument();
    expect(new URL(requests.find((r) => r.method === 'POST')!.url).pathname).toBe(
      '/api/v1/ai/alt-text/run/resume',
    );
  });

  it('cancels only after confirming', async () => {
    const requests = stubApi((request) =>
      request.method === 'POST'
        ? state({ run: { ...run, status: 'cancelled', finishedAt: '2026-12-04T09:00:00Z' } })
        : state({ run }),
    );
    render(AltTextRun);

    await fireEvent.click(await screen.findByRole('button', { name: 'Lauf abbrechen' }));
    const dialog = await screen.findByRole('alertdialog');
    expect(requests.some((r) => r.method === 'POST')).toBe(false);
    await fireEvent.click(within(dialog).getByRole('button', { name: 'Lauf abbrechen' }));

    expect(await screen.findByText('Abgebrochen')).toBeInTheDocument();
    expect(screen.getByText('Letzter Lauf')).toBeInTheDocument();
  });

  it('cannot start without a key and reports conflicts', async () => {
    session.me = { ...session.me!, ai: { key: false, model: false } };
    stubApi((request) =>
      request.method === 'POST'
        ? problem(409, { type: 'urn:nexura:problem:ai-run-state' })
        : state({ configured: false, run: { ...run, status: 'paused', pauseReason: 'admin' } }),
    );
    render(AltTextRun);

    expect(await screen.findByText('Kein OpenRouter-API-Key hinterlegt.')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Fortsetzen' })).toBeDisabled();
    await fireEvent.click(screen.getByRole('button', { name: 'Lauf abbrechen' }));
    await fireEvent.click(
      within(await screen.findByRole('alertdialog')).getByRole('button', { name: 'Lauf abbrechen' }),
    );
    expect(await screen.findByText(/Der Lauf hat sich inzwischen geändert/)).toBeInTheDocument();
  });

  it('is for admins only', async () => {
    signIn('editor');
    const requests = stubApi(() => state());
    render(AltTextRun);
    expect(await screen.findByText('Diese Seite ist nur für Admins.')).toBeInTheDocument();
    expect(requests).toHaveLength(0);
  });
});
