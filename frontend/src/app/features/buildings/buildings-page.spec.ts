import { TestBed } from '@angular/core/testing';
import { beforeEach, describe, expect, it } from 'vitest';

import { pageOf, read, renderPage, settled, text, UNAVAILABLE } from '../../../testing/page';
import { LINDENHOF } from '../../../testing/portfolio';
import { BuildingsPage } from './buildings-page';

describe('BuildingsPage', () => {
  beforeEach(() => TestBed.resetTestingModule());

  it('says it is loading until the buildings arrive', async () => {
    const { fixture } = await renderPage(BuildingsPage);

    expect(text(fixture)).toContain('Loading buildings.');
  });

  it('says so when the buildings cannot be read', async () => {
    const { fixture, http } = await renderPage(BuildingsPage);

    read(http, '/buildings').flush(...UNAVAILABLE);

    expect(await settled(fixture)).toContain('The buildings could not be loaded.');
  });

  it('shows the buildings once they arrive', async () => {
    const { fixture, http } = await renderPage(BuildingsPage);

    read(http, '/buildings').flush(pageOf(LINDENHOF));

    const shown = await settled(fixture);
    expect(shown).toContain('Lindenhof');
    expect(shown).not.toContain('Loading buildings.');
  });
});
