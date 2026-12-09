import { defineConfig, devices } from '@playwright/test';

/**
 * The suite drives the real stack: Postgres, Keycloak, the backend and the
 * built frontend, started by scripts/e2e. Nothing is stubbed, because the parts
 * worth testing here are exactly the ones a stub would fake: the Keycloak
 * redirect, the roles in the token and the permissions that decide what a
 * signed in user may see.
 */
export default defineConfig({
  testDir: './e2e',
  // The specs share one realm and one database, so they run one at a time.
  fullyParallel: false,
  workers: 1,
  forbidOnly: !!process.env.CI,
  retries: process.env.CI ? 1 : 0,
  timeout: 90_000,
  expect: { timeout: 15_000 },
  reporter: process.env.CI ? [['github'], ['html', { open: 'never' }]] : [['list']],
  use: {
    // The stack's other addresses are E2E_* settings too, in e2e/support.ts.
    baseURL: process.env.E2E_BASE_URL ?? 'http://localhost:4200',
    // A local production stack serves Caddy's own certificate, which nothing trusts.
    ignoreHTTPSErrors: process.env.E2E_IGNORE_HTTPS_ERRORS === 'true',
    // The app reads the browser's language on a first visit, so pinning it is
    // what keeps the specs asserting English wherever they run.
    locale: 'en-GB',
    trace: 'retain-on-failure',
    screenshot: 'only-on-failure',
  },
  // A spec says by its name what it runs on, as in HMS: `*.desktop.spec.ts` on a
  // desk, `*.mobile.spec.ts` on a phone. No tablet project: nobody runs a
  // building from a desk tablet.
  projects: [
    {
      name: 'desktop',
      testMatch: /\.desktop\.spec\.ts$/,
      use: { ...devices['Desktop Chrome'] },
    },
    {
      // A real phone descriptor, not just a narrow window: it carries `hasTouch`
      // and `isMobile`, as the 390 pixel walk does by hand.
      name: 'mobile',
      testMatch: /\.mobile\.spec\.ts$/,
      use: { ...devices['Pixel 5'] },
    },
  ],
});
