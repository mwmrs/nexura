import { svelte } from '@sveltejs/vite-plugin-svelte';
import tailwindcss from '@tailwindcss/vite';
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { defineConfig } from 'vitest/config';

// The strict CSP (no inline script, no inline style) holds because Svelte and Tailwind emit CSS
// files and assets are never inlined as data: URIs. AdminDeliveryTest and csp.test.ts check it.
// Version, commit and build time of the admin, shown to admins in the overview. The image build
// has no .git, so the commit comes from the build argument NEXURA_COMMIT (deploy/Dockerfile).
const { version } = JSON.parse(
  readFileSync(new URL('./package.json', import.meta.url), 'utf8'),
) as {
  version: string;
};
const build = {
  version,
  commit:
    process.env.NEXURA_COMMIT && process.env.NEXURA_COMMIT !== 'unknown'
      ? process.env.NEXURA_COMMIT
      : 'dev',
  time: new Date().toISOString(),
};

export default defineConfig(({ mode }) => ({
  plugins: [tailwindcss(), svelte()],
  // Replaced at build time: no inline script, so the CSP is unaffected.
  define: { __NEXURA_BUILD__: JSON.stringify(build) },
  base: '/admin/',
  resolve: {
    // Admin pages of plugins (plugins/<id>/admin/*.svelte) live outside this folder: they reach the
    // admin's modules through $admin, and their bare imports resolve from here (no node_modules there).
    alias: { $admin: fileURLToPath(new URL('./src/lib', import.meta.url)) },
    dedupe: ['svelte', 'bits-ui', 'openapi-fetch', '@testing-library/svelte', 'vitest'],
    // Svelte's client build in tests (jsdom), not its server build.
    conditions: mode === 'test' ? ['browser'] : undefined,
  },
  build: {
    outDir: 'dist',
    assetsInlineLimit: 0,
    // The editor chunk (Tiptap, ProseMirror) is large but only loaded on the editor page.
    chunkSizeWarningLimit: 600,
  },
  server: {
    port: 5173,
    strictPort: true,
    fs: { allow: ['.', '../plugins'] },
  },
  test: {
    environment: 'jsdom',
    setupFiles: ['src/test-setup.ts'],
    include: ['src/**/*.test.ts', '../plugins/*/admin/**/*.test.ts'],
  },
}));
