import { HttpClient, HttpContext, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

import { QUIET_UNAUTHORIZED } from './auth';

import {
  Account,
  Announcement,
  AnnouncementRequest,
  Apartment,
  Assistant,
  Building,
  DashboardSummary,
  Expense,
  Invoice,
  InvoiceStatus,
  Me,
  Metrics,
  MetricsRange,
  Page,
  Permission,
  ProfitLossReport,
  Registration,
  SubscriptionPeriod,
  SubscriptionStatus,
  Tenant,
} from './models';

/**
 * Where the API is. The one place this app writes a version down.
 *
 * Every request is built on `API`, so moving to the next version is a build
 * variable and nothing else:
 *
 *     API_VERSION=v2 npm run build
 *
 * `scripts/ng.mjs` turns that into the esbuild define read here. The literal
 * is the fallback when no define is applied, and matches the backend's own
 * default, `bms.api.version` in `application.yml`.
 */
declare const BMS_API_VERSION: string | undefined;

export const apiVersion = typeof BMS_API_VERSION === 'string' ? BMS_API_VERSION : 'v1';

/** The prefix every request in this app is built on. */
export const API = `/api/${apiVersion}`;

/** Drops null and undefined so optional filters are simply left off the query. */
function params(source: Record<string, string | null | undefined>): HttpParams {
  let result = new HttpParams();
  for (const [key, value] of Object.entries(source)) {
    if (value !== null && value !== undefined && value !== '') {
      result = result.set(key, value);
    }
  }
  return result;
}

@Injectable({ providedIn: 'root' })
export class BuildingsApi {
  private http = inject(HttpClient);

  list(): Observable<Building[]> {
    return this.http.get<Building[]>(`${API}/buildings`);
  }

  get(id: string): Observable<Building> {
    return this.http.get<Building>(`${API}/buildings/${id}`);
  }

  create(body: unknown): Observable<Building> {
    return this.http.post<Building>(`${API}/buildings`, body);
  }

  update(id: string, body: unknown): Observable<Building> {
    return this.http.put<Building>(`${API}/buildings/${id}`, body);
  }

  remove(id: string): Observable<void> {
    return this.http.delete<void>(`${API}/buildings/${id}`);
  }
}

@Injectable({ providedIn: 'root' })
export class ApartmentsApi {
  private http = inject(HttpClient);

  list(buildingId?: string): Observable<Apartment[]> {
    return this.http.get<Apartment[]>(`${API}/apartments`, { params: params({ buildingId }) });
  }

  create(buildingId: string, body: unknown): Observable<Apartment> {
    return this.http.post<Apartment>(`${API}/buildings/${buildingId}/apartments`, body);
  }

  update(id: string, body: unknown): Observable<Apartment> {
    return this.http.put<Apartment>(`${API}/apartments/${id}`, body);
  }

  remove(id: string): Observable<void> {
    return this.http.delete<void>(`${API}/apartments/${id}`);
  }
}

@Injectable({ providedIn: 'root' })
export class TenantsApi {
  private http = inject(HttpClient);

  list(apartmentId?: string): Observable<Tenant[]> {
    return this.http.get<Tenant[]>(`${API}/tenants`, { params: params({ apartmentId }) });
  }

  create(apartmentId: string, body: unknown): Observable<Tenant> {
    return this.http.post<Tenant>(`${API}/apartments/${apartmentId}/tenants`, body);
  }

  update(id: string, body: unknown): Observable<Tenant> {
    return this.http.put<Tenant>(`${API}/tenants/${id}`, body);
  }

  remove(id: string): Observable<void> {
    return this.http.delete<void>(`${API}/tenants/${id}`);
  }
}

@Injectable({ providedIn: 'root' })
export class ExpensesApi {
  private http = inject(HttpClient);

  /** Newest first, a page at a time. */
  search(
    filters: { buildingId?: string; apartmentId?: string; from?: string; to?: string },
    page: number,
  ): Observable<Page<Expense>> {
    return this.http.get<Page<Expense>>(`${API}/expenses`, {
      params: params({ ...filters, page: String(page) }),
    });
  }

  create(body: unknown): Observable<Expense> {
    return this.http.post<Expense>(`${API}/expenses`, body);
  }

  update(id: string, body: unknown): Observable<Expense> {
    return this.http.put<Expense>(`${API}/expenses/${id}`, body);
  }

  remove(id: string): Observable<void> {
    return this.http.delete<void>(`${API}/expenses/${id}`);
  }
}

@Injectable({ providedIn: 'root' })
export class InvoicesApi {
  private http = inject(HttpClient);

  /** Newest first, a page at a time. */
  search(
    filters: { buildingId?: string; status?: InvoiceStatus | ''; from?: string; to?: string },
    page: number,
  ): Observable<Page<Invoice>> {
    return this.http.get<Page<Invoice>>(`${API}/invoices`, {
      params: params({ ...filters, page: String(page) }),
    });
  }

  create(body: unknown): Observable<Invoice> {
    return this.http.post<Invoice>(`${API}/invoices`, body);
  }

  changeStatus(id: string, status: InvoiceStatus): Observable<Invoice> {
    return this.http.post<Invoice>(`${API}/invoices/${id}/status`, null, {
      params: params({ status }),
    });
  }

  remove(id: string): Observable<void> {
    return this.http.delete<void>(`${API}/invoices/${id}`);
  }

  downloadPdf(id: string): Observable<Blob> {
    return this.http.get(`${API}/invoices/${id}/pdf`, { responseType: 'blob' });
  }
}

@Injectable({ providedIn: 'root' })
export class ReportsApi {
  private http = inject(HttpClient);

  summary(): Observable<DashboardSummary> {
    return this.http.get<DashboardSummary>(`${API}/reports/summary`);
  }

  profitLoss(from: string, to: string, buildingId?: string): Observable<ProfitLossReport> {
    return this.http.get<ProfitLossReport>(`${API}/reports/profit-loss`, {
      params: params({ from, to, buildingId }),
    });
  }
}

@Injectable({ providedIn: 'root' })
export class AssistantsApi {
  private http = inject(HttpClient);

  list(): Observable<Assistant[]> {
    return this.http.get<Assistant[]>(`${API}/assistants`);
  }

  permissions(): Observable<Permission[]> {
    return this.http.get<Permission[]>(`${API}/assistants/permissions`);
  }

  grant(
    email: string,
    firstName: string,
    lastName: string,
    permissions: Permission[],
  ): Observable<Assistant> {
    return this.http.post<Assistant>(`${API}/assistants`, {
      email,
      firstName,
      lastName,
      permissions,
    });
  }

  update(id: string, permissions: Permission[]): Observable<Assistant> {
    return this.http.put<Assistant>(`${API}/assistants/${id}`, { permissions });
  }

  resetPassword(id: string): Observable<Assistant> {
    return this.http.post<Assistant>(`${API}/assistants/${id}/password`, null);
  }

  revoke(id: string): Observable<void> {
    return this.http.delete<void>(`${API}/assistants/${id}`);
  }
}

@Injectable({ providedIn: 'root' })
export class AdminApi {
  private http = inject(HttpClient);

  accounts(status?: SubscriptionStatus): Observable<Account[]> {
    return this.http.get<Account[]>(`${API}/admin/accounts`, { params: params({ status }) });
  }

  createOwner(email: string, firstName: string, lastName: string): Observable<Account> {
    return this.http.post<Account>(`${API}/admin/accounts`, { email, firstName, lastName });
  }

  periods(accountId: string): Observable<SubscriptionPeriod[]> {
    return this.http.get<SubscriptionPeriod[]>(`${API}/admin/accounts/${accountId}/periods`);
  }

  addPeriod(accountId: string, startsOn: string, endsOn: string, note: string): Observable<SubscriptionPeriod> {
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

  metrics(days: MetricsRange): Observable<Metrics> {
    return this.http.get<Metrics>(`${API}/admin/metrics`, { params: { days } });
  }

  announcements(): Observable<Announcement[]> {
    return this.http.get<Announcement[]>(`${API}/admin/announcements`);
  }

  createAnnouncement(body: AnnouncementRequest): Observable<Announcement> {
    return this.http.post<Announcement>(`${API}/admin/announcements`, body);
  }

  updateAnnouncement(id: string, body: AnnouncementRequest): Observable<Announcement> {
    return this.http.put<Announcement>(`${API}/admin/announcements/${id}`, body);
  }

  removeAnnouncement(id: string): Observable<void> {
    return this.http.delete<void>(`${API}/admin/announcements/${id}`);
  }
}

@Injectable({ providedIn: 'root' })
export class AnnouncementsApi {
  private http = inject(HttpClient);

  /**
   * What is showing right now, for anybody signed in. Asked in the background,
   * so a lapsed session is left for the user's next action to discover, rather
   * than pulling them to the sign in page in the middle of reading.
   */
  showing(): Observable<Announcement[]> {
    return this.http.get<Announcement[]>(`${API}/announcements`, {
      context: new HttpContext().set(QUIET_UNAUTHORIZED, true),
    });
  }
}

@Injectable({ providedIn: 'root' })
export class AuthApi {
  private http = inject(HttpClient);

  /** The only call made without a session. */
  register(body: Registration): Observable<unknown> {
    return this.http.post(`${API}/auth/register`, body);
  }

  /** Replaces the caller's own password. Signing in is a navigation, not a call. */
  changePassword(currentPassword: string, newPassword: string): Observable<void> {
    return this.http.post<void>(`${API}/auth/password`, { currentPassword, newPassword });
  }
}

@Injectable({ providedIn: 'root' })
export class MeApi {
  private http = inject(HttpClient);

  /** Refused when nobody is signed in; the guards decide what that means. */
  get(): Observable<Me> {
    return this.http.get<Me>(`${API}/me`, { context: new HttpContext().set(QUIET_UNAUTHORIZED, true) });
  }
}
