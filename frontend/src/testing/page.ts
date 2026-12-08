import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Type } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';

import { API } from '../app/core/api';
import { Me, MeApi, Permission } from '../app/core/me';
import { Page } from '../app/core/paging';
import { SessionService } from '../app/core/session';

const EVERY_PERMISSION: Permission[] = [
  'BUILDING_READ',
  'BUILDING_WRITE',
  'APARTMENT_READ',
  'APARTMENT_WRITE',
  'TENANT_READ',
  'TENANT_WRITE',
  'EXPENSE_READ',
  'EXPENSE_WRITE',
  'INVOICE_READ',
  'INVOICE_WRITE',
  'REPORT_READ',
];

/** An owner, who may do everything with their own portfolio. */
export const OWNER: Me = {
  id: 'owner-1',
  email: 'owner@example.test',
  name: 'Olivia Owner',
  owner: true,
  admin: false,
  permissions: EVERY_PERMISSION,
  mustChangePassword: false,
  suspended: false,
  subscription: { status: 'ACTIVE', endsOn: null },
  assistingFor: [],
};

/** The administrator, who runs the service and owns nothing. */
export const ADMIN: Me = {
  ...OWNER,
  id: 'admin-1',
  email: 'admin@example.test',
  name: 'Ada Admin',
  owner: false,
  admin: true,
  permissions: [],
  subscription: null,
};

/**
 * A page rendered for `me`, signed in as the guards would have left them,
 * with a stub router and a mock backend. Words are English.
 */
export async function renderPage<T>(
  page: Type<T>,
  me: Me = OWNER,
): Promise<{ fixture: ComponentFixture<T>; http: HttpTestingController }> {
  localStorage.setItem('bms.language', 'en');
  TestBed.configureTestingModule({
    providers: [
      provideHttpClient(),
      provideHttpClientTesting(),
      provideRouter([]),
      { provide: MeApi, useValue: { get: () => of(me) } },
    ],
  });
  await TestBed.inject(SessionService).load();
  const fixture = TestBed.createComponent(page);
  // A tick, not `whenStable`: a page that reads on load is not stable until
  // the test answers that read.
  TestBed.tick();
  return { fixture, http: TestBed.inject(HttpTestingController) };
}

/**
 * Lets the page take in an answer and returns its text. A tick, not
 * `whenStable`: a page may still be waiting on a read the test leaves open.
 */
export async function settled(fixture: ComponentFixture<unknown>): Promise<string> {
  await new Promise((resolve) => setTimeout(resolve, 0));
  TestBed.tick();
  return text(fixture);
}

/** What the page shows now. */
export function text(fixture: ComponentFixture<unknown>): string {
  return (fixture.nativeElement as HTMLElement).textContent ?? '';
}

/** The pending read of `path` (under `API`, without its query). */
export function read(http: HttpTestingController, path: string) {
  return http.expectOne((request) => request.url === `${API}${path}`);
}

/** A refusal as the API sends it. */
export function refusal(status: number, code: string) {
  return [{ error: { code, message: 'Refused' } }, { status, statusText: 'Refused' }] as const;
}

/** The backend failing, as a read that does not reach it would. */
export const UNAVAILABLE = refusal(500, 'internal_error');

/** One page holding `items`, all there is. */
export function pageOf<T>(...items: T[]): Page<T> {
  return { items, total: items.length, limit: 50, offset: 0 };
}
