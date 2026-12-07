import { ChangeDetectionStrategy, Component, computed, inject } from '@angular/core';
import { RouterLink } from '@angular/router';
import { rxResource } from '@angular/core/rxjs-interop';

import { ApartmentsApi } from '../../core/apartments';
import { BuildingsApi, Currency } from '../../core/buildings';
import { ReportsApi } from '../../core/reports';
import { SessionService } from '../../core/session';
import { Facade, Unit } from '../../core/facade';
import { Icon } from '../../core/icon';
import { MoneyPipe } from '../../core/money.pipe';
import { TranslatePipe } from '../../core/translate.pipe';

const today = new Date();
const startOfYear = `${today.getFullYear()}-01-01`;
const isoToday = today.toISOString().slice(0, 10);

interface Lot {
  id: string;
  name: string;
  units: Unit[];
  net: number;
  currency: Currency;
}

@Component({
  selector: 'bms-dashboard',
  imports: [RouterLink, Facade, Icon, MoneyPipe, TranslatePipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './dashboard-page.html',
})
export class DashboardPage {
  private reports = inject(ReportsApi);
  private buildingsApi = inject(BuildingsApi);
  private apartmentsApi = inject(ApartmentsApi);
  private session = inject(SessionService);

  /** The street needs the buildings and their apartments, which not every assistant may read. */
  protected readonly seesStreet = this.session.can('BUILDING_READ') && this.session.can('APARTMENT_READ');

  protected readonly summary = rxResource({ stream: () => this.reports.summary() });

  protected readonly report = rxResource({
    stream: () => this.reports.profitLoss(startOfYear, isoToday),
  });

  private readonly buildings = rxResource({
    params: () => (this.seesStreet ? {} : undefined),
    stream: () => this.buildingsApi.list(),
    defaultValue: [],
  });

  private readonly apartments = rxResource({
    params: () => (this.seesStreet ? {} : undefined),
    stream: () => this.apartmentsApi.list(),
    defaultValue: [],
  });

  protected readonly lots = computed<Lot[]>(() => {
    const nets = new Map(
      (this.report.value()?.buildings ?? []).map((row) => [row.buildingId, row.netResult]),
    );
    const apartments = this.apartments.value();
    return this.buildings.value().map((building) => ({
      id: building.id,
      name: building.name,
      units: apartments.filter((apartment) => apartment.buildingId === building.id),
      net: nets.get(building.id) ?? 0,
      currency: building.currency,
    }));
  });
}
