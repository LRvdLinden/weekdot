'use strict';

// Weekdot Homey app 1.1.2: when a Flow queues an event for Weekdot ("Add an event to a calendar"), ask
// beheer.weekdot.com to send a silent push to the Apple devices linked to this Homey right away, so Weekdot picks the
// event up within minutes instead of at the hourly wake-up. Only a SHA-256 of the pairing key is sent (never the key
// itself); beheer knows the same hash from the Weekdot app. Android has no push: Weekdot for Android checks every 15
// minutes on its own.

const crypto = require('crypto');
const https = require('https');

const WAKE_URL = 'https://beheer.weekdot.com/api/homey/wake';

/** SHA-256 (hex) of the pairing key, as Weekdot computes it. */
function linkHash(key) {
  return crypto.createHash('sha256').update(String(key), 'utf8').digest('hex');
}

/** POST {"link": hash}; resolves with the parsed answer, never rejects (a failed wake-up is not an error). */
function wake(key, { url = WAKE_URL, timeout = 10000, request = https.request } = {}) {
  return new Promise(resolve => {
    if (!key) return resolve({ ok: false, skipped: 'not linked' });
    const body = JSON.stringify({ link: linkHash(key) });
    try {
      const req = request(url, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', 'Content-Length': Buffer.byteLength(body) },
        timeout,
      }, res => {
        let data = '';
        res.on('data', c => { data += c; });
        res.on('end', () => {
          let parsed = null;
          try { parsed = JSON.parse(data); } catch (e) { /* ignore */ }
          resolve({ ok: res.statusCode === 200, status: res.statusCode, ...(parsed || {}) });
        });
      });
      req.on('timeout', () => { req.destroy(); resolve({ ok: false, error: 'timeout' }); });
      req.on('error', err => resolve({ ok: false, error: err.message }));
      req.end(body);
    } catch (err) {
      resolve({ ok: false, error: err.message });
    }
  });
}

module.exports = { linkHash, wake, WAKE_URL };
