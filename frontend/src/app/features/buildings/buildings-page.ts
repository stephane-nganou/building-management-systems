import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { rxResource } from '@angular/core/rxjs-interop';

import { ApartmentsApi } from '../../core/apartments';
import { Building, BuildingsApi, CURRENCIES, Currency } from '../../core/buildings';
import { Refusal, refusal } from '../../core/api-error';
import { TranslationService } from '../../core/i18n';
import { SessionService } from '../../core/session';
import { ConfirmService } from '../../core/confirm';
import { Dialog } from '../../core/dialog';
import { Facade, Unit } from '../../core/facade';
import { Icon } from '../../core/icon';
import { IconButton } from '../../core/icon-button';
import { Pager } from '../../core/pager';
import { ToastService } from '../../core/toasts';
import { RefusalPipe, TranslatePipe } from '../../core/translate.pipe';

interface BuildingForm {
  name: string;
  street: string;
  city: string;
  postalCode: string;
  country: string;
  notes: string;
  currency: Currency;
}

const blank = (): BuildingForm => ({
  name: '',
  street: '',
  city: '',
  postalCode: '',
  country: '',
  notes: '',
  currency: 'EUR',
});

@Component({
  selector: 'bms-buildings',
  imports: [FormsModule, Dialog, Facade, Icon, IconButton, Pager, RefusalPipe, TranslatePipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './buildings-page.html',
})
export class BuildingsPage {
  private api = inject(BuildingsApi);
  private apartmentsApi = inject(ApartmentsApi);
  private i18n = inject(TranslationService);
  private confirm = inject(ConfirmService);
  private toasts = inject(ToastService);

  /** The facades need the apartments, which an assistant may not be allowed to read. */
  protected readonly seesApartments = inject(SessionService).can('APARTMENT_READ');

  protected readonly offset = signal(0);
  protected readonly buildings = rxResource({
    params: () => ({ offset: this.offset() }),
    stream: ({ params }) => this.api.page(params),
  });  protected readonly apartments = rxResource({
    params: () => (this.seesApartments ? {} : undefined),
    stream: () => this.apartmentsApi.list(),
    defaultValue: [],
  });

  protected readonly editing = signal(false);
  protected readonly editingId = signal<string | null>(null);
  protected readonly error = signal<Refusal | null>(null);
  protected form: BuildingForm = blank();
  protected readonly currencies = CURRENCIES;

  private readonly unitsByBuilding = computed(() => {
    const units = new Map<string, Unit[]>();
    for (const apartment of this.apartments.value()) {
      units.set(apartment.buildingId, [...(units.get(apartment.buildingId) ?? []), apartment]);
    }
    return units;
  });

  protected unitsOf(buildingId: string): Unit[] {
    return this.unitsByBuilding().get(buildingId) ?? [];
  }

  protected address(building: Building): string {
    return [building.street, [building.postalCode, building.city].filter(Boolean).join(' '), building.country]
      .filter((part) => part && part.trim())
      .join(', ');
  }

  protected startCreate(): void {
    this.error.set(null);
    this.form = blank();
    this.editingId.set(null);
    this.editing.set(true);
  }

  protected startEdit(building: Building): void {
    this.error.set(null);
    this.form = {
      name: building.name,
      street: building.street ?? '',
      city: building.city ?? '',
      postalCode: building.postalCode ?? '',
      country: building.country ?? '',
      notes: building.notes ?? '',
      currency: building.currency,
    };
    this.editingId.set(building.id);
    this.editing.set(true);
  }

  protected cancel(): void {
    this.editing.set(false);
  }

  /** The currency's name in the app's language, such as "franc CFA (BEAC)" in French. */
  protected currencyName(code: Currency): string {
    return new Intl.DisplayNames([this.i18n.locale()], { type: 'currency' }).of(code) ?? code;
  }

  protected save(): void {
    const id = this.editingId();
    const request = id ? this.api.update(id, this.form) : this.api.create(this.form);
    request.subscribe({
      next: (saved) => {
        this.editing.set(false);
        this.error.set(null);
        this.toasts.show(this.i18n.translate('toast.saved', { name: saved.name }));
        this.buildings.reload();
      },
      error: (response) =>
        this.error.set(refusal(response, 'buildings.saveFailed')),
    });
  }

  protected async remove(building: Building): Promise<void> {
    if (!(await this.confirm.delete(building.name))) {
      return;
    }
    this.api.remove(building.id).subscribe({
      next: () => {
        this.toasts.show(this.i18n.translate('toast.deleted', { name: building.name }));
        this.buildings.reload();
      },
      error: (response) =>
        this.error.set(
          refusal(response, 'buildings.deleteFailed', { name: building.name }),
        ),
    });
  }
}
