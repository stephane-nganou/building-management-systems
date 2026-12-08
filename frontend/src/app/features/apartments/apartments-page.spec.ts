import { TestBed } from '@angular/core/testing';
import { beforeEach, describe, expect, it } from 'vitest';

import { pageOf, read, renderPage, settled, text, UNAVAILABLE } from '../../../testing/page';
import { FLAT_1A, LINDENHOF } from '../../../testing/portfolio';
import { ApartmentsPage } from './apartments-page';

describe('ApartmentsPage', () => {
  beforeEach(() => TestBed.resetTestingModule());

  it('says it is loading until the apartments arrive', async () => {
    const { fixture } = await renderPage(ApartmentsPage);

    expect(text(fixture)).toContain('Loading apartments.');
  });

  it('says so when the apartments cannot be read', async () => {
    const { fixture, http } = await renderPage(ApartmentsPage);

    read(http, '/buildings').flush(pageOf(LINDENHOF));
    read(http, '/apartments').flush(...UNAVAILABLE);

    expect(await settled(fixture)).toContain('The apartments could not be loaded.');
  });

  it('shows the apartments once they arrive', async () => {
    const { fixture, http } = await renderPage(ApartmentsPage);

    read(http, '/buildings').flush(pageOf(LINDENHOF));
    read(http, '/apartments').flush(pageOf(FLAT_1A));

    const shown = await settled(fixture);
    expect(shown).toContain('Flat 1A');
    expect(shown).not.toContain('Loading apartments.');
  });
});
