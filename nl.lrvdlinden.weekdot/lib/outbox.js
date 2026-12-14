'use strict';

const crypto = require('crypto');

/**
 * Events made in a Flow ("Create an event"), waiting for Weekdot on an iPhone, iPad or Mac to add them to the chosen
 * calendar. Homey itself has no access to the calendars: Weekdot fetches this list when it syncs (POST /outbox),
 * adds the events and reports back (POST /outbox/done).
 *
 * Item: { id, calendarId, calendar, title, day (yyyy-mm-dd), time (HH:mm or ''), allDay, minutes, location, notes,
 *         timeZone, createdAt, claimedAt?, claimedBy? }
 */
const MAX_ITEMS = 50;
const EXPIRE = 2 * 24 * 3600 * 1000;   // not picked up within 2 days: reported as failed
const LEASE = 5 * 60 * 1000;            // a device that took an item has 5 minutes to add it

const WORDS = {
  today: ['today', 'vandaag', 'heute', "aujourd'hui", 'aujourd’hui', 'oggi', 'idag', 'i dag', 'hoy', 'сегодня', 'dzisiaj', 'dziś', '오늘', 'اليوم', 'now', 'nu', 'jetzt', 'maintenant', 'ora', 'nå', 'ahora', 'сейчас', 'teraz', '지금', 'الآن'],
  tomorrow: ['tomorrow', 'morgen', 'demain', 'domani', 'imorgon', 'i morgen', 'mañana', 'завтра', 'jutro', '내일', 'غدا', 'غداً'],
  now: ['now', 'nu', 'jetzt', 'maintenant', 'ora', 'nu', 'nå', 'ahora', 'сейчас', 'teraz', '지금', 'الآن'],
};

class Outbox {
  constructor(homey) {
    this.homey = homey;
  }

  get items() {
    const list = this.homey.settings.get('outbox');
    return Array.isArray(list) ? list : [];
  }

  save(list) {
    this.homey.settings.set('outbox', list);
  }

  /** Parts of "now" in Homey's time zone. */
  nowParts() {
    const tz = this.homey.clock.getTimezone();
    const f = new Intl.DateTimeFormat('en-GB', {
      timeZone: tz, year: 'numeric', month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit', hourCycle: 'h23',
    });
    const p = Object.fromEntries(f.formatToParts(new Date()).map(x => [x.type, x.value]));
    return { y: +p.year, m: +p.month, d: +p.day, hh: +p.hour, mm: +p.minute, tz };
  }

  static pad(n) { return String(n).padStart(2, '0'); }

  static validDay(y, m, d) {
    const t = new Date(Date.UTC(y, m - 1, d));
    return y >= 2000 && y <= 2100 && t.getUTCFullYear() === y && t.getUTCMonth() === m - 1 && t.getUTCDate() === d;
  }

  /**
   * "today", "tomorrow", "+3", "24-12-2026", "24/12/2026", "24.12.2026", "2026-12-24", or an ISO date-time
   * ("2026-12-24T18:30", the time is used when no time was given). Returns { day, time? } or null.
   */
  parseDate(text) {
    const s = String(text || '').trim().toLowerCase();
    const now = this.nowParts();
    const shift = n => {
      const t = new Date(Date.UTC(now.y, now.m - 1, now.d + n));
      return `${t.getUTCFullYear()}-${Outbox.pad(t.getUTCMonth() + 1)}-${Outbox.pad(t.getUTCDate())}`;
    };
    if (!s || WORDS.today.includes(s)) return { day: shift(0) };
    if (WORDS.tomorrow.includes(s)) return { day: shift(1) };
    let m = s.match(/^\+\s*(\d{1,3})$/);
    if (m) return { day: shift(Number(m[1])) };
    m = s.match(/^(\d{4})-(\d{1,2})-(\d{1,2})(?:[t ](\d{1,2}):(\d{2}))?/);
    if (m && Outbox.validDay(+m[1], +m[2], +m[3])) {
      return { day: `${m[1]}-${Outbox.pad(+m[2])}-${Outbox.pad(+m[3])}`, time: m[4] ? `${Outbox.pad(+m[4])}:${m[5]}` : undefined };
    }
    m = s.match(/^(\d{1,2})[-/.](\d{1,2})[-/.](\d{2}|\d{4})$/);
    if (m) {
      const y = m[3].length === 2 ? 2000 + Number(m[3]) : Number(m[3]);
      if (Outbox.validDay(y, +m[2], +m[1])) return { day: `${y}-${Outbox.pad(+m[2])}-${Outbox.pad(+m[1])}` };
    }
    return null;
  }

  /** "18:30", "6:30", "18.30", "6:30 pm", "1830", "now". Returns "HH:mm" or null. */
  parseTime(text) {
    const s = String(text || '').trim().toLowerCase();
    if (!s) return null;
    if (WORDS.now.includes(s)) {
      const n = this.nowParts();
      return `${Outbox.pad(n.hh)}:${Outbox.pad(n.mm)}`;
    }
    const m = s.match(/^(\d{1,2})(?:[:.h]?(\d{2}))?\s*(am|pm|a\.m\.|p\.m\.)?$/);
    if (!m) return null;
    let h = Number(m[1]);
    const min = m[2] ? Number(m[2]) : 0;
    if (m[3]) {
      if (h < 1 || h > 12) return null;
      const pm = m[3].startsWith('p');
      h = (h % 12) + (pm ? 12 : 0);
    }
    if (h > 23 || min > 59) return null;
    return `${Outbox.pad(h)}:${Outbox.pad(min)}`;
  }

  /** Adds an event to the list; throws a readable error when the input can't be used. */
  add({ calendarId, calendar, title, date, time, allDay = false, minutes, location, notes }) {
    const t = this.homey.__.bind(this.homey);
    const name = String(title || '').trim().slice(0, 300);
    if (!name) throw new Error(t('errors.no_title'));
    if (!calendarId) throw new Error(t('errors.no_calendar'));
    const d = this.parseDate(date);
    if (!d) throw new Error(t('errors.bad_date', { value: String(date || '') }));
    // no time (and no time in the date) = an all-day event
    const given = time !== undefined && time !== null ? String(time).trim() : '';
    let hm = '';
    if (given) {
      hm = this.parseTime(given);
      if (!hm) throw new Error(t('errors.bad_time', { value: given }));
    } else if (d.time && !allDay) {
      hm = d.time;
    }
    allDay = !hm;
    const list = this.items;
    if (list.length >= MAX_ITEMS) throw new Error(t('errors.outbox_full', { max: MAX_ITEMS }));
    const item = {
      id: crypto.randomUUID(),
      calendarId: String(calendarId).slice(0, 200),
      calendar: String(calendar || '').slice(0, 120),
      title: name,
      day: d.day,
      time: hm,
      allDay: !!allDay,
      minutes: allDay ? 0 : Math.max(1, Math.min(10080, Math.round(Number(minutes) || 60))),
      location: String(location || '').trim().slice(0, 300),
      notes: String(notes || '').trim().slice(0, 2000),
      timeZone: this.homey.clock.getTimezone(),
      createdAt: new Date().toISOString(),
    };
    list.push(item);
    this.save(list);
    return item;
  }

  /**
   * 1.1.3: events to delete. Weekdot deletes the events in the calendar (or any calendar with '*') whose title
   * contains the text, on the given day or, without a day, from today through the coming 3 months.
   */
  addDelete({ calendarId, calendar, title, date }) {
    const t = this.homey.__.bind(this.homey);
    const name = String(title || '').trim().slice(0, 300);
    if (!name) throw new Error(t('errors.no_title'));
    let day = '';
    if (String(date || '').trim()) {
      const d = this.parseDate(date);
      if (!d) throw new Error(t('errors.bad_date', { value: String(date || '') }));
      day = d.day;
    }
    const list = this.items;
    if (list.length >= MAX_ITEMS) throw new Error(t('errors.outbox_full', { max: MAX_ITEMS }));
    const item = {
      id: crypto.randomUUID(),
      kind: 'delete',
      calendarId: String(calendarId || '*').slice(0, 200),
      calendar: String(calendar || '').slice(0, 120),
      title: name,
      day,
      timeZone: this.homey.clock.getTimezone(),
      createdAt: new Date().toISOString(),
    };
    list.push(item);
    this.save(list);
    return item;
  }

  /**
   * Items for a device to handle (not taken by another device in the last 5 minutes). Marks them as taken.
   * Delete items only go to a Weekdot that can delete (version >= 2), so an older Weekdot never adds them as events.
   */
  claim(device, version = 1) {
    const now = Date.now();
    const list = this.items;
    const out = [];
    for (const it of list) {
      if (it.kind === 'delete' && !(version >= 2)) continue;
      const taken = it.claimedAt && now - Date.parse(it.claimedAt) < LEASE && it.claimedBy !== device;
      if (taken) continue;
      it.claimedAt = new Date(now).toISOString();
      it.claimedBy = device;
      out.push(it);
    }
    if (out.length) this.save(list);
    return out;
  }

  /** Removes the reported items; returns [{ item, ok, error }] for the triggers. */
  complete(results) {
    const byId = new Map((Array.isArray(results) ? results : []).filter(r => r && typeof r.id === 'string').map(r => [r.id, r]));
    const list = this.items;
    const done = [];
    const keep = [];
    for (const it of list) {
      const r = byId.get(it.id);
      if (r) {
        done.push({ item: it, ok: r.ok === true, error: typeof r.error === 'string' ? r.error.slice(0, 300) : '',
          count: Number.isFinite(Number(r.count)) ? Math.max(0, Math.round(Number(r.count))) : 0 });
      }
      else keep.push(it);
    }
    if (done.length) this.save(keep);
    return done;
  }

  /** Items nobody picked up within 2 days. */
  expire() {
    const now = Date.now();
    const list = this.items;
    const old = list.filter(it => now - Date.parse(it.createdAt) > EXPIRE);
    if (old.length) this.save(list.filter(it => !old.includes(it)));
    return old;
  }

  clear() {
    this.homey.settings.unset('outbox');
  }
}

module.exports = Outbox;
