#!/usr/bin/env python3
"""Schrijft WeekBeheer/Resources/Localizable.xcstrings en InfoPlist.xcstrings (Nederlands = sleutel, plus Engels).

De Engelse teksten staan in tools/strings_en.json (dezelfde als in LRbeheer, tools/strings_en.json, voor de omgeving
Weekdot). Draai na het toevoegen van teksten:  python3 tools/make_strings.py
"""
import json, re
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
EN = json.loads((ROOT / "tools" / "strings_en.json").read_text())

def unit(v):
    return {"stringUnit": {"state": "translated", "value": v}}

def main():
    strings = {nl: {"localizations": {"en": unit(en), "nl": unit(nl)}} for nl, en in sorted(EN.items())}
    (ROOT / "WeekBeheer" / "Resources" / "Localizable.xcstrings").write_text(
        json.dumps({"sourceLanguage": "nl", "version": "1.0", "strings": strings}, indent=2, ensure_ascii=False) + "\n")
    info = {"CFBundleDisplayName": ("WeekBeheer", "WeekBeheer"), "CFBundleName": ("WeekBeheer", "WeekBeheer")}
    entries = {k: {"localizations": {"nl": unit(nl), "en": unit(en)}} for k, (nl, en) in info.items()}
    (ROOT / "WeekBeheer" / "Resources" / "InfoPlist.xcstrings").write_text(
        json.dumps({"sourceLanguage": "nl", "version": "1.0", "strings": entries}, indent=2, ensure_ascii=False) + "\n")
    # Controle: elke tekst-sleutel in de code heeft een vertaling.
    missing = set()
    for f in (ROOT / "WeekBeheer").rglob("*.swift"):
        s = f.read_text()
        for m in re.finditer(r'(?:Text|Label|LabeledContent|Button|Section|Toggle|Picker|TextField|SecureField|BekendrTile|WeekdotTile|ContentUnavailableView|navigationTitle|confirmationDialog|String\(localized:)\(\s*(?:title:\s*|note:\s*)?"((?:[^"\\]|\\.)*)"', s):
            k = re.sub(r'\\\([^)]*\)', '%@', m.group(1))
            if '%@' not in k and k not in EN and re.search(r'[a-z]', k):
                missing.add(k)
    print(f"{len(EN)} teksten;", "ontbreekt: " + ", ".join(sorted(missing)) if missing else "alles vertaald")

main()
