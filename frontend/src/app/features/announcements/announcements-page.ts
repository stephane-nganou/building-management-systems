import { HttpErrorResponse } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { rxResource } from '@angular/core/rxjs-interop';

import { Announcement, AnnouncementKind, AnnouncementRequest, AnnouncementsApi } from '../../core/announcements';
import { Refusal, refusal } from '../../core/api-error';
import { TranslationService } from '../../core/i18n';
import { MessageKey } from '../../i18n/en';
import { AnnouncementsFeed } from '../../core/announcement-banner';
import { ConfirmService } from '../../core/confirm';
import { fromLocalInput, toLocalInput } from '../../core/dates';
import { Dialog } from '../../core/dialog';
import { Icon } from '../../core/icon';
import { IconButton } from '../../core/icon-button';
import { WhenPipe } from '../../core/money.pipe';
import { Pager } from '../../core/pager';
import { ToastService } from '../../core/toasts';
import { RefusalPipe, TranslatePipe } from '../../core/translate.pipe';

const DAY_MS = 86_400_000;

/** Where an announcement stands at `now`: not started, on screen, or over. */
export function phase(announcement: Announcement, now: number): 'scheduled' | 'showing' | 'ended' {
  if (now < Date.parse(announcement.startsAt)) {
    return 'scheduled';
  }
  return now < Date.parse(announcement.endsAt) ? 'showing' : 'ended';
}

/** A new one is suggested from now for a day. The dates are as the `datetime-local` fields hold them. */
function blank(): AnnouncementRequest {
  const now = Date.now();
  return {
    kind: 'INFO',
    messageEn: '',
    messageFr: '',
    messageDe: '',
    messageEs: '',
    startsAt: toLocalInput(new Date(now).toISOString()),
    endsAt: toLocalInput(new Date(now + DAY_MS).toISOString()),
  };
}

/** The administrator's messages to everybody: what is showing, what is coming, and what is over. */
@Component({
  selector: 'bms-announcements-page',
  imports: [FormsModule, Dialog, Icon, IconButton, WhenPipe, Pager, RefusalPipe, TranslatePipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './announcements-page.html',
})
export class AnnouncementsPage {
  private api = inject(AnnouncementsApi);
  private i18n = inject(TranslationService);
  private confirm = inject(ConfirmService);
  private toasts = inject(ToastService);
  private feed = inject(AnnouncementsFeed);

  protected readonly kinds: AnnouncementKind[] = ['INFO', 'WARNING'];
  protected readonly error = signal<Refusal | null>(null);
  protected readonly editing = signal(false);

  protected editingId: string | null = null;
  protected form = blank();

  protected readonly offset = signal(0);
  protected readonly announcements = rxResource({
    params: () => ({ offset: this.offset() }),
    stream: ({ params }) => this.api.page(params),
  });
  protected kindLabel(kind: AnnouncementKind): MessageKey {
    return `announcements.kind.${kind}`;
  }

  protected phaseOf(announcement: Announcement): 'scheduled' | 'showing' | 'ended' {
    return phase(announcement, Date.now());
  }

  protected phaseLabel(announcement: Announcement): MessageKey {
    return `announcements.phase.${this.phaseOf(announcement)}`;
  }

  protected complete(): boolean {
    return (
      this.form.messageEn.trim() !== '' && this.form.startsAt !== '' && this.form.endsAt !== ''
    );
  }

  /** A blank form for a new one, or the announcement's own values to edit it. */
  protected open(announcement: Announcement | null): void {
    this.editingId = announcement?.id ?? null;
    this.form = announcement
      ? {
          kind: announcement.kind,
          messageEn: announcement.messageEn,
          messageFr: announcement.messageFr ?? '',
          messageDe: announcement.messageDe ?? '',
          messageEs: announcement.messageEs ?? '',
          startsAt: toLocalInput(announcement.startsAt),
          endsAt: toLocalInput(announcement.endsAt),
        }
      : blank();
    this.error.set(null);
    this.editing.set(true);
  }

  protected save(): void {
    const body = {
      ...this.form,
      startsAt: fromLocalInput(this.form.startsAt),
      endsAt: fromLocalInput(this.form.endsAt),
    };
    const request = this.editingId
      ? this.api.update(this.editingId, body)
      : this.api.create(body);
    request.subscribe({
      next: () => this.changed(this.editingId ? 'announcements.saved' : 'announcements.published'),
      error: this.failed,
    });
  }

  protected async remove(announcement: Announcement): Promise<void> {
    const confirmed = await this.confirm.ask({
      heading: this.i18n.translate('announcements.deleteTitle'),
      body: this.i18n.translate('confirm.deleteBody'),
      action: this.i18n.translate('common.delete'),
    });
    if (!confirmed) {
      return;
    }
    this.api.remove(announcement.id).subscribe({
      next: () => this.changed('announcements.deleted'),
      error: this.failed,
    });
  }

  /** Every change shows at once, here and on the administrator's own banner. */
  private changed(key: MessageKey): void {
    this.editing.set(false);
    this.error.set(null);
    this.toasts.show(this.i18n.translate(key));
    this.announcements.reload();
    this.feed.reload();
  }

  private readonly failed = (response: HttpErrorResponse): void =>
    this.error.set(refusal(response, 'announcements.saveFailed'));
}
