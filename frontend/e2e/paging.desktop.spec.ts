import { expect, test } from '@playwright/test';

import { API, callApi, registerOwner } from './support';

/** BM-41: a table shows a page of its list; a select still offers every row. */
test('an owner pages through more buildings than fit one page', async ({ page }) => {
  await registerOwner(page, 'paging');
  for (let i = 1; i <= 51; i++) {
    const name = `Building ${String(i).padStart(2, '0')}`;
    await callApi(page, 'POST', `${API}/buildings`, { name, currency: 'EUR' });
  }

  await page.locator('aside.spine').getByRole('link', { name: 'Buildings' }).click();
  const range = page.getByTestId('pager-range');
  await expect(range).toHaveText('1–50 of 51');
  await expect(page.getByRole('cell', { name: 'Building 50' })).toBeVisible();
  await expect(page.getByRole('cell', { name: 'Building 51' })).toHaveCount(0);

  await page.getByRole('button', { name: 'Next' }).click();
  await expect(range).toHaveText('51–51 of 51');
  await expect(page.getByRole('cell', { name: 'Building 51' })).toBeVisible();

  await page.locator('aside.spine').getByRole('link', { name: 'Apartments' }).click();
  // Beside "All buildings", one option per building, past the first page.
  await expect(page.locator('#filter option', { hasText: /^Building \d\d$/ })).toHaveCount(51);
});
