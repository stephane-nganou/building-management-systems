import { HttpClient, HttpContext, HttpParams } from '@angular/common/http';
import { EMPTY, Observable, expand, reduce } from 'rxjs';

/**
 * One page of a list, as the API answers every list: at most `limit` rows from
 * `offset`, and the `total` the whole list holds.
 */
export interface Page<T> {
  items: T[];
  total: number;
  limit: number;
  offset: number;
}

/** The most rows the API answers in one page. */
export const MAX_LIMIT = 200;

/** Which page of a list to read: rows from `offset`, at most `limit` (the API's 50 unless given). */
export type PageQuery = { offset: number; limit?: number };

export type Query = Record<string, string | number | null | undefined>;

/** Drops null, undefined and blank values so optional filters are simply left off the query. */
export function params(source: Query): HttpParams {
  let result = new HttpParams();
  for (const [key, value] of Object.entries(source)) {
    if (value !== null && value !== undefined && value !== '') {
      result = result.set(key, value);
    }
  }
  return result;
}

/** One page of a list, with its filters and which page. */
export function getPage<T>(
  http: HttpClient,
  url: string,
  query: Query,
  context?: HttpContext,
): Observable<Page<T>> {
  return http.get<Page<T>>(url, { params: params(query), context });
}

/**
 * Every row of a list, read a page of the largest size at a time until the
 * total is reached. For what needs the whole list: a select, the dashboard.
 * Stops at an empty page, so rows deleted meanwhile cannot make it loop.
 */
export function readAll<T>(read: (query: PageQuery) => Observable<Page<T>>): Observable<T[]> {
  return read({ offset: 0, limit: MAX_LIMIT }).pipe(
    expand((page) => {
      const next = page.offset + page.items.length;
      return page.items.length > 0 && next < page.total
        ? read({ offset: next, limit: MAX_LIMIT })
        : EMPTY;
    }),
    reduce((rows, page) => rows.concat(page.items), [] as T[]),
  );
}
