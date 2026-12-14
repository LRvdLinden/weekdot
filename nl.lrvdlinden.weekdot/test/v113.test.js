// Tests for 1.1.3 (outbox deletes, agenda helpers): node test/v113.test.js
const assert = require('assert');
const Outbox = require('../lib/outbox');
const Agenda = require('../lib/agenda');

const mkHomey = () => {
  const st = {};
  return {
    settings: { get: k => st[k], set: (k, v) => { st[k] = JSON.parse(JSON.stringify(v)); }, unset: k => { delete st[k]; } },
    clock: { getTimezone: () => 'Europe/Amsterdam' },
    __: (k, o) => (o ? `${k} ${JSON.stringify(o)}` : k),
  };
};

// outbox: delete items
const h = mkHomey();
const ob = new Outbox(h);
ob.add({ calendarId: 'c1', calendar: 'Werk', title: 'Lunch', date: 'tomorrow', time: '12:30' });
const del = ob.addDelete({ calendarId: '*', title: 'Schoonmaak', date: '' });
assert.equal(del.kind, 'delete'); assert.equal(del.day, ''); assert.equal(del.calendarId, '*');
assert.throws(() => ob.addDelete({ calendarId: 'c1', title: '  ' }), /errors.no_title/);
assert.throws(() => ob.addDelete({ calendarId: 'c1', title: 'x', date: 'gisteren?' }), /errors.bad_date/);
const withDay = ob.addDelete({ calendarId: 'c1', title: 'Gym', date: '2026-12-24' });
assert.equal(withDay.day, '2026-12-24');

// an old Weekdot (version 1) never gets delete items, so it can't add them as events
let got = ob.claim('iPhone', 1);
assert.equal(got.length, 1); assert.equal(got[0].title, 'Lunch');
got = ob.claim('iPad', 2);     // the lunch is reserved for the iPhone for 5 minutes
assert.deepEqual(got.map(x => x.kind), ['delete', 'delete']);
const done = ob.complete([{ id: del.id, ok: true, count: 3 }, { id: withDay.id, ok: false, error: 'nope' }]);
assert.equal(done.length, 2);
assert.equal(done.find(d => d.item.id === del.id).count, 3);
assert.equal(done.find(d => d.item.id === withDay.id).ok, false);
assert.equal(ob.items.length, 1);

// agenda helpers
const ag = new Agenda(mkHomey());
const e = { title: 'Overleg', emoji: '💼', location: 'Kantoor Apeldoorn', calendar: 'Werk', start: '2026-12-14T09:00:00Z', end: '2026-12-14T10:30:00Z', allDay: false, free: false };
assert.equal(ag.duration(e), 90);
assert.equal(ag.propertyContains(e, 'location', 'kantoor'), true);
assert.equal(ag.propertyContains(e, 'location', 'thuis'), false);
assert.equal(ag.propertyContains(e, 'calendar', 'wer'), true);
assert.equal(ag.propertyContains(e, 'title', 'overleg'), true);
assert.equal(ag.propertyContains(e, 'title', ''), false);
assert.equal(ag.weekNumber(new Date('2026-12-14T12:00:00Z')), 51);
assert.equal(ag.weekNumber(new Date('2027-01-01T12:00:00Z')), 53);
assert.equal(ag.tokens(e).duration, 90); assert.equal(ag.tokens(e).busy, true);

// store: outbox version
ag.store({ events: [], outbox: 2 }); assert.equal(ag.data.outbox, 2);
ag.store({ events: [], outbox: 1 }); assert.equal(ag.data.outbox, 1);
ag.store({ events: [] }); assert.equal(ag.data.outbox, 0);
console.log('v113: all tests passed');
