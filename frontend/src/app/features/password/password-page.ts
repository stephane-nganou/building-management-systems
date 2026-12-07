import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router } from '@angular/router';

import { AuthApi } from '../../core/auth';
import { AuthService } from '../../core/auth';
import { Refusal, refusal } from '../../core/api-error';
import { acceptablePassword } from '../../core/password-rule';
import { SessionService } from '../../core/session';
import { Gate } from '../../core/gate';
import { RefusalPipe, TranslatePipe } from '../../core/translate.pipe';

/**
 * Where an assistant lands the first time they sign in, holding a password
 * their owner read out to them. Nothing else in the application is reachable
 * until they have chosen one of their own.
 */
@Component({
  selector: 'bms-password',
  imports: [FormsModule, Gate, RefusalPipe, TranslatePipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './password-page.html',
})
export class PasswordPage {
  private api = inject(AuthApi);
  private auth = inject(AuthService);
  private session = inject(SessionService);
  private router = inject(Router);

  protected readonly saving = signal(false);
  protected readonly error = signal<Refusal | null>(null);

  protected currentPassword = '';
  protected newPassword = '';
  protected confirmPassword = '';

  protected complete(): boolean {
    return (
      this.currentPassword.length > 0 &&
      acceptablePassword(this.newPassword) &&
      this.newPassword === this.confirmPassword
    );
  }

  protected submit(): void {
    this.saving.set(true);
    this.error.set(null);
    this.api.changePassword(this.currentPassword, this.newPassword).subscribe({
      next: () => {
        this.currentPassword = '';
        this.newPassword = '';
        this.confirmPassword = '';
        this.saving.set(false);
        // The obligation is on the profile, so it has to be read again before
        // the guards will let any other screen match.
        void this.session.reload().then(() => this.router.navigateByUrl(this.session.landingRoute()));
      },
      error: (response) => {
        this.saving.set(false);
        this.error.set(refusal(response, 'password.failed'));
      },
    });
  }

  protected signOut(): void {
    this.auth.signOut();
  }
}
