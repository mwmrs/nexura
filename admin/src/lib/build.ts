import { BASE } from './router.svelte';

/** Version, Git commit and build time of the loaded admin (vite.config.ts). */
export const BUILD = __NEXURA_BUILD__;

/** The entry script of an admin shell; Vite puts a content hash into its name. */
export function entryScript(document: Document): string | null {
  return document.querySelector('script[type="module"][src]')?.getAttribute('src') ?? null;
}

/**
 * False if the server now delivers another admin than the one in this tab (a deploy while the
 * tab was open). Compares the entry scripts, so it reveals no version; true if unsure.
 */
export async function shellIsCurrent(): Promise<boolean> {
  const loaded = entryScript(document);
  if (loaded === null) {
    return true;
  }
  try {
    const response = await fetch(
      new Request(new URL(BASE + '/', location.href), {
        cache: 'no-store',
        credentials: 'same-origin',
      }),
    );
    if (!response.ok) {
      return true;
    }
    const served = entryScript(new DOMParser().parseFromString(await response.text(), 'text/html'));
    return served === null || served === loaded;
  } catch {
    return true;
  }
}
