import { existsSync, readdirSync, readFileSync } from 'node:fs';
import { join } from 'node:path';
import { describe, expect, it } from 'vitest';

// The CSP allows no inline styles or scripts (SecurityHeadersFilter). Svelte puts `style="…"`
// attributes into its HTML templates, which the browser then blocks; `style:` directives and
// `<style>` blocks are fine (CSSOM and CSS files). `{@html}` would bypass Svelte's escaping.
const FORBIDDEN: [RegExp, string][] = [
  [/<[a-zA-Z][^>]*\sstyle\s*=/, 'style attribute (use a class or a style: directive)'],
  [/\{@html\s/, '{@html}'],
  [/<script(?![^>]*\blang="ts")[^>]*>/, 'script without lang="ts"'],
];

function sources(dir: string): string[] {
  return readdirSync(dir, { withFileTypes: true }).flatMap((entry) => {
    const path = join(dir, entry.name);
    return entry.isDirectory() ? sources(path) : entry.name.endsWith('.svelte') ? [path] : [];
  });
}

/** Admin pages of the built-in plugins are built into the admin and must follow the same rules. */
function pluginSources(): string[] {
  return readdirSync('../plugins', { withFileTypes: true })
    .filter((entry) => entry.isDirectory() && existsSync(join('../plugins', entry.name, 'admin')))
    .flatMap((entry) => sources(join('../plugins', entry.name, 'admin')));
}

describe('CSP-safe components', () => {
  const files = [...sources('src'), ...pluginSources()];

  it('includes the admin pages of plugins', () => {
    expect(files.some((file) => file.includes('plugins/comments/admin/'))).toBe(true);
  });

  it('finds the components', () => {
    expect(files.length).toBeGreaterThan(3);
  });

  it.each(files)('%s uses no inline style or raw HTML', (file) => {
    const source = readFileSync(file, 'utf8');
    for (const [pattern, what] of FORBIDDEN) {
      expect(pattern.test(source), `${file}: ${what}`).toBe(false);
    }
  });

  it('index.html has no inline code', () => {
    const html = readFileSync('index.html', 'utf8');
    expect(html).not.toMatch(/<style|\sstyle=|\son\w+=|<script(?![^>]*\ssrc=)/);
  });
});
