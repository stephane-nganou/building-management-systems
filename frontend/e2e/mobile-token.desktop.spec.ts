import { createHash, randomBytes } from 'node:crypto';

import { Page, expect, test } from '@playwright/test';

import { API, DEMO_OWNER, KEYCLOAK_CLIENT_SECRET, KEYCLOAK_URL, submitSignIn } from './support';

/**
 * The phone app's sign in (BM-40), as the app does it: the authorization code
 * flow with PKCE on Keycloak's own page, as the public client bms-mobile, then
 * the API with the bearer token it got. The browser stands in for the phone's
 * system browser; the redirect to the app's scheme is read off Keycloak's answer.
 */
const OIDC = `${KEYCLOAK_URL}realms/bms/protocol/openid-connect`;
const REDIRECT = 'app.bms.mobile:/oauth2redirect';

function base64url(bytes: Buffer): string {
  return bytes.toString('base64url');
}

/** Signs in on Keycloak's page and returns the code its redirect carries. */
async function authorizationCode(page: Page, challenge: string): Promise<string> {
  const query = new URLSearchParams({
    client_id: 'bms-mobile',
    response_type: 'code',
    redirect_uri: REDIRECT,
    scope: 'openid offline_access',
    code_challenge_method: 'S256',
    code_challenge: challenge,
    prompt: 'login',
  });
  await page.goto(`${OIDC}/auth?${query}`);
  const redirect = page.waitForResponse((response) =>
    (response.headers()['location'] ?? '').startsWith('app.bms.mobile:'),
  );
  await submitSignIn(page, DEMO_OWNER.username, DEMO_OWNER.password);
  const location = (await redirect).headers()['location'];
  return new URL(location).searchParams.get('code')!;
}

test('a phone signs in with PKCE, and its token is accepted by the API', async ({ page }) => {
  const verifier = base64url(randomBytes(32));
  const challenge = base64url(createHash('sha256').update(verifier).digest());
  const code = await authorizationCode(page, challenge);

  const tokens = await (
    await page.request.post(`${OIDC}/token`, {
      form: {
        grant_type: 'authorization_code',
        client_id: 'bms-mobile',
        redirect_uri: REDIRECT,
        code,
        code_verifier: verifier,
      },
    })
  ).json();
  expect(tokens.refresh_token).toBeTruthy();

  const me = await page.request.get(`${API}/me`, {
    headers: { Authorization: `Bearer ${tokens.access_token}` },
  });
  expect(me.status()).toBe(200);

  const refreshed = await page.request.post(`${OIDC}/token`, {
    form: {
      grant_type: 'refresh_token',
      client_id: 'bms-mobile',
      refresh_token: tokens.refresh_token,
    },
  });
  expect(refreshed.status()).toBe(200);
});

test('a token issued to another client is refused: it does not name the API', async ({ page }) => {
  // bms-password-check is the one client that hands out a token for a password;
  // its tokens carry no audience, so they are no credential for the API.
  const tokens = await (
    await page.request.post(`${OIDC}/token`, {
      form: {
        grant_type: 'password',
        client_id: 'bms-password-check',
        client_secret: KEYCLOAK_CLIENT_SECRET,
        username: DEMO_OWNER.username,
        password: DEMO_OWNER.password,
      },
    })
  ).json();

  const me = await page.request.get(`${API}/me`, {
    headers: { Authorization: `Bearer ${tokens.access_token}` },
  });
  expect(me.status()).toBe(401);
  expect((await me.json()).error.code).toBe('not_signed_in');
});
