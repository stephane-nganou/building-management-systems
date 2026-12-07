import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

import { API } from './api';
import { Currency } from './buildings';
import { Page, PageQuery, getPage } from './paging';

export type ExpenseCategory =
  | 'MAINTENANCE'
  | 'REPAIR'
  | 'UTILITIES'
  | 'INSURANCE'
  | 'TAX'
  | 'MANAGEMENT'
  | 'RENOVATION'
  | 'OTHER';

export interface Expense {
  id: string;
  buildingId: string;
  buildingName: string;
  apartmentId: string | null;
  apartmentLabel: string | null;
  category: ExpenseCategory;
  amount: number;
  incurredOn: string;
  description: string;
  vendor: string | null;
  currency: Currency;
}

@Injectable({ providedIn: 'root' })
export class ExpensesApi {
  private http = inject(HttpClient);

  /** Newest first, a page at a time. */
  search(
    filters: { buildingId?: string; apartmentId?: string; from?: string; to?: string },
    query: PageQuery,
  ): Observable<Page<Expense>> {
    return getPage<Expense>(this.http, `${API}/expenses`, { ...filters, ...query });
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
