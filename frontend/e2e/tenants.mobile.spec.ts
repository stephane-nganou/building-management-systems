import { expect, test } from '@playwright/test';

import {
  DEMO_OWNER,
  expectNoSidewaysScroll,
  openFromMenu,
  openSignIn,
  seedTenant,
  signIn,
} from './support';

test('on a phone the tenants fit the screen, and so does a new one', async ({ page }) => {
  await openSignIn(page);
  await signIn(page, DEMO_OWNER.username, DEMO_OWNER.password);
  const lastName = await seedTenant(page);

  await openFromMenu(page, 'Tenants');
  await expect(page.locator('table.sheet')).toContainText(lastName);
  await expectNoSidewaysScroll(page);

  await page.getByRole('button', { name: 'Add tenant' }).first().click();
  await expect(page.locator('dialog.panel')).toBeInViewport({ ratio: 1 });
});
