import { expect, test } from '@playwright/test';

import { expectNoSidewaysScroll, openFromMenu, seedTenant, signInAsOwner } from './support';

test('on a phone the tenants fit the screen, and so does a new one', async ({ page }) => {
  await signInAsOwner(page);
  const lastName = await seedTenant(page);

  await openFromMenu(page, 'Tenants');
  await expect(page.locator('table.sheet')).toContainText(lastName);
  await expectNoSidewaysScroll(page);

  await page.getByRole('button', { name: 'Add tenant' }).first().click();
  await expect(page.locator('dialog.panel')).toBeInViewport({ ratio: 1 });
});
