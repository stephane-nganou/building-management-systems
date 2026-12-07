import { ChangeDetectionStrategy, Component, inject } from '@angular/core';

import { AuthService } from '../../core/auth';
import { Gate } from '../../core/gate';
import { TranslatePipe } from '../../core/translate.pipe';

/**
 * All a suspended account is shown. The backend answers it nothing but its own
 * profile, so there is nothing else this page could offer.
 */
@Component({
  selector: 'bms-suspended',
  imports: [Gate, TranslatePipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './suspended-page.html',
})
export class SuspendedPage {
  private auth = inject(AuthService);

  protected signOut(): void {
    this.auth.signOut();
  }
}
