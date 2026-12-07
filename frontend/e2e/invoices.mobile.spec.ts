import { expect, test } from '@playwright/test';

import { expectNoSidewaysScroll, openFromMenu, seedTenant, signInAsOwner } from './support';

test('on a phone an invoice can be started without scrolling sideways', async ({ page }) => {
  await signInAsOwner(page);
  await seedTenant(page);

  await openFromMenu(page, 'Invoices');
  await expect(page.getByRole('heading', { name: 'Invoices', exact: true })).toBeVisible();
  await expectNoSidewaysScroll(page);

  await page.getByRole('button', { name: 'Create invoice' }).first().click();
  const dialog = page.locator('dialog.panel');
  await expect(dialog).toBeVisible();
  // As wide as the screen allows, never wider: the dialog scrolls down, not across.
  const box = (await dialog.boundingBox())!;
  expect(box.x).toBeGreaterThanOrEqual(0);
  expect(box.x + box.width).toBeLessThanOrEqual(page.viewportSize()!.width);
});
