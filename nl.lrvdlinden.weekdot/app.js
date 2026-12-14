'use strict';

const crypto = require('crypto');
const Homey = require('homey');
const Agenda = require('./lib/agenda');
const Outbox = require('./lib/outbox');
const { wake } = require('./lib/wake');
const Changes = require('./lib/changes');

const TICK = 30 * 1000;
const WIDGETS = ['next_event', 'free_busy', 'countdown', 'week', 'timeline', 'month', 'next_call', 'week_list', 'month_list'];
const MAX_LATE = 10 * 60 * 1000; // after a restart, do not fire triggers that are more than 10 minutes old

class WeekdotApp extends Homey.App {
  async onInit() {
    // 0.0.3 / 0.0.4 made a key of their own at start-up (without a linked device); that key blocked linking.
    if (this.homey.settings.get('pairingKey') && !this.homey.settings.get('pairedDevice')) {
      this.homey.settings.unset('pairingKey');
    }
    this.agenda = new Agenda(this.homey);
    this.outbox = new Outbox(this.homey);
    this.changes = new Changes(this.homey);
    this.lastTick = Date.now();
    this.fired = new Set();

    const flow = this.homey.flow;
    const calendarAutocomplete = async query => this.calendarChoices(query);

    this.started = flow.getTriggerCard('event_started');
    this.ended = flow.getTriggerCard('event_ended');
    this.startsIn = flow.getTriggerCard('event_starts_in');
    this.daysBefore = flow.getTriggerCard('event_days_before');
    this.atTime = flow.getTriggerCard('agenda_at_time');
    this.received = flow.getTriggerCard('schedule_received');
    // 1.0.5: video calls, first event of the day, time to leave
    this.callStartsIn = flow.getTriggerCard('call_starts_in');
    this.callStarted = flow.getTriggerCard('call_started');
    this.callEnded = flow.getTriggerCard('call_ended');
    this.firstStartsIn = flow.getTriggerCard('first_event_starts_in');
    this.leave = flow.getTriggerCard('time_to_leave');

    for (const card of [this.started, this.ended]) {
      card.registerRunListener(async (args, state) => this.agenda.matches(state.event, args));
      card.registerArgumentAutocompleteListener('calendar', calendarAutocomplete);
    }
    this.startsIn.registerRunListener(async (args, state) => Number(args.minutes) === state.minutes && this.agenda.matches(state.event, args));
    this.startsIn.registerArgumentAutocompleteListener('calendar', calendarAutocomplete);
    this.daysBefore.registerRunListener(async (args, state) => Number(args.days) === state.days && args.time === state.time
      && this.agenda.matches(state.event, args));
    this.daysBefore.registerArgumentAutocompleteListener('calendar', calendarAutocomplete);
    this.atTime.registerRunListener(async (args, state) => args.time === state.time);
    for (const card of [this.callStarted, this.callEnded]) {
      card.registerRunListener(async (args, state) => this.agenda.matches(state.event, args));
      card.registerArgumentAutocompleteListener('calendar', calendarAutocomplete);
    }
    for (const card of [this.callStartsIn, this.leave]) {
      card.registerRunListener(async (args, state) => Number(args.minutes) === state.minutes && this.agenda.matches(state.event, args));
      card.registerArgumentAutocompleteListener('calendar', calendarAutocomplete);
    }
    // "first event of the day" depends on the card's own filter, so every card only answers for its own filter
    this.firstKey = args => `${Number(args.minutes)}|${(args.calendar && args.calendar.id) || '*'}|${(args.keyword || '').trim().toLowerCase()}`;
    this.firstStartsIn.registerRunListener(async (args, state) => this.firstKey(args) === state.key);
    this.firstStartsIn.registerArgumentAutocompleteListener('calendar', calendarAutocomplete);
    // 1.1.1: an event was added, changed or deleted (state: the event; for "changed" also the previous version)
    this.added = flow.getTriggerCard('event_added');
    this.changedCard = flow.getTriggerCard('event_changed');
    this.deleted = flow.getTriggerCard('event_deleted');
    for (const card of [this.added, this.changedCard, this.deleted]) {
      card.registerRunListener(async (args, state) => this.agenda.matches(state.event, args)
        || (!!state.before && this.agenda.matches(state.before, args)));
      card.registerArgumentAutocompleteListener('calendar', calendarAutocomplete);
    }

    // 1.1.3: an event ends in … minutes; events from a Flow deleted (or not); Weekdot hasn't sent for … hours
    this.endsIn = flow.getTriggerCard('event_ends_in');
    this.endsIn.registerRunListener(async (args, state) => Number(args.minutes) === state.minutes && this.agenda.matches(state.event, args));
    this.endsIn.registerArgumentAutocompleteListener('calendar', calendarAutocomplete);
    this.deletedByFlow = flow.getTriggerCard('event_deleted_by_flow');
    this.deleteFailed = flow.getTriggerCard('event_delete_failed');
    this.overdue = flow.getTriggerCard('sync_overdue');
    this.overdue.registerRunListener(async (args, state) => Number(args.hours) === state.hours);

    const now = () => new Date();
    const within = (e, ms, minutes) => ms > now().getTime() && ms <= now().getTime() + Number(minutes) * 60000;
    const conditions = {
      // 1.1.3
      event_starts_within: args => this.agenda.events.some(e => !e.allDay && within(e, Date.parse(e.start), args.minutes)
        && this.agenda.matches(e, args)),
      event_ends_within: args => this.agenda.events.some(e => !e.allDay && this.agenda.isNow(e, now())
        && within(e, Date.parse(e.end), args.minutes) && this.agenda.matches(e, args)),
      event_now: args => this.agenda.events.some(e => this.agenda.isNow(e, now()) && this.agenda.matches(e, args)),
      event_today: args => this.agenda.eventsOn(this.agenda.dayKey(now())).some(e => this.agenda.matches(e, args)),
      event_tomorrow: args => this.agenda.eventsOn(this.agenda.dayKey(now(), 1)).some(e => this.agenda.matches(e, args)),
      event_in_days: args => {
        const days = Number(args.days);
        const day = this.agenda.dayKey(now(), days);
        // only answer for days Weekdot has sent, so an inverted card does not say "no event" without knowing
        if (!this.agenda.covers(day)) {
          throw new Error(this.homey.__('errors.out_of_range', { days: this.agenda.daysCovered(now()) }));
        }
        return this.agenda.eventsOn(day).some(e => this.agenda.matches(e, args));
      },
      in_call: args => this.agenda.events.some(e => e.call && !e.allDay && this.agenda.isNow(e, now()) && this.agenda.matches(e, args)),
      busy_now: args => this.agenda.events.some(e => this.agenda.isBusy(e) && this.agenda.isNow(e, now()) && this.agenda.matches(e, args)),
    };
    for (const [id, fn] of Object.entries(conditions)) {
      const card = flow.getConditionCard(id);
      card.registerRunListener(async args => fn(args));
      card.registerArgumentAutocompleteListener('calendar', calendarAutocomplete);
    }
    // 1.1.3: an event whose title, location or calendar contains … (now, today, tomorrow or the coming 7 days)
    flow.getConditionCard('event_property').registerRunListener(async args => {
      const a = this.agenda;
      const n = now();
      let list;
      if (args.period === 'now') list = a.events.filter(e => a.isNow(e, n));
      else if (args.period === 'tomorrow') list = a.eventsOn(a.dayKey(n, 1));
      else if (args.period === 'week') {
        const days = new Set(Array.from({ length: 7 }, (_, i) => a.dayKey(n, i)));
        list = a.events.filter(e => [...days].some(d => a.onDay(e, d)) && Date.parse(e.end) > n.getTime());
      } else list = a.eventsOn(a.dayKey(n));
      return list.some(e => a.propertyContains(e, args.property, args.value));
    });

    const nextCard = flow.getActionCard('get_next_event');
    nextCard.registerArgumentAutocompleteListener('calendar', calendarAutocomplete);
    nextCard.registerRunListener(async args => {
      const e = this.agenda.next(args);
      if (!e) {
        return { found: false, title: '', emoji: '', location: '', calendar: '', start_time: '', date: '', minutes_until: 0 };
      }
      const t = this.agenda.tokens(e);
      return {
        found: true, title: t.title, emoji: t.emoji, location: t.location, calendar: t.calendar, start_time: t.start_time,
        date: this.agenda.dayKey(new Date(e.start)),
        minutes_until: Math.max(0, Math.round((Date.parse(e.start) - Date.now()) / 60000)),
      };
    });
    // 1.0.8: add an event to a calendar (Weekdot on the iPhone, iPad or Mac adds it at its next sync)
    this.created = flow.getTriggerCard('event_created');
    this.createFailed = flow.getTriggerCard('event_create_failed');
    const createCard = flow.getActionCard('create_event');
    createCard.registerArgumentAutocompleteListener('calendar', async query => this.writableCalendarChoices(query));
    createCard.registerRunListener(async args => this.createEvent(args));

    // 1.1.3: delete events (Weekdot deletes them at its next sync) and ask Weekdot to update right away
    const deleteCard = flow.getActionCard('delete_event');
    deleteCard.registerArgumentAutocompleteListener('calendar', async query => {
      const q = (query || '').toLowerCase();
      return [{ id: '*', name: this.homey.__('calendar.any') }]
        .concat(this.writableCalendarChoices(''))
        .filter(c => !q || c.name.toLowerCase().includes(q));
    });
    deleteCard.registerRunListener(async args => this.deleteEvents(args));
    flow.getActionCard('request_update').registerRunListener(async () => this.requestUpdate());

    flow.getActionCard('get_agenda').registerRunListener(async args => {
      const day = this.agenda.dayKey(new Date(), args.day === 'tomorrow' ? 1 : 0);
      return this.agenda.agendaTokens(this.agenda.eventsOn(day));
    });

    // global Flow tokens
    this.tokens = {
      nextTitle: await flow.createToken('next_title', { type: 'string', title: this.homey.__('tokens.next_title') }),
      nextTime: await flow.createToken('next_time', { type: 'string', title: this.homey.__('tokens.next_time') }),
      todayCount: await flow.createToken('today_count', { type: 'number', title: this.homey.__('tokens.today_count') }),
      // 1.1.3
      nextEnd: await flow.createToken('next_end', { type: 'string', title: this.homey.__('tokens.next_end') }),
      nextDate: await flow.createToken('next_date', { type: 'string', title: this.homey.__('tokens.next_date') }),
      nextDuration: await flow.createToken('next_duration', { type: 'number', title: this.homey.__('tokens.next_duration') }),
      nextCalendar: await flow.createToken('next_calendar', { type: 'string', title: this.homey.__('tokens.next_calendar') }),
      nextLocation: await flow.createToken('next_location', { type: 'string', title: this.homey.__('tokens.next_location') }),
      nextIn: await flow.createToken('next_in', { type: 'number', title: this.homey.__('tokens.next_in') }),
      todaySummary: await flow.createToken('today_summary', { type: 'string', title: this.homey.__('tokens.today_summary') }),
      tomorrowCount: await flow.createToken('tomorrow_count', { type: 'number', title: this.homey.__('tokens.tomorrow_count') }),
      tomorrowSummary: await flow.createToken('tomorrow_summary', { type: 'string', title: this.homey.__('tokens.tomorrow_summary') }),
      week: await flow.createToken('week', { type: 'number', title: this.homey.__('tokens.week') }),
    };
    this.calTokens = new Map();   // calendar id -> { key, title, time, count }

    // widgets: choose a calendar in the widget settings
    for (const id of WIDGETS) {
      try {
        const widget = this.homey.dashboards.getWidget(id);
        for (const key of ['calendar', 'calendar2', 'calendar3']) {
          widget.registerSettingAutocompleteListener(key, async query => calendarAutocomplete(query));
        }
      } catch (err) { this.error('widget', id, err.message); }
    }

    await this.updateTokens();
    this.homey.setInterval(() => this.tick().catch(err => this.error('tick', err)), TICK);
    this.log('Weekdot ready,', this.agenda.events.length, 'events');
  }

  // ---- API (api.js) ----

  /** Weekdot registers its secret key once; the first key wins until "Remove" in the settings clears it. */
  pair(body) {
    const key = body && typeof body.key === 'string' ? body.key : '';
    if (!/^[0-9a-f]{32,128}$/.test(key)) throw new Error('bad_key');
    const stored = this.homey.settings.get('pairingKey');
    if (stored && !this.keyMatches(key)) throw new Error('already_linked');
    if (!stored) {
      this.homey.settings.set('pairingKey', key);
      this.homey.settings.set('pairedDevice', String(body.device || 'Weekdot').slice(0, 120));
      this.log('Linked with Weekdot on', body.device);
    }
    return { ok: true };
  }

  keyMatches(given) {
    const key = this.homey.settings.get('pairingKey');
    if (!key || typeof given !== 'string' || given.length !== key.length) return false;
    return crypto.timingSafeEqual(Buffer.from(given), Buffer.from(key));
  }

  async receiveSchedule(body) {
    if (!body || !this.keyMatches(body.key)) {
      const err = new Error('Invalid pairing key');
      err.statusCode = 401;
      throw err;
    }
    let count;
    try {
      count = this.agenda.store(body);
    } catch (err) {
      throw new Error(this.homey.__('errors.bad_schedule'));
    }
    await this.updateTokens();
    this.homey.api.realtime('update', { count });
    await this.received.trigger({ count, device: this.agenda.data.device }).catch(err => this.error(err));
    this.reportChanges(this.agenda.data).catch(err => this.error('changes', err));
    return { ok: true, count };
  }

  /** Fires "added", "changed" and "deleted" for what differs from the previous schedule of the same device. */
  async reportChanges(data) {
    const r = this.changes.compare(data);
    if (r.skipped) this.log('Skipped', r.skipped, 'changes at once from', data.device);
    const device = data.device || 'Weekdot';
    for (const e of r.added) {
      await this.added.trigger(this.changeTokens(e, device), { event: e }).catch(err => this.error(err));
    }
    for (const c of r.changed) {
      const t = this.changeTokens(c.after, device);
      const was = this.changeTokens(c.before, device);
      const tokens = {
        ...t,
        changes: c.fields.map(f => this.homey.__(`changes.${f}`)).join(', '),
        old_title: was.title, old_location: was.location, old_calendar: was.calendar, old_date: was.date,
        old_start_time: was.start_time, old_end_date: was.end_date, old_end_time: was.end_time, old_all_day: was.all_day,
      };
      await this.changedCard.trigger(tokens, { event: c.after, before: c.before }).catch(err => this.error(err));
    }
    for (const e of r.deleted) {
      await this.deleted.trigger(this.changeTokens(e, device), { event: e }).catch(err => this.error(err));
    }
    const n = r.added.length + r.changed.length + r.deleted.length;
    if (n) this.log('Changes from', device, '- added', r.added.length, 'changed', r.changed.length, 'deleted', r.deleted.length);
  }

  /** Tokens of an event for the added/changed/deleted cards (dates yyyy-mm-dd and times in Homey's time zone). */
  changeTokens(e, device) {
    const a = this.agenda;
    const start = new Date(e.start);
    // all-day: endDay is the day after the last day
    const endDay = e.allDay
      ? (e.endDay ? a.dayKey(new Date(Date.parse(`${e.endDay}T12:00:00Z`)), -1) : a.dayKey(start))
      : a.dayKey(new Date(Math.max(start.getTime(), Date.parse(e.end) - 1)));
    return {
      title: e.title || '',
      location: e.location || '',
      calendar: e.calendar || '',
      date: e.allDay ? (e.startDay || a.dayKey(start)) : a.dayKey(start),
      start_time: e.allDay ? '' : a.time(start),
      end_date: endDay,
      end_time: e.allDay ? '' : a.time(new Date(e.end)),
      all_day: !!e.allDay,
      device,
      // 1.1.3
      duration: a.duration(e),
      busy: a.isBusy(e),
    };
  }

  status() {
    const d = this.agenda.data;
    const paired = !!this.homey.settings.get('pairingKey');
    return {
      app: 'Weekdot', version: this.homey.manifest.version, linked: !!d || paired, paired,
      device: d ? d.device : (this.homey.settings.get('pairedDevice') || null), receivedAt: d ? d.receivedAt : null,
      events: this.agenda.events.length, calendars: this.agenda.calendars, lastDay: this.agenda.lastDay || null,
      waiting: this.outbox.items.length,
    };
  }

  // ---- events made in Flows ----

  writableCalendarChoices(query) {
    const q = (query || '').toLowerCase();
    return this.agenda.calendars
      .filter(c => c.writable !== false)
      .map(c => ({ id: c.id, name: c.title, description: c.source || undefined }))
      .filter(c => !q || c.name.toLowerCase().includes(q));
  }

  createEvent(args) {
    const d = this.agenda.data;
    if (!d) throw new Error(this.homey.__('errors.not_linked'));
    if (!(d.outbox >= 1)) throw new Error(this.homey.__('errors.update_weekdot'));
    const cal = args.calendar && this.agenda.calendars.find(c => c.id === args.calendar.id);
    if (!cal) throw new Error(this.homey.__('errors.no_calendar'));
    if (cal.writable === false) throw new Error(this.homey.__('errors.read_only', { calendar: cal.title }));
    const item = this.outbox.add({
      calendarId: cal.id, calendar: cal.title, title: args.title, date: args.date, time: args.time,
      minutes: args.duration, location: args.location, notes: args.notes,
    });
    this.log('Queued event for', cal.title, item.day, item.time || 'all day');
    this.homey.api.realtime('outbox', { count: this.outbox.items.length });
    // 1.1.2: wake Weekdot on the iPhone right away (silent push via beheer.weekdot.com), don't wait for the hour
    wake(this.homey.settings.get('pairingKey'))
      .then(r => this.log('Wake-up for Weekdot:', r.sent != null ? `${r.sent} device(s)` : (r.skipped || r.error || r.status)))
      .catch(() => {});
    return true;
  }

  /** 1.1.3: queue a delete for Weekdot (needs a Weekdot that can delete: outbox >= 2). */
  async deleteEvents(args) {
    const d = this.agenda.data;
    if (!d) throw new Error(this.homey.__('errors.not_linked'));
    if (!(d.outbox >= 2)) throw new Error(this.homey.__('errors.update_weekdot_delete'));
    const id = args.calendar && args.calendar.id ? args.calendar.id : '*';
    const cal = id === '*' ? null : this.agenda.calendars.find(c => c.id === id);
    if (id !== '*' && !cal) throw new Error(this.homey.__('errors.no_calendar'));
    const item = this.outbox.addDelete({ calendarId: id, calendar: cal ? cal.title : '', title: args.title, date: args.date });
    this.log('Queued delete of', JSON.stringify(item.title), 'in', cal ? cal.title : 'any calendar', item.day || 'coming 3 months');
    this.homey.api.realtime('outbox', { count: this.outbox.items.length });
    this.updateStatusDevice().catch(() => {});
    wake(this.homey.settings.get('pairingKey')).catch(() => {});
    return true;
  }

  /** 1.1.3: ask Weekdot to send its events now (silent push via beheer.weekdot.com). */
  async requestUpdate() {
    if (!this.homey.settings.get('pairingKey')) throw new Error(this.homey.__('errors.not_linked'));
    const r = await wake(this.homey.settings.get('pairingKey'));
    this.log('Update requested:', r.sent != null ? `${r.sent} device(s)` : (r.skipped || r.error || r.status));
    if (!r.ok) throw new Error(this.homey.__('errors.wake_failed'));
    return true;
  }

  checkKey(body) {
    if (!body || !this.keyMatches(body.key)) {
      const err = new Error('Invalid pairing key');
      err.statusCode = 401;
      throw err;
    }
  }

  /** Weekdot asks for the events to add (they stay reserved for that device for 5 minutes). */
  takeOutbox(body) {
    this.checkKey(body);
    const device = String(body.device || 'Weekdot').slice(0, 120);
    const version = Number.isInteger(body.v) ? body.v : 1;   // Weekdot 1.1.1 (112)+: 2 = can delete
    const items = this.outbox.claim(device, version).map(it => (it.kind === 'delete'
      ? { id: it.id, kind: 'delete', calendarId: it.calendarId, title: it.title, day: it.day, timeZone: it.timeZone }
      : {
        id: it.id, calendarId: it.calendarId, title: it.title, day: it.day, time: it.time, allDay: it.allDay,
        minutes: it.minutes, location: it.location, notes: it.notes, timeZone: it.timeZone,
      }));
    return { items };
  }

  /** Weekdot reports which events it added: { key, results: [{ id, ok, error? }] }. */
  async outboxDone(body) {
    this.checkKey(body);
    for (const r of this.outbox.complete(body.results)) {
      if (r.item.kind === 'delete') await this.reportDeleted(r.item, r.ok, r.error, r.count);
      else await this.reportCreated(r.item, r.ok, r.error);
    }
    this.updateStatusDevice().catch(() => {});
    this.homey.api.realtime('outbox', { count: this.outbox.items.length });
    return { ok: true };
  }

  async reportCreated(item, ok, reason) {
    const tokens = { title: item.title, calendar: item.calendar, date: item.day, start_time: item.allDay ? '' : item.time };
    if (ok) {
      await this.created.trigger(tokens).catch(err => this.error(err));
    } else {
      await this.createFailed.trigger({ ...tokens, reason: reason || this.homey.__('errors.not_added') }).catch(err => this.error(err));
    }
  }

  async reportDeleted(item, ok, reason, count) {
    const calendar = item.calendar || this.homey.__('calendar.any');
    if (ok && count > 0) {
      await this.deletedByFlow.trigger({ title: item.title, calendar, count }).catch(err => this.error(err));
    } else {
      const why = ok ? this.homey.__('errors.none_deleted') : (reason || this.homey.__('errors.not_deleted'));
      await this.deleteFailed.trigger({ title: item.title, calendar, reason: why }).catch(err => this.error(err));
    }
  }

  async clearSchedule() {
    this.agenda.clear();
    this.changes.clear();
    this.outbox.clear();
    this.homey.settings.unset('pairingKey');
    this.homey.settings.unset('pairedDevice');
    await this.updateTokens();
    this.homey.api.realtime('update', { count: 0 });
    return { ok: true };
  }

  /** Data for the Agenda widget. */
  widgetData({ days = 'today', allday = true } = {}) {
    const now = new Date();
    const list = [0].concat(days === 'today_tomorrow' ? [1] : []).map(offset => {
      const day = this.agenda.dayKey(now, offset);
      const events = this.agenda.eventsOn(day, { allDay: allday !== false && allday !== 'false' }).map(e => ({
        title: e.title, emoji: e.emoji, location: e.location, color: e.color, allDay: e.allDay,
        start: e.allDay ? '' : this.agenda.time(new Date(e.start)),
        end: e.allDay ? '' : this.agenda.time(new Date(e.end)),
        now: this.agenda.isNow(e, now) && !e.allDay,
        past: !e.allDay && Date.parse(e.end) <= now.getTime(),
      }));
      return { offset, day, events };
    });
    return { linked: !!this.agenda.data, receivedAt: this.agenda.data ? this.agenda.data.receivedAt : null, days: list };
  }

  /** Data for the small widgets (see widgets/*). q: { calendar, keyword, weekStart } */
  widgetFeed(type, q = {}) {
    const a = this.agenda;
    if (!a.data) return { linked: false };
    const now = new Date();
    const nowMs = now.getTime();
    const today = a.dayKey(now);
    // one or more calendars, comma separated (1.0.9: up to three per widget); none = all
    const calIds = String(q.calendar || '').split(',').map(x => x.trim()).filter(x => x && x !== '*');
    const args = { calendar: calIds.length === 1 ? { id: calIds[0] } : null, keyword: String(q.keyword || '') };
    // 1.1.6: with the history from Weekdot, so past days show their events (grey) in the widgets
    const evs = a.allEvents.filter(e => a.matches(e, args) && (calIds.length < 2 || calIds.includes(e.calendarId)));
    const addDays = (day, n) => {
      const [y, m, d] = day.split('-').map(Number);
      return new Date(Date.UTC(y, m - 1, d + n)).toISOString().slice(0, 10);
    };
    const dayDiff = (from, to) => Math.round((Date.parse(`${to}T00:00:00Z`) - Date.parse(`${from}T00:00:00Z`)) / 86400000);
    const weekday = day => new Date(`${day}T00:00:00Z`).getUTCDay(); // 0 = Sunday
    const startDay = e => (e.allDay ? e.startDay : a.dayKey(new Date(e.start)));
    const view = e => (e ? {
      title: e.title, emoji: e.emoji, location: e.location, color: e.color, allDay: e.allDay, day: startDay(e),
      start: e.allDay ? '' : a.time(new Date(e.start)), end: e.allDay ? '' : a.time(new Date(e.end)),
      startMs: Date.parse(e.start), endMs: Date.parse(e.end), now: a.isNow(e, now),
    } : null);
    const colorsOn = day => {
      const list = evs.filter(e => a.onDay(e, day));
      return { count: list.length, colors: [...new Set(list.map(e => e.color))].slice(0, 4) };
    };
    // events of one day for the tappable widgets: time, place and calendar show when a row is opened
    const eventsOn = day => evs.filter(e => a.onDay(e, day)).map(e => ({
      title: e.title, emoji: e.emoji || '', color: e.color, allDay: e.allDay,
      start: e.allDay ? '' : a.time(new Date(e.start)), end: e.allDay ? '' : a.time(new Date(e.end)),
      location: e.location || '', calendar: e.calendar || '',
      // 1.1.6: over (a past day, or today and ended) — shown grey
      past: day < today || (day === today && !e.allDay && Date.parse(e.end) <= nowMs),
    }));
    const firstDay = a.firstDay;
    const base = { linked: true, now: nowMs, today, tomorrow: addDays(today, 1), lastDay: a.lastDay, firstDay, historyDays: a.historyDays };
    // "Dec 7 – 31, 2026", with the year (1.0.9)
    const fmtRange = (from, to) => {
      const lang = this.homey.i18n.getLanguage();
      const o = { day: 'numeric', month: 'short', year: 'numeric', timeZone: 'UTC' };
      const d = x => new Date(`${x}T12:00:00Z`);
      try {
        const f = new Intl.DateTimeFormat(lang, o);
        return from === to ? f.format(d(from)) : f.formatRange(d(from), d(to));
      } catch (err) {
        const f = x => d(x).toLocaleDateString(lang, o);
        return from === to ? f(from) : `${f(from)} – ${f(to)}`;
      }
    };
    // list of the rest of a period (from today), grouped by day, at most 30 events;
    // 1.1.6: with "show past days" from the start of the period (as far as the history goes)
    const showPast = q.past === 'true' || q.past === true;
    const periodList = (to, label, empty, periodStart = today) => {
      const groups = []; let shown = 0, more = 0;
      const from = showPast ? (periodStart > firstDay ? periodStart : firstDay) : today;
      for (let day = from < today ? from : today; day <= to; day = addDays(day, 1)) {
        const list = eventsOn(day);
        if (!list.length) continue;
        const room = Math.max(0, 30 - shown);
        if (room) groups.push({ day, events: list.slice(0, room) });
        shown += Math.min(room, list.length); more += Math.max(0, list.length - room);
      }
      return { ...base, label, empty, range: fmtRange(showPast ? periodStart : today, to), groups, more };
    };

    switch (type) {
      case 'next_event': {
        const cur = evs.find(e => !e.allDay && a.isNow(e, now));
        const next = evs.find(e => (e.allDay ? e.startDay > today : Date.parse(e.start) > nowMs));
        return { ...base, event: view(cur || next) };
      }
      case 'free_busy': {
        const timed = evs.filter(e => !e.allDay && !e.free && Date.parse(e.end) > nowMs && a.onDay(e, today));
        const running = timed.filter(e => Date.parse(e.start) <= nowMs);
        if (running.length) {
          let until = Math.max(...running.map(e => Date.parse(e.end)));
          for (let changed = true; changed;) { // back-to-back events count as one busy block
            changed = false;
            for (const e of timed) {
              const s = Date.parse(e.start), en = Date.parse(e.end);
              if (s <= until && en > until) { until = en; changed = true; }
            }
          }
          const after = timed.find(e => Date.parse(e.start) > until);
          const endsToday = a.dayKey(new Date(until - 1)) === today;
          return { ...base, busy: true, title: running[0].title, emoji: running[0].emoji, color: running[0].color,
            until: endsToday ? a.time(new Date(until)) : '', freeUntil: after ? a.time(new Date(after.start)) : '' };
        }
        const next = timed.find(e => Date.parse(e.start) > nowMs);
        return { ...base, busy: false, freeUntil: next ? a.time(new Date(next.start)) : '',
          nextTitle: next ? `${next.emoji ? `${next.emoji} ` : ''}${next.title}` : '' };
      }
      case 'countdown': {
        if (!args.keyword.trim()) return { ...base, setup: true };
        const e = evs.find(x => (x.allDay ? x.startDay >= today : Date.parse(x.start) > nowMs));
        if (q.mode === 'last') {
          // 1.1.6: "last time" — the latest event with the word that has started, within the history
          const started = evs.filter(x => (x.allDay ? x.startDay <= today : Date.parse(x.start) <= nowMs));
          const l = started.length ? started[started.length - 1] : null;
          return { ...base, mode: 'last', event: view(l), days: l ? dayDiff(startDay(l), today) : null, next: view(e),
            keyword: args.keyword };
        }
        return { ...base, event: view(e), days: e ? dayDiff(today, startDay(e)) : null, keyword: args.keyword };
      }
      case 'week': {
        const first = q.weekStart === 'sunday' ? 0 : 1;
        const start = addDays(today, -((weekday(today) - first + 7) % 7));
        const days = Array.from({ length: 7 }, (_, i) => {
          const day = addDays(start, i);
          return { day, today: day === today, known: !!a.lastDay && day <= a.lastDay, ...colorsOn(day), events: eventsOn(day) };
        });
        return { ...base, days, total: days.reduce((n, d) => n + d.count, 0) };
      }
      case 'week_list': {
        const first = q.weekStart === 'sunday' ? 0 : 1;
        const start = addDays(today, -((weekday(today) - first + 7) % 7));
        return periodList(addDays(start, 6), 'this_week', 'nothing_week', start);
      }
      case 'month_list': {
        const [y, m] = today.split('-').map(Number);
        const last = `${today.slice(0, 8)}${String(new Date(Date.UTC(y, m, 0)).getUTCDate()).padStart(2, '0')}`;
        return periodList(last, 'this_month', 'nothing_month', `${today.slice(0, 8)}01`);
      }
      case 'timeline': {
        const list = evs.filter(e => a.onDay(e, today));
        const mins = ms => {
          if (a.dayKey(new Date(ms)) < today) return 0;
          if (a.dayKey(new Date(ms)) > today) return 1440;
          return a.minuteOfDay(new Date(ms));
        };
        const timed = list.filter(e => !e.allDay).map(e => ({
          title: e.title, emoji: e.emoji, color: e.color, from: mins(Date.parse(e.start)), to: Math.max(mins(Date.parse(e.end)), mins(Date.parse(e.start)) + 15),
          start: a.time(new Date(e.start)), end: a.time(new Date(e.end)),
        }));
        const allDay = list.filter(e => e.allDay).map(e => ({ title: e.title, emoji: e.emoji, color: e.color }));
        return { ...base, minute: a.minuteOfDay(now), timed, allDay };
      }
      case 'month': {
        const first = q.weekStart === 'sunday' ? 0 : 1;
        // 1.0.9: ‹ › show other months (offset from the current month)
        const offset = Math.max(-24, Math.min(24, Math.round(Number(q.offset) || 0)));
        const [ty, tm] = today.split('-').map(Number);
        const target = new Date(Date.UTC(ty, tm - 1 + offset, 1));
        const y = target.getUTCFullYear(), m = target.getUTCMonth() + 1;
        const month = `${y}-${String(m).padStart(2, '0')}`;
        const monthStart = `${month}-01`;
        const gridStart = addDays(monthStart, -((weekday(monthStart) - first + 7) % 7));
        const daysInMonth = new Date(Date.UTC(y, m, 0)).getUTCDate();
        const monthEnd = `${month}-${String(daysInMonth).padStart(2, '0')}`;
        // no events known for this month: before the data starts, or after the last day Weekdot sent
        const outside = monthEnd < firstDay || (!!a.lastDay && monthStart > a.lastDay);
        const cells = Math.ceil(((weekday(monthStart) - first + 7) % 7 + daysInMonth) / 7) * 7;
        const days = Array.from({ length: cells }, (_, i) => {
          const day = addDays(gridStart, i);
          const c = colorsOn(day);
          return { day, inMonth: day.slice(0, 7) === month, today: day === today, colors: c.colors.slice(0, 3), events: eventsOn(day) };
        });
        return { ...base, month, outside, days };
      }
      case 'next_call': {
        const calls = evs.filter(e => e.call && !e.allDay && Date.parse(e.end) > nowMs);
        const e = calls.find(x => a.isNow(x, now)) || calls[0] || null;
        return { ...base, event: view(e), service: a.callName(e), call: e ? e.call : '', hasLink: !!(e && e.callUrl) };
      }
      default:
        return base;
    }
  }

  // ---- internals ----

  calendarChoices(query) {
    const q = (query || '').toLowerCase();
    const list = [{ id: '*', name: this.homey.__('calendar.any') }]
      .concat(this.agenda.calendars.map(c => ({ id: c.id, name: c.title })));
    return list.filter(c => !q || c.name.toLowerCase().includes(q));
  }

  async updateTokens() {
    const a = this.agenda;
    const now = new Date();
    const e = a.next();
    const today = a.eventsOn(a.dayKey(now));
    const tomorrow = a.eventsOn(a.dayKey(now, 1));
    const set = (token, value) => token.setValue(value).catch(err => this.error('token', err.message));
    await set(this.tokens.nextTitle, e ? `${e.emoji ? `${e.emoji} ` : ''}${e.title}` : '');
    await set(this.tokens.nextTime, e ? a.time(new Date(e.start)) : '');
    await set(this.tokens.todayCount, today.length);
    // 1.1.3
    await set(this.tokens.nextEnd, e ? a.time(new Date(e.end)) : '');
    await set(this.tokens.nextDate, e ? a.dayKey(new Date(e.start)) : '');
    await set(this.tokens.nextDuration, e ? a.duration(e) : 0);
    await set(this.tokens.nextCalendar, e ? e.calendar || '' : '');
    await set(this.tokens.nextLocation, e ? e.location || '' : '');
    await set(this.tokens.nextIn, e ? Math.max(0, Math.round((Date.parse(e.start) - now.getTime()) / 60000)) : 0);
    await set(this.tokens.todaySummary, a.summary(today));
    await set(this.tokens.tomorrowCount, tomorrow.length);
    await set(this.tokens.tomorrowSummary, a.summary(tomorrow));
    await set(this.tokens.week, a.weekNumber(now));
    await this.updateCalendarTokens(now).catch(err => this.error('calendar tokens', err.message));
    await this.updateStatusDevice().catch(err => this.error('status device', err.message));
  }

  /** 1.1.3: per calendar sent by Weekdot: next event, its time, and the number of events today. */
  async updateCalendarTokens(now) {
    const a = this.agenda;
    const flow = this.homey.flow;
    const wanted = new Map(a.calendars.map(c => [c.id, c]));
    for (const [id, t] of this.calTokens) {
      if (!wanted.has(id)) {
        for (const tok of [t.title, t.time, t.count]) await tok.unregister().catch(() => {});
        this.calTokens.delete(id);
      }
    }
    const todayKey = a.dayKey(now);
    for (const [id, c] of wanted) {
      let t = this.calTokens.get(id);
      if (!t) {
        const key = crypto.createHash('sha1').update(id).digest('hex').slice(0, 12);
        const name = { calendar: c.title };
        t = {
          title: await flow.createToken(`cal_${key}_next_title`, { type: 'string', title: this.homey.__('tokens.cal_next_title', name) }),
          time: await flow.createToken(`cal_${key}_next_time`, { type: 'string', title: this.homey.__('tokens.cal_next_time', name) }),
          count: await flow.createToken(`cal_${key}_today_count`, { type: 'number', title: this.homey.__('tokens.cal_today_count', name) }),
        };
        this.calTokens.set(id, t);
      }
      const args = { calendar: { id } };
      const e = a.next(args, now);
      await t.title.setValue(e ? `${e.emoji ? `${e.emoji} ` : ''}${e.title}` : '');
      await t.time.setValue(e ? a.time(new Date(e.start)) : '');
      await t.count.setValue(a.eventsOn(todayKey).filter(x => x.calendarId === id).length);
    }
  }

  /** 1.1.3: the "Weekdot status" device (if added). */
  async updateStatusDevice() {
    let devices = [];
    try { devices = this.homey.drivers.getDriver('status').getDevices(); } catch (err) { return; }
    if (!devices.length) return;
    const d = this.agenda.data;
    const st = this.overdueState();
    const values = {
      weekdot_events: this.agenda.events.length,
      weekdot_today: this.agenda.eventsOn(this.agenda.dayKey(new Date())).length,
      weekdot_waiting: this.outbox.items.length,
      weekdot_last_sync: d && d.receivedAt ? this.formatStamp(new Date(d.receivedAt)) : this.homey.__('status.never'),
      weekdot_device: d ? d.device || '' : '',
      alarm_generic: st.hours >= 6,
    };
    for (const device of devices) {
      for (const [cap, v] of Object.entries(values)) {
        if (device.hasCapability(cap) && device.getCapabilityValue(cap) !== v) await device.setCapabilityValue(cap, v).catch(() => {});
      }
    }
  }

  formatStamp(date) {
    return `${this.agenda.dayKey(date)} ${this.agenda.time(date)}`;
  }

  /** Whole hours since Weekdot last sent events (0 when it never did). */
  overdueState() {
    const d = this.agenda.data;
    if (!d || !d.receivedAt) return { hours: 0, last: '' };
    const at = Date.parse(d.receivedAt);
    return { hours: Math.floor((Date.now() - at) / 3600000), last: this.formatStamp(new Date(at)), at };
  }

  /** Every 30 s: fire the triggers whose moment passed since the last tick. */
  async tick() {
    const nowMs = Date.now();
    const from = Math.max(this.lastTick, nowMs - MAX_LATE);
    this.lastTick = nowMs;
    const crossed = ms => ms > from && ms <= nowMs;
    const once = key => (this.fired.has(key) ? false : (this.fired.add(key), true));

    // 1.1.6: history older than chosen in Weekdot goes, also when Weekdot has not sent anything for a while
    const day = this.agenda.dayKey(new Date(nowMs));
    if (day !== this.prunedDay) {
      this.prunedDay = day;
      if (this.agenda.prune()) this.homey.settings.set('schedule', this.agenda.data);
    }

    // events from Flows that no device picked up within 2 days
    for (const item of this.outbox.expire()) {
      if (item.kind === 'delete') await this.reportDeleted(item, false, this.homey.__('errors.expired'), 0);
      else await this.reportCreated(item, false, this.homey.__('errors.expired'));
    }

    // 1.1.3: Weekdot has not sent events for … hours (once per hour value, until Weekdot sends again)
    const st = this.overdueState();
    if (st.hours > 0) {
      const hourValues = new Set((await this.overdue.getArgumentValues()).map(x => Number(x.hours)).filter(h => h >= 1));
      for (const h of hourValues) {
        if (st.hours >= h && once(`o|${h}|${st.at}`)) {
          await this.overdue.trigger({ hours: st.hours, last_sync: st.last, device: (this.agenda.data && this.agenda.data.device) || '' },
            { hours: h }).catch(err => this.error(err));
        }
      }
    }

    for (const e of this.agenda.events) {
      const start = Date.parse(e.start);
      const end = Date.parse(e.end);
      if (crossed(start) && once(`s|${e.id}|${start}`)) {
        await this.started.trigger(this.agenda.tokens(e), { event: e }).catch(err => this.error(err));
        if (e.call && !e.allDay) await this.callStarted.trigger(this.agenda.tokens(e), { event: e }).catch(err => this.error(err));
      }
      if (crossed(end) && once(`e|${e.id}|${end}`)) {
        await this.ended.trigger(this.agenda.tokens(e), { event: e }).catch(err => this.error(err));
        if (e.call && !e.allDay) await this.callEnded.trigger(this.agenda.tokens(e), { event: e }).catch(err => this.error(err));
      }
    }

    // video call starts in … minutes / time to leave (travel time + … minutes) / first event of the day in … minutes
    const minutesOf = async (card, min) => new Set((await card.getArgumentValues()).map(x => Number(x.minutes)).filter(m => m >= min));
    for (const m of await minutesOf(this.callStartsIn, 1)) {
      for (const e of this.agenda.events) {
        if (!e.call || e.allDay) continue;
        const at = Date.parse(e.start) - m * 60000;
        if (crossed(at) && once(`c|${m}|${e.id}|${at}`)) {
          await this.callStartsIn.trigger(this.agenda.tokens(e), { event: e, minutes: m }).catch(err => this.error(err));
        }
      }
    }
    for (const m of await minutesOf(this.leave, 0)) {
      for (const e of this.agenda.events) {
        if (e.allDay || !e.travelMinutes) continue;
        const at = Date.parse(e.start) - (e.travelMinutes + m) * 60000;
        if (crossed(at) && once(`l|${m}|${e.id}|${at}`)) {
          await this.leave.trigger(this.agenda.tokens(e), { event: e, minutes: m }).catch(err => this.error(err));
        }
      }
    }
    const firstArgs = await this.firstStartsIn.getArgumentValues();
    if (firstArgs.length) {
      for (const offset of [0, 1]) {            // the first event of tomorrow can be less than … minutes after midnight
        const day = this.agenda.dayKey(new Date(nowMs), offset);
        for (const arg of firstArgs) {
          const m = Number(arg.minutes);
          const e = this.agenda.firstOfDay(day, arg);
          if (!e || !(m >= 1)) continue;
          const at = Date.parse(e.start) - m * 60000;
          const key = this.firstKey(arg);
          if (crossed(at) && once(`f|${key}|${e.id}|${at}`)) {
            await this.firstStartsIn.trigger(this.agenda.tokens(e), { event: e, minutes: m, key }).catch(err => this.error(err));
          }
        }
      }
    }

    // "starts in … minutes": only for the minute values used in Flows
    const minuteValues = new Set((await this.startsIn.getArgumentValues()).map(a => Number(a.minutes)).filter(m => m > 0));
    for (const m of minuteValues) {
      for (const e of this.agenda.events) {
        if (e.allDay) continue;
        const at = Date.parse(e.start) - m * 60000;
        if (crossed(at) && once(`i|${m}|${e.id}|${at}`)) {
          await this.startsIn.trigger(this.agenda.tokens(e), { event: e, minutes: m }).catch(err => this.error(err));
        }
      }
    }

    // 1.1.3: "ends in … minutes"
    const endValues = new Set((await this.endsIn.getArgumentValues()).map(x => Number(x.minutes)).filter(m => m > 0));
    for (const m of endValues) {
      for (const e of this.agenda.events) {
        if (e.allDay) continue;
        const at = Date.parse(e.end) - m * 60000;
        if (crossed(at) && once(`n|${m}|${e.id}|${at}`)) {
          await this.endsIn.trigger(this.agenda.tokens(e), { event: e, minutes: m }).catch(err => this.error(err));
        }
      }
    }

    // "starts in … days": at the chosen time, for events that start that many days from today
    const fromDate = new Date(from);
    const nowDate = new Date(nowMs);
    const sameDay = this.agenda.dayKey(fromDate) === this.agenda.dayKey(nowDate);
    const a = sameDay ? this.agenda.minuteOfDay(fromDate) : -1;
    const b = this.agenda.minuteOfDay(nowDate);
    const timePassed = time => {
      const [h, mi] = String(time).split(':').map(Number);
      const t = h * 60 + mi;
      return t > a && t <= b;
    };
    const today = this.agenda.dayKey(nowDate);
    const dayPairs = new Map();
    for (const arg of await this.daysBefore.getArgumentValues()) {
      const days = Number(arg.days);
      if (days >= 1 && days <= 92 && arg.time) dayPairs.set(`${days}|${arg.time}`, { days, time: arg.time });
    }
    for (const { days, time } of dayPairs.values()) {
      if (!timePassed(time)) continue;
      const target = this.agenda.dayKey(nowDate, days);
      for (const e of this.agenda.events) {
        const startDay = e.allDay ? e.startDay : this.agenda.dayKey(new Date(e.start));
        if (startDay !== target || !once(`d|${days}|${time}|${e.id}|${startDay}|${today}`)) continue;
        await this.daysBefore.trigger({ ...this.agenda.tokens(e), date: startDay, days }, { event: e, days, time })
          .catch(err => this.error(err));
      }
    }

    // daily agenda at a set time
    const times = new Set((await this.atTime.getArgumentValues()).map(a => a.time).filter(Boolean));
    if (times.size) {
      for (const time of times) {
        const [h, mi] = time.split(':').map(Number);
        const t = h * 60 + mi;
        if (t > a && t <= b && once(`t|${time}|${this.agenda.dayKey(nowDate)}`)) {
          const list = this.agenda.eventsOn(this.agenda.dayKey(nowDate));
          await this.atTime.trigger(this.agenda.agendaTokens(list), { time }).catch(err => this.error(err));
        }
      }
    }

    if (this.fired.size > 5000) this.fired = new Set([...this.fired].slice(-1000));
    if (new Date(nowMs).getSeconds() < TICK / 1000) await this.updateTokens();
  }
}

module.exports = WeekdotApp;
