import { expect, logInAsAdmin, test, uniqueSuffix } from './support';

/**
 * Launch flow 2 (MIG-05): the bootstrap Administrator (TOTP from the setup project) writes a post with a code block and
 * publishes it; the post is on /posts/<slug>/ and in /rss.xml.
 */
test('the Administrator publishes a post with a code block that appears on its page and in the feed', async ({
  page,
}) => {
  await logInAsAdmin(page);
  const title = `Launch check post ${uniqueSuffix()}`;
  await page.goto('/admin/posts/new');
  await page.getByLabel('Title').fill(title);
  await page
    .getByLabel('Excerpt')
    .fill('A short post written by the launch tests to check that publishing works end to end.');
  await page.locator('#post-topics').fill('Testing');
  await page.locator('#post-topics').press('Enter');
  const body = page.getByRole('textbox', { name: 'Body' });
  await body.click();
  await page.keyboard.type('Position size from the risk per trade:');
  await page.keyboard.press('Enter');
  await page.getByRole('button', { name: 'Code block' }).click();
  await page.keyboard.type('size = risk / stop_distance');
  await page.getByRole('button', { name: 'Create draft' }).click();
  await expect(page).toHaveURL(/\/admin\/posts\/[0-9a-f-]{36}$/);

  await page.getByRole('button', { name: 'Submit for review' }).click();
  await page.getByRole('button', { name: 'Approve now' }).click();
  await expect(page.getByText('Published', { exact: true }).first()).toBeVisible();
  const address =
    (await page
      .getByText(/\/posts\/[a-z0-9-]+\/ · by/)
      .first()
      .textContent()) ?? '';
  const slug = /\/posts\/([a-z0-9-]+)\//.exec(address)?.[1];
  expect(slug, 'the post address on the editor page').toBeTruthy();

  await page.goto(`/posts/${slug}/`);
  await expect(page.getByRole('heading', { name: title })).toBeVisible();
  await expect(page.locator('pre code')).toContainText('size = risk / stop_distance');

  const feed = await page.request.get('/rss.xml');
  expect(feed.status()).toBe(200);
  const xml = await feed.text();
  expect(xml).toContain(title);
  expect(xml).toContain(`/posts/${slug}/`);
});
