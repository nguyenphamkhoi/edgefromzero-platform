import { defineConfig, devices } from '@playwright/test';

// MIG-05: the launch tests run against the production compose (deploy/e2e/) at E2E_BASE_URL; without it the stub smoke
// tests run against vite preview.
const launchBaseUrl = process.env.E2E_BASE_URL;

export default defineConfig({
  testDir: './e2e',
  fullyParallel: true,
  forbidOnly: !!process.env.CI,
  reporter: process.env.CI ? [['github'], ['html', { open: 'never' }]] : 'list',
  // The launch flows share one stack and one Administrator: one at a time.
  workers: launchBaseUrl ? 1 : undefined,
  use: { trace: 'on-first-retry' },
  projects: [
    // The smoke tests (OPS-09): `pnpm test:e2e` runs this project only.
    {
      name: 'chromium',
      testIgnore: 'launch/**',
      use: { ...devices['Desktop Chrome'], baseURL: 'http://localhost:5183' },
    },
    // The launch tests (MIG-05, Phase 4 decision 17): the bootstrap Administrator first, then the three flows.
    {
      name: 'launch-setup',
      testDir: './e2e/launch',
      testMatch: '*.setup.ts',
      timeout: 120_000,
      use: { ...devices['Desktop Chrome'], baseURL: launchBaseUrl ?? 'https://localhost', ignoreHTTPSErrors: true },
    },
    {
      name: 'launch',
      testDir: './e2e/launch',
      testMatch: '*.spec.ts',
      dependencies: ['launch-setup'],
      timeout: 120_000,
      use: { ...devices['Desktop Chrome'], baseURL: launchBaseUrl ?? 'https://localhost', ignoreHTTPSErrors: true },
    },
  ],
  // vite preview serves the production build (run `build` first); in live mode it proxies /api to the backend.
  webServer: launchBaseUrl
    ? undefined
    : {
        command: 'npx vite preview --port 5183 --strictPort',
        url: 'http://localhost:5183',
        reuseExistingServer: !process.env.CI,
      },
});
