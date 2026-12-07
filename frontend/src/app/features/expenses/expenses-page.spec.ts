import { TestBed } from '@angular/core/testing';
import { beforeEach, describe, expect, it } from 'vitest';

import { pageOf, read, renderPage, settled, text, UNAVAILABLE } from '../../../testing/page';
import { BOILER_REPAIR, LINDENHOF } from '../../../testing/portfolio';
import { ExpensesPage } from './expenses-page';

describe('ExpensesPage', () => {
  beforeEach(() => TestBed.resetTestingModule());

  it('says it is loading until the expenses arrive', async () => {
    const { fixture } = await renderPage(ExpensesPage);

    expect(text(fixture)).toContain('Loading expenses.');
  });

  it('says so when the expenses cannot be read', async () => {
    const { fixture, http } = await renderPage(ExpensesPage);

    read(http, '/buildings').flush(pageOf(LINDENHOF));
    read(http, '/expenses').flush(...UNAVAILABLE);

    expect(await settled(fixture)).toContain('The expenses could not be loaded.');
  });

  it('shows the expenses once they arrive', async () => {
    const { fixture, http } = await renderPage(ExpensesPage);

    read(http, '/buildings').flush(pageOf(LINDENHOF));
    read(http, '/expenses').flush(pageOf(BOILER_REPAIR));

    const shown = await settled(fixture);
    expect(shown).toContain('Boiler valve');
    expect(shown).not.toContain('Loading expenses.');
  });
});
