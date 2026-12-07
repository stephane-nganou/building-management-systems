// Refuses an import from `features/` inside `core/` (BM-37): core is what
// every page builds on, so it never reaches into a page, and a page can move
// or go without core noticing.
//
//   node scripts/check-layers.mjs        (npm run lint:layers)

import { readFileSync, readdirSync } from 'node:fs';
import { join } from 'node:path';

const CORE = join(import.meta.dirname, '..', 'src', 'app', 'core');

const problems = readdirSync(CORE)
  .filter((file) => file.endsWith('.ts'))
  .filter((file) => /from '\.\.\/features\//.test(readFileSync(join(CORE, file), 'utf8')))
  .map((file) => `core/${file} imports from features/`);

if (problems.length > 0) {
  console.error(problems.join('\n'));
  process.exit(1);
}
console.log('core imports nothing from features.');
