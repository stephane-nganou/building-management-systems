import { Pipe, PipeTransform, inject } from '@angular/core';

import { Refusal } from '../core/api-error';
import { TranslationService } from '../core/i18n';
import { MessageKey } from '../i18n/en';

/**
 * `{{ 'buildings.title' | t }}`, with optional placeholders:
 * `{{ 'app.role.assisting' | t: { count: 2 } }}`.
 *
 * <p>Impure on purpose. A pure pipe caches on its argument, so the key staying
 * the same while the language changes would keep the old wording on screen.
 */
@Pipe({ name: 't', pure: false })
export class TranslatePipe implements PipeTransform {
  private i18n = inject(TranslationService);

  transform(key: MessageKey, values?: Record<string, string | number>): string {
    return this.i18n.translate(key, values);
  }
}

/** `{{ error() | refusal }}`: a stored refusal in the current language, or nothing. */
@Pipe({ name: 'refusal', pure: false })
export class RefusalPipe implements PipeTransform {
  private i18n = inject(TranslationService);

  transform(refusal: Refusal | null): string | null {
    return refusal && this.i18n.translate(refusal.key, refusal.values);
  }
}
