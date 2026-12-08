import { TestBed } from '@angular/core/testing';
import { beforeEach, describe, expect, it } from 'vitest';

import { pageOf, read, renderPage, settled, text, UNAVAILABLE } from '../../../testing/page';
import { FLAT_1A, MILA } from '../../../testing/portfolio';
import { TenantsPage } from './tenants-page';

describe('TenantsPage', () => {
  beforeEach(() => TestBed.resetTestingModule());

  it('says it is loading until the tenants arrive', async () => {
    const { fixture } = await renderPage(TenantsPage);

    expect(text(fixture)).toContain('Loading tenants.');
  });

  it('says so when the tenants cannot be read', async () => {
    const { fixture, http } = await renderPage(TenantsPage);

    read(http, '/apartments').flush(pageOf(FLAT_1A));
    read(http, '/tenants').flush(...UNAVAILABLE);

    expect(await settled(fixture)).toContain('The tenants could not be loaded.');
  });

  it('shows the tenants once they arrive', async () => {
    const { fixture, http } = await renderPage(TenantsPage);

    read(http, '/apartments').flush(pageOf(FLAT_1A));
    read(http, '/tenants').flush(pageOf(MILA));

    const shown = await settled(fixture);
    expect(shown).toContain('Kraus');
    expect(shown).not.toContain('Loading tenants.');
  });
});
