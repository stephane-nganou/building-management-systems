import { Routes } from '@angular/router';

import {
  adminGuard,
  authGuard,
  ownerGuard,
  passwordChangeGuard,
  permissionGuard,
  suspendedGuard,
  visitorGuard,
} from './core/guards';

/**
 * Every screen is gated with canMatch, so a route the caller may not use is
 * never matched and its chunk is never downloaded. Anything unmatched falls
 * through to the empty path: a visitor sees the landing page, and anybody
 * signed in lands on the first page they may see.
 */
export const routes: Routes = [
  {
    path: 'register',
    loadComponent: () => import('./features/register/register-page').then((m) => m.RegisterPage),
  },
  {
    path: 'password',
    canMatch: [passwordChangeGuard],
    loadComponent: () => import('./features/password/password-page').then((m) => m.PasswordPage),
  },
  {
    path: 'suspended',
    canMatch: [suspendedGuard],
    loadComponent: () => import('./features/suspended/suspended-page').then((m) => m.SuspendedPage),
  },
  {
    path: 'dashboard',
    canMatch: [authGuard, permissionGuard('REPORT_READ')],
    loadComponent: () => import('./features/dashboard/dashboard-page').then((m) => m.DashboardPage),
  },
  {
    path: 'buildings',
    canMatch: [authGuard, permissionGuard('BUILDING_READ')],
    loadComponent: () => import('./features/buildings/buildings-page').then((m) => m.BuildingsPage),
  },
  {
    path: 'apartments',
    canMatch: [authGuard, permissionGuard('APARTMENT_READ')],
    loadComponent: () => import('./features/apartments/apartments-page').then((m) => m.ApartmentsPage),
  },
  {
    path: 'tenants',
    canMatch: [authGuard, permissionGuard('TENANT_READ')],
    loadComponent: () => import('./features/tenants/tenants-page').then((m) => m.TenantsPage),
  },
  {
    path: 'expenses',
    canMatch: [authGuard, permissionGuard('EXPENSE_READ')],
    loadComponent: () => import('./features/expenses/expenses-page').then((m) => m.ExpensesPage),
  },
  {
    path: 'invoices',
    canMatch: [authGuard, permissionGuard('INVOICE_READ')],
    loadComponent: () => import('./features/invoices/invoices-page').then((m) => m.InvoicesPage),
  },
  {
    path: 'reports',
    canMatch: [authGuard, permissionGuard('REPORT_READ')],
    loadComponent: () => import('./features/reports/reports-page').then((m) => m.ReportsPage),
  },
  {
    path: 'assistants',
    canMatch: [authGuard, ownerGuard],
    loadComponent: () => import('./features/assistants/assistants-page').then((m) => m.AssistantsPage),
  },
  {
    path: 'accounts',
    canMatch: [authGuard, adminGuard],
    loadComponent: () => import('./features/accounts/accounts-page').then((m) => m.AccountsPage),
  },
  {
    path: 'metrics',
    canMatch: [authGuard, adminGuard],
    loadComponent: () => import('./features/metrics/metrics-page').then((m) => m.MetricsPage),
  },
  {
    path: 'announcements',
    canMatch: [authGuard, adminGuard],
    loadComponent: () => import('./features/announcements/announcements-page').then((m) => m.AnnouncementsPage),
  },
  {
    path: 'no-access',
    canMatch: [authGuard],
    loadComponent: () => import('./features/no-access/no-access-page').then((m) => m.NoAccessPage),
  },
  {
    path: '',
    pathMatch: 'full',
    canMatch: [visitorGuard],
    loadComponent: () => import('./features/home/home-page').then((m) => m.HomePage),
  },
  {
    path: '',
    pathMatch: 'full',
    canMatch: [authGuard],
    loadComponent: () => import('./features/landing/landing-page').then((m) => m.LandingPage),
  },
  { path: '**', redirectTo: '' },
];
