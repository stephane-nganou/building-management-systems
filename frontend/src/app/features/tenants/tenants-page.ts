import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { rxResource } from '@angular/core/rxjs-interop';

import { ApartmentsApi } from '../../core/apartments';
import { Tenant, TenantsApi } from '../../core/tenants';
import { Refusal, refusal } from '../../core/api-error';
import { TranslationService } from '../../core/i18n';
import { ConfirmService } from '../../core/confirm';
import { Dialog } from '../../core/dialog';
import { Facade } from '../../core/facade';
import { Icon } from '../../core/icon';
import { IconButton } from '../../core/icon-button';
import { DayPipe, MoneyPipe } from '../../core/money.pipe';
import { Pager } from '../../core/pager';
import { ToastService } from '../../core/toasts';
import { RefusalPipe, TranslatePipe } from '../../core/translate.pipe';

interface TenantForm {
  firstName: string;
  lastName: string;
  email: string;
  phone: string;
  leaseStart: string;
  leaseEnd: string | null;
  deposit: number | null;
  active: boolean;
}

const blank = (): TenantForm => ({
  firstName: '',
  lastName: '',
  email: '',
  phone: '',
  leaseStart: new Date().toISOString().slice(0, 10),
  leaseEnd: null,
  deposit: null,
  active: true,
});

@Component({
  selector: 'bms-tenants',
  imports: [FormsModule, Dialog, Facade, Icon, IconButton, MoneyPipe, DayPipe, Pager, RefusalPipe, TranslatePipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './tenants-page.html',
})
export class TenantsPage {
  private api = inject(TenantsApi);
  private apartmentsApi = inject(ApartmentsApi);
  private i18n = inject(TranslationService);
  private confirm = inject(ConfirmService);
  private toasts = inject(ToastService);

  protected readonly editing = signal(false);
  protected readonly editingId = signal<string | null>(null);
  protected readonly error = signal<Refusal | null>(null);
  protected form: TenantForm = blank();
  protected targetApartmentId = '';

  protected readonly apartments = rxResource({
    stream: () => this.apartmentsApi.list(),
    defaultValue: [],
  });

  protected readonly offset = signal(0);
  protected readonly tenants = rxResource({
    params: () => ({ offset: this.offset() }),
    stream: ({ params }) => this.api.page(undefined, params),
  });
  protected hasApartments(): boolean {
    return this.apartments.value().length > 0;
  }

  protected startCreate(): void {
    this.error.set(null);
    this.form = blank();
    this.editingId.set(null);
    this.targetApartmentId = this.apartments.value()[0]?.id ?? '';
    this.editing.set(true);
  }

  protected startEdit(tenant: Tenant): void {
    this.error.set(null);
    this.form = {
      firstName: tenant.firstName,
      lastName: tenant.lastName,
      email: tenant.email ?? '',
      phone: tenant.phone ?? '',
      leaseStart: tenant.leaseStart,
      leaseEnd: tenant.leaseEnd,
      deposit: tenant.deposit,
      active: tenant.active,
    };
    this.editingId.set(tenant.id);
    this.editing.set(true);
  }

  protected cancel(): void {
    this.editing.set(false);
  }

  protected save(): void {
    const id = this.editingId();
    const body = { ...this.form, email: this.form.email || null, leaseEnd: this.form.leaseEnd || null };
    const request = id
      ? this.api.update(id, body)
      : this.api.create(this.targetApartmentId, body);
    request.subscribe({
      next: (saved) => {
        this.editing.set(false);
        this.error.set(null);
        this.toasts.show(
          this.i18n.translate('toast.saved', { name: `${saved.firstName} ${saved.lastName}` }),
        );
        this.tenants.reload();
      },
      error: (response) =>
        this.error.set(refusal(response, 'tenants.saveFailed')),
    });
  }

  protected async remove(tenant: Tenant): Promise<void> {
    const name = `${tenant.firstName} ${tenant.lastName}`;
    if (!(await this.confirm.delete(name))) {
      return;
    }
    this.api.remove(tenant.id).subscribe({
      next: () => {
        this.toasts.show(this.i18n.translate('toast.deleted', { name }));
        this.tenants.reload();
      },
      error: (response) =>
        this.error.set(refusal(response, 'tenants.deleteFailed', { name })),
    });
  }
}
