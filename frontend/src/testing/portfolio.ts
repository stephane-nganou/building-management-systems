import { Account } from '../app/core/accounts';
import { Announcement } from '../app/core/announcements';
import { Apartment } from '../app/core/apartments';
import { Assistant } from '../app/core/assistants';
import { Building } from '../app/core/buildings';
import { Expense } from '../app/core/expenses';
import { Invoice } from '../app/core/invoices';
import { DashboardSummary, ProfitLossReport } from '../app/core/reports';
import { Tenant } from '../app/core/tenants';

/** One building, one let apartment, its tenant, a repair and a rent invoice. */
export const LINDENHOF: Building = {
  id: 'b-1',
  name: 'Lindenhof',
  street: 'Lindenstrasse 12',
  city: 'Berlin',
  postalCode: '10969',
  country: 'DE',
  notes: null,
  currency: 'EUR',
  apartmentCount: 1,
};

export const FLAT_1A: Apartment = {
  id: 'a-1',
  buildingId: LINDENHOF.id,
  buildingName: LINDENHOF.name,
  label: 'Flat 1A',
  floor: 1,
  sizeSqm: 64.5,
  rooms: 3,
  bedrooms: 2,
  bathrooms: 1,
  kitchens: 1,
  toilets: 1,
  baseRent: 950,
  utilitiesAdvance: 180,
  status: 'OCCUPIED',
  currency: 'EUR',
};

export const MILA: Tenant = {
  id: 't-1',
  apartmentId: FLAT_1A.id,
  apartmentLabel: FLAT_1A.label,
  buildingId: LINDENHOF.id,
  buildingName: LINDENHOF.name,
  firstName: 'Mila',
  lastName: 'Kraus',
  email: 'mila@example.test',
  phone: null,
  leaseStart: '2026-01-01',
  leaseEnd: null,
  deposit: 2850,
  active: true,
  currency: 'EUR',
};

export const BOILER_REPAIR: Expense = {
  id: 'e-1',
  buildingId: LINDENHOF.id,
  buildingName: LINDENHOF.name,
  apartmentId: null,
  apartmentLabel: null,
  category: 'REPAIR',
  amount: 420.5,
  incurredOn: '2026-11-03',
  description: 'Boiler valve',
  vendor: 'Heizung Nord',
  currency: 'EUR',
};

export const DECEMBER_RENT: Invoice = {
  id: 'i-1',
  invoiceNumber: 'INV-2026-0042',
  tenantId: MILA.id,
  tenantName: 'Mila Kraus',
  apartmentId: FLAT_1A.id,
  apartmentLabel: FLAT_1A.label,
  buildingId: LINDENHOF.id,
  buildingName: LINDENHOF.name,
  type: 'RENT',
  status: 'DRAFT',
  periodStart: '2026-12-01',
  periodEnd: '2026-12-31',
  issueDate: '2026-12-01',
  dueDate: '2026-12-05',
  notes: null,
  total: 1130,
  currency: 'EUR',
  lines: [],
};

export const SAM: Assistant = {
  id: 's-1',
  assistantId: 'u-2',
  name: 'Sam Assist',
  email: 'sam@example.test',
  permissions: ['BUILDING_READ'],
  temporaryPassword: null,
};

export const OLIVIA: Account = {
  id: 'owner-1',
  email: 'olivia@example.test',
  name: 'Olivia Owner',
  createdAt: '2026-01-01T10:00:00Z',
  buildings: 1,
  assistants: 1,
  status: 'ACTIVE',
  endsOn: null,
  temporaryPassword: null,
};

export const MAINTENANCE_WINDOW: Announcement = {
  id: 'n-1',
  kind: 'INFO',
  messageEn: 'Maintenance on Sunday night',
  messageFr: null,
  messageDe: null,
  messageEs: null,
  startsAt: '2026-12-01T00:00:00Z',
  endsAt: '2027-01-01T00:00:00Z',
  updatedAt: '2026-11-30T00:00:00Z',
};

/** An owner who has not added a building yet. */
export const NOTHING_YET: DashboardSummary = {
  buildingCount: 0,
  apartmentCount: 0,
  occupiedApartments: 0,
  vacantApartments: 0,
  activeTenants: 0,
  totals: [],
};

export const YEAR_SO_FAR: ProfitLossReport = {
  from: '2026-01-01',
  to: '2026-12-07',
  totals: [{ currency: 'EUR', income: 11300, expenses: 420.5, netResult: 10879.5 }],
  buildings: [
    {
      buildingId: LINDENHOF.id,
      buildingName: LINDENHOF.name,
      currency: 'EUR',
      income: 11300,
      expenses: 420.5,
      netResult: 10879.5,
    },
  ],
  expensesByCategory: [{ category: 'REPAIR', currency: 'EUR', amount: 420.5 }],
};
