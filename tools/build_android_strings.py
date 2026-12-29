#!/usr/bin/env python3
"""Writes the Android translations from the same sources as the Apple apps.

    python3 tools/build_android_strings.py

- android/app/src/main/assets/i18n/<code>.json : every app string (key = English text), used by L.t() in the app.
  Made from tools/i18n/<code>.json ("app") plus tools/i18n_android.json (texts only the Android app has).
- android/app/src/main/res/values-<q>/strings.xml : the few texts Android itself shows outside the app
  (app name, widget names and descriptions, notification channels), so they follow the device language too.
"""
import json, os, re
from xml.sax.saxutils import escape

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
I18N = os.path.join(ROOT, "tools", "i18n")
EXTRA = os.path.join(ROOT, "tools", "i18n_android.json")
OUT = os.path.join(ROOT, "android", "app", "src", "main")

# tools/i18n code -> Android resource qualifier
QUALIFIER = {"he": "iw", "id": "in", "pt-BR": "pt-rBR", "pt-PT": "pt-rPT", "zh-Hans": "b+zh+Hans", "zh-Hant": "b+zh+Hant"}

# resource name -> English key (the same key as in the app strings)
RESOURCES = {
    "app_name": "Weekdot",
    "tile_new_event": "New Event",
    "tile_today": "Today",
    "tile_update_homey": "Update Homey",
    "widget_today": "Today",
    "widget_today_desc": "All of today's events.",
    "widget_upnext": "Up Next",
    "widget_upnext_desc": "Your next events.",
    "widget_month": "Month",
    "widget_month_desc": "This month at a glance.",
    "widget_clock": "Date & Clock",
    "widget_clock_desc": "Today's day and date.",
    "channel_alerts": "Alerts",
    "channel_alerts_desc": "Alerts for your events, with a Join button for video calls.",
    "channel_alarms": "Alarms",
    "channel_alarms_desc": "Events you chose ring as an alarm until you stop it.",
    "channel_sync": "Sync",
    "channel_updates": "Updates",
    "channel_updates_desc": "You get a notification with a download link when a new version is ready.",
}


def codes():
    return sorted(f[:-5] for f in os.listdir(I18N) if f.endswith(".json") and f[:-5] not in ("keys", "source"))


def main():
    source = json.load(open(os.path.join(I18N, "source.json"), encoding="utf-8"))["app"]
    extra = json.load(open(EXTRA, encoding="utf-8")) if os.path.exists(EXTRA) else {}
    assets = os.path.join(OUT, "assets", "i18n")
    os.makedirs(assets, exist_ok=True)
    missing = {}
    for code in codes():
        app = json.load(open(os.path.join(I18N, code + ".json"), encoding="utf-8")).get("app", {})
        table = {k: app[k] for k in source if k in app and app[k] and app[k] != k}
        for key, tr in extra.items():
            if code in tr:
                table[key] = tr[code]
            else:
                missing.setdefault(code, []).append(key)
        with open(os.path.join(assets, code + ".json"), "w", encoding="utf-8") as f:
            json.dump(table, f, ensure_ascii=False, separators=(",", ":"), sort_keys=True)
        q = QUALIFIER.get(code, code)
        write_resources(os.path.join(OUT, "res", "values-" + q), lambda k: table.get(k, k))
    write_resources(os.path.join(OUT, "res", "values"), lambda k: k)
    with open(os.path.join(OUT, "res", "resources.properties"), "w") as f:
        f.write("unqualifiedResLocale=en\n")
    for code, keys in missing.items():
        print("missing", code, len(keys), keys[:3])
    print("android strings:", len(codes()), "languages,", len(source) + len(extra), "keys")


def write_resources(folder, tr):
    os.makedirs(folder, exist_ok=True)
    lines = ['<?xml version="1.0" encoding="utf-8"?>', "<resources>"]
    for name, key in RESOURCES.items():
        text = tr(key)
        text = escape(text).replace("'", "\\'").replace('"', '\\"')
        text = re.sub(r"%@|%lld|%ld|%d", "%s", text)
        if name == "app_name":
            text = "Weekdot"
        lines.append(f'    <string name="{name}">{text}</string>')
    lines.append("</resources>")
    with open(os.path.join(folder, "strings.xml"), "w", encoding="utf-8") as f:
        f.write("\n".join(lines) + "\n")


if __name__ == "__main__":
    main()
