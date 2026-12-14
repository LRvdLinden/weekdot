'use strict';

/**
 * The schedule Weekdot sends (today plus 1, 2 or 3 months as chosen in Weekdot; Weekdot 1.0.1 and older: 8 days) and helpers to read it in Homey's time zone.
 * Event: { id, title, emoji?, location?, start, end (ISO), allDay, startDay, endDay (yyyy-mm-dd, end exclusive),
 *          calendarId, calendar, color, free, travelMinutes?, call?, callUrl? }
 * call: the video-call service Weekdot found in the event (Weekdot 1.0.4+), callUrl only when details are shared.
 */
const MAX_EVENTS = 3000;
const str = (v, max = 300) => (typeof v === 'string' ? v.slice(0, max) : '');
const CALLS = {
  facetime: 'FaceTime', teams: 'Microsoft Teams', meet: 'Google Meet', zoom: 'Zoom', webex: 'Webex', whatsapp: 'WhatsApp',
  gotomeeting: 'GoTo Meeting', jitsi: 'Jitsi Meet', whereby: 'Whereby', slack: 'Slack Huddle', chime: 'Amazon Chime',
  ringcentral: 'RingCentral', bluejeans: 'BlueJeans', lifesize: 'Lifesize', dialpad: 'Dialpad', gather: 'Gather',
  discord: 'Discord', signal: 'Signal', telegram: 'Telegram', generic: 'Video',
};
const callLink = v => (typeof v === 'string' && /^(https:\/\/|facetime:)/i.test(v) ? v.slice(0, 500) : '');

class Agenda {
  constructor(homey) {
    this.homey = homey;
    this.data = homey.settings.get('schedule') || null;
  }

  /** Checks and stores a schedule from Weekdot. Returns the number of events. */
  store(body) {
    if (!body || typeof body !== 'object' || !Array.isArray(body.events)) throw new Error('bad_schedule');
    const events = body.events.slice(0, MAX_EVENTS).map(e => ({
      id: str(e.id, 200),
      title: str(e.title),
      emoji: str(e.emoji, 16),
      location: str(e.location),
      start: str(e.start, 40),
      end: str(e.end, 40),
      allDay: e.allDay === true,
      startDay: str(e.startDay, 10),
      endDay: str(e.endDay, 10),
      calendarId: str(e.calendarId, 200),
      calendar: str(e.calendar, 120),
      color: /^#[0-9a-fA-F]{6}$/.test(e.color || '') ? e.color : '#E8352F',
      free: e.free === true,
      travelMinutes: Number.isFinite(Number(e.travelMinutes)) ? Math.max(0, Math.min(600, Math.round(Number(e.travelMinutes)))) : 0,
      call: Object.prototype.hasOwnProperty.call(CALLS, e.call) ? e.call : '',
      callUrl: callLink(e.callUrl),
    })).filter(e => !Number.isNaN(Date.parse(e.start)) && !Number.isNaN(Date.parse(e.end)));
    let calendars = (Array.isArray(body.calendars) ? body.calendars : []).slice(0, 200).map(c => ({
      id: str(c.id, 200), title: str(c.title, 120), color: /^#[0-9a-fA-F]{6}$/.test(c.color || '') ? c.color : '#E8352F',
      // Weekdot 1.0.7+: whether events can be added to it, and its account (iCloud, Google, Weekdot …)
      writable: c.writable === true ? true : (c.writable === false ? false : undefined),
      source: str(c.source, 60),
    }));
    // Weekdot did not send its calendar list: use the calendars of the events
    if (!calendars.length) {
      const seen = new Map();
      for (const e of events) {
        if (e.calendarId && !seen.has(e.calendarId)) seen.set(e.calendarId, { id: e.calendarId, title: e.calendar || e.calendarId, color: e.color });
      }
      calendars = [...seen.values()].slice(0, 200);
    }
    this.data = {
      receivedAt: new Date().toISOString(),
      sentAt: str(body.sentAt, 40),
      device: str(body.device, 120) || 'Weekdot',
      appVersion: str(body.appVersion, 20),
      // Weekdot 1.0.6+ fetches events made in Flows ("Create an event") and adds them to the calendar
      // 1 = adds events from Flows; 2 (Weekdot 1.1.1 build 112 and later) = also deletes events
      outbox: Number.isInteger(body.outbox) && body.outbox > 0 ? Math.min(body.outbox, 9) : 0,
      from: str(body.from, 40),
      to: str(body.to, 40),
      // 1.1.6 (Weekdot 1.1.2 build 115+): days of history Weekdot sends (0, 7, 14 or 30), chosen in Weekdot
      historyDays: Number.isInteger(body.historyDays) ? Math.max(0, Math.min(30, body.historyDays)) : 0,
      calendars,
      events: events.sort((a, b) => Date.parse(a.start) - Date.parse(b.start)),
    };
    this._split = null;
    this.prune();
    this.homey.settings.set('schedule', this.data);
    return events.length;
  }

  clear() {
    this.data = null;
    this._split = null;
    this.homey.settings.unset('schedule');
  }

  /** Last day (yyyy-mm-dd) an event is on. */
  lastDayOf(e) {
    if (e.allDay) {
      const [y, m, d] = String(e.endDay || e.startDay).split('-').map(Number);
      return new Date(Date.UTC(y, m - 1, d - 1)).toISOString().slice(0, 10);
    }
    return this.dayKey(new Date(Math.max(Date.parse(e.start), Date.parse(e.end) - 1)));
  }

  /** Days of history kept on Homey (0 = none, like before 1.1.6). */
  get historyDays() { return (this.data && this.data.historyDays) || 0; }

  /** First day (yyyy-mm-dd) with known events: today minus the history days. */
  get firstDay() {
    const today = this.dayKey(new Date());
    const [y, m, d] = today.split('-').map(Number);
    return new Date(Date.UTC(y, m - 1, d - this.historyDays)).toISOString().slice(0, 10);
  }

  /**
   * 1.1.6: removes what is older than the chosen history, also when Weekdot has not sent anything for a while.
   * Returns true when something was removed.
   */
  prune() {
    if (!this.data || !Array.isArray(this.data.events)) return false;
    const first = this.firstDay;
    const before = this.data.events.length;
    this.data.events = this.data.events.filter(e => this.lastDayOf(e) >= first);
    this._split = null;
    return this.data.events.length !== before;
  }

  /** Splits the events in history (ended before today) and current ones; cached per day and schedule. */
  _parts() {
    const today = this.dayKey(new Date());
    const all = (this.data && this.data.events) || [];
    if (this._split && this._split.today === today && this._split.all === all) return this._split;
    const first = this.firstDay;
    const current = [], history = [];
    for (const e of all) {
      const last = this.lastDayOf(e);
      if (last >= today) current.push(e);
      else if (last >= first) history.push(e);
    }
    this._split = { today, all, current, history, kept: history.concat(current) };
    return this._split;
  }

  /** Events from today on (also the ones of today that are over), like before 1.1.6: Flows, tokens, timers. */
  get events() { return this._parts().current; }

  /** 1.1.6: the history plus the events from today on, for the dashboard widgets. */
  get allEvents() { return this._parts().kept; }
  get calendars() {
    const list = (this.data && this.data.calendars) || [];
    if (list.length) return list;
    // older schedules without a calendar list: use the calendars of the events
    const seen = new Map();
    for (const e of this.events) {
      if (e.calendarId && !seen.has(e.calendarId)) seen.set(e.calendarId, { id: e.calendarId, title: e.calendar || e.calendarId, color: e.color });
    }
    return [...seen.values()];
  }

  // ---- time helpers (Homey's time zone) ----
  get timeZone() { return this.homey.clock.getTimezone(); }

  /** yyyy-mm-dd of a moment in Homey's time zone. */
  dayKey(date, offsetDays = 0) {
    const d = new Date(date.getTime() + offsetDays * 86400000);
    const p = new Intl.DateTimeFormat('en-CA', { timeZone: this.timeZone, year: 'numeric', month: '2-digit', day: '2-digit' }).formatToParts(d);
    const get = t => (p.find(x => x.type === t) || {}).value;
    return `${get('year')}-${get('month')}-${get('day')}`;
  }

  /** HH:MM of a moment in Homey's time zone. */
  time(date) {
    const p = new Intl.DateTimeFormat('en-GB', { timeZone: this.timeZone, hour: '2-digit', minute: '2-digit', hourCycle: 'h23' }).formatToParts(date);
    const get = t => (p.find(x => x.type === t) || {}).value;
    return `${get('hour')}:${get('minute')}`;
  }

  /** Minutes since midnight in Homey's time zone. */
  minuteOfDay(date) {
    const [h, m] = this.time(date).split(':').map(Number);
    return h * 60 + m;
  }

  /** Last day (yyyy-mm-dd) included in the schedule from Weekdot, or '' without a schedule. */
  get lastDay() {
    const to = this.data && Date.parse(this.data.to);
    if (!to || Number.isNaN(to)) return '';
    return this.dayKey(new Date(to - 1));
  }

  /** Is the day yyyy-mm-dd inside the period Weekdot sent? */
  covers(day) {
    const last = this.lastDay;
    return !!last && day <= last;
  }

  /** Number of days from today that Weekdot sent (today included). */
  daysCovered(now = new Date()) {
    const last = this.lastDay;
    if (!last) return 0;
    let n = 0;
    while (n < 400 && this.dayKey(now, n) <= last) n += 1;
    return n;
  }

  /** Does the event cover (part of) the day yyyy-mm-dd? */
  onDay(e, day) {
    if (e.allDay) return e.startDay <= day && day < e.endDay;
    const first = this.dayKey(new Date(e.start));
    const last = this.dayKey(new Date(Math.max(Date.parse(e.start), Date.parse(e.end) - 1)));
    return first <= day && day <= last;
  }

  isNow(e, now = new Date()) {
    if (e.allDay) return this.onDay(e, this.dayKey(now));
    return Date.parse(e.start) <= now.getTime() && now.getTime() < Date.parse(e.end);
  }

  /** Does the event match the Flow arguments (calendar and optional word in the title)? */
  matches(e, args = {}) {
    const cal = args.calendar && args.calendar.id;
    if (cal && cal !== '*' && e.calendarId !== cal) return false;
    const word = (args.keyword || '').trim().toLowerCase();
    if (word && !(`${e.title} ${e.emoji}`).toLowerCase().includes(word)) return false;
    return true;
  }

  eventsOn(day, { allDay = true } = {}) {
    return this.events.filter(e => this.onDay(e, day) && (allDay || !e.allDay));
  }

  next(args = {}, now = new Date()) {
    return this.events.find(e => !e.allDay && Date.parse(e.start) > now.getTime() && this.matches(e, args)) || null;
  }

  /** "3 events: 09:30 Stand-up, 12:30 Lunch, …" in Homey's language. */
  summary(list) {
    const t = (k, tags) => this.homey.__(k, tags);
    if (!list.length) return t('agenda.none');
    const items = list.map(e => `${e.allDay ? t('agenda.all_day') : this.time(new Date(e.start))} ${e.emoji ? `${e.emoji} ` : ''}${e.title}`.trim());
    return list.length === 1 ? t('agenda.one', { list: items[0] }) : t('agenda.many', { count: list.length, list: items.join(', ') });
  }

  /** Name of the video-call service of an event ('' without a call). */
  callName(e) { return e && e.call ? CALLS[e.call] || '' : ''; }

  /** Time to leave (HH:MM) for an event with travel time, else ''. */
  leaveTime(e) {
    if (!e || e.allDay || !e.travelMinutes) return '';
    return this.time(new Date(Date.parse(e.start) - e.travelMinutes * 60000));
  }

  /** Is the event a timed event that blocks time (not all-day, not "free")? */
  isBusy(e) { return !e.allDay && !e.free; }

  /** First timed event of a day (yyyy-mm-dd) that starts that day and matches the arguments. */
  firstOfDay(day, args = {}) {
    return this.events.find(e => !e.allDay && this.dayKey(new Date(e.start)) === day && this.matches(e, args)) || null;
  }

  /** Flow tokens of one event. */
  tokens(e) {
    return {
      title: e.title,
      emoji: e.emoji || '',
      location: e.location || '',
      calendar: e.calendar || '',
      start_time: e.allDay ? '' : this.time(new Date(e.start)),
      end_time: e.allDay ? '' : this.time(new Date(e.end)),
      all_day: e.allDay,
      call_service: this.callName(e),
      call_link: e.callUrl || '',
      travel_minutes: e.travelMinutes || 0,
      leave_time: this.leaveTime(e),
      // 1.1.3
      duration: this.duration(e),
      busy: this.isBusy(e),
    };
  }

  /** Length of an event in minutes (all-day: whole days). */
  duration(e) {
    return Math.max(0, Math.round((Date.parse(e.end) - Date.parse(e.start)) / 60000));
  }

  /** ISO week number of a date in Homey's time zone. */
  weekNumber(date = new Date()) {
    const [y, m, d] = this.dayKey(date).split('-').map(Number);
    const t = new Date(Date.UTC(y, m - 1, d));
    const dow = t.getUTCDay() || 7;
    t.setUTCDate(t.getUTCDate() + 4 - dow);
    const yearStart = new Date(Date.UTC(t.getUTCFullYear(), 0, 1));
    return Math.ceil(((t - yearStart) / 86400000 + 1) / 7);
  }

  /** 1.1.3: does an event's title, location or calendar contain the text (case-insensitive)? */
  propertyContains(e, property, value) {
    const v = String(value || '').trim().toLowerCase();
    if (!v) return false;
    const field = property === 'location' ? e.location : property === 'calendar' ? e.calendar : `${e.title} ${e.emoji}`;
    return String(field || '').toLowerCase().includes(v);
  }

  agendaTokens(list) {
    const first = list.find(e => !e.allDay) || list[0];
    return {
      count: list.length,
      summary: this.summary(list),
      first_title: first ? first.title : '',
      first_time: first && !first.allDay ? this.time(new Date(first.start)) : '',
    };
  }
}

module.exports = Agenda;
