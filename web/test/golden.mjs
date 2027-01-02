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
    const row = line.type === 'ROW';
    out += { HEADING: '## ', ROW: `${line.label}${line.otherSize ? " (not your size)" : ""}\n`, ITEM: '* ', TEXT: '' }[line.type];
    for (const step of line.steps) {
      let text = step.text;
      for (const [start, end] of [...step.marks].reverse()) {
        text = `${text.slice(0, start)}{${text.slice(start, end)}}${text.slice(end)}`;
      }
      out += `${row ? '  '.repeat(step.depth + 1) + (step.remark ? '' : step.number ? `${step.number}. ` : '- ') : ''}${text}${step.soFar ? ` [${step.soFar}]` : ''}\n`;
    }
    if (line.count) out += `  = ${line.count}\n`;
  }
  return out.replaceAll('\u00A0', ' ');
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
const page = JSON.parse(engine.page('<nav>Menu</nav><article><h2>Materials</h2><p>Yarn &amp; hook</p><ol><li>6 sc in MR (6)<li>inc around (12)</ol></article>'));
if (!page.hasPattern || page.text !== 'Materials\n\nYarn & hook\n\n1. 6 sc in MR (6)\n2. inc around (12)') {
  failed++;
  console.log('FAIL web page', page);
}
const pdf = JSON.parse(engine.pdf('My Hat\n1\fRnd 1: 6 sc in MR (6)\nRnd 2: inc around (12)\n2\f\f'));
if (!pdf.hasPattern || pdf.text !== 'Rnd 1: 6 sc in MR (6)\nRnd 2: inc around (12)' || !pdf.note.startsWith('Page 1 ')) {
  failed++;
  console.log('FAIL pdf', pdf);
}
engine.translate('Row 1: sc across\nRow 2: sc across', 'US', '-1', '', '', '');
if (JSON.parse(engine.progress('0', -1)).byRow !== 'Row 2 of 2') {
  failed++;
  console.log('FAIL progress');
}
engine.translate('Rnd 4: [inc, 2 sc] x 6 (24)', 'US', '-1', '', '', '');
const moved = JSON.parse(engine.place(0, '2', '1', 'next', 0));
if (moved.repeats[0]?.text !== '2 of 6 repeats done' || moved.next !== 'Next step' || moved.written !== 'Count repeat 3 of 6') {
  failed++;
  console.log('FAIL place');
}
const noted = JSON.parse(engine.notes('7\0Round 4\nloose\0'));
if (noted.notes[0] !== 'Round 4\nloose' || noted.left !== '') {
  failed++;
  console.log('FAIL notes', noted);
}
if (engine.speak(-1, 0, '1', '1', false, false, '') !== 'Repeat 2 of 6. Work 2 single crochet in the next stitch.') {
  failed++;
  console.log('FAIL speak', engine.speak(-1, 0, '1', '1', false, false, ''));
}
if (engine.link('Hat https://example.com/hat') !== 'https://example.com/hat' || engine.link('Row 1: sc') !== '') {
  failed++;
  console.log('FAIL link');
}
if (engine.title('Row 1: sc', 'My_Hat.pdf') !== 'My Hat') {
  failed++;
  console.log('FAIL title');
}
const doubts = JSON.parse(engine.doubts('R1. MR 6 (6)\nR2. INC IN EACH AROUND (12)\nR3. *SC, INC* REP \u00A7 TIMES (18)'));
if (doubts.length !== 1 || doubts[0].suggestion !== '6' || JSON.parse(engine.photo('1\t0\t0\t9\t9\t90\tFinishing')).text !== 'Finishing') {
  failed++;
  console.log('FAIL photo', doubts);
}
console.log(`${names.length - failed} of ${names.length} patterns match the app`);
process.exit(failed ? 1 : 0);
