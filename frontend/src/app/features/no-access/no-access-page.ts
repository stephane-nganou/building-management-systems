import { ChangeDetectionStrategy, Component } from '@angular/core';

import { Facade } from '../../core/facade';
import { TranslatePipe } from '../../core/translate.pipe';

/** Where an assistant lands while their owner has granted them nothing yet. */
@Component({
  selector: 'bms-no-access',
  imports: [Facade, TranslatePipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './no-access-page.html',
})
export class NoAccessPage {}
