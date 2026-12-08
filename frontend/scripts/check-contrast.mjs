// Computes the contrast the tokens promise (BM-37, after HMS-22), in every
// theme: text on what it sits on is 4.5:1 or more, a focus ring or a field
// border 3:1 or more (WCAG AA). Read from the stylesheets, so a colour changed
// there is checked without being written here. Classic has two themes in
// one file: its light tokens, and the dark block that follows the system.
//
//   node scripts/check-contrast.mjs      (part of npm run lint:styles)

import { readFileSync, readdirSync } from 'node:fs';
import { join } from 'node:path';

const STYLES = join(import.meta.dirname, '..', 'src', 'styles');

const TEXT = 4.5;
const NON_TEXT = 3;

// [foreground, background, the least it must be]
const PAIRS = [
  ['ink', 'ground', TEXT],
  ['ink', 'surface', TEXT],
  ['ink-2', 'ground', TEXT],
  ['ink-2', 'surface', TEXT],
  ['ink-3', 'ground', TEXT],
  ['ink-3', 'surface', TEXT],
  ['primary-ink', 'primary', TEXT], // a button
  ['toast-ink', 'toast', TEXT],
  ['pos', 'surface', TEXT],
  ['neg', 'surface', TEXT],
  ['dusk-ink', 'night', TEXT], // the rail
  ['dusk-bright', 'night', TEXT],
  ['focus-edge', 'ground', NON_TEXT],
  ['focus-edge', 'surface', NON_TEXT],
  ['lamplight', 'night', NON_TEXT], // the focus ring on the rail
];

/** The custom properties a piece of a stylesheet declares, by name. */
function declared(source) {
  return Object.fromEntries(
    [...source.matchAll(/^\s*--([\w-]+):\s*([^;]+);/gm)].map((match) => [
      match[1],
      match[2].trim(),
    ]),
  );
}

function resolve(tokens, name) {
  const value = tokens[name];
  const alias = value?.match(/^var\(--([\w-]+)\)$/);
  return alias ? resolve(tokens, alias[1]) : value;
}

function luminance(colour) {
  // Anything else would compute to NaN, which is under no threshold.
  if (!/^#[0-9a-f]{6}$/i.test(colour)) {
    throw new Error(`Cannot compute the contrast of "${colour}": write it as #rrggbb`);
  }
  const [r, g, b] = [1, 3, 5]
    .map((at) => parseInt(colour.slice(at, at + 2), 16) / 255)
    .map((c) => (c <= 0.03928 ? c / 12.92 : ((c + 0.055) / 1.055) ** 2.4));
  return 0.2126 * r + 0.7152 * g + 0.0722 * b;
}

function contrast(a, b) {
  const [light, dark] = [luminance(a), luminance(b)].sort((x, y) => y - x);
  return (light + 0.05) / (dark + 0.05);
}

const [light, dark] = readFileSync(join(STYLES, '_tokens.scss'), 'utf8').split(
  '@media (prefers-color-scheme: dark)',
);
const classic = declared(light);
const themes = { classic, 'classic dark': { ...classic, ...declared(dark) } };
for (const file of readdirSync(STYLES)) {
  const name = file.match(/^_theme-([\w-]+)\.scss$/)?.[1];
  if (name) {
    themes[name] = { ...classic, ...declared(readFileSync(join(STYLES, file), 'utf8')) };
  }
}

const problems = [];
for (const [theme, tokens] of Object.entries(themes)) {
  for (const [foreground, background, least] of PAIRS) {
    const ratio = contrast(resolve(tokens, foreground), resolve(tokens, background));
    const line = `${theme}: --${foreground} on --${background} is ${ratio.toFixed(1)}:1`;
    if (ratio < least) {
      problems.push(`${line}, under ${least}:1`);
    } else if (process.argv.includes('--verbose')) {
      console.log(line);
    }
  }
}

if (problems.length > 0) {
  console.error(problems.join('\n'));
  process.exit(1);
}
console.log(`Contrast holds in ${Object.keys(themes).join(', ')}.`);
