import { ChangeDetectionStrategy, Component, inject, linkedSignal, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { rxResource } from '@angular/core/rxjs-interop';

import { Apartment, ApartmentsApi, ApartmentStatus } from '../../core/apartments';
import { BuildingsApi } from '../../core/buildings';
import { Refusal, refusal } from '../../core/api-error';
import { TranslationService } from '../../core/i18n';
import { ConfirmService } from '../../core/confirm';
import { Dialog } from '../../core/dialog';
import { Facade } from '../../core/facade';
import { Icon } from '../../core/icon';
import { IconButton } from '../../core/icon-button';
import { LabelPipe, MoneyPipe } from '../../core/money.pipe';
import { Pager } from '../../core/pager';
import { ToastService } from '../../core/toasts';
import { RefusalPipe, TranslatePipe } from '../../core/translate.pipe';

const STATUSES: ApartmentStatus[] = ['VACANT', 'OCCUPIED', 'MAINTENANCE'];

interface ApartmentForm {
  label: string;
  floor: number | null;
  sizeSqm: number | null;
  rooms: number;
  bedrooms: number;
  bathrooms: number;
  kitchens: number;
  toilets: number;
  baseRent: number;
  utilitiesAdvance: number;
  status: ApartmentStatus;
}

const blank = (): ApartmentForm => ({
  label: '',
  floor: null,
  sizeSqm: null,
  rooms: 1,
  bedrooms: 1,
  bathrooms: 1,
  kitchens: 1,
  toilets: 1,
  baseRent: 0,
  utilitiesAdvance: 0,
  status: 'VACANT',
});

@Component({
  selector: 'bms-apartments',
  imports: [FormsModule, Dialog, Facade, Icon, IconButton, MoneyPipe, LabelPipe, Pager, RefusalPipe, TranslatePipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './apartments-page.html',
})
export class ApartmentsPage {
  private api = inject(ApartmentsApi);
  private buildingsApi = inject(BuildingsApi);
  private i18n = inject(TranslationService);
  private confirm = inject(ConfirmService);
  private toasts = inject(ToastService);

  protected readonly statuses = STATUSES;
  protected readonly buildingFilter = signal('');
  protected readonly editing = signal(false);
  protected readonly editingId = signal<string | null>(null);
  protected readonly error = signal<Refusal | null>(null);
  protected form: ApartmentForm = blank();
  protected targetBuildingId = '';

  protected readonly buildings = rxResource({
    stream: () => this.buildingsApi.list(),
    defaultValue: [],
  });

  /** Back to the first page whenever the building filter changes. */
  protected readonly offset = linkedSignal({ source: this.buildingFilter, computation: () => 0 });
  protected readonly apartments = rxResource({
    params: () => ({ buildingId: this.buildingFilter(), offset: this.offset() }),
    stream: ({ params }) =>
      this.api.page(params.buildingId || undefined, { offset: params.offset }),
  });
  protected hasBuildings(): boolean {
    return this.buildings.value().length > 0;
  }

  protected startCreate(): void {
    this.error.set(null);
    this.form = blank();
    this.editingId.set(null);
    this.targetBuildingId = this.buildingFilter() || this.buildings.value()[0]?.id || '';
    this.editing.set(true);
  }

  protected startEdit(apartment: Apartment): void {
    this.error.set(null);
    this.form = {
      label: apartment.label,
      floor: apartment.floor,
      sizeSqm: apartment.sizeSqm,
      rooms: apartment.rooms,
      bedrooms: apartment.bedrooms,
      bathrooms: apartment.bathrooms,
      kitchens: apartment.kitchens,
      toilets: apartment.toilets,
      baseRent: apartment.baseRent,
      utilitiesAdvance: apartment.utilitiesAdvance,
      status: apartment.status,
    };
    this.editingId.set(apartment.id);
    this.editing.set(true);
  }

  protected cancel(): void {
    this.editing.set(false);
  }

  protected save(): void {
    const id = this.editingId();
    const request = id
      ? this.api.update(id, this.form)
      : this.api.create(this.targetBuildingId, this.form);
    request.subscribe({
      next: (saved) => {
        this.editing.set(false);
        this.error.set(null);
        this.toasts.show(this.i18n.translate('toast.saved', { name: saved.label }));
        this.apartments.reload();
        this.buildings.reload();
      },
      error: (response) =>
        this.error.set(refusal(response, 'apartments.saveFailed')),
    });
  }

  protected async remove(apartment: Apartment): Promise<void> {
    if (!(await this.confirm.delete(apartment.label))) {
      return;
    }
    this.api.remove(apartment.id).subscribe({
      next: () => {
        this.toasts.show(this.i18n.translate('toast.deleted', { name: apartment.label }));
        this.apartments.reload();
        this.buildings.reload();
      },
      error: (response) =>
        this.error.set(
          refusal(response, 'apartments.deleteFailed', { label: apartment.label }),
        ),
    });
  }
}
