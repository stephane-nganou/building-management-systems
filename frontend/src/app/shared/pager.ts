import { ChangeDetectionStrategy, Component, computed, effect, input, model } from '@angular/core';

import { Page } from '../core/models';
import { TranslatePipe } from './translate.pipe';

/**
 * Which rows of a list are on screen, and the way to the next: every list the
 * API answers is a page with its total. `offset` is the list's own, moved here
 * a page at a time. Hidden while the whole list fits on one page.
 */
@Component({
  selector: 'bms-pager',
  imports: [TranslatePipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (page().total > page().limit) {
      <nav class="pager" [attr.aria-label]="'pager.label' | t">
        <button
          class="quiet"
          type="button"
          [disabled]="offset() === 0"
          (click)="offset.set(previous())"
        >
          {{ 'pager.previous' | t }}
        </button>
        <span class="muted" data-testid="pager-range">
          {{ 'pager.range' | t: { from: from(), to: to(), total: page().total } }}
        </span>
        <button
          class="quiet"
          type="button"
          [disabled]="to() >= page().total"
          (click)="offset.set(offset() + page().limit)"
        >
          {{ 'pager.next' | t }}
        </button>
      </nav>
    }
  `,
})
export class Pager {
  readonly page = input.required<Page<unknown>>();
  readonly offset = model.required<number>();

  protected readonly from = computed(() => (this.page().total === 0 ? 0 : this.offset() + 1));
  protected readonly to = computed(() =>
    Math.min(this.offset() + this.page().limit, this.page().total),
  );
  protected readonly previous = computed(() => Math.max(0, this.offset() - this.page().limit));

  constructor() {
    // A page emptied under the reader, as its last row is deleted, steps back
    // a page, so the list never shows an empty table between pages.
    effect(() => {
      const page = this.page();
      if (page.items.length === 0 && page.offset > 0) {
        this.offset.set(Math.max(0, page.offset - page.limit));
      }
    });
  }
}
