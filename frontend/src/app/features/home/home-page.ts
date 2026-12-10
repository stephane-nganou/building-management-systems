import { HttpClient } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, computed, inject } from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';

import { AuthService } from '../../core/auth';
import { Brand } from '../../core/brand';
import { Facade } from '../../core/facade';
import { Icon } from '../../core/icon';
import { LanguageSwitcher } from '../../core/language-switcher';
import { ThemeSwitcher } from '../../core/theme-switcher';
import { TranslatePipe } from '../../core/translate.pipe';
import { ContactDetails, contactsOf, FEATURES, QUESTIONS, STEPS, STREET } from './home-content';

/** What a visitor who is not signed in sees: what Hausbuch does, and a free month to try it. */
@Component({
  selector: 'bms-home',
  imports: [Brand, Facade, Icon, LanguageSwitcher, RouterLink, ThemeSwitcher, TranslatePipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './home-page.html',
})
export class HomePage {
  private auth = inject(AuthService);
  private http = inject(HttpClient);

  protected readonly street = STREET;
  protected readonly features = FEATURES;
  protected readonly steps = STEPS;
  protected readonly questions = QUESTIONS;
  /** Not under `API`: a file nginx writes from its environment, not a backend route. */
  protected readonly contacts = rxResource({
    stream: () => this.http.get<ContactDetails>('/contacts.json'),
  });
  protected readonly contactList = computed(() =>
    this.contacts.hasValue() ? contactsOf(this.contacts.value()) : [],
  );
  protected readonly year = new Date().getFullYear();

  protected signIn(): void {
    this.auth.signIn('/');
  }
}
