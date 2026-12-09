import { APIResponse, Page, Response, expect, test } from '@playwright/test';

/**
 * Where the stack under test serves its API: the same API_VERSION the stack was
 * built with, v1 when none was named.
 */
export const API = `/api/${process.env['API_VERSION'] ?? 'v1'}`;

/*
 * The stack's other addresses, the development stack's by default. The app's own
 * is Playwright's baseURL (E2E_BASE_URL, in playwright.config.ts). In production
 * Keycloak sits on the app's origin under /auth/; a URL here ends with a slash.
 */
export const KEYCLOAK_URL = process.env['E2E_KEYCLOAK_URL'] ?? 'http://localhost:8081/';
const MAILPIT_URL = process.env['E2E_MAILPIT_URL'] ?? 'http://localhost:8025/api/v1';

/** The realm's client secret, which production sets to one of its own. */
export const KEYCLOAK_CLIENT_SECRET =
  process.env['E2E_KEYCLOAK_CLIENT_SECRET'] ?? 'bms-backend-secret';

/** The origin of the app under test, from the baseURL fixture. */
export function appOrigin(): string {
  return new URL(test.info().project.use.baseURL!).origin;
}

/**
 * A page of the app itself: on its origin, and not one of Keycloak's pages,
 * which in production share that origin under /auth/realms/.
 */
export function inApp(url: URL): boolean {
  return url.origin === appOrigin() && !url.pathname.includes('/realms/');
}

/** The demo owner seeded by the realm export. */
export const DEMO_OWNER = { username: 'owner', password: 'owner-demo-pass' };

/** The administrator seeded by the realm export. */
export const DEMO_ADMIN = { username: 'admin', password: 'admin-demo-pass' };

/** Emails have to be unique per run, because accounts are never deleted. */
export function uniqueEmail(prefix: string): string {
  return `${prefix}-${Date.now()}-${Math.floor(Math.random() * 1000)}@example.test`;
}

/**
 * Opens the landing page a visitor sees and follows its sign in button to the
 * sign in form. Returns the landing page's own response, for its headers.
 */
export async function openSignIn(page: Page): Promise<Response | null> {
  const response = await page.goto('/');
  await page.getByRole('button', { name: 'Sign in', exact: true }).click();
  await page.waitForURL(/\/realms\/bms\/protocol\/openid-connect/);
  return response;
}

/**
 * Fills the sign in form.
 *
 * <p>This is the one page of Keycloak anybody still sees, and the application
 * does not send anyone here itself: it asks the backend to sign the browser in,
 * and the backend is what redirects. Where it lands depends on the account: the
 * portfolio for most, our own password screen for one signing in the first time.
 */
export async function submitSignIn(page: Page, username: string, password: string): Promise<void> {
  await page.getByLabel(/username or email/i).fill(username);
  await page.getByLabel('Password', { exact: true }).fill(password);
  await page.getByRole('button', { name: /sign in/i }).click();
}

/**
 * The link in the email Keycloak sends a new owner to confirm their address.
 * Mailpit catches every email; its API is how the suite opens the inbox.
 */
export async function confirmationLink(page: Page, email: string): Promise<string> {
  let link: string | undefined;
  await expect
    .poll(
      async () => {
        const found = await (
          await page.request.get(`${MAILPIT_URL}/search?query=to:${email}`)
        ).json();
        if (found.messages.length === 0) {
          return undefined;
        }
        const message = await (
          await page.request.get(`${MAILPIT_URL}/message/${found.messages[0].ID}`)
        ).json();
        link = /https?:\/\/\S+\/login-actions\/action-token\?[^\s"<]+/.exec(message.Text)?.[0];
        return link;
      },
      { message: `a confirmation email for ${email}` },
    )
    .toBeTruthy();
  return link!;
}

/**
 * Registers a landlord of its own, confirms the address and lands signed in, for
 * a spec whose data should land in nobody else's portfolio.
 */
export async function registerOwner(page: Page, prefix: string): Promise<void> {
  const email = uniqueEmail(prefix);
  await page.goto('/register');
  await page.getByLabel('First name').fill('Sina');
  await page.getByLabel('Last name').fill('Siegel');
  await page.getByLabel('Email').fill(email);
  await page.getByLabel('Password').fill('a-good-secret');
  await page.getByRole('button', { name: /create account/i }).click();
  await page.getByRole('button', { name: /sign in/i }).click();
  await submitSignIn(page, email, 'a-good-secret');
  await page.goto(await confirmationLink(page, email));
  await expect(page.locator('aside.spine')).toBeVisible();
}

/** Signs in an account that is ready to use, and waits for the app to take over. */
export async function signIn(page: Page, username: string, password: string): Promise<void> {
  await submitSignIn(page, username, password);
  await page.waitForURL(inApp);
}

/** The demo owner signs in from the landing page. */
export async function signInAsOwner(page: Page): Promise<void> {
  await openSignIn(page);
  await signIn(page, DEMO_OWNER.username, DEMO_OWNER.password);
}

/**
 * An assistant signs in holding a password their owner read out to them, and the
 * application shows them nothing else until they have replaced it. The screen is
 * ours, not Keycloak's: the obligation is recorded on our own record, so that
 * nobody has to leave the application to discharge it.
 */
export async function chooseNewPassword(
  page: Page,
  currentPassword: string,
  password: string,
): Promise<void> {
  await expect(page.getByRole('heading', { name: /choose your password/i })).toBeVisible();
  await page.getByLabel('Current password').fill(currentPassword);
  await page.getByLabel('New password', { exact: true }).fill(password);
  await page.getByLabel('Repeat it').fill(password);
  await page.getByRole('button', { name: /save password/i }).click();
  await expect(page.locator('aside.spine')).toBeVisible();
}

/**
 * Signs out through the app. The backend ends the session at both ends, and the
 * browser comes back to an application that has nobody signed in, which shows
 * the landing page.
 */
export async function signOut(page: Page): Promise<void> {
  await page.getByRole('button', { name: /sign out/i }).click();
  await expect(page.getByRole('button', { name: 'Sign in', exact: true })).toBeVisible();
}

/**
 * Asserts the sidebar entries the signed in user can see.
 *
 * <p>Retrying matters here. Reading the labels into an array and comparing that
 * takes one snapshot, and a snapshot can be taken before the browser has
 * applied a change the test just asked for: signing in, or switching language.
 * `toHaveText` polls until the sidebar settles, so a busy machine is slow
 * rather than red.
 */
export async function expectNavLabels(page: Page, labels: string[]): Promise<void> {
  await expect(page.locator('aside.spine nav a')).toHaveText(labels);
}

/** Clicks EN, FR or DE in the language switcher, on the sidebar or a gate page. */
export async function switchLanguage(page: Page, language: 'en' | 'fr' | 'de'): Promise<void> {
  await page.getByRole('button', { name: language.toUpperCase(), exact: true }).click();
}

/**
 * Calls the API as the signed in owner, through the same session and CSRF
 * cookie the application itself uses, and expects it to succeed.
 */
export async function callApi(
  page: Page,
  method: 'POST' | 'DELETE',
  path: string,
  data?: object,
): Promise<APIResponse> {
  const token = (await page.context().cookies()).find(
    (cookie) => cookie.name === 'XSRF-TOKEN',
  )!.value;
  const response = await page.request.fetch(path, {
    method,
    data,
    headers: { 'X-XSRF-TOKEN': token },
  });
  expect(response.ok(), `${method} ${path} answered ${response.status()}`).toBeTruthy();
  return response;
}

/**
 * Asserts the page does not scroll sideways: on a phone a wide table scrolls
 * inside its own frame, and a dialog fits the screen.
 */
export async function expectNoSidewaysScroll(page: Page): Promise<void> {
  const width = page.viewportSize()!.width;
  await expect
    .poll(() => page.evaluate(() => document.documentElement.scrollWidth))
    .toBeLessThanOrEqual(width);
}

/** On a phone the rail is a drawer: opens it and follows one of its links. */
export async function openFromMenu(page: Page, label: string): Promise<void> {
  await page.getByRole('button', { name: 'Open menu' }).click();
  await page.locator('aside.spine').getByRole('link', { name: label }).click();
}

/**
 * A building, an apartment in it and a tenant renting it, through the API as
 * the signed in owner, each named uniquely. Returns the tenant's last name.
 */
export async function seedTenant(page: Page): Promise<string> {
  const stamp = Date.now();
  const building = await (
    await callApi(page, 'POST', `${API}/buildings`, { name: `Phone ${stamp}`, currency: 'EUR' })
  ).json();
  const apartment = await (
    await callApi(page, 'POST', `${API}/buildings/${building.id}/apartments`, {
      label: `P-${stamp}`,
      rooms: 2,
      bedrooms: 1,
      bathrooms: 1,
      kitchens: 1,
      toilets: 1,
      baseRent: 700,
      utilitiesAdvance: 120,
      status: 'OCCUPIED',
    })
  ).json();
  const lastName = `Handy${stamp}`;
  await callApi(page, 'POST', `${API}/apartments/${apartment.id}/tenants`, {
    firstName: 'Pia',
    lastName,
    leaseStart: '2026-01-01',
    active: true,
  });
  return lastName;
}
