// Tests for lib/wake.js: node test/wake.test.js
const assert = require('assert');
const crypto = require('crypto');
const { EventEmitter } = require('events');
const { linkHash, wake } = require('../lib/wake');

const key = 'ab'.repeat(32);
assert.equal(linkHash(key), crypto.createHash('sha256').update(key).digest('hex'));
assert.match(linkHash(key), /^[0-9a-f]{64}$/);

// fake https.request: records the body, answers 200 {"ok":true,"sent":1}
let sentBody = null;
const fake = (status, answer) => (url, opts, cb) => {
  const req = new EventEmitter();
  req.destroy = () => {};
  req.end = body => {
    sentBody = JSON.parse(body);
    const res = new EventEmitter(); res.statusCode = status;
    cb(res);
    res.emit('data', JSON.stringify(answer)); res.emit('end');
  };
  return req;
};

(async () => {
  let r = await wake(key, { request: fake(200, { ok: true, sent: 1 }) });
  assert.equal(r.ok, true); assert.equal(r.sent, 1);
  assert.deepEqual(sentBody, { link: linkHash(key) });
  assert.ok(!JSON.stringify(sentBody).includes(key), 'the key itself is never sent');

  r = await wake('', { request: fake(200, {}) });
  assert.equal(r.skipped, 'not linked');

  const failing = () => { const req = new EventEmitter(); req.destroy = () => {}; req.end = () => req.emit('error', new Error('offline')); return req; };
  r = await wake(key, { request: failing });
  assert.equal(r.ok, false); assert.equal(r.error, 'offline');
  console.log('wake: all tests passed');
})();
