/// <reference types="vitest/config" />
import react from '@vitejs/plugin-react';
import { defineConfig } from 'vite';

const backend = 'http://localhost:8180';
// '/rss.xml' (CMS-10), the sitemap and robots (CMS-11) are served by the backend, as Caddy routes them in production.
const proxy = {
  '/api': backend,
  '/media': backend,
  '/.well-known': backend,
  '/rss.xml': backend,
  '/sitemap.xml': backend,
  '/sitemap-index.xml': backend,
  '/robots.txt': backend,
};

export default defineConfig({
  plugins: [react()],
  server: { port: 5183, proxy },
  preview: { port: 5183, proxy },
  build: {
    manifest: true,
    // Code of these areas lands in its own named chunk (never absorbing shared dependencies), which the entry and the
    // public route group must not import statically; scripts/check-bundles.mjs checks that against the manifest.
    rolldownOptions: {
      // The groups below leave their dependencies out (includeDependenciesRecursively: false), so a group's chunk and
      // the chunk of the route that loads it can import each other. Rolldown then needs these two options to keep
      // each module's code running in source order; without them a chunk could call a dependency that the other
      // chunk had not set up yet ("be is not a function" on every /admin page, an undefined helper in the editor).
      preserveEntrySignatures: 'allow-extension',
      output: {
        strictExecutionOrder: true,
        codeSplitting: {
          groups: [
            { name: 'admin', test: /[\\/]src[\\/]features[\\/]admin[\\/]/, includeDependenciesRecursively: false },
            { name: 'journal', test: /[\\/]src[\\/]features[\\/]journal[\\/]/, includeDependenciesRecursively: false },
            // TipTap, ProseMirror and RichTextEditor: reached only through LazyRichTextEditor's dynamic import.
            {
              name: 'editor',
              test: /[\\/](node_modules[\\/](@tiptap[\\/]|prosemirror-)|src[\\/]shared[\\/]richtext[\\/]editor[\\/])/,
              includeDependenciesRecursively: false,
            },
            // The public rich-text pieces (RichTextView, YouTubeLite, CodeBlock, youtube.ts) are shared by the editor,
            // the admin pages and later the public pages: one chunk of their own, so loading the editor never pulls in
            // a route group's chunk.
            {
              name: 'richtext',
              test: /[\\/]src[\\/]shared[\\/]richtext[\\/][^\\/]+$/,
              includeDependenciesRecursively: false,
            },
          ],
        },
      },
    },
  },
  test: {
    environment: 'jsdom',
    globals: true,
    // The 5 s default fails slow tests when the whole suite runs in parallel on a loaded machine.
    testTimeout: 15000,
    setupFiles: ['./src/test/setup.ts'],
    exclude: ['e2e/**', 'node_modules/**'],
    include: ['src/**/*.test.{ts,tsx}', 'scripts/**/*.test.{ts,mjs}'],
  },
});
