import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

import { API } from './api';
import { SubscriptionStatus } from './me';
import { Page, PageQuery, getPage, readAll } from './paging';

/** An owner, as the administrator sees them. */
export interface Account {
  id: string;
  email: string;
  name: string;
  createdAt: string;
  buildings: number;
  assistants: number;
  status: SubscriptionStatus;
  /** The last day of the current period, or of the last one. */
  endsOn: string | null;
  /** Only ever sent back on the response that created the account. */
  temporaryPassword: string | null;
}

/** Both days are included. */
export interface SubscriptionPeriod {
  id: string;
  startsOn: string;
  endsOn: string;
  note: string | null;
}

@Injectable({ providedIn: 'root' })
export class AccountsApi {
  private http = inject(HttpClient);

  page(status: SubscriptionStatus | undefined, query: PageQuery): Observable<Page<Account>> {
    return getPage<Account>(this.http, `${API}/admin/accounts`, { status, ...query });
  }

  createOwner(email: string, firstName: string, lastName: string): Observable<Account> {
    return this.http.post<Account>(`${API}/admin/accounts`, { email, firstName, lastName });
  }

  /** Every period of an account, newest first: a handful, shown whole. */
  periods(accountId: string): Observable<SubscriptionPeriod[]> {
    return readAll((query) =>
      getPage<SubscriptionPeriod>(this.http, `${API}/admin/accounts/${accountId}/periods`, query),
    );
  }

  addPeriod(
    accountId: string,
    startsOn: string,
    endsOn: string,
    note: string,
  ): Observable<SubscriptionPeriod> {
    return this.http.post<SubscriptionPeriod>(`${API}/admin/accounts/${accountId}/periods`, {
      startsOn,
      endsOn,
      note,
    });
  }

  endCurrentPeriod(accountId: string): Observable<void> {
    return this.http.post<void>(`${API}/admin/accounts/${accountId}/periods/end`, null);
  }

  suspend(accountId: string): Observable<Account> {
    return this.http.post<Account>(`${API}/admin/accounts/${accountId}/suspension`, null);
  }

  reactivate(accountId: string): Observable<Account> {
    return this.http.delete<Account>(`${API}/admin/accounts/${accountId}/suspension`);
  }
}
