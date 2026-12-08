import { TestBed } from '@angular/core/testing';
import { beforeEach, describe, expect, it } from 'vitest';

import { ADMIN, pageOf, read, renderPage, settled, text, UNAVAILABLE } from '../../../testing/page';
import { MAINTENANCE_WINDOW } from '../../../testing/portfolio';
import { AnnouncementsPage } from './announcements-page';

describe('AnnouncementsPage', () => {
  beforeEach(() => TestBed.resetTestingModule());

  it('says it is loading until the announcements arrive', async () => {
    const { fixture } = await renderPage(AnnouncementsPage, ADMIN);

    expect(text(fixture)).toContain('Loading announcements.');
  });

  it('says so when the announcements cannot be read', async () => {
    const { fixture, http } = await renderPage(AnnouncementsPage, ADMIN);

    read(http, '/admin/announcements').flush(...UNAVAILABLE);

    expect(await settled(fixture)).toContain('The announcements could not be loaded.');
  });

  it('shows the announcements once they arrive', async () => {
    const { fixture, http } = await renderPage(AnnouncementsPage, ADMIN);

    read(http, '/admin/announcements').flush(pageOf(MAINTENANCE_WINDOW));

    const shown = await settled(fixture);
    expect(shown).toContain('Maintenance on Sunday night');
    expect(shown).not.toContain('Loading announcements.');
  });
});
