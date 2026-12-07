import { firstValueFrom, of } from 'rxjs';
import { describe, expect, it } from 'vitest';

import { API, MAX_LIMIT, PageQuery, readAll } from './api';
import { Page } from './models';

/** A list of `total` numbered rows, answered a page at a time like the API. */
function pages(total: number, asked: PageQuery[]) {
  return (query: PageQuery) => {
    asked.push(query);
    const limit = query.limit ?? 50;
    const items = Array.from(
      { length: Math.max(0, Math.min(limit, total - query.offset)) },
      (_, i) => query.offset + i,
    );
    return of<Page<number>>({ items, total, limit, offset: query.offset });
  };
}

describe('API', () => {
  it('is the backend default version when the build names none', () => {
    expect(API).toBe('/api/v1');
  });
});

describe('readAll', () => {
  it('reads every page of the largest size, in order', async () => {
    const asked: PageQuery[] = [];

    const rows = await firstValueFrom(readAll(pages(450, asked)));

    expect(rows).toEqual(Array.from({ length: 450 }, (_, i) => i));
    expect(asked).toEqual([
      { offset: 0, limit: MAX_LIMIT },
      { offset: 200, limit: MAX_LIMIT },
      { offset: 400, limit: MAX_LIMIT },
    ]);
  });

  it('asks once for a list that fits a page, and once for an empty one', async () => {
    const asked: PageQuery[] = [];

    expect(await firstValueFrom(readAll(pages(3, asked)))).toEqual([0, 1, 2]);
    expect(await firstValueFrom(readAll(pages(0, asked)))).toEqual([]);
    expect(asked).toHaveLength(2);
  });

  it('stops at an empty page, so rows deleted meanwhile cannot make it loop', async () => {
    const shrunk = (query: PageQuery) =>
      of<Page<number>>({
        items: query.offset === 0 ? [0] : [],
        total: 5,
        limit: MAX_LIMIT,
        offset: query.offset,
      });

    expect(await firstValueFrom(readAll(shrunk))).toEqual([0]);
  });
});
