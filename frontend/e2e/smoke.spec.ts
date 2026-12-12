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
  await expect(page.getByRole('heading', { name: 'Latest posts' })).toBeVisible();
});

test('an unknown address shows the 404 page', async ({ page }) => {
  await page.goto('/no-such-page');
  await expect(page).toHaveTitle('Page not found · EdgeFromZero');
  await expect(page.getByRole('link', { name: 'Back to the home page' })).toBeVisible();
});

test('the verify-email page shows Email verified after a 204', async ({ page }) => {
  test.skip(live, 'stub mode only: the live backend has no known token');
  await page.route('**/api/v1/auth/verify-email', (route) => route.fulfill({ status: 204 }));
  await page.goto('/verify-email#token=abc123');
  await expect(page).toHaveTitle('Verify your email · EdgeFromZero');
  await expect(page.getByRole('heading', { name: 'Email verified' })).toBeVisible();
});

test('the login page shows the invalid-credentials message after a 401', async ({ page }) => {
  test.skip(live, 'stub mode only: the live backend has no known account');
  await page.route('**/api/v1/auth/login', (route) =>
    route.fulfill({
      status: 401,
      contentType: 'application/problem+json',
      body: JSON.stringify({ status: 401, code: 'INVALID_CREDENTIALS' }),
    }),
  );
  await page.goto('/login');
  await expect(page).toHaveTitle('Log in · EdgeFromZero');
  await page.getByLabel('Email').fill('bob@example.com');
  await page.getByLabel('Password').fill('a-long-password');
  await page.getByRole('button', { name: 'Log in' }).click();
  await expect(page.getByRole('alert')).toContainText('The email or password is not correct.');
});

test('the register page shows the check-your-email panel after a 202', async ({ page }) => {
  test.skip(live, 'stub mode only: the live backend would send a real email');
  await page.route('**/api/v1/auth/register', (route) => route.fulfill({ status: 202 }));
  await page.goto('/register');
  await expect(page).toHaveTitle('Register · EdgeFromZero');
  await page.getByLabel('Email').fill('bob@example.com');
  await page.getByLabel('Display name').fill('Bob');
  await page.getByLabel('Handle').fill('bob_1');
  await page.getByLabel('Password').fill('a-long-password');
  await page.getByRole('button', { name: 'Create account' }).click();
  await expect(page.getByRole('heading', { name: 'Check your email' })).toBeVisible();
});
