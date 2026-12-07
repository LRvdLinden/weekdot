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
      outbox: body.outbox === 1 ? 1 : 0,
      from: str(body.from, 40),
      to: str(body.to, 40),
      calendars,
      events: events.sort((a, b) => Date.parse(a.start) - Date.parse(b.start)),
    };
    this.homey.settings.set('schedule', this.data);
    return events.length;
  }

  clear() {
    this.data = null;
    this.homey.settings.unset('schedule');
  }

  get events() { return (this.data && this.data.events) || []; }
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
    };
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
