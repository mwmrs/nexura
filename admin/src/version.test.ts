import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';
import { describe, expect, it } from 'vitest';

// The release script (deploy/scripts/release.sh) sets both, so npm and Maven name the same release.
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
  });
});
