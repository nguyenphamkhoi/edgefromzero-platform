import { MT5_FIXTURE, expect, registerMember, test, uniqueSuffix } from './support';

/**
 * Launch flow 3 (MIG-05): a member creates a trading account and imports Phase 3's MT5 HTML fixture; the trades list
 * shows its trades.
 */
test('a member imports an MT5 report into a new trading account and sees its trades', async ({ page }) => {
  await registerMember(page, 'cara');
  const account = `Demo ${uniqueSuffix()}`;
  await page.goto('/journal/accounts');
  await page.getByRole('button', { name: 'New account' }).click();
  const create = page.getByRole('dialog', { name: 'New account' });
  await create.getByLabel('Name').fill(account);
  await create.getByLabel('Starting balance').fill('10000');
  await create.getByRole('button', { name: 'Create' }).click();
  await expect(page.getByRole('row').filter({ hasText: account })).toBeVisible();

  await page.getByRole('button', { name: `Import report into ${account}` }).click();
  const dialog = page.getByRole('dialog', { name: `Import report into ${account}` });
  await dialog.locator('#import-file').setInputFiles(MT5_FIXTURE);
  await dialog.getByRole('button', { name: 'Check file' }).click();
  await expect(dialog.getByText('3 new, 0 to update, 3 refused.')).toBeVisible();
  await dialog.getByRole('button', { name: 'Import 3 trades' }).click();
  await expect(dialog.getByText('Imported: 3 new, 0 updated, 3 refused.')).toBeVisible();
  await dialog.getByRole('button', { name: 'Close' }).first().click();

  await page.goto('/journal/trades');
  const rows = page.getByRole('row').filter({ hasText: account });
  await expect(rows).toHaveCount(3);
  await expect(rows.filter({ hasText: 'XAUUSD' }).first()).toBeVisible();
  await expect(rows.filter({ hasText: 'EURUSD' })).toHaveCount(1);
});
