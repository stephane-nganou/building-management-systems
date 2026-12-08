import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

import { API } from './api';
import { Currency } from './buildings';
import { Page, PageQuery, getPage, readAll } from './paging';

export interface Tenant {
  id: string;
  apartmentId: string;
  apartmentLabel: string;
  buildingId: string;
  buildingName: string;
  firstName: string;
  lastName: string;
  email: string | null;
  phone: string | null;
  leaseStart: string;
  leaseEnd: string | null;
  deposit: number | null;
  active: boolean;
  currency: Currency;
}

@Injectable({ providedIn: 'root' })
export class TenantsApi {
  private http = inject(HttpClient);

  page(apartmentId: string | undefined, query: PageQuery): Observable<Page<Tenant>> {
    return getPage<Tenant>(this.http, `${API}/tenants`, { apartmentId, ...query });
  }

  /** Every tenant, of one apartment or of all, by last name. */
  list(apartmentId?: string): Observable<Tenant[]> {
    return readAll((query) => this.page(apartmentId, query));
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
