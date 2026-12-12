import {
  ADMIN_EMAIL,
  CATEGORY,
  PASSWORD,
  expect,
  linkFromMail,
  logIn,
  logInAsAdmin,
  saveAdminState,
  test,
} from './support';
import { stepAt, totpCode } from './totp';

/**
 * The bootstrap Administrator of the fresh launch stack (MIG-05): accepts the invitation from Mailpit, sets up TOTP (codes
 * computed by ./totp.ts), logs in again with a code and creates a forum category every member may start threads in.
 * Runs once before the launch specs (project dependency); the stack must be fresh (deploy/e2e/stack.sh down, then up).
 */
test('the bootstrap Administrator accepts the invitation and sets up two-factor authentication', async ({ page }) => {
  await page.goto(await linkFromMail(ADMIN_EMAIL, '/accept-invitation'));
  await page.getByLabel('New password').fill(PASSWORD);
  await page.getByLabel('Type it again').fill(PASSWORD);
  await page.getByRole('button', { name: 'Set password' }).click();
  await expect(page.getByRole('heading', { name: 'Password saved' })).toBeVisible();

  // A staff account without a second factor is sent to the setup page.
  await logIn(page, ADMIN_EMAIL);
  await expect(page).toHaveURL(/\/account\/totp-setup/);
  await page.getByLabel('Current password').fill(PASSWORD);
  await page.getByRole('button', { name: 'Start setup' }).click();
  const secret = ((await page.getByLabel('Secret').textContent()) ?? '').replace(/\s/g, '');
  expect(secret).toMatch(/^[A-Z2-7]{16,}$/);
  const step = stepAt(Date.now());
  saveAdminState({ password: PASSWORD, secret, lastStep: step });
  await page.getByLabel('Code from the app').fill(totpCode(secret, step));
  await page.getByRole('button', { name: 'Turn on' }).click();
  await expect(page.getByText('Two-factor authentication is on.')).toBeVisible();
  await page.getByRole('checkbox', { name: 'I saved them' }).check();
  await page.getByRole('button', { name: 'Done' }).click();

  // A new session with the second factor, as every later admin login.
  await page.context().clearCookies();
  await logInAsAdmin(page);

  await page.goto('/admin/forum/categories');
  await page.getByRole('button', { name: 'New category' }).click();
  const dialog = page.getByRole('dialog', { name: 'New category' });
  await dialog.getByLabel('Name').fill(CATEGORY.name);
  await dialog.getByLabel('Slug').fill(CATEGORY.slug);
  await dialog.getByLabel('Description').fill('Threads written by the launch tests.');
  await dialog.getByRole('radio', { name: 'Every member' }).check();
  await dialog.getByRole('button', { name: 'Create' }).click();
  await expect(page.getByRole('table').getByText(CATEGORY.name, { exact: true })).toBeVisible();
});
