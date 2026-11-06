import { fireEvent, render, screen, within } from '@testing-library/svelte';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { problem, signIn, stubApi } from '../testing/api';
import PluginList from './PluginList.svelte';

const readingTime = {
  id: 'reading-time',
  name: 'Lesezeit',
  pluginVersion: '1.0.0',
  description: 'Zeigt die Lesezeit an.',
  enabled: true,
  settings: { wordsPerMinute: 200 },
  settingsSchema: {
    type: 'object',
    properties: {
      wordsPerMinute: {
        type: 'integer',
        title: 'Wörter pro Minute',
        minimum: 100,
        maximum: 600,
        default: 200,
      },
    },
    additionalProperties: false,
  },
  version: 3,
};
const plain = {
  id: 'plain',
  name: 'Ohne Einstellungen',
  pluginVersion: '0.1',
  enabled: false,
  settings: {},
  settingsSchema: { type: 'object', properties: {} },
  version: 0,
};

describe('PluginList', () => {
  beforeEach(() => signIn('admin'));
  afterEach(() => vi.unstubAllGlobals());

  it('lists plugins with their state', async () => {
    stubApi(() => Response.json({ items: [readingTime, plain] }));
    render(PluginList);

    const section = (await screen.findByRole('heading', { name: /Lesezeit/ })).closest('details')!;
    expect(within(section).getByText('Aktiv')).toBeInTheDocument();
    expect(within(section).getByLabelText('Wörter pro Minute')).toHaveValue(200);
    const other = screen.getByRole('heading', { name: /Ohne Einstellungen/ }).closest('details')!;
    expect(within(other).getByText('Inaktiv')).toBeInTheDocument();
    expect(within(other).queryByRole('button', { name: /Einstellungen speichern/ })).toBeNull();
  });

  it('shows every plugin collapsed with its state in the summary', async () => {
    stubApi(() => Response.json({ items: [readingTime, plain] }));
    render(PluginList);

    const heading = await screen.findByRole('heading', { name: /Lesezeit/ });
    const details = heading.closest('details')!;
    const summary = heading.closest('summary')!;
    expect(details).not.toHaveAttribute('open');
    expect(within(summary).getByText('1.0.0')).toBeInTheDocument();
    expect(within(summary).getByText('Aktiv')).toBeInTheDocument();
    expect(within(summary).queryByRole('button')).toBeNull();

    await fireEvent.click(summary);
    expect(details).toHaveAttribute('open');
  });

  it('toggles with the version and the stored settings', async () => {
    const requests = stubApi((request) =>
      request.method === 'PUT'
        ? Response.json({ ...readingTime, enabled: false, version: 4 })
        : Response.json({ items: [readingTime] }),
    );
    render(PluginList);

    await fireEvent.click(await screen.findByRole('button', { name: 'Deaktivieren: Lesezeit' }));

    expect(await screen.findByText('„Lesezeit“ ist deaktiviert.')).toBeInTheDocument();
    expect(screen.getByText('Inaktiv')).toBeInTheDocument();
    const put = requests.find((r) => r.method === 'PUT')!;
    expect(new URL(put.url).pathname).toBe('/api/v1/plugins/reading-time');
    expect(put.headers.get('If-Match')).toBe('"3"');
    expect(await put.json()).toEqual({ enabled: false, settings: { wordsPerMinute: 200 } });
  });

  it('sends a missing re-authentication to the confirmation page', async () => {
    const assign = vi.fn();
    vi.stubGlobal('location', { ...location, assign, pathname: '/admin/plugins', search: '' });
    stubApi((request) =>
      request.method === 'PUT'
        ? problem(403, { type: 'urn:nexura:problem:reauth-required' })
        : Response.json({ items: [readingTime] }),
    );
    render(PluginList);

    await fireEvent.click(await screen.findByRole('button', { name: 'Deaktivieren: Lesezeit' }));

    await vi.waitFor(() =>
      expect(assign).toHaveBeenCalledWith('/account/reauth?next=%2Fadmin%2Fplugins'),
    );
  });

  it('saves settings and shows field errors in German', async () => {
    const requests = stubApi((request) =>
      request.method === 'PUT'
        ? problem(422, {
            errors: [{ field: 'settings.wordsPerMinute', message: 'must be at most 600' }],
          })
        : Response.json({ items: [readingTime] }),
    );
    render(PluginList);

    const input = await screen.findByLabelText('Wörter pro Minute');
    await fireEvent.input(input, { target: { value: '900' } });
    await fireEvent.click(
      screen.getByRole('button', { name: 'Einstellungen speichern: Lesezeit' }),
    );

    expect(
      await screen.findByText('Wörter pro Minute darf höchstens 600 sein.'),
    ).toBeInTheDocument();
    const put = requests.find((r) => r.method === 'PUT')!;
    expect(await put.json()).toEqual({ enabled: true, settings: { wordsPerMinute: 900 } });
  });
});
