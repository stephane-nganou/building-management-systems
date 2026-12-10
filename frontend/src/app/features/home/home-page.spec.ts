import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { beforeEach, describe, expect, it, vi } from 'vitest';

import { AuthService } from '../../core/auth';
import { HomePage } from './home-page';
import { ContactDetails } from './home-content';

const signIn = vi.fn();

const DETAILS: ContactDetails = {
  email: 'hello@ops.test',
  phone: '+33 (1) 23-45-67-89',
  address: "1 rue de l'Église, 75001 Paris",
};

function mount(): { fixture: ComponentFixture<HomePage>; http: HttpTestingController } {
  TestBed.configureTestingModule({
    providers: [
      provideHttpClient(),
      provideHttpClientTesting(),
      provideRouter([]),
      { provide: AuthService, useValue: { signIn } },
    ],
  });
  const fixture = TestBed.createComponent(HomePage);
  fixture.detectChanges();
  return { fixture, http: TestBed.inject(HttpTestingController) };
}

function render(): HTMLElement {
  return mount().fixture.nativeElement;
}

/** The page once `/contacts.json` answered with `body`, or failed with `status`. */
async function answered(body: ContactDetails | null, status = 200): Promise<HTMLElement> {
  const { fixture, http } = mount();
  http.expectOne('/contacts.json').flush(body, { status, statusText: 'Answer' });
  await fixture.whenStable();
  return fixture.nativeElement;
}

describe('HomePage', () => {
  beforeEach(() => {
    TestBed.resetTestingModule();
    signIn.mockClear();
    localStorage.setItem('bms.language', 'en');
  });

  it('opens with one headline', () => {
    const page = render();

    const headlines = page.querySelectorAll('h1');
    expect(headlines).toHaveLength(1);
    expect(headlines[0].textContent).toBe('Your buildings, rents and receipts in one ledger');
  });

  it('sends every free month button to sign up', () => {
    const page = render();

    const trials = [...page.querySelectorAll('a')].filter((link) =>
      link.textContent?.includes('Start your free month'),
    );
    expect(trials.length).toBeGreaterThan(0);
    for (const link of trials) {
      expect(link.getAttribute('href')).toBe('/register');
    }
  });

  it('signs in and comes back to the start', () => {
    const page = render();

    page.querySelector<HTMLButtonElement>('button.home-sign-in')!.click();

    expect(signIn).toHaveBeenCalledWith('/');
  });

  it('lists no contact while the details load', () => {
    const page = render();

    expect(page.querySelector('.home-contacts')).toBeNull();
    expect(page.querySelector('#contact [role=alert]')).toBeNull();
  });

  it('says so when the details cannot be loaded', async () => {
    const page = await answered(null, 404);

    expect(page.querySelector('.home-contacts')).toBeNull();
    expect(page.querySelector('#contact [role=alert]')!.textContent).toContain(
      'Our contact details could not be loaded.',
    );
  });

  it('lists the details nginx serves, the email and phone as links', async () => {
    const page = await answered(DETAILS);

    const rows = page.querySelectorAll('.home-contacts li');
    expect(rows).toHaveLength(3);
    expect(rows[0].querySelector('a')!.getAttribute('href')).toBe('mailto:hello@ops.test');
    expect(rows[0].textContent).toContain('hello@ops.test');
    expect(rows[1].querySelector('a')!.getAttribute('href')).toBe('tel:+33123456789');
    expect(rows[1].textContent).toContain('+33 (1) 23-45-67-89');
    expect(rows[2].querySelector('a')).toBeNull();
    expect(rows[2].textContent).toContain("1 rue de l'Église, 75001 Paris");
  });

  it('reads in French for a French visitor', () => {
    localStorage.setItem('bms.language', 'fr');
    const page = render();

    expect(page.querySelector('h1')!.textContent).toBe(
      'Vos immeubles, loyers et reçus dans un seul registre',
    );
  });

  it('reads in German for a German visitor', () => {
    localStorage.setItem('bms.language', 'de');
    const page = render();

    expect(page.querySelector('h1')!.textContent).toBe(
      'Ihre Gebäude, Mieten und Belege in einem Buch',
    );
  });
});
