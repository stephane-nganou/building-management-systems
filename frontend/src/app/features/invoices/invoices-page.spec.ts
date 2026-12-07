import { TestBed } from '@angular/core/testing';
import { beforeEach, describe, expect, it } from 'vitest';

import { pageOf, read, renderPage, settled, text, UNAVAILABLE } from '../../../testing/page';
import { DECEMBER_RENT, MILA } from '../../../testing/portfolio';
import { InvoicesPage } from './invoices-page';

describe('InvoicesPage', () => {
  beforeEach(() => TestBed.resetTestingModule());

  it('says it is loading until the invoices arrive', async () => {
    const { fixture } = await renderPage(InvoicesPage);

    expect(text(fixture)).toContain('Loading invoices.');
  });

  it('says so when the invoices cannot be read', async () => {
    const { fixture, http } = await renderPage(InvoicesPage);

    read(http, '/tenants').flush(pageOf(MILA));
    read(http, '/invoices').flush(...UNAVAILABLE);

    expect(await settled(fixture)).toContain('The invoices could not be loaded.');
  });

  it('shows the invoices once they arrive', async () => {
    const { fixture, http } = await renderPage(InvoicesPage);

    read(http, '/tenants').flush(pageOf(MILA));
    read(http, '/invoices').flush(pageOf(DECEMBER_RENT));

    const shown = await settled(fixture);
    expect(shown).toContain('INV-2026-0042');
    expect(shown).not.toContain('Loading invoices.');
  });
});
