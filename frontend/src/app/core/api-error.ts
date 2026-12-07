import { HttpErrorResponse } from '@angular/common/http';

import { MessageKey, en } from '../i18n/en';

/** What the backend says about a refusal: `{"error": {"code", "message", ...extras}}`. */
interface ApiErrorBody {
  code: string;
  fields?: { loc?: unknown[] }[];
}

function apiError(failure: unknown): ApiErrorBody | null {
  if (!(failure instanceof HttpErrorResponse)) {
    return null;
  }
  const body = (failure.error as { error?: ApiErrorBody } | null)?.error;
  return typeof body?.code === 'string' ? body : null;
}

/** The refusal's code, the part to switch on, or null if the API sent none. */
export function apiErrorCode(failure: unknown): string | null {
  return apiError(failure)?.code ?? null;
}

/** Whether the backend's validation refused this one field. */
export function isInvalidField(failure: unknown, field: string): boolean {
  const refusal = apiError(failure);
  const where = refusal?.fields?.[0]?.loc;
  return refusal?.code === 'validation_error' && Array.isArray(where) && where.at(-1) === field;
}

/** Something else a refusal names beside its code, such as the email already
 * taken; undefined when it names none. */
export function apiErrorDetail<T>(failure: unknown, name: string): T | undefined {
  return (apiError(failure) as Record<string, T> | null)?.[name];
}

type Values = Record<string, string | number>;

/** An error kept as its key, so it is worded again when the language changes. */
export interface Refusal {
  key: MessageKey;
  values?: Values;
}

/** The extras a message can name: the plain values beside the code and its message. */
function extras(body: ApiErrorBody): Values {
  return Object.fromEntries(
    Object.entries(body).filter(
      ([name, value]) =>
        name !== 'code' &&
        name !== 'message' &&
        (typeof value === 'string' || typeof value === 'number'),
    ),
  ) as Values;
}

/**
 * What to tell the user about a failed request: the code's own words, or the
 * screen's fallback for a code the app has no words for (or no answer at all).
 * The screen's values win over the refusal's extras.
 */
export function refusal(failure: unknown, fallback: MessageKey, values?: Values): Refusal {
  const body = apiError(failure);
  const key = `errors.${body?.code}`;
  if (body && key in en) {
    return { key: key as MessageKey, values: { ...extras(body), ...values } };
  }
  return { key: fallback, values };
}
