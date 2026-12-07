import { TestBed } from '@angular/core/testing';
import { beforeEach, describe, expect, it } from 'vitest';

import { read, renderPage, settled, text, UNAVAILABLE } from '../../../testing/page';
import { NOTHING_YET } from '../../../testing/portfolio';
import { DashboardPage } from './dashboard-page';

describe('DashboardPage', () => {
  beforeEach(() => TestBed.resetTestingModule());

  it('says it is loading until the overview arrives', async () => {
    const { fixture } = await renderPage(DashboardPage);

    expect(text(fixture)).toContain('Loading the ledger.');
  });

  it('says so when the overview cannot be read', async () => {
    const { fixture, http } = await renderPage(DashboardPage);

    read(http, '/reports/summary').flush(...UNAVAILABLE);

    expect(await settled(fixture)).toContain('The overview could not be loaded.');
  });

  it('shows the overview once it arrives', async () => {
    const { fixture, http } = await renderPage(DashboardPage);

    read(http, '/reports/summary').flush(NOTHING_YET);

    const shown = await settled(fixture);
    expect(shown).toContain('Nothing to show yet');
    expect(shown).not.toContain('Loading the ledger.');
  });
});
