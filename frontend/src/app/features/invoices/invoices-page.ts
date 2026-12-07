import { ChangeDetectionStrategy, Component, inject, linkedSignal, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { rxResource } from '@angular/core/rxjs-interop';

import { BuildingsApi } from '../../core/buildings';
import { Invoice, InvoicesApi, InvoiceStatus, InvoiceType } from '../../core/invoices';
import { TenantsApi } from '../../core/tenants';
import { Refusal, refusal } from '../../core/api-error';
import { TranslationService } from '../../core/i18n';
import { MessageKey } from '../../i18n/en';
import { ConfirmService } from '../../core/confirm';
import { Dialog } from '../../core/dialog';
import { Facade } from '../../core/facade';
import { Icon } from '../../core/icon';
import { IconButton } from '../../core/icon-button';
import { Pager } from '../../core/pager';
import { DayPipe, LabelPipe, MoneyPipe } from '../../core/money.pipe';
import { ToastService } from '../../core/toasts';
import { RefusalPipe, TranslatePipe } from '../../core/translate.pipe';

const STATUSES: InvoiceStatus[] = ['DRAFT', 'SENT', 'PAID', 'CANCELLED'];
const TYPES: InvoiceType[] = ['RENT', 'COLD_WATER'];

interface LineForm {
  description: string;
  quantity: number;
  unitPrice: number;
  unit: string;
}

interface InvoiceForm {
  tenantId: string;
  type: InvoiceType;
  periodStart: string;
  periodEnd: string;
  issueDate: string;
  dueDate: string;
  notes: string;
  lines: LineForm[];
}

function monthBounds(): { start: string; end: string } {
  const now = new Date();
  const start = new Date(now.getFullYear(), now.getMonth(), 1);
  const end = new Date(now.getFullYear(), now.getMonth() + 1, 0);
  return { start: start.toISOString().slice(0, 10), end: end.toISOString().slice(0, 10) };
}

const blank = (): InvoiceForm => {
  const { start, end } = monthBounds();
  const due = new Date();
  due.setDate(due.getDate() + 14);
  return {
    tenantId: '',
    type: 'RENT',
    periodStart: start,
    periodEnd: end,
    issueDate: new Date().toISOString().slice(0, 10),
    dueDate: due.toISOString().slice(0, 10),
    notes: '',
    lines: [],
  };
};

@Component({
  selector: 'bms-invoices',
  imports: [FormsModule, Dialog, Facade, Icon, IconButton, Pager, MoneyPipe, DayPipe, LabelPipe, RefusalPipe, TranslatePipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './invoices-page.html',
})
export class InvoicesPage {
  private api = inject(InvoicesApi);
  private buildingsApi = inject(BuildingsApi);
  private tenantsApi = inject(TenantsApi);
  private i18n = inject(TranslationService);
  private confirm = inject(ConfirmService);
  private toasts = inject(ToastService);

  protected readonly statuses = STATUSES;
  protected readonly types = TYPES;
  protected readonly filterBuilding = signal('');
  protected readonly filterStatus = signal<InvoiceStatus | ''>('');
  protected readonly editing = signal(false);
  protected readonly error = signal<Refusal | null>(null);
  protected form: InvoiceForm = blank();

  protected readonly buildings = rxResource({
    stream: () => this.buildingsApi.list(),
    defaultValue: [],
  });

  protected readonly tenants = rxResource({
    stream: () => this.tenantsApi.list(),
    defaultValue: [],
  });

  /** Back to the first page whenever the filters change. */
  protected readonly offset = linkedSignal({
    source: () => [this.filterBuilding(), this.filterStatus()],
    computation: () => 0,
  });

  protected readonly invoices = rxResource({
    params: () => ({
      buildingId: this.filterBuilding(),
      status: this.filterStatus(),
      offset: this.offset(),
    }),
    stream: ({ params }) =>
      this.api.search(
        { buildingId: params.buildingId || undefined, status: params.status },
        { offset: params.offset },
      ),
  });

  protected hasTenants(): boolean {
    return this.tenants.value().length > 0;
  }

  protected startCreate(): void {
    this.error.set(null);
    this.form = blank();
    this.form.tenantId = this.tenants.value()[0]?.id ?? '';
    this.editing.set(true);
  }

  protected addLine(): void {
    this.form.lines = [
      ...this.form.lines,
      { description: '', quantity: 1, unitPrice: 0, unit: '' },
    ];
  }

  protected cancel(): void {
    this.editing.set(false);
  }

  protected save(): void {
    const body = {
      ...this.form,
      notes: this.form.notes || null,
      lines: this.form.lines.length ? this.form.lines : null,
    };
    this.api.create(body).subscribe({
      next: () => {
        this.editing.set(false);
        this.error.set(null);
        this.toasts.show(this.i18n.translate('toast.invoiceCreated'));
        this.invoices.reload();
      },
      error: (response) =>
        this.error.set(refusal(response, 'invoices.createFailed')),
    });
  }

  protected setStatus(invoice: Invoice, status: InvoiceStatus): void {
    this.api.changeStatus(invoice.id, status).subscribe({
      next: () => {
        const label = this.i18n.translate(`enum.invoiceStatus.${status}` as MessageKey).toLowerCase();
        this.toasts.show(
          this.i18n.translate('toast.invoiceStatus', { number: invoice.invoiceNumber, status: label }),
        );
        this.invoices.reload();
      },
      error: (response) =>
        this.error.set(refusal(response, 'invoices.statusFailed')),
    });
  }

  protected async remove(invoice: Invoice): Promise<void> {
    if (!(await this.confirm.delete(invoice.invoiceNumber))) {
      return;
    }
    this.api.remove(invoice.id).subscribe({
      next: () => {
        this.toasts.show(this.i18n.translate('toast.deleted', { name: invoice.invoiceNumber }));
        this.invoices.reload();
      },
      error: (response) =>
        this.error.set(refusal(response, 'invoices.deleteFailed')),
    });
  }

  protected download(invoice: Invoice): void {
    this.api.downloadPdf(invoice.id).subscribe({
      next: (blob) => {
        const url = URL.createObjectURL(blob);
        const link = document.createElement('a');
        link.href = url;
        link.download = `${invoice.invoiceNumber}.pdf`;
        link.click();
        URL.revokeObjectURL(url);
      },
      error: () => this.error.set({ key: 'invoices.pdfFailed' }),
    });
  }
}
