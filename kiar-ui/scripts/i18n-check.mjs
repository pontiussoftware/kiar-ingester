// Checks that the translation files have the same keys (doc/architecture.md §8.8).
//
//   npm run i18n:check
//
// Compares the flattened keys ("common.label.name") of every file in src/assets/i18n with those of en.json, and
// reports keys one file has and the other lacks, keys whose value is a text in one file and a group in the other, and
// empty texts. Exits with 1 if it finds any of these, so that it can gate a build.
import { readdirSync, readFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const folder = join(dirname(fileURLToPath(import.meta.url)), '..', 'src', 'assets', 'i18n');
const reference = 'en.json';

/** Reads a translation file and returns its texts by flattened key. */
function read(file) {
  const texts = new Map();
  const groups = new Set();
  const walk = (node, prefix) => {
    for (const [key, value] of Object.entries(node)) {
      const path = prefix ? `${prefix}.${key}` : key;
      if (value !== null && typeof value === 'object' && !Array.isArray(value)) {
        groups.add(path);
        walk(value, path);
      } else {
        texts.set(path, value);
      }
    }
  };
  walk(JSON.parse(readFileSync(join(folder, file), 'utf8')), '');
  return { texts, groups };
}

const files = readdirSync(folder).filter((f) => f.endsWith('.json')).sort();
if (!files.includes(reference)) {
  console.error(`i18n: ${reference} is missing in ${folder}`);
  process.exit(1);
}

const expected = read(reference);
const problems = [];

for (const file of files) {
  const actual = file === reference ? expected : read(file);
  for (const [key, value] of actual.texts) {
    if (typeof value !== 'string' || value.trim() === '') problems.push(`${file}: ${key} is empty or not a text`);
  }
  if (file === reference) continue;
  for (const key of expected.texts.keys()) {
    if (actual.groups.has(key)) problems.push(`${file}: ${key} is a group, but a text in ${reference}`);
    else if (!actual.texts.has(key)) problems.push(`${file}: ${key} is missing`);
  }
  for (const key of actual.texts.keys()) {
    if (expected.groups.has(key)) problems.push(`${file}: ${key} is a text, but a group in ${reference}`);
    else if (!expected.texts.has(key)) problems.push(`${file}: ${key} is not in ${reference}`);
  }
}

if (problems.length > 0) {
  problems.forEach((p) => console.error(`i18n: ${p}`));
  console.error(`i18n: ${problems.length} problem(s) in ${files.join(', ')}`);
  process.exit(1);
}
console.log(`i18n: ${files.join(', ')} have the same ${expected.texts.size} keys`);
