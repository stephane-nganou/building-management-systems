import { TestBed } from '@angular/core/testing';
import { beforeEach, describe, expect, it } from 'vitest';

import { pageOf, read, renderPage, settled, text, UNAVAILABLE } from '../../../testing/page';
import { SAM } from '../../../testing/portfolio';
import { AssistantsPage } from './assistants-page';

describe('AssistantsPage', () => {
  beforeEach(() => TestBed.resetTestingModule());

  it('says it is loading until the assistants arrive', async () => {
    const { fixture } = await renderPage(AssistantsPage);

    expect(text(fixture)).toContain('Loading assistants.');
  });

  it('says so when the assistants cannot be read', async () => {
    const { fixture, http } = await renderPage(AssistantsPage);

    read(http, '/assistants').flush(...UNAVAILABLE);

    expect(await settled(fixture)).toContain('The assistants could not be loaded.');
  });

  it('shows the assistants once they arrive', async () => {
    const { fixture, http } = await renderPage(AssistantsPage);

    read(http, '/assistants').flush(pageOf(SAM));

    const shown = await settled(fixture);
    expect(shown).toContain('Sam Assist');
    expect(shown).not.toContain('Loading assistants.');
  });
});
