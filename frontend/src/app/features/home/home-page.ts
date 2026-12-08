import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { RouterLink } from '@angular/router';

import { AuthService } from '../../core/auth';
import { Brand } from '../../core/brand';
import { Facade } from '../../core/facade';
import { Icon } from '../../core/icon';
import { LanguageSwitcher } from '../../core/language-switcher';
import { ThemeSwitcher } from '../../core/theme-switcher';
import { TranslatePipe } from '../../core/translate.pipe';
import { CONTACTS, FEATURES, QUESTIONS, STEPS, STREET } from './home-content';

/** What a visitor who is not signed in sees: what Hausbuch does, and a free month to try it. */
@Component({
  selector: 'bms-home',
  imports: [Brand, Facade, Icon, LanguageSwitcher, RouterLink, ThemeSwitcher, TranslatePipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './home-page.html',
})
export class HomePage {
  private auth = inject(AuthService);

  protected readonly street = STREET;
  protected readonly features = FEATURES;
  protected readonly steps = STEPS;
  protected readonly questions = QUESTIONS;
  protected readonly contacts = CONTACTS;
  protected readonly year = new Date().getFullYear();

  protected signIn(): void {
    this.auth.signIn('/');
  }
}
