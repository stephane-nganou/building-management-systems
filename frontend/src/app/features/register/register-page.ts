import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';

import { AuthApi } from '../../core/auth';
import { AuthService } from '../../core/auth';
import { Refusal, refusal } from '../../core/api-error';
import { acceptablePassword } from '../../core/password-rule';
import { Gate } from '../../core/gate';
import { RefusalPipe, TranslatePipe } from '../../core/translate.pipe';

@Component({
  selector: 'bms-register',
  imports: [FormsModule, Gate, RefusalPipe, TranslatePipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './register-page.html',
})
export class RegisterPage {
  private api = inject(AuthApi);
  private auth = inject(AuthService);

  protected readonly saving = signal(false);
  protected readonly registered = signal(false);
  protected readonly error = signal<Refusal | null>(null);

  protected firstName = '';
  protected lastName = '';
  protected email = '';
  protected password = '';

  protected complete(): boolean {
    return (
      this.firstName.trim() !== '' &&
      this.lastName.trim() !== '' &&
      this.email.trim() !== '' &&
      acceptablePassword(this.password, this.email)
    );
  }

  protected submit(): void {
    this.saving.set(true);
    this.error.set(null);
    this.api
      .register({
        email: this.email.trim(),
        firstName: this.firstName.trim(),
        lastName: this.lastName.trim(),
        password: this.password,
      })
      .subscribe({
        next: () => {
          this.password = '';
          this.saving.set(false);
          this.registered.set(true);
        },
        error: (response) => {
          this.saving.set(false);
          this.error.set(refusal(response, 'register.failed'));
        },
      });
  }

  protected signIn(): void {
    this.auth.signIn('/');
  }
}
