import { DayCount, Metrics } from '../app/core/metrics';

const DAYS = ['2026-09-30', '2026-10-01', '2026-10-02'];

function series(...counts: number[]): DayCount[] {
  return DAYS.map((day, index) => ({ day, count: counts[index] }));
}

const NONE = series(0, 0, 0);

/** A few days of metrics, small enough to read. */
export const METRICS: Metrics = {
  days: 7,
  from: DAYS[0],
  to: DAYS[2],
  activity: {
    signIns: series(1, 0, 4),
    activeUsers: DAYS.map((day) => ({ day, owners: 2, assistants: 1 })),
    dau: { owners: 1, assistants: 1 },
    wau: { owners: 2, assistants: 1 },
    mau: { owners: 3, assistants: 2 },
  },
  customers: {
    trial: 2,
    active: 5,
    expired: 1,
    suspended: 0,
    newOwners: series(0, 1, 1),
    trialsStarted: 4,
    trialsConverted: 1,
  },
  features: {
    buildings: series(1, 0, 0),
    apartments: series(2, 2, 2),
    tenants: NONE,
    expenses: series(0, 0, 3),
    rentInvoices: NONE,
    coldWaterInvoices: NONE,
    pdfDownloads: NONE,
  },
  traffic: {
    requests: 200,
    clientErrors: 8,
    serverErrors: 2,
    perDay: DAYS.map((day) => ({ day, requests: 50, clientErrors: 2, serverErrors: 1 })),
    busiest: [],
    slowest: [],
  },
};
