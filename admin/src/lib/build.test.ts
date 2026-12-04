import { cleanup, render, screen } from '@testing-library/svelte';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { stubApi } from '../testing/api';
import { shellIsCurrent } from './build';
import UpdateHint from './UpdateHint.svelte';

const shell = (entry: string) =>
  new Response(
    `<!doctype html><html><body><script type="module" crossorigin src="${entry}"></script></body></html>`,
    {
      headers: { 'Content-Type': 'text/html' },
    },
  );

function loaded(entry: string) {
  const script = document.createElement('script');
  script.type = 'module';
  script.src = entry;
  document.head.append(script);
  return script;
}

describe('shellIsCurrent', () => {
  let script: HTMLScriptElement | undefined;

  afterEach(() => {
    script?.remove();
    cleanup();
    vi.unstubAllGlobals();
  });

  it('compares the entry script of the served shell with the loaded one', async () => {
    script = loaded('/admin/assets/index-AAA.js');
    stubApi((_r, url) =>
      url.pathname === '/admin/' ? shell('/admin/assets/index-AAA.js') : undefined,
    );
    expect(await shellIsCurrent()).toBe(true);

    stubApi((_r, url) =>
      url.pathname === '/admin/' ? shell('/admin/assets/index-BBB.js') : undefined,
    );
    expect(await shellIsCurrent()).toBe(false);
  });

  it('assumes current when unsure', async () => {
    script = loaded('/admin/assets/index-AAA.js');
    stubApi(() => new Response(null, { status: 503 }));
    expect(await shellIsCurrent()).toBe(true);
    stubApi(() => {
      throw new TypeError('offline');
    });
    expect(await shellIsCurrent()).toBe(true);
  });

  it('offers a reload after a deploy', async () => {
    script = loaded('/admin/assets/index-AAA.js');
    stubApi(() => shell('/admin/assets/index-BBB.js'));
    render(UpdateHint);
    expect(await screen.findByRole('button', { name: 'Neu laden' })).toBeInTheDocument();
  });
});
