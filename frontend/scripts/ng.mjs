/**
 * The Angular CLI, told which API version this build should call.
 *
 * `angular.json` can only hold a literal, so an environment variable needs
 * something to carry it into the build. Everything is forwarded untouched
 * except that `API_VERSION`, when set, becomes the esbuild define
 * `src/app/core/api.ts` reads:
 *
 *     API_VERSION=v2 npm run build
 *
 * Node rather than a shell one-liner so it behaves the same on Windows.
 */

import { spawn } from 'node:child_process';
import { fileURLToPath } from 'node:url';

const ng = fileURLToPath(new URL('../node_modules/@angular/cli/bin/ng.js', import.meta.url));
const args = process.argv.slice(2);
const version = process.env.API_VERSION;

if (version) {
  // The value is a JavaScript expression, so the quotes are part of it.
  args.push('--define', `BMS_API_VERSION="${version}"`);
}

// No shell: the define's own quotes would otherwise be eaten before `ng` saw them.
spawn(process.execPath, [ng, ...args], { stdio: 'inherit' }).on('exit', (code) => {
  process.exit(code ?? 1);
});
