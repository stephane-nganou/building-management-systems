import { expect, test } from '@playwright/test';

import {
  DEMO_OWNER,
  chooseNewPassword,
  expectNavLabels,
  openSignIn,
  signIn,
  signOut,
  submitSignIn,
  switchLanguage,
  uniqueEmail,
} from './support';

/**
 * The heart of the product's access rules: an owner creates an assistant, hands
 * over a password, and that assistant sees only what they were granted. Nothing
 * else may even hint at existing.
 */
test('an owner creates an assistant who then sees only what they were granted', async ({
  page,
}) => {
  const email = uniqueEmail('helper');

  await openSignIn(page);
  await signIn(page, DEMO_OWNER.username, DEMO_OWNER.password);

  await page.getByRole('link', { name: 'Assistants' }).click();
  await page
    .getByRole('button', { name: /add assistant/i })
    .first()
    .click();

  await page.getByLabel('First name').fill('Karl');
  await page.getByLabel('Last name').fill('Helfer');
  await page.getByLabel('Their email').fill(email);
  await page.getByLabel('View expenses').check();
  await page.getByRole('button', { name: /create assistant/i }).click();

  // The password is shown once, for the owner to pass on.
  await expect(page.getByRole('heading', { name: /hand these over/i })).toBeVisible();
  const temporaryPassword = await page.getByLabel('Temporary password').inputValue();
  expect(temporaryPassword).not.toBe('');
  await page.getByRole('button', { name: /done/i }).click();

  await expect(page.locator('table.sheet')).toContainText(email);
  await signOut(page);
  await openSignIn(page);

  // The assistant signs in for the first time and has to choose their own password.
  await submitSignIn(page, email, temporaryPassword);
  await chooseNewPassword(page, temporaryPassword, 'assistant-own-secret');

  await expect(page.locator('.spine-foot .role')).toHaveText(/assisting/i);
  await expectNavLabels(page, ['Expenses']);

  // Asking for a screen they were not granted takes them somewhere they may be,
  // and the Assistants screen is never theirs.
  await page.goto('/invoices');
  await expect(page).toHaveURL(/\/expenses$/);
  await page.goto('/assistants');
  await expect(page).toHaveURL(/\/expenses$/);
});

/** The refusal is a code; each language words it, in the dialog that caused it. */
test('an owner is told in each language that they cannot be their own assistant', async ({
  page,
}) => {
  await openSignIn(page);
  await signIn(page, DEMO_OWNER.username, DEMO_OWNER.password);
  await page.getByRole('link', { name: 'Assistants' }).click();

  for (const [language, add, cancel, refusal] of [
    ['en', 'Add assistant', 'Cancel', 'You cannot add yourself as an assistant.'],
    ['fr', 'Ajouter un assistant', 'Annuler', 'Vous ne pouvez pas vous ajouter comme assistant.'],
    [
      'de',
      'Assistenz hinzufügen',
      'Abbrechen',
      'Sie können sich nicht selbst als Assistenz hinzufügen.',
    ],
  ] as const) {
    await switchLanguage(page, language);
    await page.getByRole('button', { name: add }).first().click();
    const dialog = page.getByRole('dialog');
    await dialog.locator('#firstName').fill('Olga');
    await dialog.locator('#lastName').fill('Owner');
    await dialog.locator('#email').fill('owner@bms.local');
    await dialog.getByRole('checkbox').first().check();
    await dialog.locator('button.primary').click();

    await expect(dialog.getByRole('alert')).toHaveText(refusal);
    await dialog.getByRole('button', { name: cancel, exact: true }).click();
  }
});
