import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';
import { describe, expect, it } from 'vitest';
import { BUILD } from './lib/build';

// The release script (deploy/scripts/release.sh) sets both; the overview shows them side by side.
// Vitest runs in admin/ (jsdom: import.meta.url is no file URL).
describe('version', () => {
  it('matches the Maven project version', () => {
    const pom = readFileSync(resolve(process.cwd(), '../pom.xml'), 'utf8');
    const version = /<artifactId>nexura-parent<\/artifactId>\s*<version>([^<]+)<\/version>/.exec(
      pom,
    )?.[1];
    expect(version).toBeDefined();
    const pkg = JSON.parse(readFileSync(resolve(process.cwd(), 'package.json'), 'utf8')) as {
      version: string;
    };
    expect(pkg.version).toBe(version);
    expect(BUILD.version).toBe(version);
  });
});
