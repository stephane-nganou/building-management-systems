// Refuses a colour, space or size written outside the tokens (BM-37, after
// HMS-22): every one belongs in `src/styles/_tokens.scss` or a
// `_theme-<name>.scss`, read through `var(--...)` (or a `$breakpoint`,
// since a media query cannot read a custom property), so a theme can restate
// it. Scans everything under `src/app` (inline `styles`, `style`
// attributes and `[style.*]` bindings in templates) and the global partials
// in `src/styles` - all but the tokens and the themes, where the values live.
//
//   node scripts/check-styles.mjs        (npm run lint:styles)

import { readFileSync, readdirSync } from 'node:fs';
import { join, relative } from 'node:path';

const SRC = join(import.meta.dirname, '..', 'src');
const WHERE_VALUES_LIVE = /(_tokens|_breakpoints|_theme-[\w-]+)\.scss$/;

const LITERALS = [
  [/#[0-9a-f]{3,8}\b/gi, 'a hex colour'],
  [/\b(rgb|rgba|hsl|hsla|oklch|lab)\(/gi, 'a colour function'],
  [/\b\d*\.?\d+(px|rem|em|ch|pt|vh|vw|dvh|svh|lvh|vmin|vmax)\b/g, 'a size'],
];

/** The style text in one file, each piece with the offset it starts at: all
 * of a stylesheet, or the styling parts of a component or template. */
function styleText(path, source) {
  if (/\.(s?css)$/.test(path)) {
    return [{ text: source, at: 0 }];
  }
  return [
    ...source.matchAll(/styles:\s*\[?\s*[`'"]([^`'"]*)[`'"]/g),
    ...source.matchAll(/\sstyle="([^"]*)"/g),
    ...source.matchAll(/\[style[.\w-]*\]="([^"]*)"/g),
  ].map((match) => ({ text: match[1], at: match.index }));
}

/** Comments name sizes and colours in prose; only declarations count. */
function withoutComments(source) {
  return source.replace(/\/\*[\s\S]*?\*\//g, (comment) => comment.replace(/[^\n]/g, ' '));
}

function lineOf(source, offset) {
  return source.slice(0, offset).split('\n').length;
}

function* files(directory) {
  for (const entry of readdirSync(directory, { withFileTypes: true })) {
    const path = join(directory, entry.name);
    if (entry.isDirectory()) {
      yield* files(path);
    } else if (/\.(ts|html|s?css)$/.test(entry.name) && !entry.name.endsWith('.spec.ts')) {
      yield path;
    }
  }
}

const problems = [];
for (const path of [...files(join(SRC, 'app')), ...files(join(SRC, 'styles'))]) {
  if (WHERE_VALUES_LIVE.test(path)) {
    continue;
  }
  const source = withoutComments(readFileSync(path, 'utf8'));
  for (const { text, at } of styleText(path, source)) {
    for (const [pattern, what] of LITERALS) {
      for (const found of text.matchAll(pattern)) {
        const line = lineOf(source, at + found.index);
        problems.push(
          `${relative(SRC, path)}:${line}: ${what} "${found[0]}" - use a token from _tokens.scss`,
        );
      }
    }
  }
}

if (problems.length > 0) {
  console.error(problems.join('\n'));
  process.exit(1);
}
console.log('No colour, space or size outside the tokens.');
