import { CATEGORY, expect, logInAsAdmin, newPersonPage, registerMember, test, uniqueSuffix } from './support';

/**
 * Launch flow 1 (MIG-05): a guest registers and verifies with the link from Mailpit, logs in and starts a thread; a
 * second member replies; the first reports the reply; the Moderator's queue (the Administrator) shows it.
 */
test('a new member starts a thread, a second member replies and the reported reply reaches the moderation queue', async ({
  page,
  browser,
  csp,
}) => {
  await registerMember(page, 'amy');
  const title = `Launch thread about position sizing ${uniqueSuffix()}`;
  await page.goto('/forum/new');
  await page.locator('#thread-new-category').click();
  await page.locator('.ant-select-item-option', { hasText: CATEGORY.name }).click();
  await page.getByLabel('Title').fill(title);
  await page.getByRole('textbox', { name: 'Post' }).click();
  await page.keyboard.type('How much of the account do you risk on one trade?');
  await page.getByRole('button', { name: 'Post thread' }).click();
  await expect(page).toHaveURL(/\/forum\/t\/\d+\//);
  await expect(page.getByRole('heading', { name: title })).toBeVisible();
  const threadPath = new URL(page.url()).pathname;

  const second = await newPersonPage(browser, csp);
  const bob = await registerMember(second, 'bob');
  await second.goto(threadPath);
  await second.getByRole('textbox', { name: 'Reply' }).click();
  await second.keyboard.type('One percent per trade, never more.');
  await second.getByRole('button', { name: 'Post reply' }).click();
  await expect(second.getByText('One percent per trade, never more.')).toBeVisible();
  await second.context().close();

  await page.reload();
  await expect(page.getByText('One percent per trade, never more.')).toBeVisible();
  await page.getByRole('button', { name: 'Report' }).first().click();
  const dialog = page.getByRole('dialog', { name: 'Report reply #1' });
  await dialog.getByRole('radio', { name: 'Spam' }).check();
  await dialog.getByRole('button', { name: 'Send report' }).click();
  await expect(dialog.getByRole('status')).toBeVisible();

  const moderator = await newPersonPage(browser, csp);
  await logInAsAdmin(moderator);
  await moderator.goto('/admin/moderation');
  await expect(moderator.getByRole('heading', { name: 'Moderation' })).toBeVisible();
  await expect(moderator.getByRole('row').filter({ hasText: `@${bob.handle}` })).toBeVisible();
  await moderator.context().close();
});
