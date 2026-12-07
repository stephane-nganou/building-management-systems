import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

import { API } from './api';
import { Currency } from './buildings';
import { Page, PageQuery, getPage, readAll } from './paging';

export type ApartmentStatus = 'VACANT' | 'OCCUPIED' | 'MAINTENANCE';

export interface Apartment {
  id: string;
  buildingId: string;
  buildingName: string;
  label: string;
  floor: number | null;
  sizeSqm: number | null;
  rooms: number;
  bedrooms: number;
  bathrooms: number;
  kitchens: number;
  toilets: number;
  baseRent: number;
  utilitiesAdvance: number;
  status: ApartmentStatus;
  currency: Currency;
}

@Injectable({ providedIn: 'root' })
export class ApartmentsApi {
  private http = inject(HttpClient);

  page(buildingId: string | undefined, query: PageQuery): Observable<Page<Apartment>> {
    return getPage<Apartment>(this.http, `${API}/apartments`, { buildingId, ...query });
  }

  /** Every apartment, of one building or of all, by label. */
  list(buildingId?: string): Observable<Apartment[]> {
    return readAll((query) => this.page(buildingId, query));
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
