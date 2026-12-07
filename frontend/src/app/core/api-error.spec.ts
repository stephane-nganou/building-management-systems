import { HttpErrorResponse } from '@angular/common/http';
import { describe, expect, it } from 'vitest';

import { apiErrorCode, apiErrorDetail, isInvalidField, refusal } from './api-error';

function failure(status: number, error: unknown): HttpErrorResponse {
  return new HttpErrorResponse({ status, error });
}

describe('apiErrorCode', () => {
  it('reads the code out of the envelope', () => {
    expect(apiErrorCode(failure(404, { error: { code: 'building_not_found' } }))).toBe(
      'building_not_found',
    );
  });

  it('is null for a response with no envelope', () => {
    expect(apiErrorCode(failure(502, 'Bad Gateway'))).toBeNull();
    expect(apiErrorCode(new Error('not http'))).toBeNull();
  });
});

describe('isInvalidField', () => {
  const invalidName = failure(422, {
    error: {
      code: 'validation_error',
      fields: [{ loc: ['body', 'name'], msg: 'must not be blank', type: 'NotBlank' }],
    },
  });

  it('names the field the backend refused', () => {
    expect(isInvalidField(invalidName, 'name')).toBe(true);
    expect(isInvalidField(invalidName, 'currency')).toBe(false);
  });

  it('is false for any other refusal', () => {
    expect(isInvalidField(failure(422, { error: { code: 'account_exists' } }), 'name')).toBe(false);
  });
});

describe('apiErrorDetail', () => {
  it('reads an extra beside the code', () => {
    const taken = failure(422, { error: { code: 'account_exists', email: 'nina@example.com' } });
    expect(apiErrorDetail<string>(taken, 'email')).toBe('nina@example.com');
    expect(apiErrorDetail<string>(taken, 'label')).toBeUndefined();
  });
});

describe('refusal', () => {
  it('is the code key, with the extras as values', () => {
    const taken = failure(422, {
      error: { code: 'account_exists', message: 'An account...', email: 'nina@example.com' },
    });
    expect(refusal(taken, 'register.failed')).toEqual({
      key: 'errors.account_exists',
      values: { email: 'nina@example.com' },
    });
  });

  it('lets the screen values win over the extras', () => {
    const taken = failure(422, { error: { code: 'apartment_duplicate_label', label: '1a' } });
    expect(refusal(taken, 'apartments.saveFailed', { label: '1A' }).values?.['label']).toBe('1A');
  });

  it('falls back to the screen key for a code the app has no words for, or no answer', () => {
    expect(
      refusal(failure(418, { error: { code: 'teapot' } }), 'buildings.saveFailed', { name: 'A' }),
    ).toEqual({
      key: 'buildings.saveFailed',
      values: { name: 'A' },
    });
    expect(refusal(failure(0, null), 'buildings.saveFailed')).toEqual({
      key: 'buildings.saveFailed',
    });
  });
});
