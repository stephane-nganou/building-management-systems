import { writeFileSync } from 'node:fs';

import { Page, expect, test } from '@playwright/test';

import { API, callApi, registerOwner, switchLanguage } from './support';

async function postJson(page: Page, path: string, data?: object): Promise<string> {
  return (await (await callApi(page, 'POST', path, data)).json()).id;
}

async function pdf(page: Page, invoice: string): Promise<Buffer> {
  const response = await page.request.get(`${API}/invoices/${invoice}/pdf`);
  expect(response.headers()['content-type']).toContain('application/pdf');
  return response.body();
}

/** A building, an apartment, its tenant, and a draft rent invoice for them. */
async function draftInvoice(page: Page): Promise<string> {
  const building = await postJson(page, `${API}/buildings`, {
    name: `Building ${Date.now()}`,
    street: 'Hauptstrasse 1',
    city: 'Berlin',
    postalCode: '10115',
    country: 'DE',
    currency: 'EUR',
  });
  const apartment = await postJson(page, `${API}/buildings/${building}/apartments`, {
    label: '1A',
    floor: 1,
    sizeSqm: 72.5,
    rooms: 3,
    bedrooms: 2,
    bathrooms: 1,
    kitchens: 1,
    toilets: 1,
    baseRent: 850,
    utilitiesAdvance: 150,
    status: 'OCCUPIED',
  });
  const tenant = await postJson(page, `${API}/apartments/${apartment}/tenants`, {
    firstName: 'Alex',
    lastName: 'Meier',
    leaseStart: '2026-01-01',
    deposit: 1800,
    active: true,
  });
  const invoice = await postJson(page, `${API}/invoices`, {
    tenantId: tenant,
    type: 'RENT',
    periodStart: '2026-02-01',
    periodEnd: '2026-02-28',
    issueDate: '2026-02-01',
    dueDate: '2026-02-15',
  });
  return invoice;
}

test('an issued invoice downloads signed by the application, a draft does not', async ({
  page,
}, testInfo) => {
  await registerOwner(page, 'signed');
  const invoice = await draftInvoice(page);

  expect((await pdf(page, invoice)).includes('/ETSI.CAdES.detached')).toBe(false);

  await postJson(page, `${API}/invoices/${invoice}/status?status=SENT`);
  const sent = await pdf(page, invoice);
  expect(sent.includes('/ETSI.CAdES.detached')).toBe(true);

  // Kept for a look in a PDF reader, or an independent validator.
  writeFileSync(testInfo.outputPath('signed-invoice.pdf'), sent);
});

/** The refusal is a code; the words are the app's, and follow its language. */
test('an invoice deleted meanwhile is reported in the language the owner reads', async ({
  page,
}) => {
  await registerOwner(page, 'gone');
  const invoice = await draftInvoice(page);
  await page.getByRole('link', { name: 'Invoices' }).click();
  await expect(page.getByRole('button', { name: 'Mark sent' })).toBeVisible();

  await callApi(page, 'DELETE', `${API}/invoices/${invoice}`);
  await page.getByRole('button', { name: 'Mark sent' }).click();

  const alert = page.getByRole('alert');
  await expect(alert).toHaveText('The invoice was not found.');
  await switchLanguage(page, 'fr');
  await expect(alert).toHaveText('La facture est introuvable.');
  await switchLanguage(page, 'de');
  await expect(alert).toHaveText('Die Rechnung wurde nicht gefunden.');
  await switchLanguage(page, 'es');
  await expect(alert).toHaveText('No se encontró la factura.');
});
