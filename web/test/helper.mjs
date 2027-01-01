// Checks the helper's safety rules without using the network.
import assert from 'node:assert/strict';
import handler, { check, isPublic, slim } from '../helper/api/page.js';

for (const ip of ['127.0.0.1', '10.1.2.3', '169.254.169.254', '172.31.0.1', '192.168.1.1', '100.64.0.1', '0.0.0.0', '::1', '::',
  'fe80::1', 'fd00::1', '::ffff:127.0.0.1', '::ffff:7f00:1', '64:ff9b::7f00:1', '2002:7f00:1::', '2001:db8::1', 'nonsense']) assert.equal(isPublic(ip), false, ip);
for (const ip of ['8.8.8.8', '172.32.0.1', '2606:4700::1111', '2a00:1450:4001::5']) assert.equal(isPublic(ip), true, ip);
for (const bad of ['ftp://a.com', 'https://127.0.0.1/', 'https://2130706433/', 'https://0x7f.1/', 'https://[::1]/', 'https://localhost/',
  'https://a.com:8443/', 'https://u:p@a.com/', 'file:///etc/passwd', 'x', '']) assert.throws(() => check(bad), undefined, bad);
assert.equal(check('http://example.com/a?b=1').href, 'https://example.com/a?b=1');
assert.equal(slim('a<script>x("</div>")</script>b<!-- c -->d<STYLE a=1>e</STYLE >f<svg><path/></svg>g'), 'abdfg');
assert.equal(slim('a<svg class=i />b<svg><path/></svg>c'), 'abc');
assert.equal(slim('<script type="application/ld+json">{"a":1}</script><script>no'), '<script type="application/ld+json">{"a":1}</script>');

async function call(method, origin, body) {
  const reply = { headers: {}, setHeader(k, v) { this.headers[k] = v; }, status(s) { this.code = s; return this; }, json(b) { this.body = b; }, end() {} };
  await handler({ method, headers: { origin }, body }, reply);
  return reply;
}
const site = 'https://crochet.heckman.party';
assert.equal((await call('POST', 'https://evil.example', { url: 'https://example.com' })).code, 403);
assert.equal((await call('POST', undefined, {})).code, 403);
assert.equal((await call('OPTIONS', site)).code, 204);
assert.equal((await call('GET', site)).code, 405);
assert.deepEqual((await call('POST', site, { url: 'https://192.168.0.1/' })).body, { problem: 'address' });
assert.equal((await call('POST', site)).code, 400);
assert.deepEqual((await call('POST', site, { url: 'https://localhost.localdomain/' })).body.html, undefined);
console.log('Helper checks passed');
