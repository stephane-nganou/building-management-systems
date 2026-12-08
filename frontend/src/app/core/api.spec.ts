import { describe, expect, it } from 'vitest';

import { API } from './api';

describe('API', () => {
  it('is the backend default version when the build names none', () => {
    expect(API).toBe('/api/v1');
  });
});
