import { svelte } from '@sveltejs/vite-plugin-svelte';
import tailwindcss from '@tailwindcss/vite';
import { fileURLToPath } from 'node:url';
import { defineConfig } from 'vitest/config';

// The strict CSP (no inline script, no inline style) holds because Svelte and Tailwind emit CSS
// files and assets are never inlined as data: URIs. AdminDeliveryTest and csp.test.ts check it.
export default defineConfig(({ mode }) => ({
  plugins: [tailwindcss(), svelte()],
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
