import { HttpErrorResponse } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, inject, linkedSignal, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { rxResource } from '@angular/core/rxjs-interop';

import { Account, AccountsApi } from '../../core/accounts';
import { SubscriptionStatus } from '../../core/me';
import { Refusal, refusal } from '../../core/api-error';
import { TranslationService } from '../../core/i18n';
import { MessageKey } from '../../i18n/en';
import { ConfirmService } from '../../core/confirm';
import { isoDay } from '../../core/dates';
import { Dialog } from '../../core/dialog';
import { Icon } from '../../core/icon';
import { IconButton } from '../../core/icon-button';
import { DayPipe, LabelPipe } from '../../core/money.pipe';
import { Pager } from '../../core/pager';
import { ToastService } from '../../core/toasts';
import { RefusalPipe, TranslatePipe } from '../../core/translate.pipe';

const STATUSES: SubscriptionStatus[] = ['ACTIVE', 'EXPIRED', 'SUSPENDED'];

function shift(iso: string, years: number, days: number): string {
  const [year, month, day] = iso.split('-').map(Number);
  return isoDay(new Date(year + years, month - 1, day + days));
}

/** The service's customers: every owner, where their subscription stands, and what can be done about it. */
@Component({
  selector: 'bms-accounts',
  imports: [FormsModule, Dialog, Icon, IconButton, DayPipe, LabelPipe, Pager, RefusalPipe, TranslatePipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './accounts-page.html',
})
export class AccountsPage {
  private api = inject(AccountsApi);
  private i18n = inject(TranslationService);
  private confirm = inject(ConfirmService);
  private toasts = inject(ToastService);

  protected readonly statuses = STATUSES;
  protected readonly filterStatus = signal<SubscriptionStatus | ''>('');
  protected readonly error = signal<Refusal | null>(null);
  protected readonly creating = signal(false);
  protected readonly issued = signal<Account | null>(null);
  protected readonly managing = signal<Account | null>(null);

  protected firstName = '';
  protected lastName = '';
  protected email = '';
  protected startsOn = '';
  protected endsOn = '';
  protected note = '';

  /** Back to the first page whenever the status filter changes. */
  protected readonly offset = linkedSignal({ source: this.filterStatus, computation: () => 0 });
  protected readonly accounts = rxResource({
    params: () => ({ status: this.filterStatus(), offset: this.offset() }),
    stream: ({ params }) =>
      this.api.page(params.status || undefined, { offset: params.offset }),
  });
  protected readonly periods = rxResource({
    params: () => this.managing()?.id,
    stream: ({ params }) => this.api.periods(params),
  });

  protected ownerComplete(): boolean {
    return this.firstName.trim() !== '' && this.lastName.trim() !== '' && this.email.trim() !== '';
  }

  protected startCreate(): void {
    this.error.set(null);
    this.firstName = '';
    this.lastName = '';
    this.email = '';
    this.creating.set(true);
  }

  protected create(): void {
    this.api.createOwner(this.email.trim(), this.firstName.trim(), this.lastName.trim()).subscribe({
      next: (account) => {
        this.creating.set(false);
        this.error.set(null);
        this.issued.set(account);
        this.accounts.reload();
      },
      error: this.failed,
    });
  }

  /** Suggests a year that carries on from where the subscription stands. */
  protected manage(account: Account): void {
    const today = isoDay(new Date());
    this.startsOn = account.status === 'ACTIVE' && account.endsOn ? shift(account.endsOn, 0, 1) : today;
    this.endsOn = shift(this.startsOn, 1, -1);
    this.note = '';
    this.error.set(null);
    this.managing.set(account);
  }

  protected addPeriod(account: Account): void {
    this.api.addPeriod(account.id, this.startsOn, this.endsOn, this.note.trim()).subscribe({
      next: () => this.changed('accounts.periodAdded', account),
      error: this.failed,
    });
  }

  protected async endNow(account: Account): Promise<void> {
    const confirmed = await this.confirm.ask({
      heading: this.i18n.translate('confirm.endSubscriptionTitle', { name: account.name }),
      body: this.i18n.translate('confirm.endSubscriptionBody'),
      action: this.i18n.translate('accounts.endNow'),
    });
    if (!confirmed) {
      return;
    }
    this.api.endCurrentPeriod(account.id).subscribe({
      next: () => this.changed('accounts.ended', account),
      error: this.failed,
    });
  }

  protected async suspend(account: Account): Promise<void> {
    const confirmed = await this.confirm.ask({
      heading: this.i18n.translate('confirm.suspendTitle', { name: account.name }),
      body: this.i18n.translate('confirm.suspendBody'),
      action: this.i18n.translate('accounts.suspend'),
    });
    if (!confirmed) {
      return;
    }
    this.api.suspend(account.id).subscribe({
      next: () => this.changed('accounts.suspended', account),
      error: this.failed,
    });
  }

  protected reactivate(account: Account): void {
    this.api.reactivate(account.id).subscribe({
      next: () => this.changed('accounts.reactivated', account),
      error: this.failed,
    });
  }

  protected copy(password: string): void {
    void navigator.clipboard
      .writeText(password)
      .then(() => this.toasts.show(this.i18n.translate('assistants.copied')));
  }

  /** Every change here ends the same way: say what happened, and show where things stand now. */
  private changed(key: MessageKey, account: Account): void {
    this.error.set(null);
    this.toasts.show(this.i18n.translate(key, { name: account.name }));
    this.periods.reload();
    this.accounts.reload();
  }

  private readonly failed = (response: HttpErrorResponse): void =>
    this.error.set(refusal(response, 'accounts.saveFailed'));
}
