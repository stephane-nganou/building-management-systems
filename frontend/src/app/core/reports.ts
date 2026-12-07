import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

import { API } from './api';
import { Currency } from './buildings';
import { ExpenseCategory } from './expenses';
import { params } from './paging';

/** Amounts in one currency. Reports give one of these per currency, never a sum across them. */
export interface ProfitLossTotals {
  currency: Currency;
  income: number;
  expenses: number;
  netResult: number;
}

export interface ProfitLossReport {
  from: string;
  to: string;
  totals: ProfitLossTotals[];
  buildings: {
    buildingId: string;
    buildingName: string;
    currency: Currency;
    income: number;
    expenses: number;
    netResult: number;
  }[];
  expensesByCategory: { category: ExpenseCategory; currency: Currency; amount: number }[];
}

export interface DashboardSummary {
  buildingCount: number;
  apartmentCount: number;
  occupiedApartments: number;
  vacantApartments: number;
  activeTenants: number;
  totals: {
    currency: Currency;
    monthlyRentRoll: number;
    yearToDateIncome: number;
    yearToDateExpenses: number;
    yearToDateNet: number;
  }[];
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
