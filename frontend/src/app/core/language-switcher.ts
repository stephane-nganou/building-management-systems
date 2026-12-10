import { ChangeDetectionStrategy, Component, inject } from '@angular/core';

import { LANGUAGES, LANGUAGE_NAMES, Language, TranslationService } from './i18n';
import { TranslatePipe } from './translate.pipe';

/** A native select, each language by its own name. Shown in the sidebar, and on the pages that have none. */
@Component({
  selector: 'bms-language-switcher',
  imports: [TranslatePipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <select
      class="language-select"
      [attr.aria-label]="'app.language' | t"
      (change)="use($event)"
    >
      @for (language of languages; track language) {
        <option [value]="language" [lang]="language" [selected]="i18n.language() === language">
          {{ names[language] }}
        </option>
      }
    </select>
  `,
})
export class LanguageSwitcher {
  protected readonly languages = LANGUAGES;
  protected readonly names = LANGUAGE_NAMES;
  protected readonly i18n = inject(TranslationService);

  protected use(event: Event): void {
    this.i18n.use((event.target as HTMLSelectElement).value as Language);
  }
}
