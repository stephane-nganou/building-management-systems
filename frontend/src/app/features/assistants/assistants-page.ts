import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { rxResource } from '@angular/core/rxjs-interop';

import { Assistant, AssistantsApi } from '../../core/assistants';
import { Permission } from '../../core/me';
import { Refusal, refusal } from '../../core/api-error';
import { TranslationService } from '../../core/i18n';
import { ConfirmService } from '../../core/confirm';
import { Dialog } from '../../core/dialog';
import { Facade } from '../../core/facade';
import { Icon } from '../../core/icon';
import { IconButton } from '../../core/icon-button';
import { LabelPipe } from '../../core/money.pipe';
import { Pager } from '../../core/pager';
import { ToastService } from '../../core/toasts';
import { RefusalPipe, TranslatePipe } from '../../core/translate.pipe';

@Component({
  selector: 'bms-assistants',
  imports: [FormsModule, Dialog, Facade, Icon, IconButton, LabelPipe, Pager, RefusalPipe, TranslatePipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './assistants-page.html',
})
export class AssistantsPage {
  private api = inject(AssistantsApi);
  private i18n = inject(TranslationService);
  private confirm = inject(ConfirmService);
  private toasts = inject(ToastService);

  protected readonly editing = signal(false);
  protected readonly editingId = signal<string | null>(null);
  protected readonly error = signal<Refusal | null>(null);
  protected readonly selected = signal(new Set<Permission>());
  protected readonly issued = signal<Assistant | null>(null);

  protected firstName = '';
  protected lastName = '';
  protected email = '';

  protected readonly offset = signal(0);
  protected readonly assistants = rxResource({
    params: () => ({ offset: this.offset() }),
    stream: ({ params }) => this.api.page(params),
  });
  protected readonly available = rxResource({
    stream: () => this.api.permissions(),
    defaultValue: [] as Permission[],
  });

  protected toggle(permission: Permission): void {
    const next = new Set(this.selected());
    if (next.has(permission)) {
      next.delete(permission);
    } else {
      next.add(permission);
    }
    this.selected.set(next);
  }

  protected complete(): boolean {
    if (this.editingId()) {
      return true;
    }
    return this.firstName.trim() !== '' && this.lastName.trim() !== '' && this.email.trim() !== '';
  }

  protected startGrant(): void {
    this.error.set(null);
    this.firstName = '';
    this.lastName = '';
    this.email = '';
    this.selected.set(new Set());
    this.editingId.set(null);
    this.editing.set(true);
  }

  protected startEdit(assistant: Assistant): void {
    this.error.set(null);
    this.email = assistant.email;
    this.selected.set(new Set(assistant.permissions));
    this.editingId.set(assistant.id);
    this.editing.set(true);
  }

  protected cancel(): void {
    this.editing.set(false);
  }

  protected save(): void {
    const permissions = [...this.selected()];
    const id = this.editingId();
    const request = id
      ? this.api.update(id, permissions)
      : this.api.grant(this.email.trim(), this.firstName.trim(), this.lastName.trim(), permissions);
    request.subscribe({
      next: (saved) => {
        this.editing.set(false);
        this.error.set(null);
        if (id) {
          this.toasts.show(this.i18n.translate('toast.saved', { name: saved.name }));
        }
        this.showCredentials(saved);
        this.assistants.reload();
      },
      error: (response) =>
        this.error.set(refusal(response, 'assistants.saveFailed')),
    });
  }

  protected resetPassword(assistant: Assistant): void {
    this.api.resetPassword(assistant.id).subscribe({
      next: (saved) => {
        this.error.set(null);
        this.showCredentials(saved);
      },
      error: (response) =>
        this.error.set(
          refusal(response, 'assistants.resetFailed', { name: assistant.name }),
        ),
    });
  }

  protected copy(password: string): void {
    void navigator.clipboard
      .writeText(password)
      .then(() => this.toasts.show(this.i18n.translate('assistants.copied')));
  }

  protected dismissCredentials(): void {
    this.issued.set(null);
  }

  /** Only responses that created or reset an account carry a password. */
  private showCredentials(assistant: Assistant): void {
    this.issued.set(assistant.temporaryPassword ? assistant : null);
  }

  protected async revoke(assistant: Assistant): Promise<void> {
    const confirmed = await this.confirm.ask({
      heading: this.i18n.translate('confirm.removeAssistantTitle', { name: assistant.name }),
      body: this.i18n.translate('confirm.removeAssistantBody'),
      action: this.i18n.translate('assistants.remove'),
    });
    if (!confirmed) {
      return;
    }
    this.api.revoke(assistant.id).subscribe({
      next: () => {
        this.toasts.show(this.i18n.translate('toast.assistantRemoved', { name: assistant.name }));
        this.assistants.reload();
      },
      error: (response) =>
        this.error.set(
          refusal(response, 'assistants.removeFailed', { name: assistant.name }),
        ),
    });
  }
}
