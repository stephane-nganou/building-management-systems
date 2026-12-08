import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';

import { METRICS_RANGES, MetricsApi, MetricsRange, Split } from '../../core/metrics';
import { TranslationService } from '../../core/i18n';
import { MessageKey } from '../../i18n/en';
import { ChartView } from '../../core/chart';
import { Icon } from '../../core/icon';
import { TranslatePipe } from '../../core/translate.pipe';
import { conversionRate, count, errorRate, panels, total } from './metrics-charts';
import { MetricsEndpoints } from './metrics-endpoints';

/**
 * How the service is used: who signs in and comes back, where the customers
 * stand, what they create, and how the API holds up. For administrators only.
 */
@Component({
  selector: 'bms-metrics',
  imports: [ChartView, Icon, MetricsEndpoints, TranslatePipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './metrics-page.html',
})
export class MetricsPage {
  private api = inject(MetricsApi);
  private i18n = inject(TranslationService);

  protected readonly ranges = METRICS_RANGES;
  protected readonly range = signal<MetricsRange>(30);

  protected readonly metrics = rxResource({
    params: () => this.range(),
    stream: ({ params }) => this.api.get(params),
  });

  protected readonly panels = computed(() =>
    panels(this.metrics.value()!, (key) => this.i18n.translate(key), this.i18n.locale()),
  );

  /** Active today, over the last 7 days and over the last 30, whatever the range. */
  protected readonly activity = computed((): { label: MessageKey; split: Split }[] => {
    const activity = this.metrics.value()!.activity;
    return [
      { label: 'metrics.kpi.dau', split: activity.dau },
      { label: 'metrics.kpi.wau', split: activity.wau },
      { label: 'metrics.kpi.mau', split: activity.mau },
    ];
  });

  protected readonly newOwners = computed(() => total(this.metrics.value()!.customers.newOwners));
  protected readonly conversion = computed(() => conversionRate(this.metrics.value()!));
  protected readonly errors = computed(() => errorRate(this.metrics.value()!));

  protected number(value: number): string {
    return count(value, this.i18n.locale());
  }

  /** A share, or a dash while there is nothing to take it of. */
  protected percent(value: number | null): string {
    return value === null
      ? '–'
      : new Intl.NumberFormat(this.i18n.locale(), {
          style: 'percent',
          maximumFractionDigits: 1,
        }).format(value);
  }
}
