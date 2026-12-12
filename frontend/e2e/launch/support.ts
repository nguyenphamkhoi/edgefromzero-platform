import { test as base, expect, type Browser, type Page } from '@playwright/test';
import { mkdirSync, readFileSync, writeFileSync } from 'node:fs';
import { dirname, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';
import { stepAt, totpCode } from './totp';

/**
 * Shared pieces of the launch tests (MIG-05, Phase 4 decision 17): they run against the production compose with the e2e
 * override (deploy/e2e/), base URL from E2E_BASE_URL, Mailpit's API at E2E_MAILPIT_URL.
 */
export const BASE_URL = process.env.E2E_BASE_URL ?? 'https://localhost';
export const MAILPIT_URL = process.env.E2E_MAILPIT_URL ?? 'http://localhost:8025';
/** BOOTSTRAP_ADMIN_EMAIL of deploy/e2e/e2e.env. */
export const ADMIN_EMAIL = process.env.E2E_ADMIN_EMAIL ?? 'admin@e2e.test';
export const PASSWORD = 'launch-test-password-1';
/** The forum category the setup creates: the seeded categories are for staff only. */
export const CATEGORY = { name: 'Launch tests', slug: 'launch-tests' };

const here = dirname(fileURLToPath(import.meta.url));
/** Phase 3's MT5 report fixture (JRN-03): positions 1001, 1002 and 1005 import, three rows are refused. */
export const MT5_FIXTURE = resolve(here, '../../../backend/src/test/resources/journal/import/mt5-report.html');
/** The bootstrap Administrator's password and TOTP secret, written by the setup project (test-results is ignored). */
const STATE_FILE = resolve(here, '../../test-results/launch-admin.json');

/** A short suffix unique per run, for addresses, handles and titles. */
export function uniqueSuffix(): string {
  return Date.now().toString(36).slice(-6) + Math.floor(Math.random() * 1296).toString(36);
}

/** Collects Content-Security-Policy violations reported in the browser console of every page it watches. */
export class CspWatch {
  readonly violations: string[] = [];

  watch(page: Page): Page {
    page.on('console', (message) => {
      if (message.type() === 'error' && /Content[- ]Security[- ]Policy/i.test(message.text())) {
        this.violations.push(`${page.url()}: ${message.text()}`);
      }
    });
    return page;
  }
}

/** Every launch test fails on a CSP violation in the console of any page it opened through `csp`. */
export const test = base.extend<{ csp: CspWatch }>({
  csp: [
    async ({ page }, use) => {
      const csp = new CspWatch();
      csp.watch(page);
      await use(csp);
      expect(csp.violations, 'Content-Security-Policy violations').toEqual([]);
    },
    { auto: true },
  ],
  // On a failure the CI log shows where the page stood, since the report itself is an artifact to download.
  page: async ({ page }, run, testInfo) => {
    const problems: string[] = [];
    page.on('pageerror', (error) => problems.push(`page error: ${error.message}`));
    page.on('console', (message) => {
      if (message.type() === 'error') problems.push(`console error: ${message.text()}`);
    });
    page.on('requestfailed', (request) =>
      problems.push(`request failed: ${request.url()} ${request.failure()?.errorText}`),
    );
    page.on('response', (response) => {
      if (response.status() >= 400) problems.push(`answer ${response.status()}: ${response.url()}`);
    });
    await run(page);
    if (testInfo.status !== testInfo.expectedStatus) {
      console.log(`Problems seen by the page:\n${problems.slice(-30).join('\n') || '(none)'}`);
      const text = await page
        .locator('body')
        .innerText({ timeout: 2_000 })
        .catch(() => '(no body)');
      console.log(`Page at the failure: ${page.url()}\n${text.slice(0, 1_500)}`);
    }
  },
});
export { expect };

/** A page in a new browser context (a second person), watched for CSP violations. */
export async function newPersonPage(browser: Browser, csp: CspWatch): Promise<Page> {
  const context = await browser.newContext({ baseURL: BASE_URL, ignoreHTTPSErrors: true });
  return csp.watch(await context.newPage());
}

interface MailpitSummary {
  ID: string;
  Subject: string;
}

/** Waits for the newest email to `to` that holds a single-use link to `path` and returns the link's path and fragment. */
export async function linkFromMail(to: string, path: string, timeoutMs = 60_000): Promise<string> {
  const pattern = new RegExp(`https?://[^\\s"'<>]+${path.replace(/[/.]/g, '\\$&')}#token=[A-Za-z0-9_-]+`);
  const deadline = Date.now() + timeoutMs;
  while (Date.now() < deadline) {
    const search = await fetch(`${MAILPIT_URL}/api/v1/search?query=${encodeURIComponent(`to:"${to}"`)}`);
    if (search.ok) {
      const { messages } = (await search.json()) as { messages: MailpitSummary[] };
      for (const summary of messages ?? []) {
        const message = await fetch(`${MAILPIT_URL}/api/v1/message/${summary.ID}`);
        if (!message.ok) continue;
        const { Text, HTML } = (await message.json()) as { Text?: string; HTML?: string };
        const match = pattern.exec(`${Text ?? ''}\n${HTML ?? ''}`);
        if (match) {
          const url = new URL(match[0].replace(/&amp;/g, '&'));
          return url.pathname + url.hash;
        }
      }
    }
    await new Promise((done) => setTimeout(done, 1_000));
  }
  throw new Error(`No email to ${to} with a ${path} link within ${timeoutMs / 1000} s`);
}

export async function logIn(page: Page, email: string, password = PASSWORD): Promise<void> {
  await page.goto('/login');
  await page.getByLabel('Email').fill(email);
  await page.getByLabel('Password').fill(password);
  await page.getByRole('button', { name: 'Log in' }).click();
}

export interface Member {
  email: string;
  handle: string;
  displayName: string;
}

/** A guest registers, verifies the address with the link from Mailpit and logs in. */
export async function registerMember(page: Page, prefix: string): Promise<Member> {
  const suffix = uniqueSuffix();
  const member: Member = {
    email: `${prefix}-${suffix}@e2e.test`,
    handle: `${prefix}_${suffix}`.slice(0, 20),
    displayName: `${prefix} ${suffix}`,
  };
  await page.goto('/register');
  await page.getByLabel('Email').fill(member.email);
  await page.getByLabel('Display name').fill(member.displayName);
  await page.getByLabel('Handle').fill(member.handle);
  await page.getByLabel('Password').fill(PASSWORD);
  await page.getByRole('button', { name: 'Create account' }).click();
  await expect(page.getByRole('heading', { name: 'Check your email' })).toBeVisible();

  await page.goto(await linkFromMail(member.email, '/verify-email'));
  await expect(page.getByRole('heading', { name: 'Email verified' })).toBeVisible();

  await logIn(page, member.email);
  await expect(page).not.toHaveURL(/\/login/);
  return member;
}

interface AdminState {
  password: string;
  secret: string;
  lastStep: number;
}

export function saveAdminState(state: AdminState): void {
  mkdirSync(dirname(STATE_FILE), { recursive: true });
  writeFileSync(STATE_FILE, JSON.stringify(state));
}

function loadAdminState(): AdminState {
  return JSON.parse(readFileSync(STATE_FILE, 'utf8')) as AdminState;
}

/**
 * A code of a step not used before: the server accepts each step once, so a second login within the same 30 seconds
 * waits for the next step.
 */
export async function freshCode(state: AdminState): Promise<string> {
  let step = stepAt(Date.now());
  while (step <= state.lastStep) {
    await new Promise((done) => setTimeout(done, 1_000));
    step = stepAt(Date.now());
  }
  state.lastStep = step;
  saveAdminState(state);
  return totpCode(state.secret, step);
}

/** The bootstrap Administrator logs in with the password and a TOTP code (the setup project made both). */
export async function logInAsAdmin(page: Page): Promise<void> {
  const state = loadAdminState();
  await logIn(page, ADMIN_EMAIL, state.password);
  await expect(page).toHaveURL(/\/login\/totp/);
  await page.getByLabel('Code').fill(await freshCode(state));
  await page.getByRole('button', { name: 'Verify' }).click();
  // A refused code shows an alert on the page; name it in the failure instead of only the address.
  const alert = page.getByRole('alert');
  await expect(page)
    .not.toHaveURL(/\/login/)
    .catch(async (error: unknown) => {
      const text = (await alert.count()) > 0 ? await alert.first().innerText() : 'no alert';
      throw new Error(`The login did not finish (page ${page.url()}, ${text})`, { cause: error });
    });
}
