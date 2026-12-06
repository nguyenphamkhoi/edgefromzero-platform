import { expect, test } from '@playwright/test';

const live = process.env.SMOKE_API === 'live';

test.beforeEach(async ({ page }) => {
  if (!live) {
    // Stub mode: no backend; the silent refresh at start gets a 401 and the app stays in the guest state.
    await page.route('**/api/**', (route) =>
      route.fulfill({
        status: 401,
        contentType: 'application/problem+json',
        body: JSON.stringify({ status: 401, code: 'REFRESH_TOKEN_INVALID' }),
      }),
    );
  }
});

test('home page shows the site title', async ({ page }) => {
  await page.goto('/');
  await expect(page).toHaveTitle('Home · EdgeFromZero');
  await expect(page.getByText('The blog moves here in Phase 2')).toBeVisible();
});

test('an unknown address shows the 404 page', async ({ page }) => {
  await page.goto('/no-such-page');
  await expect(page).toHaveTitle('Page not found · EdgeFromZero');
  await expect(page.getByRole('link', { name: 'Back to the home page' })).toBeVisible();
});
