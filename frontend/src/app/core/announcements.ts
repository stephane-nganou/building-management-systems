import { HttpClient, HttpContext } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

import { API } from './api';
import { QUIET_UNAUTHORIZED } from './auth';
import { Page, PageQuery, getPage, readAll } from './paging';

export type AnnouncementKind = 'INFO' | 'WARNING';

/**
 * A message from the administrator to everybody signed in, shown from
 * `startsAt` until just before `endsAt`, both instants. English is always
 * there; a missing French or German text falls back to it.
 */
export interface Announcement {
  id: string;
  kind: AnnouncementKind;
  messageEn: string;
  messageFr: string | null;
  messageDe: string | null;
  messageEs: string | null;
  startsAt: string;
  endsAt: string;
  /** Changes with every edit, so a dismissed announcement shows again once changed. */
  updatedAt: string;
}

export interface AnnouncementRequest {
  kind: AnnouncementKind;
  messageEn: string;
  messageFr: string;
  messageDe: string;
  messageEs: string;
  startsAt: string;
  endsAt: string;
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
    const quiet = new HttpContext().set(QUIET_UNAUTHORIZED, true);
    return readAll((query) =>
      getPage<Announcement>(this.http, `${API}/announcements`, query, quiet),
    );
  }

  /** Every announcement, for the administrator. */
  page(query: PageQuery): Observable<Page<Announcement>> {
    return getPage<Announcement>(this.http, `${API}/admin/announcements`, query);
  }

  create(body: AnnouncementRequest): Observable<Announcement> {
    return this.http.post<Announcement>(`${API}/admin/announcements`, body);
  }

  update(id: string, body: AnnouncementRequest): Observable<Announcement> {
    return this.http.put<Announcement>(`${API}/admin/announcements/${id}`, body);
  }

  remove(id: string): Observable<void> {
    return this.http.delete<void>(`${API}/admin/announcements/${id}`);
  }
}
