// Tests for 1.1.6 (history from Weekdot, pruning): node test/v116.test.js
const assert = require('assert');
const Agenda = require('../lib/agenda');

const mkHomey = () => {
  const st = {};
  return {
    settings: { get: k => st[k], set: (k, v) => { st[k] = JSON.parse(JSON.stringify(v)); }, unset: k => { delete st[k]; } },
    clock: { getTimezone: () => 'Europe/Amsterdam' },
    __: k => k,
  };
};
const DAY = 86400000;
const now = Date.now();
const iso = ms => new Date(ms).toISOString();
const ag = new Agenda(mkHomey());
const day = off => ag.dayKey(new Date(now), off);
const timed = (id, offDays, hours = 1) => ({ id, title: id, start: iso(now + offDays * DAY), end: iso(now + offDays * DAY + hours * 3600000), allDay: false });
const allDay = (id, offDays) => ({ id, title: id, start: iso(now), end: iso(now), allDay: true, startDay: day(offDays), endDay: day(offDays + 1) });
const events = [timed('old40', -40), timed('h20', -20), timed('h10', -10), allDay('ad5', -5), timed('h3', -3), timed('future', 2), allDay('adToday', 0)];

// Weekdot sends 14 days of history: 40 and 20 days ago are dropped, the rest kept
ag.store({ events, historyDays: 14, from: iso(now - 14 * DAY), to: iso(now + 30 * DAY) });
assert.equal(ag.historyDays, 14);
assert.deepEqual(ag.allEvents.map(e => e.id).sort(), ['ad5', 'adToday', 'future', 'h10', 'h3'].sort());
// Flows, tokens and timers only see today and later, as before 1.1.6
assert.deepEqual(ag.events.map(e => e.id).sort(), ['adToday', 'future'].sort());
assert.equal(ag.firstDay, day(-14));

// an older Weekdot (no historyDays): nothing from before today is kept
ag.store({ events, from: iso(now), to: iso(now + 30 * DAY) });
assert.equal(ag.historyDays, 0);
assert.deepEqual(ag.allEvents.map(e => e.id).sort(), ['adToday', 'future'].sort());

// values are clamped
ag.store({ events: [], historyDays: 99 }); assert.equal(ag.historyDays, 30);
ag.store({ events: [], historyDays: -3 }); assert.equal(ag.historyDays, 0);
ag.store({ events: [], historyDays: '7' }); assert.equal(ag.historyDays, 0);

// prune: Weekdot was quiet; the history keeps only the chosen days
ag.store({ events, historyDays: 7 });
assert.deepEqual(ag.allEvents.map(e => e.id).sort(), ['ad5', 'adToday', 'future', 'h3'].sort());
ag.data.events.push(timed('stale', -9));
ag._split = null;
assert.equal(ag.prune(), true);
assert.ok(!ag.data.events.some(e => e.id === 'stale'));
assert.equal(ag.prune(), false);
console.log('v116: all tests passed');
