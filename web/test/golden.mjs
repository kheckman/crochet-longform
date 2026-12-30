// Runs the compiled engine on the app's golden files. Usage: node golden.mjs ENGINE GOLDEN_DIR
import { readdirSync, readFileSync } from 'node:fs';
import { join, resolve } from 'node:path';
import { pathToFileURL } from 'node:url';

const engine = await import(pathToFileURL(resolve(process.argv[2])));
const dir = process.argv[3];
const read = name => readFileSync(join(dir, name), 'utf8').replaceAll('\r\n', '\n');
const flat = map => [...map].map(([k, v]) => `${k}\0${v}\0`).join('');

function describe(input) {
  const edits = new Map(), saved = new Map(), decisions = new Map();
  let terms = 'US', size = '-1', isolate = false, out = '';
  while (input.startsWith('#')) {
    const end = input.indexOf('\n');
    const [, name, first, rest] = input.slice(1, end).trim().match(/^(\S+)(?:\s+(\S+))?(?:\s+(.*))?$/);
    input = input.slice(end + 1);
    if (name === 'terms') terms = first;
    else if (name === 'size') size = first;
    else if (name === 'define') edits.set(first, rest);
    else if (name === 'saved') saved.set(first, rest);
    else if (name === 'decide') decisions.set(rest, first);
    else if (name === 'isolate') isolate = true;
    else throw new Error(`Unknown option ${name}`);
  }
  if (isolate) {
    const isolated = JSON.parse(engine.isolate(input));
    input = isolated.text;
    out += `== Removed ${isolated.removed} lines ==\n`;
  }
  const t = JSON.parse(engine.translate(input, terms, size, flat(edits), flat(saved), flat(decisions)));
  out += `== Terms: ${JSON.parse(engine.hint(input)).terms ?? 'ask'} ==\n`;
  if (t.sizes.length) out += `== Sizes: [${t.sizes.join(', ')}] ==\n`;
  for (const notice of t.notices) out += `! ${notice}\n`;
  out += '== Issues ==\n';
  for (const issue of t.issues) {
    out += `${issue.token} | ${issue.reason}\n`;
    for (const choice of issue.choices) out += `    ${choice.label}\n`;
  }
  out += '== Glossary ==\n';
  for (const entry of t.glossary) out += `${entry.key} = ${entry.text} [${entry.source}]\n`;
  out += '== Output ==\n';
  for (const line of t.lines) {
    let text = line.text;
    for (const [start, end] of [...line.marks].reverse()) {
      text = `${text.slice(0, start)}{${text.slice(start, end)}}${text.slice(end)}`;
    }
    out += `${line.type === 'HEADING' ? '## ' : ''}${text}\n`;
  }
  return out;
}

const names = readdirSync(dir).filter(name => name.endsWith('.in.txt')).sort();
let failed = names.length === 0 ? 1 : 0;
for (const name of names) {
  const actual = describe(read(name));
  if (actual !== read(name.replace('.in.txt', '.out.txt'))) {
    failed++;
    console.log(`FAIL ${name}\n${actual}`);
  }
}
console.log(`${names.length - failed} of ${names.length} patterns match the app`);
process.exit(failed ? 1 : 0);
