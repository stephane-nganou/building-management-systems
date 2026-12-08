import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

import { API } from './api';
import { Page, PageQuery, getPage, readAll } from './paging';

/** The currencies a building can keep its books in; the backend's CurrencyCode. */
export const CURRENCIES = ['EUR', 'XAF', 'XOF', 'USD', 'GBP', 'CHF'] as const;
export type Currency = (typeof CURRENCIES)[number];

export interface Building {
  id: string;
  name: string;
  street: string | null;
  city: string | null;
  postalCode: string | null;
  country: string | null;
  notes: string | null;
  currency: Currency;
  apartmentCount: number;
}

@Injectable({ providedIn: 'root' })
export class BuildingsApi {
  private http = inject(HttpClient);

  page(query: PageQuery): Observable<Page<Building>> {
    return getPage<Building>(this.http, `${API}/buildings`, query);
  }

  /** Every building, by name. */
  list(): Observable<Building[]> {
    return readAll((query) => this.page(query));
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
