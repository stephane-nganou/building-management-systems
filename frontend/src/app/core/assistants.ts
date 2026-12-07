import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

import { API } from './api';
import { Permission } from './me';
import { Page, PageQuery, getPage } from './paging';

export interface Assistant {
  id: string;
  assistantId: string;
  name: string;
  email: string;
  permissions: Permission[];
  /** Only ever sent back on the response that created it or reset it. */
  temporaryPassword: string | null;
}

@Injectable({ providedIn: 'root' })
export class AssistantsApi {
  private http = inject(HttpClient);

  page(query: PageQuery): Observable<Page<Assistant>> {
    return getPage<Assistant>(this.http, `${API}/assistants`, query);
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
