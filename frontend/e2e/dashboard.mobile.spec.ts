import { expect, test } from '@playwright/test';

import { DEMO_OWNER, expectNoSidewaysScroll, openFromMenu, openSignIn, signIn } from './support';

test('on a phone the rail folds into a menu, and nothing scrolls sideways', async ({ page }) => {
  await openSignIn(page);
  await signIn(page, DEMO_OWNER.username, DEMO_OWNER.password);

  await expect(page.getByRole('heading', { name: 'Overview' })).toBeVisible();
  await expect(page.locator('aside.spine')).toBeHidden();
  await expectNoSidewaysScroll(page);

  await openFromMenu(page, 'Tenants');
  await expect(page.getByRole('heading', { name: 'Tenants', exact: true })).toBeVisible();
  // Following a link closes the drawer behind it.
  await expect(page.locator('aside.spine')).toBeHidden();
});
