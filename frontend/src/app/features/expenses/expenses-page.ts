import { ChangeDetectionStrategy, Component, computed, inject, linkedSignal, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { rxResource } from '@angular/core/rxjs-interop';

import { ApartmentsApi } from '../../core/apartments';
import { BuildingsApi } from '../../core/buildings';
import { Expense, ExpenseCategory, ExpensesApi } from '../../core/expenses';
import { Refusal, refusal } from '../../core/api-error';
import { TranslationService } from '../../core/i18n';
import { ConfirmService } from '../../core/confirm';
import { Dialog } from '../../core/dialog';
import { Facade } from '../../core/facade';
import { Icon } from '../../core/icon';
import { IconButton } from '../../core/icon-button';
import { Pager } from '../../core/pager';
import { DayPipe, LabelPipe, MoneyPipe, totalsByCurrency } from '../../core/money.pipe';
import { ToastService } from '../../core/toasts';
import { RefusalPipe, TranslatePipe } from '../../core/translate.pipe';

const CATEGORIES: ExpenseCategory[] = [
  'MAINTENANCE',
  'REPAIR',
  'UTILITIES',
  'INSURANCE',
  'TAX',
  'MANAGEMENT',
  'RENOVATION',
  'OTHER',
];

interface ExpenseForm {
  buildingId: string;
  apartmentId: string;
  category: ExpenseCategory;
  amount: number;
  incurredOn: string;
  description: string;
  vendor: string;
}

const blank = (buildingId: string): ExpenseForm => ({
  buildingId,
  apartmentId: '',
  category: 'MAINTENANCE',
  amount: 0,
  incurredOn: new Date().toISOString().slice(0, 10),
  description: '',
  vendor: '',
});

@Component({
  selector: 'bms-expenses',
  imports: [FormsModule, Dialog, Facade, Icon, IconButton, Pager, MoneyPipe, DayPipe, LabelPipe, RefusalPipe, TranslatePipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './expenses-page.html',
})
export class ExpensesPage {
  private api = inject(ExpensesApi);
  private buildingsApi = inject(BuildingsApi);
  private apartmentsApi = inject(ApartmentsApi);
  private i18n = inject(TranslationService);
  private confirm = inject(ConfirmService);
  private toasts = inject(ToastService);

  protected readonly categories = CATEGORIES;
  protected readonly filterBuilding = signal('');
  protected readonly from = signal(`${new Date().getFullYear()}-01-01`);
  protected readonly to = signal(new Date().toISOString().slice(0, 10));
  protected readonly editing = signal(false);
  protected readonly editingId = signal<string | null>(null);
  protected readonly error = signal<Refusal | null>(null);
  protected form: ExpenseForm = blank('');

  protected readonly buildings = rxResource({
    stream: () => this.buildingsApi.list(),
    defaultValue: [],
  });

  protected readonly allApartments = rxResource({
    stream: () => this.apartmentsApi.list(),
    defaultValue: [],
  });

  /** Back to the first page whenever the filters change. */
  protected readonly offset = linkedSignal({
    source: () => [this.filterBuilding(), this.from(), this.to()],
    computation: () => 0,
  });

  protected readonly expenses = rxResource({
    params: () => ({
      buildingId: this.filterBuilding(),
      from: this.from(),
      to: this.to(),
      offset: this.offset(),
    }),
    stream: ({ params }) =>
      this.api.search(
        { buildingId: params.buildingId || undefined, from: params.from, to: params.to },
        { offset: params.offset },
      ),
  });

  /**
   * One line per currency: buildings in different countries are never added up.
   * Only the page on screen is added; the profit and loss report covers a period.
   */
  protected readonly totals = computed(() =>
    totalsByCurrency(this.expenses.value()?.items ?? [], (expense) => expense.amount),
  );

  protected readonly totalLabel = computed(() => {
    const page = this.expenses.value();
    return page && page.total > page.items.length ? 'expenses.pageTotal' : 'common.total';
  });

  protected hasBuildings(): boolean {
    return this.buildings.value().length > 0;
  }

  protected apartmentsFor(buildingId: string) {
    return this.allApartments.value().filter((apartment) => apartment.buildingId === buildingId);
  }

  protected startCreate(): void {
    this.error.set(null);
    this.form = blank(this.filterBuilding() || this.buildings.value()[0]?.id || '');
    this.editingId.set(null);
    this.editing.set(true);
  }

  protected startEdit(expense: Expense): void {
    this.error.set(null);
    this.form = {
      buildingId: expense.buildingId,
      apartmentId: expense.apartmentId ?? '',
      category: expense.category,
      amount: expense.amount,
      incurredOn: expense.incurredOn,
      description: expense.description,
      vendor: expense.vendor ?? '',
    };
    this.editingId.set(expense.id);
    this.editing.set(true);
  }

  protected cancel(): void {
    this.editing.set(false);
  }

  protected save(): void {
    const body = { ...this.form, apartmentId: this.form.apartmentId || null };
    const id = this.editingId();
    const request = id ? this.api.update(id, body) : this.api.create(body);
    request.subscribe({
      next: (saved) => {
        this.editing.set(false);
        this.error.set(null);
        this.toasts.show(this.i18n.translate('toast.saved', { name: saved.description }));
        this.expenses.reload();
      },
      error: (response) =>
        this.error.set(refusal(response, 'expenses.saveFailed')),
    });
  }

  protected async remove(expense: Expense): Promise<void> {
    if (!(await this.confirm.delete(expense.description))) {
      return;
    }
    this.api.remove(expense.id).subscribe({
      next: () => {
        this.toasts.show(this.i18n.translate('toast.deleted', { name: expense.description }));
        this.expenses.reload();
      },
      error: (response) =>
        this.error.set(refusal(response, 'expenses.deleteFailed')),
    });
  }
}
