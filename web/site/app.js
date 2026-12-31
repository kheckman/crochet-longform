import { doubts, isolate, hint, known, link, page as readPage, pdf as readPdf, photo, progress, repeats, translate } from './engine.js?v=__BUILD__';

const view = document.getElementById('view');
const dialog = document.getElementById('dialog');
const HELPER = 'https://crochet-fetch.vercel.app/api/page';
const STEPS = ['text', 'terms', 'check', 'words'];
const SOURCES = {
  PATTERN_EDIT: 'You changed this for this pattern', PATTERN_GUIDE: "From the pattern's own guide",
  SAVED: 'From your saved abbreviations', BUILT_IN: 'Built in',
};

// ---- Storage: everything stays in this browser ----------------------------------

function load(name) {
  try { return JSON.parse(localStorage.getItem(name)); } catch { return null; }
}
function store(name, value) {
  try { localStorage.setItem(name, JSON.stringify(value)); } catch { /* Private browsing: this visit still works. */ }
}
let session = load('session');
let saved = load('saved') ?? { US: {}, UK: {} };
let awake = null;

const save = () => store('session', session);

/** Starts a pattern. For a PDF, `full` is every page and `note` says what was left out. */
function begin(text, full = text, note = '') {
  const found = JSON.parse(isolate(text));
  session = {
    original: full, picked: text, note, source: found.text, removed: found.removed, terms: null, size: -1,
    edits: {}, decisions: {}, done: [], doneFor: '', generated: false,
  };
  save();
}

function run() {
  const terms = session.terms ?? 'US';
  const flat = map => Object.entries(map).map(([key, value]) => `${key}\0${value}\0`).join('');
  return JSON.parse(translate(session.source, terms, String(session.size),
    flat(session.edits), flat(saved[terms]), flat(session.decisions)));
}

// ---- Building the page ----------------------------------------------------------

function el(tag, options = {}, ...children) {
  const node = document.createElement(tag);
  for (const [name, value] of Object.entries(options)) {
    if (name === 'on') node.addEventListener('click', value);
    else if (name in node && name !== 'list') node[name] = value;
    else node.setAttribute(name, value);
  }
  node.append(...children.filter(child => child !== null && child !== undefined));
  return node;
}
const button = (text, on, className = '') => el('button', { type: 'button', className, on }, text);
const soft = text => el('p', { className: 'soft' }, text);
const count = (n, one, many) => `${n} ${n === 1 ? one : many}`;

function problem(text) {
  view.querySelector('.problem')?.remove();
  const box = el('p', { className: 'problem', role: 'alert' }, text);
  view.querySelector('.buttons:last-of-type').before(box);
  box.scrollIntoView({ block: 'nearest' });
}

function row(heading, detail, small, on) {
  return el('button', { type: 'button', className: 'row', on }, el('strong', {}, heading),
    detail ? el('span', {}, detail) : null, small ? el('small', {}, small) : null);
}

function go(name) {
  if (location.hash === `#${name}`) render();
  else location.hash = name;
}

function render() {
  const name = location.hash.slice(1) || 'start';
  dialog.close();
  const pages = { start, photos, text, terms, check, words, result, reading, extension };
  // Without a pattern, every other page would be empty.
  const page = name === 'extension' || name === 'photos' || session && pages[name] ? name : 'start';
  document.body.classList.toggle('reading', page === 'reading');
  keepAwake(page === 'reading');
  view.replaceChildren();
  pages[page]();
  window.scrollTo(0, 0);
  if (page === 'reading') returnToPlace();
  view.focus({ preventScroll: true });
}

/** Redraws after an answer without losing the reader's place on the page. */
function refresh() {
  save();
  const top = window.scrollY;
  view.replaceChildren();
  ({ check, words })[location.hash.slice(1)]();
  window.scrollTo(0, top);
}

function navigation(step, next, label = 'Next') {
  return el('div', { className: 'buttons' },
    button('Back', () => go(step === 0 ? 'start' : STEPS[step - 1])), button(label, next, 'main'));
}

// ---- Start ----------------------------------------------------------------------

function start() {
  const box = el('textarea', { id: 'paste', placeholder: 'Rnd 1: 6 sc in MR (6)\nRnd 2: inc around (12)', spellcheck: false });
  const use = () => {
    const text = box.value;
    if (!text.trim()) {
      problem('Paste some pattern text first.');
      return;
    }
    const address = link(text);
    if (address) {
      openLink(address, submit);
      return;
    }
    begin(text);
    go('text');
  };
  const submit = button('Use this', use, 'main');
  const images = el('input', { type: 'file', accept: 'image/*', multiple: true, hidden: true });
  images.addEventListener('change', () => {
    const chosen = [...images.files];
    images.value = '';
    if (chosen.length) openPhotos(chosen.map(photo => async () => photo));
  });
  const file = el('input', { type: 'file', accept: 'application/pdf,.pdf', hidden: true });
  file.addEventListener('change', () => {
    if (file.files.length) openPdf(file.files[0], submit);
    file.value = '';
  });
  view.append(
    el('h1', {}, 'Crochet shorthand, written out'),
    el('p', {}, 'Paste a pattern, paste a link to one, or choose a PDF or photos to get each row in full sentences. You check anything unclear before it is written out.'),
    el('label', { htmlFor: 'paste' }, 'Pattern text or link'), box,
    file, images, el('div', { className: 'buttons' }, submit, button('Choose a PDF', () => file.click()),
      button('Choose photos', () => images.click()),
      session ? button('Continue last pattern', () => go(session.generated ? 'result' : 'text')) : null));
}

// ---- Links ----------------------------------------------------------------------

const BLOCKED = 'Open the page yourself, then use the browser extension or copy the pattern and paste it here.';
const LINK_PROBLEMS = {
  refused: `That site doesn't let the helper in. ${BLOCKED}`,
  pdf: 'That link is a PDF. Download it, then use Choose a PDF.',
  type: "That link isn't a web page.",
  address: "That link doesn't look right. Check it and try again.",
  size: `That page is too large for the helper. ${BLOCKED}`,
};

/** Starts the review with the pattern from a page. Returns false if there is none. */
function usePage(html) {
  const found = JSON.parse(readPage(html));
  if (!found.hasPattern) return false;
  begin(found.text);
  go('text');
  return true;
}

async function openLink(address, submit) {
  submit.disabled = true;
  submit.textContent = 'Reading the page…';
  let message = `The page couldn't be reached. ${BLOCKED}`;
  try {
    const reply = await fetch(HELPER, {
      method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ url: address }),
    });
    const body = await reply.json();
    // The visitor may have moved on while the page was loading.
    if (!submit.isConnected) return;
    if (reply.ok) {
      if (usePage(body.html)) return;
      message = `No crochet rows were found on that page. If you can see the pattern there: ${BLOCKED}`;
    } else {
      message = LINK_PROBLEMS[body.problem] ?? message;
    }
  } catch { /* Offline, or the helper is down. */ }
  if (!submit.isConnected) return;
  submit.disabled = false;
  submit.textContent = 'Use this';
  problem(message);
}

// ---- Photos: read in this browser, never uploaded --------------------------------

let waiting = null;

function openPhotos(list, scanned = false) {
  waiting = { list, scanned };
  go('photos');
}

async function photos() {
  if (!waiting) { go('start'); return; }
  const { list, scanned } = waiting;
  waiting = null;
  const root = el('div', {});
  view.append(root);
  const { readPhotos } = await import('./photo.js?v=__BUILD__');
  await readPhotos({
    root, photos: list, scanned,
    api: { read: words => JSON.parse(photo(words)), check: text => JSON.parse(doubts(text)) },
    done: text => { begin(text); go('text'); },
    cancel: () => go('start'),
  });
}

/** Draws the pages of a scanned PDF, one at a time as they are needed. */
async function pagePictures(file) {
  const pdfjs = await import('./pdfjs/pdf.min.mjs');
  pdfjs.GlobalWorkerOptions.workerSrc = new URL('./pdfjs/pdf.worker.min.mjs', import.meta.url).href;
  const document_ = await pdfjs.getDocument({ data: await file.arrayBuffer(), isEvalSupported: false }).promise;
  return Array.from({ length: Math.min(60, document_.numPages) }, (_, i) => async () => {
    const page = await document_.getPage(i + 1);
    const size = page.getViewport({ scale: 1 });
    const viewport = page.getViewport({ scale: 2200 / Math.max(size.width, size.height) });
    const canvas = el('canvas', { width: Math.round(viewport.width), height: Math.round(viewport.height) });
    await page.render({ canvas, viewport }).promise;
    page.cleanup();
    return new Promise(resolve => canvas.toBlob(resolve, 'image/png'));
  });
}

// ---- PDFs: read in this browser, never uploaded ----------------------------------

/** One string per page, with a blank line wherever the page leaves a gap. */
async function pageTexts(file) {
  const pdfjs = await import('./pdfjs/pdf.min.mjs');
  pdfjs.GlobalWorkerOptions.workerSrc = new URL('./pdfjs/pdf.worker.min.mjs', import.meta.url).href;
  const task = pdfjs.getDocument({ data: await file.arrayBuffer(), isEvalSupported: false });
  try {
    const document = await task.promise;
    const pages = [];
    for (let n = 1; n <= Math.min(400, document.numPages); n++) {
      const page = await document.getPage(n);
      const { items } = await page.getTextContent();
      let text = '';
      let last = null;
      for (const item of items) {
        if (item.str === undefined) continue;
        const y = item.transform[5];
        if (item.str.trim()) {
          if (last && last.y - y > last.height * 1.9 && text.endsWith('\n')) text += '\n';
          last = { y, height: item.height || last?.height || 10 };
        }
        text += item.str + (item.hasEOL ? '\n' : '');
      }
      pages.push(text);
      page.cleanup();
    }
    return pages;
  } finally {
    await task.destroy();
  }
}

async function openPdf(file, submit) {
  submit.disabled = true;
  submit.textContent = 'Reading the PDF…';
  let message;
  try {
    const pages = await pageTexts(file);
    if (!submit.isConnected) return;
    const found = JSON.parse(readPdf(pages.map(page => `${page.replaceAll('\f', ' ')}\f`).join('')));
    if (found.hasPattern) {
      begin(found.text, found.full, found.note);
      go('text');
      return;
    }
    // Scanned pages hold no text, or only a stray line or two.
    if (found.full.trim().length < 200) {
      openPhotos(await pagePictures(file), true);
      return;
    }
    message = "There are no crochet rows in this PDF's text. The steps may be in pictures or charts.";
  } catch (error) {
    message = error?.name === 'PasswordException' ? 'This PDF needs a password, so it can\'t be read here.'
      : "This PDF couldn't be read. It may be damaged.";
  }
  if (!submit.isConnected) return;
  submit.disabled = false;
  submit.textContent = 'Use this';
  problem(message);
}

/** The browser extension hands over a page by posting a message from inside this one. */
window.addEventListener('message', event => {
  if (event.source !== window || event.origin !== location.origin || event.data?.type !== 'crochet-longform-page') return;
  const { text, html } = event.data;
  if (typeof text === 'string' && text.trim()) {
    begin(text);
    go('text');
  } else if (typeof html === 'string' && !usePage(html)) {
    go('start');
    // Moving to the start page can redraw it, which would remove the message.
    setTimeout(() => problem('No crochet rows were found on that page. Try selecting the pattern text first, then click the extension again.'), 100);
  }
});

function extension() {
  view.append(el('h1', {}, 'Browser extension'),
    el('p', {}, 'On a pattern page, click the extension to open the pattern here. It reads the page you can see, so it also works on sites that need a sign-in or block links.'),
    el('p', {}, 'To send only part of a page, select the text first.'),
    el('h2', {}, 'Install it in Chrome or Edge on a computer'),
    el('ol', {},
      el('li', {}, el('a', { href: 'crochet-longform-extension.zip', download: '' }, 'Download the extension'), ' and unzip it into a folder you will keep.'),
      el('li', {}, 'Open ', el('code', {}, 'chrome://extensions'), ' (or ', el('code', {}, 'edge://extensions'), ').'),
      el('li', {}, 'Turn on Developer mode.'),
      el('li', {}, 'Click Load unpacked and choose the unzipped folder.'),
      el('li', {}, 'Click the puzzle-piece icon and pin Crochet Longform.')),
    soft('It reads a page only when you click it, and sends it only to this site in your own browser. Chrome on phones has no extensions. Use the Android app there.'),
    el('div', { className: 'buttons' }, button('Back', () => go('start'))));
}

// ---- 1: Pattern text ------------------------------------------------------------

function text() {
  const box = el('textarea', { id: 'source', value: session.source, spellcheck: false });
  box.rows = Math.min(30, session.source.split('\n').length + 2);
  box.addEventListener('input', () => { session.source = box.value; save(); });
  let extra = null;
  const shortened = session.source !== session.original;
  if (session.removed > 0 || (shortened && session.note)) {
    extra = el('div', {},
      session.removed > 0 && el('p', {}, count(session.removed, "line that didn't look like part of the pattern was left out.",
        "lines that didn't look like part of the pattern were left out.")) || null,
      button('Show all the text', () => { session.source = session.original; session.removed = 0; save(); render(); }));
  } else if (session.source === session.original) {
    extra = button('Find the pattern again', () => {
      const found = JSON.parse(isolate(session.picked ?? session.original));
      session.source = found.text;
      session.removed = found.removed;
      save();
      render();
    });
  }
  view.append(el('h1', {}, '1 of 4: Pattern text'),
    el('label', { htmlFor: 'source' }, 'Check that this is the whole pattern and nothing else. You can edit it here.'),
    box, ...(session.note ? [el('p', {}, session.note)] : []), ...(extra ? [extra] : []),
    navigation(0, () => session.source.trim() ? go('terms') : problem('There is no pattern text.')));
}

// ---- 2: Terms and size ----------------------------------------------------------

function options(name, legend, items) {
  const set = el('fieldset', { style: 'border:0;padding:0;margin:1rem 0' }, el('legend', {}, legend));
  for (const [label, help, checked, choose] of items) {
    const input = el('input', { type: 'radio', name, checked });
    input.addEventListener('change', () => { choose(); save(); });
    set.append(el('label', { className: 'option' }, input, el('span', {}, label, help ? el('small', {}, help) : null)));
  }
  return set;
}

function terms() {
  const clue = JSON.parse(hint(session.source));
  if (session.terms === null && clue.terms) session.terms = clue.terms;
  save();
  view.append(el('h1', {}, '2 of 4: US or UK terms'), el('p', {}, clue.reason));
  if (!clue.terms) view.append(soft("If you're not sure, most patterns online use US terms."));
  view.append(options('terms', 'Which terms does the pattern use?', [
    ['US terms', 'Has single crochet (sc) and half double crochet (hdc)', session.terms === 'US', () => { session.terms = 'US'; }],
    ['UK terms', 'Has half treble (htr). A UK double crochet is a US single crochet.', session.terms === 'UK', () => { session.terms = 'UK'; }],
  ]));
  const sizes = run().sizes;
  if (session.size >= sizes.length) session.size = -1;
  if (sizes.length) {
    view.append(options('size', 'Which size are you making?', [
      ['Keep all sizes', null, session.size < 0, () => { session.size = -1; }],
      ...sizes.map((size, i) => [size, null, session.size === i, () => { session.size = i; }]),
    ]));
  }
  view.append(navigation(1, () => session.terms ? go('check') : problem('Choose US or UK terms first.')));
}

// ---- 3: Things to check ---------------------------------------------------------

function check() {
  const result = run();
  const left = result.issues.length;
  view.append(el('h1', {}, '3 of 4: Things to check'), ...result.notices.map(notice => el('p', {}, notice)),
    el('p', {}, left ? count(left, 'thing needs your answer. Select it to choose.', 'things need your answer. Select each one to choose.')
      : 'Nothing is left to check.'),
    ...result.issues.map(issue => row(issue.token, issue.reason, `In: ${issue.line}`, () => ask(issue))));

  const answers = Object.entries(session.decisions), edits = Object.entries(session.edits);
  if (answers.length || edits.length) {
    view.append(el('h2', {}, 'Your answers'), soft('Select an answer to change it.'));
    for (const [key, value] of answers) {
      const token = key.replace(/^(group|each):/, '').replace(/^structure:(.*?):.*$/s, '$1');
      const meaning = { verbatim: 'keep as written', ignore: 'leave out' }[value] ?? 'answered';
      view.append(row(`${token}: ${meaning}`, null, null, () => { delete session.decisions[key]; refresh(); }));
    }
    for (const [key, value] of edits) {
      view.append(row(`${key}: ${value.replace(/^=/, 'same as ')}`, null, null, () => { delete session.edits[key]; refresh(); }));
    }
  }
  view.append(navigation(2, () => run().issues.length ? problem('Answer the items on this page first.') : go('words')));
}

function popup(title, ...children) {
  dialog.replaceChildren(el('h2', {}, title), ...children);
  dialog.showModal();
}

function ask(issue) {
  const pick = (label, action) => button(label, () => { dialog.close(); action(); });
  popup(issue.token, el('div', { className: 'choices' },
    ...(issue.definable ? [
      pick('Type what it means…', () => define(issue.key, issue.token, '', false)),
      pick('Same as another abbreviation…', () => pickKnown(issue)),
    ] : []),
    ...issue.choices.map(choice => pick(choice.label, () => {
      if (choice.definition !== null) session.edits[issue.key] = choice.definition;
      else session.decisions[issue.key] = choice.decision;
      refresh();
    }))), button('Cancel', () => dialog.close()));
}

function pickKnown(issue) {
  popup('Same as another abbreviation', el('div', { className: 'choices' },
    ...Object.entries(JSON.parse(known(session.terms ?? 'US'))).map(([key, meaning]) =>
      button(`${key}: ${meaning}`, () => { session.edits[issue.key] = `=${key}`; dialog.close(); refresh(); }))),
  button('Cancel', () => dialog.close()));
}

// ---- 4: Abbreviations -----------------------------------------------------------

function words() {
  const { glossary } = run();
  view.append(el('h1', {}, '4 of 4: Abbreviations'),
    soft(glossary.length ? 'This is how each abbreviation will be written out. Select one to change it.'
      : 'No abbreviations were found in this text.'),
    ...glossary.map(entry => row(entry.key, entry.text, SOURCES[entry.source],
      () => define(entry.key, entry.key, entry.text, entry.source === 'PATTERN_GUIDE'))),
    navigation(3, () => {
      // A changed meaning can raise a new question.
      if (run().issues.length) { go('check'); return; }
      session.generated = true;
      save();
      go('result');
    }, 'Write it out'));
}

function define(key, shown, meaning, inGuide) {
  const mine = saved[session.terms ?? 'US'];
  const box = el('input', { type: 'text', value: meaning, id: 'meaning', autocomplete: 'off' });
  const always = el('input', { type: 'checkbox' });
  const form = el('form', { method: 'dialog' }, el('label', { htmlFor: 'meaning' }, 'Meaning'), box,
    // "R" is read from each pattern, so it has no permanent meaning.
    key === 'r' ? null : el('label', { className: 'option' }, always, 'Also use this for future patterns'),
    el('div', { className: 'buttons' }, button('Cancel', () => dialog.close()),
      meaning ? button('Reset', () => {
        delete session.edits[key];
        delete mine[key];
        store('saved', saved);
        dialog.close();
        refresh();
      }) : null, el('button', { type: 'submit', className: 'main' }, 'Save')));
  form.addEventListener('submit', () => {
    const value = box.value.replace(/\s+/g, ' ').trim();
    if (!value) return;
    if (always.checked) {
      mine[key] = value;
      store('saved', saved);
    }
    // The pattern's guide outranks saved meanings, so this pattern needs its own edit too.
    if (always.checked && !inGuide) delete session.edits[key];
    else session.edits[key] = value;
    delete session.decisions[key];
    refresh();
  });
  popup(`What does “${shown}” mean?`, form);
  box.focus();
}

// ---- Result ---------------------------------------------------------------------

const UK_NOTE = 'These are UK stitch names.';

/** The finished translation, or null if a question is still open. */
function finished() {
  const translation = run();
  if (translation.issues.length || session.terms === null) {
    // Replace this entry, so Back does not return to a page that cannot be shown.
    location.replace(session.terms === null ? '#terms' : '#check');
    return null;
  }
  return translation;
}

/** Text with the words kept as written highlighted. */
function marked({ text, marks }) {
  const parts = [];
  let at = 0;
  for (const [from, to] of marks) {
    parts.push(text.slice(at, from), el('mark', {}, text.slice(from, to)));
    at = to;
  }
  return [...parts, text.slice(at)];
}

/** A row's name, its steps one per line, and its stitch count. `after` gives anything to put after a step. */
function rowParts(line, after = () => []) {
  return [el('div', { className: 'name' }, line.label),
    ...line.steps.flatMap((step, i) => [el('div', {
      className: step.remark ? `remark${step.depth ? ' after' : ''}` : `do${step.header ? ' head' : ''}${step.number ? ' numbered' : ''}`, style: `--depth:${step.depth}`,
    }, step.number ? el('span', { className: 'number' }, `${step.number}.`) : null, ...marked(step),
    step.soFar ? el('span', { className: 'so-far' }, ` ${step.soFar}\u00A0so\u00A0far`) : null), ...after(i)]),
    line.count ? el('div', { className: 'count' }, line.count) : null];
}

/** Lines of the pattern as elements. `row` builds the element for a row. */
function patternLines(lines, row) {
  return lines.map((line, i) => {
    if (line.type === 'ROW') return row(line, i);
    const [step] = line.steps;
    return el({ HEADING: 'h2', ITEM: 'li', TEXT: 'p' }[line.type], {}, ...marked(step));
  });
}

function result() {
  const translation = finished();
  if (!translation) return;
  const uk = session.terms === 'UK';
  const full = (uk ? `${UK_NOTE}\n\n` : '') + translation.plain;
  const copy = button('Copy all', async () => {
    try {
      await navigator.clipboard.writeText(full);
      copy.textContent = 'Copied';
    } catch {
      copy.textContent = "Couldn't copy";
    }
    setTimeout(() => { copy.textContent = 'Copy all'; }, 2000);
  });
  view.append(el('h1', {}, 'Written out'),
    el('div', { className: 'buttons' }, button('Reading mode', () => go('reading'), 'main'), copy,
      navigator.share ? button('Share', () => navigator.share({ text: full }).catch(() => {})) : null,
      button('Print', () => window.print()), button('Review pattern', () => go('text')),
      button('New pattern', () => go('start'))),
    ...(uk ? [soft(UK_NOTE)] : []),
    el('div', { className: 'lines' }, ...patternLines(translation.lines, line => el('section', { className: 'row-lines' }, ...rowParts(line)))),
    ...(translation.lines.some(line => line.steps.some(step => step.marks.length)) ? [soft('Highlighted words were kept as written.')] : []));
}

function reading() {
  const translation = finished();
  if (!translation) return;
  const all = translation.plain;
  if (session.doneFor !== all) {
    session.done = [];
    session.repeats = {};
    session.doneFor = all;
    save();
  }
  const steps = [];
  const counter = el('button', { type: 'button', className: 'counter', title: 'Change how progress is shown' });
  const fill = el('div', { className: 'fill' });
  const update = () => {
    const now = JSON.parse(progress(session.done.join(',')));
    counter.textContent = load('counter') === 'row' ? now.byRow : now.byCount;
    fill.style.width = `${now.total ? now.done * 100 / now.total : 0}%`;
    steps.forEach(step => step?.classList.remove('next'));
    steps[now.next]?.classList.add('next');
    return steps[now.next];
  };
  counter.addEventListener('click', () => {
    store('counter', load('counter') === 'row' ? 'count' : 'row');
    update();
  });
  const jump = button('My row', () => update()?.scrollIntoView({ block: 'start', behavior: 'smooth' }));
  const hasRows = translation.lines.some(line => line.rows > 0);

  view.append(button('Leave reading mode', () => go('result')),
    soft('Select a row when you finish it. Select it again to undo. Select +1 to count a repeat. Select the counter to change what it shows.'),
    ...(hasRows ? [el('div', { className: 'tracker' }, el('div', { className: 'tracker-row' }, counter, jump),
      el('div', { className: 'track' }, fill))] : []),
    el('div', { className: 'lines' }, ...patternLines(translation.lines, (line, i) => {
      // Stitch descriptions are not rows, so there is nothing to tick off.
      if (!line.rows) return el('section', { className: 'row-lines' }, ...rowParts(line));
      const counters = repeatCounters(i);
      const step = el('div', { className: 'step' }, ...rowParts(line, n => counters.filter(c => c.last === n).map(c => c.bar)));
      const name = step.querySelector('.name');
      for (const [key, value] of [['role', 'checkbox'], ['tabindex', 0]]) name.setAttribute(key, value);
      const mark = done => { step.classList.toggle('done', done); name.setAttribute('aria-checked', done); };
      mark(session.done.includes(i));
      const toggle = () => {
        const done = !session.done.includes(i);
        session.done = done ? [...session.done, i] : session.done.filter(n => n !== i);
        mark(done);
        save();
        const next = update();
        // Keep the next row in view without anyone having to scroll.
        if (done && next) next.scrollIntoView({ block: 'start', behavior: 'smooth' });
      };
      step.addEventListener('click', event => { if (!event.target.closest('.repeat')) toggle(); });
      name.addEventListener('keydown', event => {
        if (event.key === ' ' || event.key === 'Enter') { event.preventDefault(); toggle(); }
      });
      steps[i] = step;
      return step;
    })));
  update();
}

/** Counters for the repeats in a row, each with the step it belongs after. */
function repeatCounters(line) {
  const ask = (which, by) => JSON.parse(repeats(line, session.repeats?.[line] ?? '', which, by));
  const counters = ask(0, 0).repeats.map(({ last, depth }, which) => {
    const count = by => {
      session.repeats = { ...session.repeats, [line]: ask(which, by).saved };
      save();
      navigator.vibrate?.(15);
      show();
    };
    const add = button('', () => count(1), 'add');
    const undo = button('\u22121', () => count(-1));
    undo.setAttribute('aria-label', 'Take back one repeat');
    return { last, add, undo, bar: el('div', { className: 'repeat', style: `--depth:${depth}` }, add, undo) };
  });
  function show() {
    ask(0, 0).repeats.forEach(({ text, full, none }, i) => {
      const { add, undo } = counters[i];
      add.textContent = full ? `\u2713 ${text}` : `+1 \u00A0 ${text}`;
      add.setAttribute('aria-label', full ? text : `Count one repeat. ${text}`);
      add.classList.toggle('full', full);
      undo.classList.toggle('none', none);
    });
  }
  show();
  return counters;
}

function returnToPlace() {
  if (session.done.length) view.querySelector('.step.next')?.scrollIntoView({ block: 'start' });
}

/** Keeps the screen on while reading, where the browser allows it. */
async function keepAwake(on) {
  try {
    if (on && !awake) awake = await navigator.wakeLock?.request('screen');
    if (!on && awake) { const lock = awake; awake = null; await lock.release(); }
  } catch { awake = null; }
}
document.addEventListener('visibilitychange', () => {
  // Browsers drop the lock when the page is hidden.
  if (document.visibilityState === 'visible' && document.body.classList.contains('reading')) {
    awake = null;
    keepAwake(true);
  }
});

// ---- Android app link: straight to the newest APK -------------------------------

fetch('https://api.github.com/repos/kheckman/crochet-longform/releases/latest')
  .then(reply => reply.ok ? reply.json() : Promise.reject(reply.status))
  .then(release => {
    const apk = release.assets.find(asset => asset.name.endsWith('.apk'));
    if (apk) document.querySelectorAll('a.apk').forEach(link => { link.href = apk.browser_download_url; });
  })
  .catch(() => { /* The links already lead to the release page. */ });

window.addEventListener('hashchange', render);
render();
