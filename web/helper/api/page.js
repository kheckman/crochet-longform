// Downloads one public web page for crochet.heckman.party and returns its HTML. Keeps nothing.
import dns from 'node:dns';
import https from 'node:https';
import net from 'node:net';
import zlib from 'node:zlib';

const ORIGIN = 'https://crochet.heckman.party';
const MAX_DOWNLOAD = 8 * 1024 * 1024;
const MAX_REPLY = 4_000_000; // Vercel refuses replies over 4.5 MB.
const MAX_REDIRECTS = 5;
const DEADLINE = 15_000;

class Problem extends Error {
  constructor(code, status = 422) { super(code); this.code = code; this.status = status; }
}

// ---- Only public addresses -------------------------------------------------------

const blocked = new net.BlockList();
for (const [range, bits] of [['0.0.0.0', 8], ['10.0.0.0', 8], ['100.64.0.0', 10], ['127.0.0.0', 8], ['169.254.0.0', 16],
  ['172.16.0.0', 12], ['192.0.0.0', 24], ['192.0.2.0', 24], ['192.88.99.0', 24], ['192.168.0.0', 16], ['198.18.0.0', 15],
  ['198.51.100.0', 24], ['203.0.113.0', 24], ['224.0.0.0', 4], ['240.0.0.0', 4]]) blocked.addSubnet(range, bits, 'ipv4');
for (const [range, bits] of [['2001::', 23], ['2001:db8::', 32], ['2002::', 16], ['3fff::', 20]]) blocked.addSubnet(range, bits, 'ipv6');
const global6 = new net.BlockList();
global6.addSubnet('2000::', 3, 'ipv6');

export function isPublic(address) {
  if (net.isIPv4(address)) return !blocked.check(address, 'ipv4');
  return net.isIPv6(address) && global6.check(address, 'ipv6') && !blocked.check(address, 'ipv6');
}

/** Checks the address that is actually connected to, so a name cannot change between check and use. */
function lookup(host, options, done) {
  dns.lookup(host, { all: true, family: options.family }, (error, found) => {
    if (error) { done(error); return; }
    const usable = found.filter(item => isPublic(item.address));
    if (!usable.length) { done(new Problem('address')); return; }
    if (options.all) done(null, usable);
    else done(null, usable[0].address, usable[0].family);
  });
}

export function check(address) {
  let url;
  try { url = new URL(address); } catch { throw new Problem('address'); }
  if (url.protocol === 'http:') url.protocol = 'https:';
  if (url.protocol !== 'https:' || url.port || url.username || url.password
    || net.isIP(url.hostname.replace(/^\[|\]$/g, '')) || !url.hostname.includes('.')) throw new Problem('address');
  return url;
}

// ---- Download --------------------------------------------------------------------

function get(url, signal) {
  return new Promise((resolve, reject) => {
    const request = https.get(url, {
      lookup, signal,
      headers: {
        'User-Agent': 'Mozilla/5.0 (compatible; CrochetLongform/1.0; +https://crochet.heckman.party)',
        Accept: 'text/html,application/xhtml+xml', 'Accept-Language': 'en-US,en;q=0.8', 'Accept-Encoding': 'gzip, br',
      },
    }, response => {
      const { statusCode: status, headers } = response;
      if (status >= 300 && status < 400 && headers.location) {
        response.destroy();
        resolve({ next: headers.location });
        return;
      }
      const type = (headers['content-type'] ?? '').toLowerCase();
      if (status !== 200 || (type && !type.includes('html'))) {
        response.destroy();
        reject(new Problem(status !== 200 ? 'refused' : type.includes('pdf') ? 'pdf' : 'type'));
        return;
      }
      const coding = headers['content-encoding'];
      const body = coding === 'gzip' ? response.pipe(zlib.createGunzip())
        : coding === 'br' ? response.pipe(zlib.createBrotliDecompress()) : response;
      const parts = [];
      let size = 0;
      response.on('error', reject);
      body.on('error', reject);
      body.on('data', part => {
        // Counted after unpacking, so a small file cannot expand without limit.
        size += part.length;
        if (size > MAX_DOWNLOAD) { request.destroy(); reject(new Problem('size')); return; }
        parts.push(part);
      });
      body.on('end', () => resolve({ html: decode(Buffer.concat(parts), type) }));
    });
    request.on('error', reject);
  });
}

function decode(bytes, type) {
  const named = /charset\s*=\s*["']?([\w-]+)/i;
  const label = (type.match(named) ?? bytes.subarray(0, 2048).toString('latin1').match(named))?.[1] ?? 'utf-8';
  try { return new TextDecoder(label).decode(bytes); } catch { return new TextDecoder().decode(bytes); }
}

/** Drops scripts, styles and pictures. Recipe data (ld+json) is a script the site needs. */
export function slim(html) {
  const lower = html.toLowerCase();
  let out = '';
  let from = 0;
  const opening = /<(script|style|svg)[\s>]|<!--/g;
  for (let found; (found = opening.exec(lower));) {
    const tag = found[1];
    const close = tag ? `</${tag}` : '-->';
    const own = lower.indexOf('>', found.index);
    if (tag === 'svg' && lower[own - 1] === '/') {
      // <svg ... /> has no closing tag, so nothing after it belongs to it.
      out += html.slice(from, found.index);
      from = own + 1;
      opening.lastIndex = from;
      continue;
    }
    let end = lower.indexOf(close, found.index + 4);
    if (end < 0) end = lower.length;
    else end = tag ? (lower.indexOf('>', end) + 1 || lower.length) : end + 3;
    const head = lower.slice(found.index, found.index + 300);
    const keep = tag === 'script' && head.slice(0, head.indexOf('>') + 1).includes('ld+json');
    out += html.slice(from, keep ? end : found.index);
    from = end;
    opening.lastIndex = end;
  }
  return out + html.slice(from);
}

export async function fetchPage(address) {
  const signal = AbortSignal.timeout(DEADLINE);
  let url = check(address);
  for (let i = 0; i <= MAX_REDIRECTS; i++) {
    const { next, html } = await get(url, signal);
    if (next === undefined) {
      const page = slim(html);
      if (Buffer.byteLength(page) > MAX_REPLY) throw new Problem('size');
      return page;
    }
    url = check(new URL(next, url).href);
  }
  throw new Problem('refused');
}

export default async function handler(request, response) {
  response.setHeader('Vary', 'Origin');
  response.setHeader('Cache-Control', 'no-store');
  if (request.headers.origin !== ORIGIN) {
    response.status(403).json({ problem: 'origin' });
    return;
  }
  response.setHeader('Access-Control-Allow-Origin', ORIGIN);
  if (request.method === 'OPTIONS') {
    response.setHeader('Access-Control-Allow-Methods', 'POST');
    response.setHeader('Access-Control-Allow-Headers', 'Content-Type');
    response.setHeader('Access-Control-Max-Age', '86400');
    response.status(204).end();
    return;
  }
  if (request.method !== 'POST') {
    response.status(405).json({ problem: 'method' });
    return;
  }
  try {
    const address = request.body?.url;
    if (typeof address !== 'string' || address.length > 4000) throw new Problem('address', 400);
    response.status(200).json({ html: await fetchPage(address) });
  } catch (error) {
    // The address is not logged.
    const known = error instanceof Problem;
    response.status(known ? error.status : 502).json({ problem: known ? error.code : 'offline' });
  }
}
