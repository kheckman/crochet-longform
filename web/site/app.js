import { arrange, carry, describe, doubts, isolate, hint, known, link, notes as fitNotes, paper, page as readPage, pdf as readPdf, photo, place, progress, resume, sample, site as importSite, speak, title, translate } from './engine.js?v=__BUILD__';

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
  try {
    localStorage.setItem(name, JSON.stringify(value));
    return true;
  } catch { return false; /* Full, or private browsing: this visit still works. */ }
}
let patterns = load('patterns') ?? []; // One short entry for each pattern. The rest is under 'pattern-ID'.
let session = load(`pattern-${load('current')}`);
let warned = false;
let saved = load('saved') ?? { US: {}, UK: {} };
let awake = null;

/** Keeps the current pattern, and its entry in the list. */
function save() {
  const { id, name, generated, summary = '', here = '', done = 0, total = 0 } = { ...session, ...session.count };
  const hook = session.details?.hook ?? '';
  const kept = store(`pattern-${id}`, session);
  patterns = [{ id, name, generated, summary, here, hook, done, total, updated: Date.now() }, ...patterns.filter(entry => entry.id !== id)];
  store('patterns', patterns);
  store('current', id);
  if (!kept && !warned) {
    warned = true;
    popup('This pattern can\'t be saved', el('p', {}, 'This browser has no room left, or is in private mode. You can keep going, but your place is lost when you close the page. Deleting old patterns makes room.'),
      button('OK', () => dialog.close()));
  }
}

function adopt() {
  const old = load('session'); // The only pattern before the list existed.
  if (!old || patterns.length) return;
  session = { ...old, id: newId(), name: title(old.picked ?? old.original, '') };
  save();
  if (load(`pattern-${session.id}`)) localStorage.removeItem('session');
}
const newId = () => Date.now().toString(36);
const named = entry => entry.name || 'Unnamed pattern';
const pageFor = entry => entry.generated ? 'result' : 'text';
const started = pattern => Boolean(pattern.done?.length || pattern.working >= 0 || Object.keys(pattern.places ?? {}).length);
/** True if reading mode was opened straight from the start page, so closing it goes back there. */
let direct = false;

/**
 * Starts a pattern, or goes back to it if the same text was added before. For a PDF, `full` is every page and
 * `note` says what was left out. Returns the page to show.
 */
function begin(text, { full = text, note = '', file = '', name = '' } = {}) {
  const before = patterns.map(entry => load(`pattern-${entry.id}`)).find(old => old?.original === full);
  if (before) {
    session = before;
    save();
    return pageFor(session);
  }
  const found = JSON.parse(isolate(text));
  session = {
    id: newId(), name: name || title(text, file),
    original: full, picked: text, note, source: found.text, removed: found.removed, terms: null, size: -1,
    edits: {}, decisions: {}, done: [], doneFor: '', generated: false, written: load('written') === true,
  };
  save();
  return 'text';
}

/** The chosen terms, or those the pattern shows, or US. */
const likelyTerms = () => session.terms ?? JSON.parse(hint(session.source)).terms ?? 'US';

const flat = map => Object.entries(map).map(([key, value]) => `${key}\0${value}\0`).join('');

function run() {
  const terms = likelyTerms();
  return JSON.parse(translate(session.source, terms, String(session.size),
    flat(session.edits), flat(saved[terms]), flat(session.decisions)));
}

// ---- Pictures: kept in this browser, apart from the patterns because of their size ------

/** Runs one request on the store of pictures, which holds a list for each pattern. */
function shelf(action, ...values) {
  return new Promise((resolve, reject) => {
    const open = indexedDB.open('pictures', 1);
    open.onupgradeneeded = () => open.result.createObjectStore('pictures');
    open.onerror = () => reject(open.error);
    open.onsuccess = () => {
      const work = open.result.transaction('pictures', action === 'get' ? 'readonly' : 'readwrite');
      const request = work.objectStore('pictures')[action](...values);
      work.oncomplete = () => { open.result.close(); resolve(request.result); };
      work.onerror = work.onabort = () => { open.result.close(); reject(work.error); };
    };
  });
}

/** The pictures of the pattern on screen. */
let gallery = { id: '', list: [] };

/** Loads the pictures once, then draws the page again if there are any. */
async function loadGallery() {
  const { id } = session;
  let list = [];
  try { list = await shelf('get', id) ?? []; } catch { /* No storage for them: the pattern still works. */ }
  if (session?.id !== id || gallery.id === id) return;
  gallery.list.forEach(picture => URL.revokeObjectURL(picture.url));
  gallery = { id, list: list.map(picture => ({ ...picture, url: picture.src ?? URL.createObjectURL(picture.blob) })) };
  if (gallery.list.length) render();
}

/** Where the pictures go in the pattern just translated. */
function shownPictures() {
  if (gallery.id !== session.id) loadGallery();
  if (gallery.id !== session.id || !gallery.list.length) return { lines: [], hidden: [], rest: [] };
  return JSON.parse(arrange(gallery.list.map(({ label, caption, near }) => `${label}\0${caption}\0${near}\0`).join('')));
}

/** Small pictures side by side, or null. Selecting one opens it larger. */
function strip(numbers = []) {
  if (!numbers.length) return null;
  return el('div', { className: 'pictures' }, ...numbers.map(number => {
    const { url, label, caption } = gallery.list[number];
    const name = `${label} ${caption}`.trim();
    return el('button', { type: 'button', 'aria-label': `Picture: ${name || 'from the pattern'}. Opens larger`, on: event => {
      event.stopPropagation();
      popup(name || 'Picture', el('img', { referrerPolicy: 'no-referrer', src: url, alt: name, className: 'large' }), button('Close', () => dialog.close()));
    } }, el('img', { referrerPolicy: 'no-referrer', loading: 'lazy', src: url, alt: '', onerror: event => { event.target.parentElement.hidden = true; } }), name ? el('span', {}, name) : null);
  }));
}

/** Takes the pictures out of a PDF for the current pattern. Returns how many there are. */
async function takePictures(file) {
  const { id } = session;
  const { pdfPictures } = await import('./pictures.js?v=__BUILD__');
  const list = await pdfPictures(await file.arrayBuffer(), layout => JSON.parse(describe(layout)));
  await shelf('put', list, id);
  if (gallery.id === id) {
    gallery.list.forEach(picture => URL.revokeObjectURL(picture.url));
    gallery = { id: '', list: [] };
  }
  return list.length;
}

function addPictures() {
  const file = el('input', { type: 'file', accept: 'application/pdf,.pdf' });
  file.addEventListener('change', async () => {
    const [pdf] = file.files;
    if (!pdf) return;
    popup('Getting the pictures\u2026', el('p', {}, 'This takes a few seconds.'));
    let message;
    try {
      const count = await takePictures(pdf);
      message = count ? `Pictures added: ${count}` : 'No pictures were found in this PDF.';
    } catch {
      message = "The pictures couldn't be read from this PDF.";
    }
    // Loading them draws the page again, which closes any message.
    await loadGallery();
    render();
    popup('Pictures', el('p', {}, message), button('OK', () => dialog.close()));
  });
  file.click();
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

/** Follows the device until the reader chooses. */
const isLight = () => load('light') ?? !matchMedia('(prefers-color-scheme: dark)').matches;

function render() {
  const name = location.hash.slice(1) || 'start';
  dialog.close();
  hush();
  const pages = { start, add, website, paste: pasteText, photos, saved: patternList, text, rows, terms, check, words, result, reading, extension, import: importGuide };
  // Without a pattern, every other page would be empty.
  const page = ['add', 'website', 'paste', 'extension', 'import'].includes(name) || name === 'photos' || name === 'saved' || session && pages[name] ? name : 'start';
  document.body.classList.toggle('reading', page === 'reading');
  document.body.classList.toggle('light', isLight());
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
  ({ rows, check, words })[location.hash.slice(1)]();
  window.scrollTo(0, top);
}

function navigation(step, next, label = 'Next') {
  return el('div', { className: 'buttons' },
    button('Back', () => go(step === 0 ? 'add' : STEPS[step - 1])), button(label, next, 'main'));
}

// ---- Start ----------------------------------------------------------------------

const MOST_SHOWN = 5;
const finishedAll = entry => entry.total > 0 && entry.done >= entry.total;

/** "today", "3 days ago", or a date. */
function day(time) {
  const midnight = when => new Date(when).setHours(0, 0, 0, 0);
  const days = Math.round((midnight(Date.now()) - midnight(time)) / 86400000);
  return days < 7 ? new Intl.RelativeTimeFormat('en', { numeric: 'auto' }).format(-days, 'day')
    : new Date(time).toLocaleDateString(undefined, { month: 'short', day: 'numeric' });
}

function openPattern(entry) {
  session = load(`pattern-${entry.id}`) ?? session;
  store('current', session.id);
  direct = Boolean(session.generated) && started(session);
  go(direct ? 'reading' : pageFor(session));
}

/** Continue something, pick something saved, or add something new. */
function start() {
  if (!patterns.length) {
    view.append(el('h1', {}, 'Welcome'),
      el('p', {}, 'Follow any crochet pattern row by row without losing your place. Shorthand can be written out in plain words.'),
      el('div', { className: 'stack' }, button('Add a pattern', () => go('add'), 'main'),
        el('p', { className: 'under' }, 'From a book, website, PDF or copied text'), button('Try a sample first', trySample)),
      el('p', {}, 'No ads and no account.'));
    return;
  }
  const open = patterns.filter(entry => !finishedAll(entry));
  view.append(el('h1', {}, 'Welcome back'), ...(open.length ? [] : [el('p', {}, 'Nothing on the hook right now.')]),
    ...open.slice(0, MOST_SHOWN).map((entry, i) => {
      const state = `${entry.generated ? entry.here || entry.summary || 'Ready to follow' : 'Not checked yet'} · ${day(entry.updated)}${entry.hook ? `\nHook: ${entry.hook}` : ''}`;
      if (i) return choice(named(entry), state, () => openPattern(entry));
      const on = button(!entry.generated ? 'Check the pattern' : started(load(`pattern-${entry.id}`) ?? {}) ? 'Keep going' : 'Open the pattern', () => openPattern(entry), 'main');
      on.setAttribute('aria-label', `${on.textContent}: ${named(entry)}`);
      return el('section', { className: 'hero' }, el('h2', {}, named(entry)), el('p', {}, state), on);
    }),
    el('div', { className: 'stack' }, button('+ Add a pattern', () => go('add'), open.length ? '' : 'main')),
    choice(patterns.length === 1 ? 'My patterns' : `See all ${patterns.length} patterns`, 'Rename, delete or back up', () => go('saved'), null, 'quiet'));
}

function trySample() {
  begin(sample());
  Object.assign(session, { terms: 'US', generated: true, written: false });
  save();
  go('result');
}

// ---- Adding a pattern -----------------------------------------------------------

const ICONS = {
  camera: 'M4 8h4l2-3h4l2 3h4v11H4zM12 9.5a3.5 3.5 0 1 0 0 7a3.5 3.5 0 1 0 0-7z',
  web: 'M12 3a9 9 0 1 0 0 18a9 9 0 1 0 0-18zM3 12h18M12 3c3 3 3 15 0 18M12 3c-3 3-3 15 0 18',
  file: 'M6 3h8l4 4v14H6zM14 3v4h4', picture: 'M4 5h16v14H4zM4 16l5-5 4 4 3-3 4 4', text: 'M8 4h8v3H8zM6 6H5v15h14V6h-1M8 12h8M8 16h5',
};

/** One full-width line that leads somewhere. */
function choice(name, detail, on, icon = null, className = '') {
  const node = el('button', { type: 'button', className: `choice ${className}`, on }, el('span', {}, el('strong', {}, name), el('small', {}, detail)),
    el('span', { className: 'arrow', 'aria-hidden': 'true' }, '›'));
  if (icon) node.insertAdjacentHTML('afterbegin', `<svg viewBox="0 0 24 24" aria-hidden="true"><path d="${ICONS[icon]}"/></svg>`);
  return node;
}
const backTo = name => button('‹ Back', () => go(name), 'back');

function add() {
  const picker = (options, then) => {
    const input = el('input', { type: 'file', hidden: true, ...options });
    input.addEventListener('change', () => {
      const chosen = [...input.files];
      input.value = '';
      if (chosen.length) then(chosen);
    });
    return input;
  };
  const photos = chosen => openPhotos(chosen.map(photo => async () => photo));
  const camera = picker({ accept: 'image/*', capture: 'environment' }, photos);
  const images = picker({ accept: 'image/*', multiple: true }, photos);
  // Shows that a PDF is being read. Empty, and so out of sight, until then.
  const status = button('', () => {}, 'main');
  const file = picker({ accept: 'application/pdf,.pdf' }, ([pdf]) => openPdf(pdf, status, ''));
  const phone = matchMedia('(pointer: coarse)').matches;
  view.append(backTo('start'), el('h1', {}, 'Add a pattern'), el('p', {}, 'Where is your pattern?'),
    el('div', { className: 'buttons status' }, status), camera, images, file,
    choice('In a book or on paper', phone ? 'Take a photo of the page' : 'Choose a photo of the page', () => (phone ? camera : images).click(), 'camera'),
    choice('On a website', 'Blogs, Ravelry, Etsy and more', () => go('website'), 'web'),
    choice('In a PDF', 'Choose the file', () => file.click(), 'file'),
    choice('In my photos', 'Pictures and screenshots', () => images.click(), 'picture'),
    choice('Text I copied', 'Paste it in', () => go('paste'), 'text'));
}

function website() {
  const box = el('input', { type: 'text', id: 'address', inputMode: 'url', autocomplete: 'off', spellcheck: false });
  const open = button('Open the pattern', () => {
    const typed = box.value.trim();
    const address = link(/^[\w-]+(\.[\w-]+)+(\/\S*)?$/.test(typed) ? `https://${typed}` : typed);
    if (address) follow(address, open);
    else problem("That doesn't look like a link. Copy it from your browser's address bar.");
  }, 'main');
  box.addEventListener('keydown', event => { if (event.key === 'Enter') open.click(); });
  view.append(backTo('add'), el('h1', {}, 'From a website'), el('label', { htmlFor: 'address' }, 'Pattern link'), box,
    el('div', { className: 'buttons' }, open),
    el('p', {}, 'If the site blocks links or needs a sign-in, the ', el('a', { href: '#extension' }, 'browser extension'), ' can send the page here.'),
    choice('Ravelry, Etsy or Ribblr?', 'See how to get the pattern', () => { openedSite = ''; go('import'); }, null, 'quiet'));
}

function follow(address, submit) {
  openedSite = importSite(address);
  if (openedSite) go('import');
  else openLink(address, submit);
}

function pasteText() {
  const box = el('textarea', { id: 'paste', placeholder: 'Rnd 1: 6 sc in MR (6)\nRnd 2: inc around (12)', spellcheck: false });
  const use = button('Use this', () => {
    const text = box.value, address = link(text);
    if (!text.trim()) problem('Paste some pattern text first.');
    else if (address) follow(address, use);
    else go(begin(text));
  }, 'main');
  view.append(backTo('add'), el('h1', {}, 'Paste your pattern'), el('label', { htmlFor: 'paste' }, 'Pattern text'), box, el('div', { className: 'buttons' }, use));
}

// ---- My patterns ----------------------------------------------------------------

function patternList() {
  const open = openPattern;
  /** Changes a pattern without making it the current one. */
  const change = (entry, alter) => {
    const found = session?.id === entry.id ? session : load(`pattern-${entry.id}`);
    if (!found) return;
    alter(found);
    store(`pattern-${entry.id}`, found);
    store('patterns', patterns);
    render();
  };
  const ask = (entry, question, label, then) => popup(named(entry), el('p', {}, question),
    el('div', { className: 'buttons' }, button('Cancel', () => dialog.close()), button(label, () => { dialog.close(); then(); }, 'main')));
  const rename = entry => {
    const box = el('input', { type: 'text', id: 'pattern-name', value: named(entry), autocomplete: 'off' });
    const form = el('form', { method: 'dialog' }, el('label', { htmlFor: 'pattern-name' }, 'Name'), box,
      el('div', { className: 'buttons' }, button('Cancel', () => dialog.close()), el('button', { type: 'submit', className: 'main' }, 'Save')));
    form.addEventListener('submit', () => {
      const name = box.value.replace(/\s+/g, ' ').trim();
      if (name) change(entry, found => { found.name = entry.name = name; });
    });
    popup('Rename', form);
    box.select();
  };
  const restart = entry => change(entry, found => {
    Object.assign(found, { done: [], repeats: {}, places: {}, working: -1, count: undefined });
    Object.assign(entry, { summary: '', here: '', done: 0 });
  });
  const remove = entry => {
    localStorage.removeItem(`pattern-${entry.id}`);
    shelf('delete', entry.id).catch(() => {});
    patterns = patterns.filter(other => other !== entry);
    store('patterns', patterns);
    if (session?.id === entry.id) {
      session = null;
      store('current', '');
    }
    render();
  };
  const more = entry => popup(named(entry), el('div', { className: 'choices' },
    button('Rename', () => rename(entry)),
    button('Start over', () => ask(entry, 'Clear all finished rows and counts, and start this pattern from the beginning? Your notes are kept.', 'Start over', () => restart(entry))),
    button('Delete', () => ask(entry, "Delete this pattern and your progress? This can't be undone.", 'Delete', () => remove(entry)))),
  button('Cancel', () => dialog.close()));

  const restore = el('input', { type: 'file', accept: '.json,application/json', hidden: true });
  restore.addEventListener('change', async () => {
    const file = restore.files[0];
    restore.value = '';
    if (!file) return;
    const added = readBackup(await file.text());
    render();
    popup('Restore', el('p', {}, added === null ? "That file isn't a Crochet Longform backup." : added < 0 ? 'This browser ran out of room before every pattern was restored.'
      : added ? `${count(added, 'pattern', 'patterns')} restored.` : 'Everything in that backup is already here.'), button('OK', () => dialog.close()));
  });
  view.append(el('h1', {}, 'My patterns'),
    patterns.length ? soft('Saved in this browser only.') : el('p', {}, 'No patterns yet. Add one and it is saved here.'),
    ...patterns.map(entry => {
      const state = entry.summary || (entry.generated ? 'Ready to follow' : 'Not checked yet');
      const last = button('Open', () => open(entry), 'main'), menu = button('More', () => more(entry));
      last.setAttribute('aria-label', `Open ${named(entry)}`);
      menu.setAttribute('aria-label', `More for ${named(entry)}`);
      return el('section', { className: 'saved' }, el('h2', {}, named(entry)),
        soft(`${state} · ${new Date(entry.updated).toLocaleDateString(undefined, { month: 'short', day: 'numeric' })}`),
        entry.total ? el('progress', { max: entry.total, value: entry.done, 'aria-label': 'Progress' }) : null,
        el('div', { className: 'buttons' }, last, menu));
    }), el('div', { className: 'buttons' }, button('Add a pattern', () => go('add'))),
    el('h2', {}, 'Backup'),
    soft('Save a file with all your patterns, and restore it here or in the Android app. Anyone who can open the file can read them.'),
    restore, el('div', { className: 'buttons' }, patterns.length ? button('Save a backup', saveBackup) : '', button('Restore from a file', () => restore.click())));
}

// ---- Backup: one file in the format that the Android app also uses --------------

function saveBackup() {
  const list = patterns.map(entry => ({ entry, pattern: load(`pattern-${entry.id}`) })).filter(({ pattern }) => pattern).map(({ entry, pattern }) => {
    const { count: progress, terms, doneFor, rowsFor, ...rest } = pattern;
    return {
      note: '', step: 0, repeats: {}, places: {}, rowNotes: {}, details: {}, working: -1, doneRowsFor: typeof rowsFor === 'string' ? hash(`${rowsFor}\n`) : 0, ...rest,
      ...(terms ? { terms } : {}), doneFor: typeof doneFor === 'string' ? hash(doneFor) : doneFor, updated: entry.updated,
      summary: progress?.summary ?? '', here: progress?.here ?? '', doneRows: progress?.done ?? 0, totalRows: progress?.total ?? 0,
    };
  });
  const file = new Blob([JSON.stringify({ format: 'crochet-longform-backup', version: 1, patterns: list, saved })], { type: 'application/json' });
  const link = el('a', { href: URL.createObjectURL(file), download: 'crochet-longform-backup.json' });
  link.click();
  setTimeout(() => URL.revokeObjectURL(link.href), 60000);
}

/** A map of plain text values. Anything else in a file is dropped. */
const texts = map => Object.fromEntries(Object.entries(map ?? {}).filter(([, value]) => ['string', 'number'].includes(typeof value))
  .map(([key, value]) => [key, String(value)]));

/** Adds the patterns from a file, keeping the newer of two copies. Returns how many, -1 if out of room, or null if it is not a backup. */
function readBackup(text) {
  let backup;
  try { backup = JSON.parse(text); } catch { return null; }
  if (backup?.format !== 'crochet-longform-backup' || !Array.isArray(backup.patterns)) return null;
  let added = 0;
  for (const found of backup.patterns) {
    if (typeof found?.original !== 'string' || typeof found.source !== 'string' || !/^[a-z0-9]{1,20}$/.test(found.id)) continue;
    const { summary, here, doneRows, totalRows, updated, ...rest } = found;
    const same = patterns.find(entry => entry.id === found.id || load(`pattern-${entry.id}`)?.original === found.original);
    if (same && same.updated >= updated) continue;
    const pattern = {
      ...rest, id: same?.id ?? found.id, name: String(found.name ?? ''), picked: String(found.picked ?? found.original), note: String(found.note ?? ''),
      terms: ['US', 'UK'].includes(found.terms) ? found.terms : null, size: Number.isInteger(found.size) ? found.size : -1,
      written: found.written === true, edits: texts(found.edits), decisions: texts(found.decisions), repeats: texts(found.repeats), places: texts(found.places), rowNotes: texts(found.rowNotes), details: texts(found.details),
      done: Array.isArray(found.done) ? found.done.filter(Number.isInteger) : [], working: Number.isInteger(found.working) ? found.working : -1,
      count: { summary: String(summary ?? ''), here: String(here ?? ''), done: Number(doneRows) || 0, total: Number(totalRows) || 0 },
    };
    if (!store(`pattern-${pattern.id}`, pattern)) return -1;
    patterns = [{ id: pattern.id, name: pattern.name, generated: Boolean(pattern.generated), ...pattern.count, hook: pattern.details.hook ?? '', updated: Number(updated) || Date.now() },
      ...patterns.filter(entry => entry !== same)].sort((a, b) => b.updated - a.updated);
    store('patterns', patterns);
    if (session?.id === pattern.id) session = pattern;
    added++;
  }
  for (const terms of ['US', 'UK']) saved[terms] = { ...texts(backup.saved?.[terms]), ...saved[terms] };
  store('saved', saved);
  return added;
}

// ---- Links ----------------------------------------------------------------------

const BLOCKED = 'Open the page yourself, then use the browser extension or copy the pattern and paste it here.';
const LINK_PROBLEMS = {
  refused: `That site doesn't let the helper in. ${BLOCKED}`,
  pdf: 'That link is a PDF. Download it, then go back and choose In a PDF.',
  type: "That link isn't a web page.",
  address: "That link doesn't look right. Check it and try again.",
  size: `That page is too large for the helper. ${BLOCKED}`,
};

/** The title of the last page without a pattern, which shows if a site sent something else. */
let received = '';

/** Starts the review with the pattern from a page. Returns false if there is none. */
function usePage(html, address = '') {
  const found = JSON.parse(readPage(html));
  if (!found.hasPattern) {
    received = found.title.slice(0, 80);
    return false;
  }
  const next = begin(found.text, { name: found.name });
  // Browsers don't let this page copy another site's pictures, so they are shown from there.
  const list = found.pictures.flatMap(picture => {
    try {
      const url = new URL(picture.src, found.address || address || undefined);
      url.protocol = 'https:';
      return [{ ...picture, src: url.href }];
    } catch { return []; }
  });
  const { id } = session;
  shelf('get', id).then(old => old?.length || !list.length ? null : shelf('put', list, id)).catch(() => {}).then(() => go(next));
  return true;
}

async function openLink(address, submit) {
  const label = submit.textContent;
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
      if (usePage(body.html, address)) return;
      message = `No crochet rows were found on ${received ? `the page that came back, \u201C${received}\u201D` : 'that page. It came back without a title, so the site may be checking for robots'}. If you can see the pattern there: ${BLOCKED}`;
    } else {
      message = LINK_PROBLEMS[body.problem] ?? message;
    }
  } catch { /* Offline, or the helper is down. */ }
  if (!submit.isConnected) return;
  submit.disabled = false;
  submit.textContent = label;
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
    done: text => go(begin(text)),
    cancel: () => go('add'),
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

async function openPdf(file, submit, label = 'Use this') {
  submit.disabled = true;
  submit.textContent = 'Reading the PDF…';
  let message;
  try {
    const pages = await pageTexts(file);
    if (!submit.isConnected) return;
    const found = JSON.parse(readPdf(pages.map(page => `${page.replaceAll('\f', ' ')}\f`).join('')));
    if (found.hasPattern) {
      const next = begin(found.text, { full: found.full, note: found.note, file: file.name });
      try {
        if (!await shelf('get', session.id)) {
          submit.textContent = 'Getting the pictures…';
          await takePictures(file);
        }
      } catch { /* The pattern works without its pictures. */ }
      go(next);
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
  submit.textContent = label;
  problem(message);
}

/** The browser extension hands over a page by posting a message from inside this one. */
window.addEventListener('message', event => {
  if (event.source !== window || event.origin !== location.origin || event.data?.type !== 'crochet-longform-page') return;
  const { text, html } = event.data;
  if (typeof text === 'string' && text.trim()) {
    go(begin(text));
  } else if (typeof html === 'string' && !usePage(html)) {
    go('add');
    // Moving to that page can redraw it, which would remove the message.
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
    el('div', { className: 'buttons' }, button('Back', () => go('website'))));
}

// ---- Import from a site -----------------------------------------------------------

/** The site whose link was pasted, so its steps come first. */
let openedSite = '';

const CHOOSE = 'Come back here, click Choose a PDF and pick the file.';
const GUIDES = {
  BLOG: { title: 'Blogs and free pattern pages',
    steps: ['Copy the link to the pattern page.', 'Choose Add a pattern, then On a website, and paste it there.'],
    note: 'If the site blocks links or needs a sign-in, use the browser extension on a computer, or the Android app.' },
  RAVELRY: { title: 'Ravelry',
    steps: ['Open ravelry.com and sign in.', 'Open the pattern, or find it in your library.', 'Download the PDF.', CHOOSE],
    note: "Some Ravelry patterns are on the designer's own site. Open that page and use its link like a blog." },
  ETSY: { title: 'Etsy and other shops',
    steps: ['Open etsy.com in your browser, not the Etsy app, and sign in.', 'Go to Purchases and reviews and find the order.', "Download the pattern's PDF.", CHOOSE],
    note: 'If a shop emailed you the PDF, save it from the email and choose it here.' },
  RIBBLR: { title: 'Ribblr', steps: [],
    note: "Ribblr patterns can only be used on Ribblr, so they can't be brought in here. If you are the designer, export your own PDF there and choose it here. For other patterns, check whether the designer also sells a PDF." },
};

function importGuide() {
  const names = Object.keys(GUIDES).sort((a, b) => (b === openedSite) - (a === openedSite));
  const file = el('input', { type: 'file', accept: 'application/pdf,.pdf', hidden: true });
  const choose = button('Choose a PDF', () => file.click(), 'main');
  file.addEventListener('change', () => {
    if (file.files.length) openPdf(file.files[0], choose, 'Choose a PDF');
    file.value = '';
  });
  view.append(el('h1', {}, 'Import from a site'),
    el('p', {}, openedSite
      ? "That site doesn't put the written pattern on its pages, so there is nothing to read from the link. Here is how to get the pattern itself."
      : 'Patterns come in from almost any site as a link or a PDF.'),
    ...names.map(name => {
      const { title, steps, note } = GUIDES[name];
      return el('section', { className: 'row-lines' }, el('h2', {}, title),
        steps.length ? el('ol', {}, ...steps.map(step => el('li', {}, step))) : null,
        steps.length ? soft(note) : el('p', {}, note));
    }),
    file, el('div', { className: 'buttons' }, choose, button('Back', () => go('website'))));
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
  const heading = el('h1', {});
  const follow = written => {
    session.written = written;
    store('written', written);
    heading.textContent = `1 of ${written ? 2 : 4}: Pattern text`;
  };
  heading.textContent = `1 of ${session.written ? 2 : 4}: Pattern text`;
  view.append(heading,
    options('follow', 'How do you want to follow it?', [
      ['Written out', 'Every step in plain words. Anything unclear is asked about first.', !session.written, () => follow(false)],
      ['As written', "The designer's own shorthand, with counters to keep your place. You can have any row explained.", Boolean(session.written), () => follow(true)],
    ]),
    el('label', { htmlFor: 'source' }, 'Check that this is the whole pattern and nothing else. You can edit it here.'),
    box, ...(session.note ? [el('p', {}, session.note)] : []), ...(extra ? [extra] : []),
    navigation(0, () => session.source.trim() ? go(session.written ? 'rows' : 'terms') : problem('There is no pattern text.')));
}

// ---- Checking the rows of a pattern followed as written ---------------------------

const ROW = 'row:';
const ROW_CHOICES = { row: 'counts as a row', text: 'is not a row', join: 'is part of the line above' };
const rowChoice = (key, value) => `“${key[ROW.length].toUpperCase()}${key.slice(ROW.length + 1)}” ${ROW_CHOICES[value]}`;

function rows() {
  const { lines } = run();
  const found = lines.reduce((sum, line) => sum + line.rows, 0);
  const choices = Object.entries(session.decisions).filter(([key]) => key.startsWith(ROW));
  const askRow = line => {
    const pick = (label, value) => button(label, () => { session.decisions[line.key] = value; dialog.close(); refresh(); });
    popup(line.written.length > 80 ? `${line.written.slice(0, 80)}…` : line.written || line.mark, el('div', { className: 'choices' },
      line.rows + line.covers ? pick('Not a row', 'text') : pick('Count as a row', 'row'), pick('Part of the line above', 'join')), button('Cancel', () => dialog.close()));
  };
  view.append(el('h1', {}, '2 of 2: Check the rows'),
    el('p', {}, found ? count(found, 'row was found.', 'rows were found.') : 'No rows were found. Select each line that is a row, and choose “Count as a row”.'),
    soft('Select a line to change what it is. If two rows share a line, go back and put each on its own line.'),
    ...(choices.length ? [el('h2', {}, 'Your changes'), ...choices.map(([key, value]) =>
      row(rowChoice(key, value), null, 'Select to undo', () => { delete session.decisions[key]; refresh(); })), el('h2', {}, 'All lines')] : []),
    ...lines.filter(line => line.key).map(line => row(line.rows + line.covers ? line.mark || line.label : line.otherSize ? 'Not your size' : 'Not counted', line.written, null, () => askRow(line))),
    el('div', { className: 'buttons' }, button('Back', () => go('text')), button('Start', () => {
      session.generated = true;
      save();
      go('result');
    }, 'main')));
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
      if (key.startsWith(ROW)) {
        view.append(row(rowChoice(key, value), null, null, () => { delete session.decisions[key]; refresh(); }));
        continue;
      }
      const token = key.replace(/^(group|each|increase):/, '').replace(/^structure:(.*?):.*$/s, '$1');
      const meaning = { verbatim: 'keep as written', ignore: 'leave out', 'all-each': 'all in the same stitch', 'one-each': 'one in each stitch' }[value] ?? 'answered';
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

/** Asks one question. `then` runs once it is answered. */
function ask(issue, then = refresh) {
  const pick = (label, action) => button(label, () => { dialog.close(); action(); });
  popup(issue.token, el('div', { className: 'choices' },
    ...(issue.definable ? [
      pick('Type what it means…', () => define(issue.key, issue.token, '', false, then)),
      pick('Same as another abbreviation…', () => pickKnown(issue, then)),
    ] : []),
    ...issue.choices.map(choice => pick(choice.label, () => {
      if (choice.definition !== null) session.edits[issue.key] = choice.definition;
      else session.decisions[issue.key] = choice.decision;
      then();
    }))), button('Cancel', () => dialog.close()));
}

function pickKnown(issue, then) {
  popup('Same as another abbreviation', el('div', { className: 'choices' },
    ...Object.entries(JSON.parse(known(likelyTerms()))).map(([key, meaning]) =>
      button(`${key}: ${meaning}`, () => { session.edits[issue.key] = `=${key}`; dialog.close(); then(); }))),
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

function define(key, shown, meaning, inGuide, then = refresh) {
  const mine = saved[likelyTerms()];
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
    // The form closes the dialog after this, which would also close one opened by what follows.
    setTimeout(then);
  });
  popup(`What does “${shown}” mean?`, form);
  box.focus();
}

// ---- Result ---------------------------------------------------------------------

const UK_NOTE = 'These are UK stitch names.';

/** The finished translation, or null if a question is still open. */
function finished() {
  const translation = run();
  if (session.written) return translation;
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
const notYours = line => line.otherSize ? el('span', { className: 'not-yours' }, ' · not your size') : null;

function rowParts(line, after = () => []) {
  return [el('div', { className: 'name' }, line.label, notYours(line)),
    ...line.steps.flatMap((step, i) => [el('div', {
      className: step.remark ? `remark${step.depth ? ' after' : ''}` : `do${step.header ? ' head' : ''}${step.number ? ' numbered' : ''}`, style: `--depth:${step.depth}`,
    }, step.number ? el('span', { className: 'number' }, `${step.number}.`) : null, ...marked(step),
    step.soFar ? el('span', { className: 'so-far' }, ` ${step.soFar}\u00A0so\u00A0far`) : null), ...after(i)]),
    line.count ? el('div', { className: 'count' }, line.count) : null];
}

/** A row as the designer wrote it. */
const writtenParts = line => [el('div', { className: 'name' }, line.mark || line.label, notYours(line)), el('div', { className: 'written' }, line.written),
  line.behind ? el('div', { className: 'behind' }, line.behind) : null];

/** Lines of the pattern as elements. `row` builds the element for a row. */
function patternLines(lines, row) {
  return lines.map((line, i) => {
    if (line.type === 'ROW') return row(line, i);
    if (session.written) return el({ HEADING: 'h2', ITEM: 'li', TEXT: 'p' }[line.type], {}, line.written);
    const [step] = line.steps;
    return el({ HEADING: 'h2', ITEM: 'li', TEXT: 'p' }[line.type], {}, ...marked(step));
  });
}

/** Adds the pictures of lines that are not rows, and hides lines that only hold their captions. */
function withPictures(body, translation, shown) {
  translation.lines.forEach((line, i) => {
    if (shown.hidden.includes(i)) body[i].hidden = true;
    if (line.type !== 'ROW' && shown.lines[i]?.length) body[i].append(strip(shown.lines[i]));
  });
  return body;
}

function result() {
  const translation = finished();
  if (!translation) return;
  fit(translation);
  const uk = session.terms === 'UK' && !session.written;
  const full = session.written ? session.source : (uk ? `${UK_NOTE}\n\n` : '') + translation.plain;
  const parts = session.written ? writtenParts : rowParts;
  const shown = shownPictures();
  // The name is already at the top.
  const body = patternLines(translation.lines, (line, i) => el('section', { className: 'row-lines' }, ...parts(line), strip(shown.lines[i]), noteView(i, () => editNote(i, line, render))));
  withPictures(body, translation, shown);
  if (['H2', 'P'].includes(body[0]?.tagName) && body[0].textContent.trim().toLowerCase() === named(session).toLowerCase()) body.shift();
  const over = finishedAll({ total: session.count?.total ?? 0, done: session.count?.done ?? 0 });
  const copy = button('Copy all', async () => {
    try {
      await navigator.clipboard.writeText(full);
      copy.textContent = 'Copied';
    } catch {
      copy.textContent = "Couldn't copy";
    }
    setTimeout(() => { copy.textContent = 'Copy all'; }, 2000);
  });
  view.append(backTo('start'), el('h1', {}, named(session)),
    ...(session.count?.here ? [el('p', {}, session.count.here)] : []),
    el('div', { className: 'buttons' }, button(over ? 'Look at it again' : started(session) ? 'Keep going' : 'Start', () => { direct = false; go('reading'); }, 'main'),
      button(session.written ? 'Write it out' : 'Show as written', () => {
        session.written = !session.written;
        store('written', session.written);
        save();
        render();
      }), button('More', () => popup(named(session), el('div', { className: 'choices' },
        button('Change the pattern', () => { dialog.close(); go('text'); }), copy,
        navigator.share ? button('Share', () => navigator.share({ text: full }).catch(() => {})) : null,
        button('Print or save as PDF', askPrint),
        button(gallery.list.length ? 'Replace the pictures from a PDF' : 'Add pictures from a PDF', () => { dialog.close(); addPictures(); }),
        canSpeak ? button(isAloud() ? 'Stop reading steps aloud' : 'Read steps aloud', () => {
          store('aloud', !isAloud());
          popup(named(session), el('p', {}, isAloud() ? 'In reading mode, each step is now read aloud as you get to it. Select Listen to hear it again.' : 'Steps are only read when you select Listen.'), button('OK', () => dialog.close()));
        }) : null), button('Close', () => dialog.close())))),
    details(),
    ...(uk ? [soft(UK_NOTE)] : []),
    strip(shown.rest) ?? '',
    el('div', { className: 'lines' }, ...body),
    ...(!session.written && translation.lines.some(line => line.steps.some(step => step.marks.length)) ? [soft('Highlighted words were kept as written.')] : []));
}

/** Drops progress that no longer fits. If only the wording changed, finished rows are kept. */
function fit(translation) {
  if (session.doneFor !== undefined && session.doneFor !== hash(translation.plain) && session.doneRowsFor === hash(translation.listed)) {
    // Kept before rows that repeat others were written out one by one.
    const { done, repeats, notes, working } = JSON.parse(carry((session.done ?? []).join(','), flat(session.repeats ?? {}), flat(session.rowNotes ?? {}), session.working ?? -1));
    Object.assign(session, { done, repeats, working, rowNotes: notes, places: {}, doneFor: hash(translation.plain), doneRowsFor: hash(translation.outline) });
  }
  const moved = JSON.parse(fitNotes(flat(session.rowNotes ?? {})));
  session.rowNotes = moved.notes;
  session.details ??= {};
  if (moved.left) session.details.notes = [session.details.notes, moved.left].filter(Boolean).join('\n');
  const all = hash(translation.plain), rows = hash(translation.outline);
  if (typeof session.doneFor === 'string') session.doneFor = hash(session.doneFor); // Earlier versions kept the text.
  if (typeof session.rowsFor === 'string') {
    session.doneRowsFor = hash(`${session.rowsFor}\n`);
    delete session.rowsFor;
  }
  if (session.doneFor === all && session.doneRowsFor === rows) return;
  if (session.doneFor !== all) {
    Object.assign(session, { repeats: {}, places: {} });
    if (session.doneRowsFor !== rows) {
      const { done = 0, total = 0, here = '' } = session.count ?? {};
      Object.assign(session, { done: resume((session.done ?? []).join(','), done, total, here).split(',').filter(Boolean).map(Number), working: -1 });
    }
  }
  Object.assign(session, { doneFor: all, doneRowsFor: rows });
  save();
}

/** The same number as Java's String.hashCode, so that the app recognizes progress made here. */
function hash(text) {
  let value = 0;
  for (let i = 0; i < text.length; i++) value = Math.imul(value, 31) + text.charCodeAt(i) | 0;
  return value;
}

function reading() {
  const translation = finished();
  if (!translation) return;
  fit(translation);
  session.repeats ??= {};
  session.places ??= {};
  session.working ??= -1;
  const cards = [];
  let now = null;
  const history = [];
  const counter = el('button', { type: 'button', className: 'counter', title: 'Change how progress is shown' });
  const fill = el('div', { className: 'fill' });
  const label = () => { counter.textContent = load('counter') === 'count' ? now.byCount : now.byRow; };
  counter.addEventListener('click', () => {
    store('counter', load('counter') === 'count' ? 'row' : 'count');
    label();
  });
  const at = (line, action = 'look', which = 0) =>
    JSON.parse(place(line, String(session.places[line] ?? ''), session.repeats[line] ?? '', action, which));

  /** Runs a change to one row, keeping what is needed to take it back. */
  const change = (line, action) => {
    history.push({ line, done: session.done.includes(line), counts: session.repeats[line], step: session.places[line], working: session.working });
    action();
    changed(line);
  };
  const tick = (line, done) => { session.done = [...session.done.filter(n => n !== line), ...(done ? [line] : [])]; };
  const move = (line, next) => change(line, () => {
    session.repeats[line] = next.counts;
    if (next.step < 0) {
      delete session.places[line];
      tick(line, true);
      session.working = -1;
    } else {
      session.places[line] = next.step;
      session.working = line;
    }
  });
  const finishRow = line => change(line, () => { delete session.places[line]; tick(line, true); session.working = -1; });
  const workOn = line => change(line, () => {
    if (session.done.includes(line)) delete session.repeats[line];
    tick(line, false);
    session.working = line;
  });
  const back = () => {
    const before = history.pop();
    if (!before) return;
    tick(before.line, before.done);
    for (const [map, value] of [[session.repeats, before.counts], [session.places, before.step]]) {
      if (value === undefined) delete map[before.line];
      else map[before.line] = value;
    }
    session.working = before.working;
    changed(before.line);
  };

  const forward = button('Next step', () => { if (now.next >= 0) move(now.next, at(now.next, session.written ? 'written' : 'next')); }, 'forward');
  const undo = button('Undo', back);

  /** Says the current step again, with the start of the row if nothing in it has been done. */
  const sayAgain = () => { if (now.next >= 0) sayRow(-1, now.next, session.written || !(now.next in session.places) && !session.repeats[now.next], session.written); };

  /** Only the row being worked is split into steps to follow. */
  const parts = session.written ? writtenParts : rowParts;
  const shown = shownPictures();
  const draw = i => {
    const line = translation.lines[i], card = cards[i];
    const active = i === now.next, done = session.done.includes(i);
    card.className = `step${active ? ' next' : ''}${done ? ' done' : ''}`;
    if (!active) {
      const open = el('button', { type: 'button', className: 'open' }, `${session.written && line.mark || line.label}${done ? ' \u2713' : ''}`);
      open.setAttribute('aria-label', done ? `${line.label}, done. Open it again` : `Work on ${line.label}`);
      const [, ...rest] = parts(line);
      card.replaceChildren(el('div', { className: 'name' }, open), ...[...rest, noteView(i)].filter(Boolean));
      // The tap that finished this row also arrives here. Its button is gone by then, and must not open the row again.
      card.onclick = event => { if (event.target.isConnected) workOn(i); };
      return;
    }
    card.onclick = null;
    const here = at(i);
    const counters = here.repeats.map(({ last, depth, text, full, none, caption }, which) => {
      const add = button('+1', () => { if (!full) move(i, at(i, 'add', which)); }, full ? 'none' : '');
      add.setAttribute('aria-label', full ? text : `Count one repeat. ${text}`);
      const less = button('\u22121', () => { if (!none) move(i, at(i, 'take', which)); }, none ? 'none' : '');
      less.setAttribute('aria-label', 'Take back one repeat');
      return { last, caption, bar: el('div', { className: 'repeat', style: `--depth:${depth}` }, el('strong', {}, text), less, add) };
    });
    // The row's note, and a quiet way to skip the rest of it. Left out when the big button does the same.
    const button_ = session.written ? here.written : here.next;
    const noting = () => editNote(i, line, () => draw(i));
    // The pictures for the step being worked are beside it. The others wait at the end of the row.
    const beside = session.written ? [] : shown.steps?.[i]?.[here.step] ?? [];
    const skip = [strip(shown.lines[i]?.filter(number => !beside.includes(number))) ?? '', noteView(i, noting) ?? button('Add a note', noting, 'skip'),
      ...(button_.startsWith('Finish') ? [] : [button(`Mark ${here.name} done`, () => finishRow(i), 'skip')])];
    if (session.written) {
      const [name, body] = writtenParts(line);
      body.classList.add('current');
      const open = button('Explain', () => explain(i), 'finish');
      open.setAttribute('aria-label', `Explain ${line.label}`);
      card.replaceChildren(el('div', { className: 'name-row' }, name, open), body,
        ...counters.flatMap(({ caption, bar }) => [caption ? soft(caption) : null, bar]).filter(Boolean), ...skip);
      return;
    }
    const [name, ...rest] = rowParts(line, n => [n === here.step ? strip(beside) : null, ...counters.filter(c => c.last === n).map(c => c.bar)].filter(Boolean));
    const listen = canSpeak ? button('Listen', sayAgain, 'finish') : null;
    listen?.setAttribute('aria-label', `Listen to ${line.label}`);
    card.replaceChildren(el('div', { className: 'name-row' }, ...[name, listen].filter(Boolean)), ...rest.filter(Boolean), ...skip);
    [...card.children].filter(node => node.matches('.do, .remark')).forEach((node, n) => {
      const step = line.steps[n];
      node.classList.toggle('passed', here.passed[n]);
      if (n === here.step) {
        node.classList.add('current');
        node.setAttribute('aria-current', 'step');
      }
      if (step.header || step.remark) return;
      node.classList.add('tap');
      node.addEventListener('click', () => move(i, n === here.step ? at(i, 'next') : at(i, 'to', n)));
    });
  };

  const update = (...only) => {
    const last = now?.next;
    now = JSON.parse(progress(session.done.join(','), session.working));
    session.count = { summary: now.total ? now.byCount : '', here: now.total ? now.here : '', done: now.done, total: now.total };
    label();
    fill.style.width = `${now.total ? now.done * 100 / now.total : 0}%`;
    cards.forEach((card, i) => { if (!only.length || [...only, last, now.next].includes(i)) draw(i); });
    forward.disabled = now.next < 0;
    forward.textContent = now.next < 0 ? 'All done' : at(now.next)[session.written ? 'written' : 'next'];
    undo.disabled = !history.length;
  };
  const changed = line => {
    navigator.vibrate?.(15);
    const last = now.next;
    update(line);
    save();
    follow();
    if (isAloud()) sayRow(line === last && now.next !== last && session.done.includes(line) ? line : -1, now.next, now.next !== last, session.written);
  };
  /** Scrolls only if the current step is out of view. */
  const follow = () => {
    const card = cards[now.next], step = card?.querySelector('.current');
    if (!step) return;
    const box = step.getBoundingClientRect(), bottom = window.innerHeight - 110;
    // With its pictures, if there are any.
    const end = (step.nextElementSibling?.matches('.pictures') ? step.nextElementSibling.getBoundingClientRect() : box).bottom;
    if (box.top > 135 && end < bottom) return;
    const top = card.getBoundingClientRect().top;
    if (end - top + 90 < bottom) topOf(card).scrollIntoView({ block: 'start', behavior: 'smooth' });
    else window.scrollBy({ top: box.top - 170, behavior: 'smooth' });
  };
  const jump = button('My row', () => topOf(cards[now.next])?.scrollIntoView({ block: 'start', behavior: 'smooth' }));
  const hasRows = translation.lines.some(line => line.rows > 0);

  const look = button('', () => {
    store('light', !isLight());
    showLook();
  });
  const showLook = () => {
    const light = isLight();
    document.body.classList.toggle('light', light);
    look.textContent = light ? 'Dark screen' : 'Light screen';
  };
  showLook();
  view.append(el('div', { className: 'top' }, button('‹ Close', () => go(direct ? 'start' : 'result')), ...(direct ? [button('Whole pattern', () => go('result'))] : []), look),
    ...(started(session) ? [] : [soft(`The button at the bottom always says what it will do. ${session.written ? 'Select any row to work on it, or Explain to see it in plain words.' : 'Select any step to move there, or any row to work on it.'}`)]),
    ...(hasRows ? [el('div', { className: 'tracker' }, el('div', { className: 'tracker-row' }, counter, jump),
      el('div', { className: 'track' }, fill))] : []),
    el('div', { className: 'lines' }, ...withPictures(patternLines(translation.lines, (line, i) => {
      // The steps for other sizes are on the page with the whole pattern.
      if (line.otherSize) return el('section', { className: 'row-lines other-size' }, ...parts(line).slice(0, 1));
      // Stitch descriptions are not rows, so there is nothing to follow.
      if (!line.rows) return el('section', { className: 'row-lines' }, ...parts(line), strip(shown.lines[i]));
      cards[i] = el('div', { className: 'step' });
      return cards[i];
    }), translation, shown)), ...(hasRows ? [el('div', { className: 'walker' }, undo, forward)] : []));
  update();
  save();
  if (isAloud()) sayAgain();
}

// ---- Reading aloud --------------------------------------------------------------

const canSpeak = 'speechSynthesis' in window;
const isAloud = () => canSpeak && load('aloud') === true;

/** The voices arrive a moment after the page. Only those on the device are used, so that no text leaves it. */
async function voice() {
  const find = () => {
    const local = speechSynthesis.getVoices().filter(one => one.localService && one.lang.startsWith('en'));
    const accent = likelyTerms() === 'UK' ? 'GB' : 'US';
    return local.find(one => one.default) ?? local.find(one => one.lang.endsWith(accent)) ?? local[0];
  };
  for (let i = 0; i < 10 && !speechSynthesis.getVoices().length; i++) await new Promise(next => setTimeout(next, 100));
  return find();
}

let saying = 0;
async function say(text) {
  const turn = ++saying;
  speechSynthesis.cancel();
  const chosen = await voice();
  if (turn !== saying) return;
  if (!chosen) {
    store('aloud', false); // Said once, not at every step.
    popup('No voice found', el('p', {}, 'This browser has no English voice that works on your device. You may be able to add one in its settings.'), button('OK', () => dialog.close()));
    return;
  }
  const words = new SpeechSynthesisUtterance(text);
  words.voice = chosen;
  words.lang = chosen.lang;
  speechSynthesis.speak(words);
}
const hush = () => { saying++; if (canSpeak) speechSynthesis.cancel(); };
const sayRow = (finished, i, fresh, written) => say(speak(finished, i, String(session.places?.[i] ?? ''), session.repeats?.[i] ?? '', fresh, written, i < 0 ? '' : noteOn(i)));

// ---- The user's own notes ---------------------------------------------------------

const DETAILS = { hook: 'Hook', yarn: 'Yarn', colors: 'Colors', notes: 'Notes' };
const noteOn = i => { const kept = session.rowNotes?.[i] ?? ''; return kept.slice(kept.indexOf('\n') + 1); };

/** A form in the dialog. `then` gets what was typed, by name. */
function write(heading, boxes, then) {
  const form = el('form', { method: 'dialog' }, ...boxes, el('div', { className: 'buttons' },
    el('button', { type: 'submit', className: 'main' }, 'Save'), button('Cancel', () => dialog.close())));
  form.addEventListener('submit', event => {
    event.preventDefault();
    dialog.close();
    then(Object.fromEntries(new FormData(form)));
  });
  popup(heading, form);
}
const noteBox = (name, value, large) => el(large ? 'textarea' : 'input', { name, id: `note-${name}`, value, maxLength: large ? 2000 : 200, className: 'note-box' });

function editNote(i, line, then) {
  const box = noteBox('text', noteOn(i), true);
  box.placeholder = 'Such as: changed to a 3.5 mm hook';
  box.setAttribute('aria-label', 'Note');
  write(`Note for ${session.written && line.mark || line.label}`, [box], ({ text }) => {
    session.rowNotes ??= {};
    if (text.trim()) session.rowNotes[i] = `${line.name}\n${text.trim()}`;
    else delete session.rowNotes[i];
    save();
    then();
  });
  box.focus();
}

/** The note on a row, or null. With `on`, it can be changed. */
function noteView(i, on) {
  const text = noteOn(i);
  return text ? el(on ? 'button' : 'p', { className: 'note', ...(on ? { type: 'button', on } : {}) }, `Note: ${text}`) : null;
}

const detailsText = () => Object.entries(DETAILS).filter(([name]) => session.details?.[name]).map(([name, label]) => `${label}: ${session.details[name]}`).join('\n');

function askPrint() {
  const pick = (label, large) => button(label, () => { dialog.close(); print(large); });
  popup('How large should the text be?', el('div', { className: 'choices' }, pick('Normal', false), pick('Large print', true)), button('Cancel', () => dialog.close()));
}

/** Prints a page made for paper, rather than this one. */
function print(large) {
  run();
  const top = [detailsText(), session.terms === 'UK' && !session.written ? UK_NOTE : ''].filter(Boolean).join('\n');
  const frame = el('iframe', { className: 'paper', title: 'Page to print', srcdoc: paper(named(session), Boolean(session.written), flat(session.rowNotes ?? {}), top, large) });
  document.querySelector('.paper')?.remove();
  frame.addEventListener('load', () => { frame.contentWindow.focus(); frame.contentWindow.print(); });
  document.body.append(frame);
}

function details() {
  const filled = detailsText();
  return el('button', { type: 'button', className: 'row details', on: () => write('Hook, yarn and notes',
    Object.entries(DETAILS).flatMap(([name, label]) => [el('label', { htmlFor: `note-${name}` }, label), noteBox(name, session.details?.[name] ?? '', name === 'notes')]),
    typed => {
      session.details = Object.fromEntries(Object.entries(typed).map(([name, value]) => [name, value.trim()]).filter(([, value]) => value));
      save();
      render();
    }) }, filled || '+ Add your hook, yarn and notes');
}

/** Shows one row of a pattern followed as written in plain words, after asking about anything unclear in it. */
function explain(i) {
  const answered = () => { save(); render(); explain(i); };
  if (!session.terms && !JSON.parse(hint(session.source)).terms) {
    const pick = (label, terms) => button(label, () => { session.terms = terms; dialog.close(); answered(); });
    popup('Which terms does this pattern use?', el('div', { className: 'choices' }, pick('US terms', 'US'), pick('UK terms', 'UK')),
      button('Cancel', () => dialog.close()));
    return;
  }
  const { lines, issues } = run();
  const line = lines[i], name = line.mark || line.label;
  const open = issues.filter(issue => line.unclear.includes(issue.key));
  if (open.length) {
    popup(name, el('p', {}, "Part of this row is unclear, so it can't be explained yet. Select each item to answer it."),
      ...open.map(issue => row(issue.token, issue.reason, `In: ${issue.line}`, () => ask(issue, answered))), button('Cancel', () => dialog.close()));
    return;
  }
  const [, ...parts] = rowParts(line);
  popup(name, el('div', { className: 'explained' }, ...parts.filter(Boolean)),
    soft(likelyTerms() === 'UK' ? UK_NOTE : 'These are US stitch names.'), el('div', { className: 'buttons' }, button('Close', () => dialog.close(), 'main'), canSpeak ? button('Listen', () => sayRow(-1, i, true, true)) : null));
}

/** Where to scroll for a row: to the notes above it, unless they would push the row itself away. */
function topOf(card) {
  let first = card;
  while (first?.previousElementSibling && !first.previousElementSibling.matches('.step, .other-size')) first = first.previousElementSibling;
  return card && card.getBoundingClientRect().top - first.getBoundingClientRect().top < window.innerHeight / 3 ? first : card;
}

function returnToPlace() {
  if (session.done.length || session.working >= 0) topOf(view.querySelector('.step.next'))?.scrollIntoView({ block: 'start' });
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
adopt();
render();
