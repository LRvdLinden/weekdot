#!/usr/bin/env python3
"""Writes the translated Homey compose files, locales and READMEs from tools/strings.py.

    python3 tools/generate.py      (then: homey app build / homey app validate --level publish)
"""
import json, os, sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
sys.path.insert(0, os.path.join(ROOT, "tools"))
from strings import L, S, C, R, W, TAGS, README, CHANGELOG  # noqa: E402

VERSION = "1.1.1"


def write(path, data):
    p = os.path.join(ROOT, path)
    os.makedirs(os.path.dirname(p), exist_ok=True)
    with open(p, "w", encoding="utf-8") as f:
        json.dump(data, f, ensure_ascii=False, indent=2)
        f.write("\n")


def calendar_arg():
    return {"name": "calendar", "type": "autocomplete", "title": S["arg_calendar"], "placeholder": S["arg_calendar_ph"]}


def keyword_arg():
    return {"name": "keyword", "type": "text", "required": False, "title": S["arg_keyword"], "placeholder": S["arg_keyword_ph"]}


def tok(name, typ, title, example):
    return {"name": name, "type": typ, "title": S[title], "example": example}


EVENT_TOKENS = [
    tok("title", "string", "tok_title", {l: "Lunch" for l in L}),
    tok("emoji", "string", "tok_emoji", {l: "🥗" for l in L}),
    tok("location", "string", "tok_location", {l: "Café" for l in L}),
    tok("calendar", "string", "tok_calendar", S["tok_calendar"]),
    tok("start_time", "string", "tok_start", {l: "12:30" for l in L}),
    tok("end_time", "string", "tok_end", {l: "13:30" for l in L}),
    tok("all_day", "boolean", "tok_allday", False),
    # 1.0.5 (filled by Weekdot 1.0.4 and later)
    tok("call_service", "string", "tok_call_service", {l: "Google Meet" for l in L}),
    tok("call_link", "string", "tok_call_link", {l: "https://meet.google.com/abc-defg-hij" for l in L}),
    tok("travel_minutes", "number", "tok_travel", 15),
    tok("leave_time", "string", "tok_leave_time", {l: "12:15" for l in L}),
]
CREATED_TOKENS = [
    tok("title", "string", "tok_title", {l: "Lunch" for l in L}),
    tok("calendar", "string", "tok_calendar", S["tok_calendar"]),
    tok("date", "string", "tok_date", {l: "2026-12-24" for l in L}),
    tok("start_time", "string", "tok_start", {l: "18:30" for l in L}),
]
# 1.1.1: an event was added, changed or deleted
CHANGE_TOKENS = [
    tok("title", "string", "tok_title", {l: "Lunch" for l in L}),
    tok("location", "string", "tok_location", {l: "Café" for l in L}),
    tok("calendar", "string", "tok_calendar", S["tok_calendar"]),
    tok("date", "string", "tok_start_date", {l: "2026-12-24" for l in L}),
    tok("start_time", "string", "tok_start", {l: "12:30" for l in L}),
    tok("end_date", "string", "tok_end_date", {l: "2026-12-24" for l in L}),
    tok("end_time", "string", "tok_end", {l: "13:30" for l in L}),
    tok("all_day", "boolean", "tok_allday", False),
    tok("device", "string", "tok_device", {l: "iPhone" for l in L}),
]
CHANGED_TOKENS = CHANGE_TOKENS + [
    tok("changes", "string", "tok_changes", {l: "start, end" for l in L}),
    tok("old_title", "string", "tok_title_was", {l: "Lunch" for l in L}),
    tok("old_location", "string", "tok_location_was", {l: "Café" for l in L}),
    tok("old_calendar", "string", "tok_calendar_was", S["tok_calendar"]),
    tok("old_date", "string", "tok_start_date_was", {l: "2026-12-23" for l in L}),
    tok("old_start_time", "string", "tok_start_was", {l: "12:00" for l in L}),
    tok("old_end_date", "string", "tok_end_date_was", {l: "2026-12-23" for l in L}),
    tok("old_end_time", "string", "tok_end_was", {l: "13:00" for l in L}),
    tok("old_all_day", "boolean", "tok_allday_was", False),
]
AGENDA_TOKENS = [
    tok("count", "number", "tok_count", 3),
    tok("summary", "string", "tok_summary", {l: "09:30 …, 12:30 …" for l in L}),
    tok("first_title", "string", "tok_first_title", {l: "Stand-up" for l in L}),
    tok("first_time", "string", "tok_first_time", {l: "09:30" for l in L}),
]


def card(cid, args, tokens=None):
    title, formatted = C[cid]
    d = {"id": cid, "title": title}
    if formatted:
        d["titleFormatted"] = formatted
    if args:
        d["args"] = args
    if tokens:
        d["tokens"] = tokens
    return d


def main():
    # app
    app = {
        "id": "nl.lrvdlinden.weekdot",
        "version": VERSION,
        "compatibility": ">=12.3.0",
        "sdk": 3,
        "platforms": ["local"],
        "name": S["app_name"],
        "description": S["app_desc"],
        "category": ["tools"],
        "tags": TAGS,
        "permissions": [],
        "brandColor": "#E8352F",
        "images": {"small": "/assets/images/small.png", "large": "/assets/images/large.png", "xlarge": "/assets/images/xlarge.png"},
        "author": {"name": "Léon van der Linden", "email": "homey@vdlinden.xyz", "website": "https://lrvdlinden.app"},
        "homepage": "https://lrvdlinden.app",
        "support": "https://community.homey.app/t/app-pro-weekdot/161566",
        "bugs": {"url": "https://community.homey.app/t/app-pro-weekdot/161566"},
        "homeyCommunityTopicId": 161566,
        "contributing": {"donate": {"paypal": {"username": "lrvdlinden"}, "bunq": {"username": "lrvdlinden"}}},
        "api": {
            # Like the Apple Health app: Weekdot uses public endpoints, secured by a key that Weekdot registers once
            # (POST /pair, first key wins; "Remove" in the settings clears it). Web API clients get no rights on
            # an app's own endpoints, so the user's Homey token cannot be used for this.
            "ping": {"method": "GET", "path": "/ping", "public": True},
            "postPair": {"method": "POST", "path": "/pair", "public": True},
            "postSchedule": {"method": "POST", "path": "/schedule", "public": True},
            "getStatus": {"method": "GET", "path": "/status"},
            "deleteSchedule": {"method": "DELETE", "path": "/schedule"},
            # 1.0.8: Weekdot fetches the events made with "Add an event to a calendar" and reports back
            "postOutbox": {"method": "POST", "path": "/outbox", "public": True},
            "postOutboxDone": {"method": "POST", "path": "/outbox/done", "public": True},
        },
    }
    write(".homeycompose/app.json", app)

    # flow cards
    minutes = {"name": "minutes", "type": "number", "min": 1, "max": 1440, "step": 1, "title": S["arg_minutes"], "placeholder": {l: "15" for l in L}}
    time_arg = {"name": "time", "type": "time", "title": S["arg_time"]}
    extra = {"name": "minutes", "type": "number", "min": 0, "max": 240, "step": 1, "title": S["arg_minutes_extra"], "placeholder": {l: "5" for l in L}}
    # Weekdot 1.0.3 sends today plus 1, 2 or 3 months (user choice), so up to 92 days ahead
    days_arg = {"name": "days", "type": "number", "min": 1, "max": 92, "step": 1, "title": S["arg_days"], "placeholder": {l: "3" for l in L}}
    day_arg = {"name": "day", "type": "dropdown", "title": S["arg_day"],
               "values": [{"id": "today", "title": S["today"]}, {"id": "tomorrow", "title": S["tomorrow"]}]}
    triggers = {
        "event_started": card("event_started", [keyword_arg(), calendar_arg()], EVENT_TOKENS),
        "event_ended": card("event_ended", [keyword_arg(), calendar_arg()], EVENT_TOKENS),
        "event_starts_in": card("event_starts_in", [keyword_arg(), calendar_arg(), minutes], EVENT_TOKENS),
        "event_days_before": card("event_days_before", [keyword_arg(), calendar_arg(), days_arg, time_arg],
                                  EVENT_TOKENS + [tok("date", "string", "tok_date", {l: "2026-11-07" for l in L}),
                                                  tok("days", "number", "tok_days", 3)]),
        "agenda_at_time": card("agenda_at_time", [time_arg], AGENDA_TOKENS),
        "call_starts_in": card("call_starts_in", [keyword_arg(), calendar_arg(), minutes], EVENT_TOKENS),
        "call_started": card("call_started", [keyword_arg(), calendar_arg()], EVENT_TOKENS),
        "call_ended": card("call_ended", [keyword_arg(), calendar_arg()], EVENT_TOKENS),
        "first_event_starts_in": card("first_event_starts_in", [keyword_arg(), calendar_arg(), minutes], EVENT_TOKENS),
        "time_to_leave": card("time_to_leave", [keyword_arg(), calendar_arg(), extra], EVENT_TOKENS),
        "event_created": card("event_created", None, CREATED_TOKENS),
        "event_create_failed": card("event_create_failed", None,
                                    CREATED_TOKENS + [tok("reason", "string", "tok_reason", {l: "…" for l in L})]),
        "event_added": card("event_added", [keyword_arg(), calendar_arg()], CHANGE_TOKENS),
        "event_changed": card("event_changed", [keyword_arg(), calendar_arg()], CHANGED_TOKENS),
        "event_deleted": card("event_deleted", [keyword_arg(), calendar_arg()], CHANGE_TOKENS),
        "schedule_received": card("schedule_received", None,
                                  [tok("count", "number", "tok_count", 12), tok("device", "string", "tok_device", {l: "iPhone" for l in L})]),
    }
    conditions = {k: card(k, [keyword_arg(), calendar_arg()]) for k in ["event_now", "event_today", "event_tomorrow"]}
    conditions["event_in_days"] = card("event_in_days", [keyword_arg(), calendar_arg(), days_arg])
    conditions["in_call"] = card("in_call", [keyword_arg(), calendar_arg()])
    conditions["busy_now"] = card("busy_now", [calendar_arg()])
    next_tokens = [tok("found", "boolean", "tok_found", True)] + EVENT_TOKENS[:5] + [
        tok("date", "string", "tok_date", {l: "2026-10-30" for l in L}),
        tok("minutes_until", "number", "tok_minutes_until", 45)]
    write_cal = {"name": "calendar", "type": "autocomplete", "title": S["arg_write_calendar"], "placeholder": S["arg_write_calendar_ph"]}
    create_args = [
        write_cal,
        {"name": "title", "type": "text", "title": S["arg_title"], "placeholder": S["arg_title_ph"]},
        {"name": "date", "type": "text", "title": S["arg_date"], "placeholder": S["arg_date_ph"]},
        {"name": "time", "type": "text", "required": False, "title": S["arg_start"], "placeholder": S["arg_start_ph"]},
        {"name": "duration", "type": "number", "required": False, "min": 1, "max": 10080, "step": 1,
         "title": S["arg_duration"], "placeholder": {l: "60" for l in L}},
        {"name": "location", "type": "text", "required": False, "title": S["arg_location"], "placeholder": S["arg_location"]},
        {"name": "notes", "type": "text", "required": False, "title": S["arg_notes"], "placeholder": S["arg_notes"]},
    ]
    actions = {
        "get_next_event": card("get_next_event", [keyword_arg(), calendar_arg()], next_tokens),
        "get_agenda": card("get_agenda", [day_arg], AGENDA_TOKENS),
        "create_event": card("create_event", create_args),
    }
    for kind, cards in (("triggers", triggers), ("conditions", conditions), ("actions", actions)):
        for cid, c in cards.items():
            c = dict(c)
            c.pop("id")
            write(f".homeycompose/flow/{kind}/{cid}.json", c)

    # widget
    write("widgets/agenda/widget.compose.json", {
        "name": W["w_name"],
        "height": 210,
        "transparent": False,
        "settings": [
            {"id": "days", "type": "dropdown", "title": W["w_days"], "value": "today",
             "values": [{"id": "today", "title": W["w_today"]}, {"id": "today_tomorrow", "title": W["w_today_tomorrow"]}]},
            {"id": "allday", "type": "checkbox", "title": W["w_allday"], "value": True},
        ],
        "api": {"getAgenda": {"method": "GET", "path": "/"}},
    })

    # the six small widgets (tools/widgets.py)
    from widgets import write_widgets
    write_widgets(S, W)

    # locales
    for i, l in enumerate(L):
        out = {"tokens": {"next_title": S["g_next_title"][l], "next_time": S["g_next_time"][l], "today_count": S["g_today_count"][l]}}
        for key, val in R.items():
            node = out
            parts = key.split(".")
            for p in parts[:-1]:
                node = node.setdefault(p, {})
            node[parts[-1]] = val[l]
        write(f"locales/{l}.json", out)

    write(".homeychangelog.json", CHANGELOG)

    # READMEs
    for l in L:
        name = "README.txt" if l == "en" else f"README.{l}.txt"
        with open(os.path.join(ROOT, name), "w", encoding="utf-8") as f:
            f.write(README[l].strip() + "\n")
    print("generated", len(triggers), "triggers,", len(conditions), "conditions,", len(actions), "actions,", len(L), "languages")


if __name__ == "__main__":
    main()
