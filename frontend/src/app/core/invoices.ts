import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

import { API } from './api';
import { Currency } from './buildings';
import { Page, PageQuery, getPage, params } from './paging';

export type InvoiceType = 'RENT' | 'COLD_WATER';
export type InvoiceStatus = 'DRAFT' | 'SENT' | 'PAID' | 'CANCELLED';

export interface InvoiceLine {
  id: string;
  description: string;
  quantity: number;
  unitPrice: number;
  unit: string | null;
  amount: number;
}

export interface Invoice {
  id: string;
  invoiceNumber: string;
  tenantId: string;
  tenantName: string;
  apartmentId: string;
  apartmentLabel: string;
  buildingId: string;
  buildingName: string;
  type: InvoiceType;
  status: InvoiceStatus;
  periodStart: string;
  periodEnd: string;
  issueDate: string;
  dueDate: string;
  notes: string | null;
  total: number;
  currency: Currency;
  lines: InvoiceLine[];
}

@Injectable({ providedIn: 'root' })
export class InvoicesApi {
  private http = inject(HttpClient);

  /** Newest first, a page at a time. */
  search(
    filters: { buildingId?: string; status?: InvoiceStatus | ''; from?: string; to?: string },
    query: PageQuery,
  ): Observable<Page<Invoice>> {
    return getPage<Invoice>(this.http, `${API}/invoices`, { ...filters, ...query });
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
