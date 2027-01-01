// Cuts the pictures out of a PDF. Shared by the website and the Android app. Nothing leaves the device.

const PAGES = 60;
const MOST = 100;
/** In points. Anything smaller is an icon or a line. */
const SMALL = 40;
const SCALE = 2.5;
const SIDE = 900;

const times = (m, n) => [m[0] * n[0] + m[2] * n[1], m[1] * n[0] + m[3] * n[1], m[0] * n[2] + m[2] * n[3], m[1] * n[2] + m[3] * n[3],
  m[0] * n[4] + m[2] * n[5] + m[4], m[1] * n[4] + m[3] * n[5] + m[5]];

/** The upright box around a rectangle after a transform: left, top, right, bottom. */
function around(m, [x0, y0, x1, y1]) {
  const xs = [], ys = [];
  for (const [x, y] of [[x0, y0], [x1, y0], [x0, y1], [x1, y1]]) {
    xs.push(m[0] * x + m[2] * y + m[4]);
    ys.push(m[1] * x + m[3] * y + m[5]);
  }
  return [Math.min(...xs), Math.min(...ys), Math.max(...xs), Math.max(...ys)];
}
const overlap = (a, b) => [Math.max(a[0], b[0]), Math.max(a[1], b[1]), Math.min(a[2], b[2]), Math.min(a[3], b[3])];
const area = ([x0, y0, x1, y1]) => Math.max(0, x1 - x0) * Math.max(0, y1 - y0);
const both = (a, b) => [Math.min(a[0], b[0]), Math.min(a[1], b[1]), Math.max(a[2], b[2]), Math.max(a[3], b[3])];

/** Where a page draws its images, as it is seen: cropped images count only for the part that shows. */
function images(ops, OPS, view, start) {
  const found = [];
  const stack = [];
  let m = start, clip = view, clipping = false;
  const keep = () => stack.push([m, clip]);
  const back = () => { if (stack.length) [m, clip] = stack.pop(); };
  ops.fnArray.forEach((fn, i) => {
    const args = ops.argsArray[i];
    switch (fn) {
      case OPS.save: keep(); break;
      case OPS.restore: back(); break;
      case OPS.transform: m = times(m, args); break;
      case OPS.paintFormXObjectBegin:
        keep();
        if (args[0]) m = times(m, args[0]);
        if (args[1]) clip = overlap(clip, around(m, args[1]));
        break;
      case OPS.paintFormXObjectEnd: back(); break;
      case OPS.clip: case OPS.eoClip: clipping = true; break;
      case OPS.constructPath:
        if (clipping && args[2]) clip = overlap(clip, around(m, args[2]));
        clipping = false;
        break;
      case OPS.paintImageXObject: case OPS.paintInlineImageXObject:
        found.push({ id: typeof args[0] === 'string' ? args[0] : '', box: overlap(clip, around(m, [0, 0, 1, 1])) });
        break;
      default:
    }
  });
  return found.filter(({ box }) => area(box) > 0);
}

/** Joins images that lie over each other or are strips of one picture. */
function join(boxes) {
  const out = [];
  for (let box of boxes) {
    for (let i = 0; i < out.length; i++) {
      const other = out[i];
      const strips = Math.abs(box[0] - other[0]) < 1 && Math.abs(box[2] - other[2]) < 1 && Math.min(Math.abs(box[1] - other[3]), Math.abs(other[1] - box[3])) < 0.6;
      if (strips || area(overlap(box, other)) > 0.1 * Math.min(area(box), area(other))) {
        box = both(box, other);
        out.splice(i, 1);
        i = -1;
      }
    }
    out.push(box);
  }
  return out;
}

/**
 * Finds the pictures in a PDF, given as an ArrayBuffer. `describe` is the core's Pictures.describe and returns their
 * names. Returns { blob, page, label, caption, near } for each one, in reading order.
 */
export async function pdfPictures(data, describe, progress = () => {}) {
  const pdfjs = await import('./pdfjs/pdf.min.mjs');
  pdfjs.GlobalWorkerOptions.workerSrc = new URL('./pdfjs/pdf.worker.min.mjs', import.meta.url).href;
  const task = pdfjs.getDocument({ data, isEvalSupported: false, verbosity: 0 });
  try {
    const file = await task.promise;
    const count = Math.min(PAGES, file.numPages);
    const pages = [];
    const seen = new Map();
    const layout = [];
    for (let n = 1; n <= count; n++) {
      progress(n, count * 2);
      const page = await file.getPage(n);
      const view = page.getViewport({ scale: 1 });
      const list = images(await page.getOperatorList(), pdfjs.OPS, [0, 0, view.width, view.height], view.transform);
      const runs = [];
      for (const item of (await page.getTextContent()).items) {
        if (!item.str?.trim()) continue;
        const m = times(view.transform, item.transform);
        if (Math.abs(m[1]) > Math.abs(m[0]) * 0.2) continue; // Text on its side.
        const high = item.height || Math.hypot(m[2], m[3]), width = item.width;
        // A run can hold several captions with wide gaps between them.
        const parts = item.str.matchAll(/\S+(?:\s{1,2}\S+)*\s?/g);
        for (const part of parts) {
          const left = m[4] + width * part.index / item.str.length;
          runs.push([left, m[5] - high * 0.8, left + width * part[0].trimEnd().length / item.str.length, m[5] + high * 0.2, part[0]]);
        }
      }
      // The page's own background, with the text on top of it.
      const words = box => runs.reduce((sum, run) => sum + (area(overlap(run, box)) > 0 ? run[4].length : 0), 0);
      const kept = list.filter(({ box }) => area(box) < 0.6 * view.width * view.height || words(box) < 200);
      for (const id of new Set(kept.map(image => image.id).filter(Boolean))) seen.set(id, (seen.get(id) ?? 0) + 1);
      pages.push({ n, view, list: kept });
      for (const run of runs) layout.push(['T', n, ...run.slice(0, 4).map(value => value.toFixed(1)), run[4].replace(/[\t\n]/g, ' ')].join('\t'));
      page.cleanup();
    }
    const found = [];
    for (const { n, view, list } of pages) {
      // The same image on many pages is a logo or a border.
      const boxes = join(list.filter(({ id }) => !(seen.get(id) > 2)).map(image => image.box))
        .filter(box => box[2] - box[0] >= SMALL && box[3] - box[1] >= SMALL)
        .sort((a, b) => Math.abs(a[1] - b[1]) > 20 ? a[1] - b[1] : a[0] - b[0]);
      for (const box of boxes) if (found.length < MOST) found.push({ n, view, box });
    }
    if (!found.length) return [];
    const names = describe([...found.map(({ n, box }) => ['P', n, ...box.map(value => value.toFixed(1))].join('\t')), ...layout].join('\n'));
    const out = [];
    let drawn = 0, canvas = null;
    for (const [i, { n, box }] of found.entries()) {
      if (drawn !== n) {
        progress(count + n, count * 2);
        const page = await file.getPage(n);
        const viewport = page.getViewport({ scale: SCALE });
        canvas = document.createElement('canvas');
        canvas.width = Math.round(viewport.width);
        canvas.height = Math.round(viewport.height);
        await page.render({ canvas, viewport }).promise;
        page.cleanup();
        drawn = n;
      }
      const [x, y] = [Math.round(box[0] * SCALE), Math.round(box[1] * SCALE)];
      const wide = Math.round((box[2] - box[0]) * SCALE), high = Math.round((box[3] - box[1]) * SCALE);
      const small = Math.min(1, SIDE / Math.max(wide, high));
      const cut = document.createElement('canvas');
      cut.width = Math.max(1, Math.round(wide * small));
      cut.height = Math.max(1, Math.round(high * small));
      cut.getContext('2d').drawImage(canvas, x, y, wide, high, 0, 0, cut.width, cut.height);
      out.push({ blob: await new Promise(resolve => cut.toBlob(resolve, 'image/jpeg', 0.85)), page: n, ...names[i] });
    }
    return out;
  } finally {
    await task.destroy();
  }
}
