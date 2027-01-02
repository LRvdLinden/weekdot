'use strict';

/**
 * Finds the events that were added, changed or deleted since the previous schedule of the same device.
 *
 * Weekdot (iPhone, iPad, Mac, Android) sends the whole period every time; nothing in the apps tells what changed.
 * So Homey keeps the last schedule of each device and compares:
 *   - The id of an event is "<event id>|<start>" (iOS) or "<event id>@<start>" (Android). A moved event gets a new id,
 *     so events that disappeared and appeared with the same base id are paired (by start) as one change.
 *   - The period moves every day: events that fall out of the new period (past days) are not "deleted", and events
 *     that come into it at the end are not "added". The same for calendars that were turned on or off for Homey.
 *   - The first schedule of a device is only stored. More than MAX_CHANGES changes at once (a setting changed in
 *     Weekdot, like hiding details or the number of months) are not reported either.
 *   - With two devices on the same shared calendar, a change is reported once: the last reported state of every event
 *     is kept for 14 days.
 */
const MAX_CHANGES = 30;
const MAX_DEVICES = 5;
const SEEN_DAYS = 14;
const FIELDS = ['title', 'location', 'start', 'end', 'allDay', 'calendarId'];

const base = id => {
  const s = String(id || '');
  const i = Math.max(s.lastIndexOf('|'), s.lastIndexOf('@'));
  return i > 0 ? s.slice(0, i) : s;
};
const compact = e => ({
  id: e.id, title: e.title, emoji: e.emoji || '', location: e.location || '', start: e.start, end: e.end,
  allDay: !!e.allDay, startDay: e.startDay, endDay: e.endDay, calendarId: e.calendarId, calendar: e.calendar || '',
});
const signature = e => FIELDS.map(f => String(e[f])).join('\u0001');
const inside = (e, from, to) => Date.parse(e.start) < to && Date.parse(e.end) > from;

class Changes {
  constructor(homey) {
    this.homey = homey;
    this.state = homey.settings.get('changes') || { devices: {}, seen: {} };
    if (!this.state.devices) this.state.devices = {};
    if (!this.state.seen) this.state.seen = {};
  }

  clear() {
    this.state = { devices: {}, seen: {} };
    this.homey.settings.unset('changes');
  }

  save(now = Date.now()) {
    // keep the most recent devices only
    const names = Object.keys(this.state.devices)
      .sort((a, b) => (this.state.devices[b].at || 0) - (this.state.devices[a].at || 0));
    for (const n of names.slice(MAX_DEVICES)) delete this.state.devices[n];
    const old = now - SEEN_DAYS * 86400000;
    for (const [k, v] of Object.entries(this.state.seen)) if (!v || v.at < old) delete this.state.seen[k];
    this.homey.settings.set('changes', this.state);
  }

  /**
   * Compares the new schedule (as stored by Agenda: events, calendars, from, to, device) with the previous one of the
   * same device. Returns { added: [e], changed: [{ before, after, fields }], deleted: [e], skipped } and remembers it.
   */
  compare(data, now = Date.now()) {
    const device = data.device || 'Weekdot';
    const prev = this.state.devices[device];
    const events = (data.events || []).map(compact);
    const calendars = (data.calendars || []).map(c => c.id);
    const from = Date.parse(data.from) || 0;
    const to = Date.parse(data.to) || Infinity;
    this.state.devices[device] = { at: now, from: data.from, to: data.to, calendars, events };
    const result = { added: [], changed: [], deleted: [], skipped: 0 };
    if (!prev) {
      this.save(now);
      return result;
    }
    const prevFrom = Date.parse(prev.from) || 0;
    const prevTo = Date.parse(prev.to) || Infinity;
    // only calendars that were sent both times (a calendar turned on or off for Homey is not a change)
    const both = new Set(calendars.filter(id => (prev.calendars || []).includes(id)));
    const usable = e => !both.size || both.has(e.calendarId);
    const before = (prev.events || []).filter(usable);
    const after = events.filter(usable);

    const afterById = new Map(after.map(e => [e.id, e]));
    const beforeIds = new Set(before.map(e => e.id));
    const changed = [];
    const lostOld = [];
    for (const o of before) {
      const n = afterById.get(o.id);
      if (n) {
        if (signature(o) !== signature(n)) changed.push([o, n]);
      } else if (inside(o, from, to) && Date.parse(o.end) > now) {
        lostOld.push(o); // gone from a period that is still sent, and not over yet
      }
    }
    const newOnes = after.filter(n => !beforeIds.has(n.id) && inside(n, prevFrom, prevTo));
    // a moved event: same base id, paired by start
    const byBase = new Map();
    for (const n of newOnes) {
      const k = base(n.id);
      if (!byBase.has(k)) byBase.set(k, []);
      byBase.get(k).push(n);
    }
    const sortStart = (a, b) => Date.parse(a.start) - Date.parse(b.start);
    for (const list of byBase.values()) list.sort(sortStart);
    const deleted = [];
    for (const o of lostOld.sort(sortStart)) {
      const list = byBase.get(base(o.id));
      if (list && list.length) changed.push([o, list.shift()]);
      else deleted.push(o);
    }
    const added = [...byBase.values()].flat();

    const total = added.length + changed.length + deleted.length;
    if (total > MAX_CHANGES) {
      // probably a setting in Weekdot (details hidden, other calendars); remember the new state without reporting
      for (const e of after) this.state.seen[e.id] = { s: signature(e), at: now };
      this.save(now);
      result.skipped = total;
      return result;
    }
    // report each change once, also when a second device sends the same change
    const seenAs = (id, s) => this.state.seen[id] && this.state.seen[id].s === s;
    for (const e of added) {
      const s = signature(e);
      if (!seenAs(e.id, s)) result.added.push(e);
      this.state.seen[e.id] = { s, at: now };
    }
    for (const [o, n] of changed) {
      const s = signature(n);
      if (!seenAs(n.id, s)) result.changed.push({ before: o, after: n, fields: FIELDS.filter(f => String(o[f]) !== String(n[f])) });
      this.state.seen[n.id] = { s, at: now };
      if (o.id !== n.id) this.state.seen[o.id] = { s: 'moved', at: now };
    }
    for (const e of deleted) {
      if (!seenAs(e.id, 'deleted') && !seenAs(e.id, 'moved')) result.deleted.push(e);
      this.state.seen[e.id] = { s: 'deleted', at: now };
    }
    this.save(now);
    return result;
  }
}

Changes.MAX_CHANGES = MAX_CHANGES;
Changes.base = base;
module.exports = Changes;
