import { svelte } from '@sveltejs/vite-plugin-svelte';
import tailwindcss from '@tailwindcss/vite';
import { defineConfig } from 'vitest/config';

// The strict CSP (no inline script, no inline style) holds because Svelte and Tailwind emit CSS
// files and assets are never inlined as data: URIs. AdminDeliveryTest and csp.test.ts check it.
export default defineConfig(({ mode }) => ({
  plugins: [tailwindcss(), svelte()],
  base: '/admin/',
  build: {
    outDir: 'dist',
    assetsInlineLimit: 0,
    // The editor chunk (Tiptap, ProseMirror) is large but only loaded on the editor page.
    chunkSizeWarningLimit: 600,
  },
  server: {
    port: 5173,
    strictPort: true,
  },
  // Svelte's client build in tests (jsdom), not its server build.
  resolve: mode === 'test' ? { conditions: ['browser'] } : undefined,
  test: {
    environment: 'jsdom',
    setupFiles: ['src/test-setup.ts'],
  },
}));
