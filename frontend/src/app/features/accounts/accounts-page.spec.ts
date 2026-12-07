import { TestBed } from '@angular/core/testing';
import { beforeEach, describe, expect, it } from 'vitest';

import { ADMIN, pageOf, read, renderPage, settled, text, UNAVAILABLE } from '../../../testing/page';
import { OLIVIA } from '../../../testing/portfolio';
import { AccountsPage } from './accounts-page';

describe('AccountsPage', () => {
  beforeEach(() => TestBed.resetTestingModule());

  it('says it is loading until the accounts arrive', async () => {
    const { fixture } = await renderPage(AccountsPage, ADMIN);

    expect(text(fixture)).toContain('Loading accounts.');
  });

  it('says so when the accounts cannot be read', async () => {
    const { fixture, http } = await renderPage(AccountsPage, ADMIN);

    read(http, '/admin/accounts').flush(...UNAVAILABLE);

    expect(await settled(fixture)).toContain('The accounts could not be loaded.');
  });

  it('shows the accounts once they arrive', async () => {
    const { fixture, http } = await renderPage(AccountsPage, ADMIN);

    read(http, '/admin/accounts').flush(pageOf(OLIVIA));

    const shown = await settled(fixture);
    expect(shown).toContain('olivia@example.test');
    expect(shown).not.toContain('Loading accounts.');
  });
});
