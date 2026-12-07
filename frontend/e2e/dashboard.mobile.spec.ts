import { expect, test } from '@playwright/test';

import { expectNoSidewaysScroll, openFromMenu, signInAsOwner } from './support';

test('on a phone the rail folds into a menu, and nothing scrolls sideways', async ({ page }) => {
  await signInAsOwner(page);

  await expect(page.getByRole('heading', { name: 'Overview' })).toBeVisible();
  await expect(page.locator('aside.spine')).toBeHidden();
  await expectNoSidewaysScroll(page);

  await openFromMenu(page, 'Tenants');
  await expect(page.getByRole('heading', { name: 'Tenants', exact: true })).toBeVisible();
  // Following a link closes the drawer behind it.
  await expect(page.locator('aside.spine')).toBeHidden();
});
