// Runs integration_test/ on an Android emulator against the whole compose
// stack (BM-68). From flutter_mobile_app/, with an emulator booted:
//
//   node tool/e2e.mjs
//
// It starts the bms-e2e stack (stop the development one first: they share
// ports), sets the emulator up through scripts/phone.sh --setup (adb reverse),
// signs the demo users in on Keycloak's page with the phone's PKCE flow, and
// passes their token pairs to the tests, which start signed in: everything
// after is real. Keycloak's page in the phone's browser is not driven here;
// frontend/e2e/mobile-token.desktop.spec.ts and a walk by hand cover it.
// The stack is torn down after, unless E2E_KEEP_STACK=1.

import { execFileSync, execSync, spawnSync } from 'node:child_process';
import { createHash, randomBytes } from 'node:crypto';
import { mkdtempSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const PROJECT = 'bms-e2e';
const API_VERSION = process.env.API_VERSION ?? 'v1';
const API = `http://localhost:4200/api/${API_VERSION}`;
const OIDC = 'http://localhost:8081/realms/bms/protocol/openid-connect';
const CLIENT = 'bms-mobile';
const REDIRECT = 'app.bms.mobile:/oauth2redirect';
// A name of the run's own, so a kept stack (E2E_KEEP_STACK=1) runs again.
const BUILDING = `Haus am See ${Date.now()}`;

const app = join(dirname(fileURLToPath(import.meta.url)), '..');
const root = join(app, '..');
const windows = process.platform === 'win32';

// The compose file pins container names and the realm the ports, so another
// stack up would clash: say so, as scripts/e2e.sh does.
function refuseOtherStack() {
  const running = execFileSync('docker', ['ps', '--format', '{{.Names}}\t{{.Label "com.docker.compose.project"}}'], {
    encoding: 'utf8',
  });
  const others = running
    .split('\n')
    .map((line) => line.split('\t'))
    .filter(([name, project]) => name.startsWith('bms-') && project !== PROJECT)
    .map(([name]) => name);
  if (others.length > 0) {
    throw new Error(`Another stack is running (${others.join(' ')}); stop it first: scripts/stop-mac.sh`);
  }
}

const compose = (...args) => execFileSync('docker', ['compose', '-p', PROJECT, ...args], { cwd: root, stdio: 'inherit' });

/** scripts/phone.sh --setup (phone.ps1 on Windows): the checks and the reverses; its last line is the serial. */
function setUpPhone() {
  const [command, args] = windows
    ? ['powershell', ['-ExecutionPolicy', 'Bypass', '-File', 'scripts/phone.ps1', '--setup']]
    : ['scripts/phone.sh', ['--setup']];
  const setup = spawnSync(command, args, { cwd: root, encoding: 'utf8', stdio: ['ignore', 'pipe', 'inherit'] });
  process.stdout.write(setup.stdout);
  if (setup.status !== 0) {
    throw new Error('The phone could not be set up');
  }
  return setup.stdout.trim().split(/\r?\n/).at(-1);
}

/**
 * A token pair as the app gets one: the code flow with PKCE as bms-mobile,
 * Keycloak's sign-in form posted with the page's cookies, the code read off
 * the redirect to the app's scheme. The same flow as
 * frontend/e2e/mobile-token.desktop.spec.ts: a change to one is made in both.
 */
async function signIn(username, password) {
  const verifier = randomBytes(32).toString('base64url');
  const query = new URLSearchParams({
    client_id: CLIENT,
    response_type: 'code',
    redirect_uri: REDIRECT,
    scope: 'openid offline_access',
    code_challenge_method: 'S256',
    code_challenge: createHash('sha256').update(verifier).digest('base64url'),
    prompt: 'login',
  });
  const page = await fetch(`${OIDC}/auth?${query}`);
  const cookie = page.headers
    .getSetCookie()
    .map((set) => set.split(';')[0])
    .join('; ');
  const action = (await page.text()).match(/id="kc-form-login"[^>]*action="([^"]+)"/)[1].replaceAll('&amp;', '&');
  const posted = await fetch(action, {
    method: 'POST',
    headers: { cookie },
    body: new URLSearchParams({ username, password }),
    redirect: 'manual',
  });
  if (posted.status !== 302) {
    throw new Error(`Keycloak did not sign ${username} in: ${posted.status}`);
  }
  const code = new URL(posted.headers.get('location')).searchParams.get('code');
  const tokens = await fetch(`${OIDC}/token`, {
    method: 'POST',
    body: new URLSearchParams({
      grant_type: 'authorization_code',
      client_id: CLIENT,
      redirect_uri: REDIRECT,
      code,
      code_verifier: verifier,
    }),
  });
  return tokens.json();
}

/** What `path` answers the owner's POST of `body`, which must be a 201. */
async function create(accessToken, path, body) {
  const created = await fetch(`${API}${path}`, {
    method: 'POST',
    headers: { Authorization: `Bearer ${accessToken}`, 'Content-Type': 'application/json' },
    body: JSON.stringify(body),
  });
  if (created.status !== 201) {
    throw new Error(`POST ${path} was refused: ${created.status} ${await created.text()}`);
  }
  return created.json();
}

/** The owner's building the test expects on screen, the stack seeding none,
 * with an apartment and its tenant (BM-60). */
async function createBuilding(accessToken) {
  const building = await create(accessToken, '/buildings', { name: BUILDING, city: 'Konstanz', currency: 'EUR' });
  const apartment = await create(accessToken, `/buildings/${building.id}/apartments`, {
    label: '1A',
    rooms: 3,
    bedrooms: 2,
    bathrooms: 1,
    kitchens: 1,
    toilets: 1,
    baseRent: 850,
    utilitiesAdvance: 120,
    status: 'VACANT',
  });
  await create(accessToken, `/apartments/${apartment.id}/tenants`, {
    firstName: 'Zoë',
    lastName: 'Meier',
    leaseStart: '2026-01-01',
    active: true,
  });
}

// Ctrl-C stops flutter, not this script, so the stack is still torn down;
// flutter then exits 0, so the run is marked failed here.
process.on('SIGINT', () => (process.exitCode = 130));

// The defines travel in a file: six tokens overrun Windows' command line, and
// a failed command would print them.
const defines = join(mkdtempSync(join(tmpdir(), 'bms-e2e-')), 'defines.json');
try {
  refuseOtherStack();
  compose('up', '-d', '--build', '--wait');
  const serial = setUpPhone();

  const owner = await signIn('owner', 'owner-demo-pass');
  const assistant = await signIn('assistant', 'assistant-demo-pass');
  const admin = await signIn('admin', 'admin-demo-pass');
  await createBuilding(owner.access_token);

  writeFileSync(
    defines,
    JSON.stringify({
      API_VERSION,
      E2E_BUILDING: BUILDING,
      E2E_OWNER_ACCESS: owner.access_token,
      E2E_OWNER_REFRESH: owner.refresh_token,
      E2E_ASSISTANT_ACCESS: assistant.access_token,
      E2E_ASSISTANT_REFRESH: assistant.refresh_token,
      E2E_ADMIN_ACCESS: admin.access_token,
      E2E_ADMIN_REFRESH: admin.refresh_token,
    }),
  );
  // flutter is a .bat shim on Windows, which only a shell runs.
  execSync(`flutter test integration_test -d ${serial} --dart-define-from-file="${defines}"`, {
    cwd: app,
    stdio: 'inherit',
  });
} finally {
  rmSync(dirname(defines), { recursive: true, force: true });
  if (process.env.E2E_KEEP_STACK === '1') {
    console.log(`Leaving the ${PROJECT} stack up, because E2E_KEEP_STACK=1.`);
  } else {
    compose('down', '-v');
  }
}
