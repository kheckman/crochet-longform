// Reads patterns from photos. Shared by the website and the Android app. Nothing leaves the device.

const SIZE = { small: 2200, large: 2600, zoom: 3 };
let reader = null;

function el(tag, options = {}, ...children) {
  const node = document.createElement(tag);
  for (const [name, value] of Object.entries(options)) {
    if (name === 'on') node.addEventListener('click', value);
    else if (name in node) node[name] = value;
    else node.setAttribute(name, value);
  }
  node.append(...children.filter(child => child !== null && child !== undefined));
  return node;
}
const button = (text, on, className = '') => el('button', { type: 'button', className, on }, text);

// ---- The text reader -------------------------------------------------------------

async function fetched(path) {
  const reply = await fetch(new URL(`./reader/${path}`, import.meta.url));
  if (!reply.ok) throw new Error(`${path}: ${reply.status}`);
  return reply;
}

/** Loads the reader once. Its parts are joined here, so the worker never has to load anything itself. */
function loadReader(progress) {
  if (reader) reader.progress = progress;
  else {
    const holder = { progress };
    reader = holder;
    holder.worker = (async () => {
      const [{ createWorker }, core, worker, words] = await Promise.all([
        import('./reader/tesseract.esm.min.js').then(module => module.createWorker ? module : module.default),
        fetched('tesseract-core-simd-lstm.wasm.js').then(reply => reply.blob()),
        fetched('worker.min.js').then(reply => reply.blob()),
        fetched('eng.traineddata.gz').then(reply => reply.blob())]);
      // Its request for the language file is answered from memory. (Passing the file in directly fails in 7.0.0.)
      const local = `;self.TesseractCore = TesseractCore; { const real = self.fetch.bind(self);
        self.fetch = (url, ...rest) => real(String(url).endsWith('.traineddata.gz') ? '${URL.createObjectURL(words)}' : url, ...rest); }\n`;
      const script = URL.createObjectURL(new Blob([core, '\n', local, worker], { type: 'text/javascript' }));
      return createWorker('eng', 1, {
        workerPath: script, workerBlobURL: false, corePath: script, langPath: 'https://memory.invalid', cacheMethod: 'none',
        logger: note => { if (note.status === 'recognizing text') holder.progress(note.progress); },
      });
    })();
    holder.worker.catch(() => { reader = null; });
  }
  return reader.worker;
}

export function closeReader() {
  reader?.worker.then(worker => worker.terminate()).catch(() => {});
  reader = null;
}

/** Makes print dark on even white, whatever the lighting, and big enough to read. */
function clean(source) {
  const longest = Math.max(source.width, source.height);
  const scale = longest < SIZE.small ? Math.min(SIZE.zoom, SIZE.small / longest) : Math.min(1, SIZE.large / longest);
  const canvas = el('canvas', { width: Math.round(source.width * scale), height: Math.round(source.height * scale) });
  const context = canvas.getContext('2d', { willReadFrequently: true });
  context.imageSmoothingQuality = 'high';
  context.drawImage(source, 0, 0, canvas.width, canvas.height);
  const image = context.getImageData(0, 0, canvas.width, canvas.height);
  // Averages of small squares show how bright the paper is around each spot.
  const box = Math.max(8, Math.round(Math.max(canvas.width, canvas.height) / 40));
  const across = Math.ceil(canvas.width / box) + 1, down = Math.ceil(canvas.height / box) + 1;
  const sum = new Float64Array(across * down), n = new Float64Array(across * down);
  const grey = new Uint8ClampedArray(canvas.width * canvas.height);
  for (let y = 0, i = 0; y < canvas.height; y++) {
    for (let x = 0; x < canvas.width; x++, i++) {
      grey[i] = image.data[4 * i] * 0.299 + image.data[4 * i + 1] * 0.587 + image.data[4 * i + 2] * 0.114;
      const at = Math.floor(y / box) * across + Math.floor(x / box);
      sum[at] += grey[i];
      n[at]++;
    }
  }
  const paper = sum.map((total, i) => {
    let all = 0, count = 0;
    for (const [dx, dy] of [[0, 0], [1, 0], [-1, 0], [0, 1], [0, -1]]) {
      const x = i % across + dx, y = Math.floor(i / across) + dy;
      if (x < 0 || y < 0 || x >= across || y >= down || !n[y * across + x]) continue;
      all += sum[y * across + x];
      count += n[y * across + x];
    }
    return count ? all / count : 255;
  });
  for (let y = 0, i = 0; y < canvas.height; y++) {
    const v = Math.max(0, y / box - 0.5), y0 = Math.floor(v), y1 = Math.min(down - 1, y0 + 1), b = v - y0;
    for (let x = 0; x < canvas.width; x++, i++) {
      const u = Math.max(0, x / box - 0.5), x0 = Math.floor(u), x1 = Math.min(across - 1, x0 + 1), a = u - x0;
      const light = (paper[y0 * across + x0] * (1 - a) + paper[y0 * across + x1] * a) * (1 - b)
        + (paper[y1 * across + x0] * (1 - a) + paper[y1 * across + x1] * a) * b;
      const value = Math.min(255, grey[i] / Math.max(1, light) * 235);
      image.data[4 * i] = image.data[4 * i + 1] = image.data[4 * i + 2] = value;
      image.data[4 * i + 3] = 255;
    }
  }
  context.putImageData(image, 0, 0);
  return canvas;
}

/** One word to a line, as PhotoText in the core expects. */
async function wordsIn(canvas, progress) {
  const worker = await loadReader(progress);
  const { data } = await worker.recognize(clean(canvas), {}, { text: false, blocks: true });
  let number = 0;
  const rows = [];
  for (const block of data.blocks ?? []) {
    for (const paragraph of block.paragraphs) {
      for (const line of paragraph.lines) {
        number++;
        for (const { bbox, confidence, text } of line.words) {
          rows.push([number, bbox.x0, bbox.y0, bbox.x1, bbox.y1, Math.round(confidence), text.replace(/\s+/g, ' ')].join('\t'));
        }
      }
    }
  }
  return rows.join('\n');
}

export function isSupported() {
  try {
    // A tiny program that uses the 128-bit instructions the reader needs.
    return WebAssembly.validate(new Uint8Array([0, 97, 115, 109, 1, 0, 0, 0, 1, 5, 1, 96, 0, 1, 123, 3, 2, 1, 0, 10, 10, 1, 8, 0, 65, 0, 253, 15, 253, 98, 11]));
  } catch { return false; }
}

// ---- Choosing the part to read ----------------------------------------------------

function turned(source, quarter) {
  const canvas = el('canvas', quarter ? { width: source.height, height: source.width } : { width: source.width, height: source.height });
  const context = canvas.getContext('2d');
  if (quarter) {
    context.translate(canvas.width, 0);
    context.rotate(Math.PI / 2);
  }
  context.drawImage(source, 0, 0);
  return canvas;
}

async function decode(blob) {
  const image = await createImageBitmap(blob, { imageOrientation: 'from-image' });
  // Keeps very large photos within a phone's memory.
  const scale = Math.min(1, 3200 / Math.max(image.width, image.height));
  const canvas = el('canvas', { width: Math.round(image.width * scale), height: Math.round(image.height * scale) });
  canvas.getContext('2d').drawImage(image, 0, 0, canvas.width, canvas.height);
  image.close();
  return canvas;
}

/** Shows the photo with a frame to drag. `part()` is the framed area. */
function cropper(first) {
  let canvas = first;
  let box = { left: 0, top: 0, right: 1, bottom: 1 };
  const frame = el('div', { className: 'frame' });
  const holder = el('div', { className: 'crop' });
  const draw = () => {
    frame.style.inset = `${box.top * 100}% ${(1 - box.right) * 100}% ${(1 - box.bottom) * 100}% ${box.left * 100}%`;
  };
  for (const [y, x] of [['top', 'left'], ['top', 'right'], ['bottom', 'left'], ['bottom', 'right']]) {
    const corner = el('span', { className: `corner ${x} ${y}` });
    corner.addEventListener('pointerdown', event => { corner.setPointerCapture(event.pointerId); event.preventDefault(); });
    corner.addEventListener('pointermove', event => {
      if (!corner.hasPointerCapture(event.pointerId)) return;
      const area = holder.getBoundingClientRect();
      const px = Math.min(1, Math.max(0, (event.clientX - area.left) / area.width));
      const py = Math.min(1, Math.max(0, (event.clientY - area.top) / area.height));
      box[x] = x === 'left' ? Math.min(px, box.right - 0.1) : Math.max(px, box.left + 0.1);
      box[y] = y === 'top' ? Math.min(py, box.bottom - 0.05) : Math.max(py, box.top + 0.05);
      draw();
    });
    frame.append(corner);
  }
  const show = () => { holder.replaceChildren(canvas, frame); draw(); };
  show();
  return {
    view: holder,
    turn() { canvas = turned(canvas, true); box = { left: 0, top: 0, right: 1, bottom: 1 }; show(); },
    part() {
      const x = Math.round(box.left * canvas.width), y = Math.round(box.top * canvas.height);
      const out = el('canvas', { width: Math.round(box.right * canvas.width) - x, height: Math.round(box.bottom * canvas.height) - y });
      out.getContext('2d').drawImage(canvas, -x, -y);
      return out;
    },
  };
}

/**
 * Runs the whole photo step inside `root`.
 * `photos` are functions that return a Blob, `api` has read(words) and check(text) from the core.
 * Calls `done(text)` once the user has compared the text with the photos, or `cancel()`.
 */
export async function readPhotos({ root, photos, api, done, cancel, scanned = false }) {
  const words = [];
  const parts = [];
  let stopped = false;
  const stop = () => { stopped = true; closeReader(); cancel(); };
  const show = (...nodes) => { root.replaceChildren(...nodes.filter(Boolean)); window.scrollTo(0, 0); };
  const failed = (heading, text) => show(el('h1', {}, heading), el('p', { role: 'alert' }, text),
    el('div', { className: 'buttons' }, button('Back', stop)));
  if (!isSupported()) {
    failed('Photos can\'t be read here', 'This browser is too old for the text reader. Update it, then try again. On Android, update Android System WebView in the Play Store.');
    return;
  }

  const read = async (canvas, index) => {
    const bar = el('progress', { max: 1, value: 0, 'aria-label': 'Reading' });
    show(el('h1', {}, photos.length > 1 ? `Reading ${scanned ? 'page' : 'photo'} ${index + 1} of ${photos.length}` : 'Reading the photo'),
      el('p', { className: 'soft', role: 'status' }, 'This happens on your device and takes a few seconds.'), bar,
      el('div', { className: 'buttons' }, button('Cancel', stop)));
    const found = await wordsIn(canvas, value => { bar.value = value; });
    words.push(found);
    parts.push(canvas);
  };

  try {
    let all = false;
    for (let i = 0; i < photos.length && !stopped; i++) {
      const canvas = await decode(await photos[i]());
      if (all) {
        await read(canvas, i);
        continue;
      }
      const choice = await new Promise(resolve => {
        const crop = cropper(canvas);
        const left = photos.length - i;
        const name = scanned ? 'page' : 'photo';
        show(el('h1', {}, photos.length > 1 ? `${scanned ? 'Page' : 'Photo'} ${i + 1} of ${photos.length}` : 'Your photo'),
          el('p', {}, 'Drag the corners around the pattern. Leave out pictures, charts and other pages. Turn it if the text isn\'t upright.'),
          crop.view,
          el('div', { className: 'buttons' }, button('Cancel', stop), button('Turn', () => crop.turn()),
            photos.length > 1 ? button(`Skip this ${name}`, () => resolve('skip')) : null,
            button(`Read this ${name}`, () => resolve(crop.part()), 'main'),
            left > 1 ? button(`Read all ${left} without cropping`, () => { all = true; resolve(crop.part()); }) : null));
      });
      if (choice !== 'skip') await read(choice, i);
    }
  } catch (error) {
    console.error(error);
    if (!stopped) failed('That didn\'t work', 'The photo couldn\'t be read. Try a sharper photo, or a JPEG or PNG file.');
    return;
  }
  if (stopped) return;
  closeReader();
  const { text, left: scraps } = words.length ? api.read(words.join('\f')) : { text: '', left: '' };
  if (!text.trim()) {
    failed('No text was found', 'Try again with better light, the page flat, and the pattern filling the photo. Charts and handwriting can\'t be read.');
    return;
  }
  check(text);

  // ---- Comparing the text with the photo --------------------------------------------

  function check(first) {
    const box = el('textarea', { id: 'photo-text', value: first, spellcheck: false });
    const list = el('div', {});
    const left = new Set();
    const strip = el('div', { className: 'photo-strip', tabIndex: 0, 'aria-label': 'Your photo' }, ...parts);
    const zoom = button('Zoom in', () => {
      const big = strip.classList.toggle('big');
      zoom.textContent = big ? 'Zoom out' : 'Zoom in';
    });
    const id = (item, line) => `${item.read}|${item.reason}|${line}`;
    const lineOf = item => {
      const start = box.value.lastIndexOf('\n', item.start - 1) + 1;
      const end = box.value.indexOf('\n', item.end);
      return [start, end < 0 ? box.value.length : end];
    };
    const replace = items => {
      let text = box.value;
      for (const item of [...items].reverse()) {
        if (item.suggestion) text = text.slice(0, item.start) + item.suggestion + text.slice(item.end);
      }
      box.value = text;
      update();
    };

    function card(item) {
      const [start, end] = lineOf(item);
      const line = box.value.slice(start, end);
      const missing = item.start === item.end;
      return el('div', { className: 'doubt' },
        el('p', { className: 'doubt-line' }, box.value.slice(start, item.start),
          el('mark', {}, missing ? '\u2038' : box.value.slice(item.start, item.end)), box.value.slice(item.end, end)),
        el('p', {}, item.reason),
        el('div', { className: 'buttons' },
          item.suggestion.trim() ? button(missing ? `Add ${item.suggestion}` : `Change to ${item.suggestion.trim()}`, () => replace([item]), 'main')
            : item.suggestion ? button('Remove it', () => replace([item]), 'main') : null,
          button('Edit', () => { box.focus(); box.setSelectionRange(item.start, item.end); }),
          button('It\'s right', () => { left.add(id(item, line)); update(); })));
    }

    function update() {
      const items = api.check(box.value).filter(item => !left.has(id(item, box.value.slice(...lineOf(item)))));
      const sure = items.filter(item => item.suggestion);
      list.replaceChildren(
        el('h2', {}, items.length ? `${items.length} ${items.length === 1 ? 'place' : 'places'} to check` : 'No likely misreadings found'),
        el('p', {}, items.length ? 'These look misread. Compare each one with the photo.'
          : 'Still compare the numbers with the photo. A wrong number can look right.'),
        ...(sure.length > 1 ? [button(`Make all ${sure.length} suggested changes`, () => replace(sure), 'main')] : []),
        ...items.map(card));
      box.rows = Math.min(40, box.value.split('\n').length + 2);
    }

    let timer = 0;
    box.addEventListener('input', () => { clearTimeout(timer); timer = setTimeout(update, 600); });
    update();
    show(el('h1', {}, 'Check the text'),
      el('p', {}, 'Reading photos makes mistakes. Compare the text with your photo before you go on.'),
      strip, zoom, list,
      scraps ? el('details', {}, el('summary', {}, 'Left out because it looked like a picture'), el('p', { className: 'scraps' }, scraps)) : null,
      el('label', { htmlFor: 'photo-text' }, 'Text from the photo. You can edit it here.'), box,
      el('div', { className: 'buttons' }, button('Cancel', stop),
        button('I\'ve compared it with the photo', () => { if (box.value.trim()) done(box.value); }, 'main')));
  }
}
