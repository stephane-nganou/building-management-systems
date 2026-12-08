import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { rxResource } from '@angular/core/rxjs-interop';

import { BuildingsApi, Currency } from '../../core/buildings';
import { ReportsApi } from '../../core/reports';
import { MessageKey } from '../../i18n/en';
import { Facade } from '../../core/facade';
import { Icon } from '../../core/icon';
import { DayPipe, LabelPipe, MoneyPipe } from '../../core/money.pipe';
import { TranslatePipe } from '../../core/translate.pipe';

@Component({
  selector: 'bms-reports',
  imports: [FormsModule, Facade, Icon, MoneyPipe, DayPipe, LabelPipe, TranslatePipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './reports-page.html',
})
export class ReportsPage {
  private api = inject(ReportsApi);
  private buildingsApi = inject(BuildingsApi);

  protected readonly from = signal(`${new Date().getFullYear()}-01-01`);
  protected readonly to = signal(new Date().toISOString().slice(0, 10));
  protected readonly buildingId = signal('');

  protected readonly buildings = rxResource({
    stream: () => this.buildingsApi.list(),
    defaultValue: [],
  });

  protected readonly report = rxResource({
    params: () => ({ from: this.from(), to: this.to(), buildingId: this.buildingId() }),
    stream: ({ params }) =>
      this.api.profitLoss(params.from, params.to, params.buildingId || undefined),
  });

  /** Profit or loss when every currency agrees; otherwise the neutral word. */
  protected readonly resultCaption = computed<MessageKey>(() => {
    const totals = this.report.value()?.totals ?? [];
    if (totals.every((each) => each.netResult >= 0)) {
      return 'reports.profit';
    }
    return totals.every((each) => each.netResult < 0) ? 'reports.loss' : 'reports.resultColumn';
  });

  /** A category's share of the costs in its own currency. */
  protected share(amount: number, currency: Currency): string {
    const total = this.report.value()?.totals.find((each) => each.currency === currency)?.expenses ?? 0;
    return total === 0 ? '0' : ((amount / total) * 100).toFixed(1);
  }

  protected print(): void {
    window.print();
  }
}
