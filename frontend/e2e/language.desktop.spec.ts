import { Page, expect, test } from '@playwright/test';

import {
  API,
  DEMO_OWNER,
  callApi,
  expectNavLabels,
  openSignIn,
  registerOwner,
  signIn,
  switchLanguage,
} from './support';

const ENGLISH = [
  'Overview',
  'Buildings',
  'Apartments',
  'Tenants',
  'Expenses',
  'Invoices',
  'Profit and loss',
  'Assistants',
];

const FRENCH = [
  "Vue d'ensemble",
  'Immeubles',
  'Appartements',
  'Locataires',
  'Dépenses',
  'Factures',
  'Compte de résultat',
  'Assistants',
];

const GERMAN = [
  'Übersicht',
  'Gebäude',
  'Wohnungen',
  'Mieter',
  'Ausgaben',
  'Rechnungen',
  'Gewinn und Verlust',
  'Assistenz',
];

const SPANISH = [
  'Resumen',
  'Edificios',
  'Viviendas',
  'Inquilinos',
  'Gastos',
  'Facturas',
  'Pérdidas y ganancias',
  'Asistentes',
];

test.describe('language', () => {
  test('the whole app switches to French and stays there', async ({ page }) => {
    await openSignIn(page);
    await signIn(page, DEMO_OWNER.username, DEMO_OWNER.password);

    await expectNavLabels(page, ENGLISH);

    await switchLanguage(page, 'fr');

    // Navigation, headings and the footer all follow, without a reload.
    await expectNavLabels(page, FRENCH);
    await expect(page.locator('.spine-foot .role')).toHaveText(/propriétaire/i);
    await expect(page.getByRole('button', { name: 'Se déconnecter' })).toBeVisible();
    await expect(page.locator('html')).toHaveAttribute('lang', 'fr');

    // A screen loaded after the switch is French from the start.
    await page.getByRole('link', { name: 'Immeubles' }).click();
    await expect(page.getByRole('heading', { name: 'Immeubles' })).toBeVisible();
    await expect(page.getByRole('button', { name: 'Ajouter un immeuble' }).first()).toBeVisible();

    // The choice survives a reload, which is the whole point of remembering it.
    await page.reload();
    await expectNavLabels(page, FRENCH);

    await switchLanguage(page, 'en');
    await expectNavLabels(page, ENGLISH);
  });

  test('the whole app switches to German', async ({ page }) => {
    await openSignIn(page);
    await signIn(page, DEMO_OWNER.username, DEMO_OWNER.password);

    await switchLanguage(page, 'de');

    await expectNavLabels(page, GERMAN);
    await expect(page.locator('.spine-foot .role')).toHaveText(/eigentümer/i);
    await expect(page.locator('html')).toHaveAttribute('lang', 'de');

    // The overview has a "Gebäude" link of its own; this is the sidebar's.
    await page.locator('aside.spine').getByRole('link', { name: 'Gebäude' }).click();
    await expect(page.getByRole('button', { name: 'Gebäude anlegen' }).first()).toBeVisible();

    await switchLanguage(page, 'en');
    await expectNavLabels(page, ENGLISH);
  });

  test('the whole app switches to Spanish', async ({ page }) => {
    await openSignIn(page);
    await signIn(page, DEMO_OWNER.username, DEMO_OWNER.password);

    await switchLanguage(page, 'es');

    await expectNavLabels(page, SPANISH);
    await expect(page.locator('.spine-foot .role')).toHaveText(/propietario/i);
    await expect(page.getByRole('button', { name: 'Cerrar sesión' })).toBeVisible();
    await expect(page.locator('html')).toHaveAttribute('lang', 'es');

    await page.locator('aside.spine').getByRole('link', { name: 'Edificios' }).click();
    await expect(page.getByRole('button', { name: 'Añadir edificio' }).first()).toBeVisible();

    await switchLanguage(page, 'en');
    await expectNavLabels(page, ENGLISH);
  });

  /** The sign in page is Keycloak's, so it takes realm, theme and backend together to speak German. */
  /** The acceptance case of BM-36: the API sends a code, the German words are the app's. */
  test('a German owner reads in German that a building is gone', async ({ page }) => {
    await registerOwner(page, 'gone-de');
    const created = await callApi(page, 'POST', `${API}/buildings`, {
      name: 'Weg 1',
      currency: 'EUR',
    });
    const building = (await created.json()).id;

    await switchLanguage(page, 'de');
    await page.locator('aside.spine').getByRole('link', { name: 'Gebäude' }).click();
    await expect(page.getByRole('cell', { name: 'Weg 1' })).toBeVisible();

    await callApi(page, 'DELETE', `${API}/buildings/${building}`);
    await page.getByRole('button', { name: 'Löschen' }).click();
    await page.getByRole('dialog').getByRole('button', { name: 'Löschen' }).click();

    await expect(page.getByRole('alert')).toHaveText('Das Gebäude wurde nicht gefunden.');
  });

  test('a German visitor signs in on a German page', async ({ browser }) => {
    const context = await browser.newContext({ locale: 'de-DE' });
    const page = await context.newPage();

    await page.goto('/');
    await expect(page.getByRole('heading', { level: 1 })).toHaveText(
      'Ihre Gebäude, Mieten und Belege in einem Buch',
    );
    await page.getByRole('button', { name: 'Anmelden', exact: true }).click();

    await expect(page.getByRole('link', { name: 'Hier registrieren' })).toBeVisible();
    await expect(page.locator('html')).toHaveAttribute('lang', 'de');

    await context.close();
  });

  /** Spanish takes the same three: the realm's locales, the theme's, and the backend's list. */
  test('a Spanish visitor signs in on a Spanish page', async ({ browser }) => {
    const context = await browser.newContext({ locale: 'es-ES' });
    const page = await context.newPage();

    await page.goto('/');
    await expect(page.getByRole('heading', { level: 1 })).toHaveText(
      'Sus edificios, alquileres y recibos en un solo libro',
    );
    await page.getByRole('button', { name: 'Iniciar sesión', exact: true }).click();

    await expect(page.getByRole('link', { name: 'Cree una cuenta' })).toBeVisible();
    await expect(page.locator('html')).toHaveAttribute('lang', 'es');

    await context.close();
  });

  test('a German visitor lands on a German registration page', async ({ browser }) => {
    const context = await browser.newContext({ locale: 'de-DE' });
    const page = await context.newPage();

    await page.goto('/register');

    await expect(page.getByRole('heading', { name: 'Konto erstellen' })).toBeVisible();
    await expect(page.getByLabel('Vorname')).toBeVisible();

    await context.close();
  });

  test('a French visitor lands on a French registration page', async ({ browser }) => {
    const context = await browser.newContext({ locale: 'fr-FR' });
    const page = await context.newPage();

    await page.goto('/register');

    await expect(page.getByRole('heading', { name: 'Créer votre compte' })).toBeVisible();
    await expect(page.getByLabel('Prénom')).toBeVisible();
    await expect(page.getByRole('button', { name: 'Créer le compte' })).toBeVisible();

    await context.close();
  });
});
