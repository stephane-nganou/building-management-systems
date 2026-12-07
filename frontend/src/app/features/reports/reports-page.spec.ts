import { TestBed } from '@angular/core/testing';
import { beforeEach, describe, expect, it } from 'vitest';

import { read, renderPage, settled, text, UNAVAILABLE } from '../../../testing/page';
import { YEAR_SO_FAR } from '../../../testing/portfolio';
import { ReportsPage } from './reports-page';

describe('ReportsPage', () => {
  beforeEach(() => TestBed.resetTestingModule());

  it('says it is loading until the profit and loss arrives', async () => {
    const { fixture } = await renderPage(ReportsPage);

    expect(text(fixture)).toContain('Calculating.');
  });

  it('says so when the profit and loss cannot be read', async () => {
    const { fixture, http } = await renderPage(ReportsPage);

    read(http, '/reports/profit-loss').flush(...UNAVAILABLE);

    expect(await settled(fixture)).toContain('That period could not be calculated.');
  });

  it('shows the profit and loss once it arrives', async () => {
    const { fixture, http } = await renderPage(ReportsPage);

    read(http, '/reports/profit-loss').flush(YEAR_SO_FAR);

    const shown = await settled(fixture);
    expect(shown).toContain('Income invoiced');
    expect(shown).not.toContain('Calculating.');
  });
});
