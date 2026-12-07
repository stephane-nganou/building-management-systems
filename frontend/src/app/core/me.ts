import { HttpClient, HttpContext } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

import { API } from './api';
import { QUIET_UNAUTHORIZED } from './auth';

export type Permission =
  | 'BUILDING_READ'
  | 'BUILDING_WRITE'
  | 'APARTMENT_READ'
  | 'APARTMENT_WRITE'
  | 'TENANT_READ'
  | 'TENANT_WRITE'
  | 'EXPENSE_READ'
  | 'EXPENSE_WRITE'
  | 'INVOICE_READ'
  | 'INVOICE_WRITE'
  | 'REPORT_READ';

/** Only an ACTIVE owner's data can be changed; the rest is read only. */
export type SubscriptionStatus = 'ACTIVE' | 'EXPIRED' | 'SUSPENDED';

export interface Me {
  id: string;
  email: string;
  name: string;
  owner: boolean;
  /** Runs the service. An administrator owns no data and assists nobody. */
  admin: boolean;
  permissions: Permission[];
  /** True while this account still holds a password its owner chose for it. */
  mustChangePassword: boolean;
  /** True once an administrator has suspended this account; nothing else answers it. */
  suspended: boolean;
  /** An owner's own standing; null for anyone else. */
  subscription: { status: SubscriptionStatus; endsOn: string | null } | null;
  assistingFor: {
    ownerId: string;
    ownerName: string;
    permissions: Permission[];
    ownerStatus: SubscriptionStatus;
  }[];
}

@Injectable({ providedIn: 'root' })
export class MeApi {
  private http = inject(HttpClient);

  /** Refused when nobody is signed in; the guards decide what that means. */
  get(): Observable<Me> {
    return this.http.get<Me>(`${API}/me`, {
      context: new HttpContext().set(QUIET_UNAUTHORIZED, true),
    });
  }
}
