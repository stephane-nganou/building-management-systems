import { Component, input } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { beforeEach, describe, expect, it } from 'vitest';

import { METRICS } from '../../../testing/metrics';
import { ADMIN, read, renderPage, settled, text, UNAVAILABLE } from '../../../testing/page';
import { ChartView } from '../../core/chart';
import { ChartSpec } from '../../core/chart-config';
import { MetricsPage } from './metrics-page';

/** jsdom has no canvas to draw on; the charts' own code is tested in chart-config.spec.ts. */
@Component({ selector: 'bms-chart', template: '' })
class NoChart {
  readonly spec = input.required<ChartSpec>();
  readonly label = input.required<string>();
}

describe('MetricsPage', () => {
  beforeEach(() => {
    TestBed.resetTestingModule();
    TestBed.overrideComponent(MetricsPage, {
      remove: { imports: [ChartView] },
      add: { imports: [NoChart] },
    });
  });

  it('says it is loading until the metrics arrive', async () => {
    const { fixture } = await renderPage(MetricsPage, ADMIN);

    expect(text(fixture)).toContain('Counting.');
  });

  it('says so when the metrics cannot be read', async () => {
    const { fixture, http } = await renderPage(MetricsPage, ADMIN);

    read(http, '/admin/metrics').flush(...UNAVAILABLE);

    expect(await settled(fixture)).toContain('The metrics could not be loaded.');
  });

  it('shows the metrics once they arrive', async () => {
    const { fixture, http } = await renderPage(MetricsPage, ADMIN);

    read(http, '/admin/metrics').flush(METRICS);

    const shown = await settled(fixture);
    expect(shown).toContain('Active today');
    expect(shown).not.toContain('Counting.');
  });
});
