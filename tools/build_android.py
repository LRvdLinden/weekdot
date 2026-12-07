#!/usr/bin/env python3
"""Builds website/android/index.html (the Android download page) from the ad.* strings in tools/i18n/source.json
(English is the HTML default; app.js swaps in Dutch). Version, size and date come client-side from
/download/android.json (website/android.js), with a fallback when that file is missing.
Run: python3 tools/build_android.py && python3 tools/build_strings.py && python3 tools/bust_cache.py"""
import html, json, os

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
W = json.load(open(os.path.join(ROOT, "tools", "i18n", "source.json")))["web"]
APK = "https://weekdot.com/download/weekdot.apk"
APPSTORE = "https://apps.apple.com/us/app/weekdot/id6826670273"
URL = "https://weekdot.com/android/"
OG = "https://weekdot.com/og/android-en.jpg"


def e(k):
    return html.escape(W[k], quote=False)


def ea(k):
    return html.escape(W[k], quote=True)


def svg(p):
    return ('<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7" '
            'stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">%s</svg>') % p


def t(k):  # element with translatable text
    return '<span data-i18n="%s">%s</span>' % (k, e(k))


ICONS = {
    "views": '<rect x="3.5" y="5" width="17" height="15.5" rx="3"/><path d="M3.5 10h17M8 3v4M16 3v4M8 14h2M14 14h2M8 17h2"/>',
    "subs": '<circle cx="12" cy="12" r="8.5"/><path d="M12 3.5a12.5 12.5 0 0 1 0 17M12 3.5a12.5 12.5 0 0 0 0 17M3.8 9.5h16.4M3.8 14.5h16.4"/>',
    "widgets": '<rect x="3.5" y="4.5" width="7" height="7" rx="1.8"/><rect x="13.5" y="4.5" width="7" height="7" rx="1.8"/><rect x="3.5" y="13.5" width="17" height="7" rx="1.8"/>',
    "alerts": '<path d="M6 16.5V11a6 6 0 0 1 12 0v5.5l1.5 2h-15z"/><path d="M10 21h4"/>',
    "weather": '<path d="M7 18.5h10a4 4 0 0 0 .6-7.96A6 6 0 0 0 6.1 9.2 4.7 4.7 0 0 0 7 18.5z"/>',
    "homey": '<path d="M4 11 12 4l8 7"/><path d="M6 9.5V20h12V9.5"/><path d="M10 20v-5h4v5"/>',
    "cloud": '<path d="M7 18.5h10a4 4 0 0 0 .6-7.96A6 6 0 0 0 6.1 9.2 4.7 4.7 0 0 0 7 18.5z"/><path d="M10 14.5h4M12 12.5v4"/>',
    "phone": '<rect x="6.5" y="2.5" width="11" height="19" rx="2.5"/><path d="M10.5 18.5h3"/>',
    "watch": '<rect x="6" y="6" width="12" height="12" rx="3.5"/><path d="M9 6l.8-3h4.4l.8 3M9 18l.8 3h4.4l.8-3"/><path d="M4 4l16 16"/>',
    "update": '<path d="M12 3v12"/><path d="m7 10 5 5 5-5"/><path d="M5 21h14"/>',
}
FEATS = [("ad.f1", "views"), ("ad.f2", "subs"), ("ad.f3", "widgets"), ("ad.f4", "alerts"), ("ad.f5", "weather"), ("ad.f6", "homey")]
DIFFS = [("ad.d1", "cloud"), ("ad.d2", "phone"), ("ad.d3", "weather"), ("ad.d4", "watch"), ("ad.d5", "update"), ("ad.d6", "homey")]


def card(k, ic):
    return ('      <div class="ad-card"><span class="sp-ic">%s</span><h3 data-i18n="%s.t">%s</h3><p data-i18n="%s.d">%s</p></div>'
            % (svg(ICONS[ic]), k, e(k + ".t"), k, e(k + ".d")))


feats = "\n".join(card(k, ic) for k, ic in FEATS)
diffs = "\n".join(card(k, ic) for k, ic in DIFFS)
steps = "\n".join('        <li><span class="sp-num">%d</span><b data-i18n="ad.s%d.t">%s</b><p data-i18n="ad.s%d.d">%s</p></li>'
                  % (i, i, e("ad.s%d.t" % i), i, e("ad.s%d.d" % i)) for i in range(1, 5))
faq = "\n".join('    <details><summary data-i18n="ad.q%d">%s</summary><p data-i18n="ad.a%d">%s</p></details>'
                % (i, e("ad.q%d" % i), i, e("ad.a%d" % i)) for i in range(1, 4))

ld = {"@context": "https://schema.org", "@graph": [
    {"@type": "SoftwareApplication", "@id": URL + "#app", "name": "Weekdot", "alternateName": "Weekdot for Android",
     "description": W["ad.meta"], "url": URL, "image": OG, "applicationCategory": "ProductivityApplication",
     "applicationSubCategory": "Calendar", "operatingSystem": "Android 8.0", "downloadUrl": APK, "installUrl": URL,
     "offers": {"@type": "Offer", "price": "0", "priceCurrency": "EUR"}, "isAccessibleForFree": True,
     "featureList": [W["ad.f%d.t" % i] for i in range(1, 7)],
     "publisher": {"@type": "Organization", "name": "LRvdLinden", "url": "https://lrvdlinden.app/"},
     "author": {"@type": "Person", "name": "Léon van der Linden", "url": "https://lrvdlinden.app/"}},
    {"@type": "FAQPage", "@id": URL + "#faq", "url": URL, "inLanguage": "en", "mainEntity": [
        {"@type": "Question", "name": W["ad.q%d" % i], "acceptedAnswer": {"@type": "Answer", "text": W["ad.a%d" % i]}}
        for i in range(1, 4)]},
    {"@type": "BreadcrumbList", "itemListElement": [
        {"@type": "ListItem", "position": 1, "name": "Weekdot", "item": "https://weekdot.com/"},
        {"@type": "ListItem", "position": 2, "name": W["ad.crumb"], "item": URL}]}]}

title = ea("ad.title") + " | Weekdot"
meta = ea("ad.meta")
alt = ea("ad.ogalt")
ARROW = '<path d="M5 12h14M13 6l6 6-6 6"/>'
page = f'''<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>{title}</title>
<meta name="description" content="{meta}" data-i18n-content="ad.meta">
<meta name="keywords" content="Weekdot Android, Android calendar app, free calendar app Android, week calendar Android, agenda app Android, gratis agenda app Android, APK, calendar widgets Android, DAVx5 iCloud calendar, Homey calendar, Weekdot">
<meta name="robots" content="index, follow, max-image-preview:large, max-snippet:-1">
<meta name="author" content="LRvdLinden">
<meta name="application-name" content="Weekdot">
<link rel="canonical" href="{URL}">
<link rel="alternate" hreflang="x-default" href="{URL}">
<link rel="sitemap" type="application/xml" href="/sitemap.xml">
<meta name="theme-color" content="#e8352f">
<meta property="og:type" content="website">
<meta property="og:site_name" content="Weekdot">
<meta property="og:url" content="{URL}">
<meta property="og:title" content="{title}">
<meta property="og:description" content="{meta}">
<meta property="og:image" content="{OG}">
<meta property="og:image:secure_url" content="{OG}">
<meta property="og:image:type" content="image/jpeg">
<meta property="og:image:width" content="1200">
<meta property="og:image:height" content="630">
<meta property="og:image:alt" content="{alt}" data-i18n-content="ad.ogalt">
<meta property="og:locale" content="en_US">
<meta property="og:locale:alternate" content="nl_NL">
<meta name="twitter:card" content="summary_large_image">
<meta name="twitter:title" content="{title}">
<meta name="twitter:description" content="{meta}">
<meta name="twitter:image" content="{OG}">
<meta name="twitter:image:alt" content="{alt}" data-i18n-content="ad.ogalt">
<link rel="icon" type="image/png" sizes="32x32" href="/assets/favicon-32.png">
<link rel="manifest" href="/site.webmanifest">
<link rel="apple-touch-icon" href="/assets/apple-touch-icon.png">
<script>document.documentElement.setAttribute("data-i18n-wait","");setTimeout(function(){{document.documentElement.removeAttribute("data-i18n-wait")}},1500)</script>
<style>html[data-i18n-wait] body{{visibility:hidden}}</style>
<link rel="stylesheet" href="/styles.css">
<script src="/i18n.js" defer></script>
<script src="/lang.js" defer></script>
<script src="/app.js" defer></script>
<script src="/android.js" defer></script>
<script src="/consent.js" defer></script>
<script type="application/ld+json">{json.dumps(ld, ensure_ascii=False, separators=(",", ":"))}</script>
</head>
<body>
<header class="top">
  <div class="wrap">
    <a class="brand" href="/"><img src="/assets/icon.png" alt="">Weekdot</a>
    <nav class="nav">
      <a class="hide-sm" href="/#features" data-i18n="nav.features">Features</a>
      <a class="hide-sm" href="/#faq" data-i18n="nav.faq">FAQ</a>
      <a href="/support/" data-i18n="nav.support">Support</a>
    </nav>
  </div>
</header>
<main class="android" data-i18n-title="ad.title">
  <section class="sp-hero ad-hero">
    <div class="wrap">
      <p class="kicker" data-i18n="ad.crumb">Android</p>
      <h1 data-i18n="ad.h1">{e("ad.h1")}</h1>
      <p class="lead" data-i18n="ad.lead">{e("ad.lead")}</p>
      <div class="actions">
        <a class="ad-badge" href="{APK}" download data-android-badge data-track="android"><img src="/assets/badges/android-en.svg" alt="{ea("badge.android")}" width="246" height="82"></a>
      </div>
      <ul class="ad-facts" id="ad-facts">
        <li><small data-i18n="ad.ver">{e("ad.ver")}</small><b id="ad-ver" data-i18n="ad.latest">{e("ad.latest")}</b></li>
        <li id="ad-size-li" hidden><small data-i18n="ad.size">{e("ad.size")}</small><b id="ad-size"></b></li>
        <li id="ad-date-li" hidden><small data-i18n="ad.date">{e("ad.date")}</small><b id="ad-date"></b></li>
        <li><small>Android</small><b data-i18n="ad.req">{e("ad.req")}</b></li>
        <li><small>Weekdot</small><b data-i18n="ad.free">{e("ad.free")}</b></li>
      </ul>
      <div class="ad-notes" id="ad-notes" hidden>
        <b data-i18n="ad.notes">{e("ad.notes")}</b>
        <p id="ad-notes-t"></p>
      </div>
      <p class="ad-sha" id="ad-sha-p" hidden><span data-i18n="ad.sha">{e("ad.sha")}</span>: <code id="ad-sha"></code></p>
      <div class="ad-apple">
        <p data-i18n="ad.apple">{e("ad.apple")}</p>
        <a class="as-badge" href="{APPSTORE}?itscg=30200&amp;itsct=apps_box_badge&amp;mttnsubad=6826670273" target="_blank" rel="noopener" data-track="ios"><img data-appstore-badge src="https://toolbox.marketingtools.apple.com/api/v2/badges/download-on-the-app-store/white/en-us?releaseDate=1793491200" alt="Download on the App Store" width="246" height="82" style="width: 246px; height: 82px; vertical-align: middle; object-fit: contain;"></a>
      </div>
    </div>
  </section>

  <div class="wrap sp-body">
    <section class="sp-block">
      <h2 data-i18n="ad.feat.h">{e("ad.feat.h")}</h2>
      <p class="sp-intro" data-i18n="ad.feat.sub">{e("ad.feat.sub")}</p>
      <div class="ad-cards">
{feats}
      </div>
    </section>

    <section class="sp-block sp-steps ad-steps" id="install">
      <h2 data-i18n="ad.inst.h">{e("ad.inst.h")}</h2>
      <p class="sp-intro" data-i18n="ad.inst.sub">{e("ad.inst.sub")}</p>
      <ol>
{steps}
      </ol>
      <p class="ad-note" data-i18n="ad.inst.note">{e("ad.inst.note")}</p>
    </section>

    <section class="sp-block" id="differences">
      <h2 data-i18n="ad.diff.h">{e("ad.diff.h")}</h2>
      <div class="ad-cards">
{diffs}
      </div>
    </section>

    <section class="sp-block faq ad-faq" id="faq">
      <h2 data-i18n="ad.faq.h">{e("ad.faq.h")}</h2>
{faq}
      <a class="sp-more" href="/support/#android"><span data-i18n="ad.more">{e("ad.more")}</span>{svg(ARROW)}</a>
    </section>
  </div>
</main>
<footer>
  <div class="wrap">
    <span>© <span id="year">2026</span> Weekdot. <span data-i18n="footer.rights">All rights reserved.</span></span>
    <nav>
      <a href="/privacy/" data-i18n="nav.privacy">Privacy</a>
      <a href="/support/" data-i18n="nav.support">Support</a>
      <a href="/privacy/#cookies" data-consent-open data-i18n="foot.cookies">Cookie settings</a>
    </nav>
  </div>
</footer>
</body>
</html>
'''
os.makedirs(os.path.join(ROOT, "website", "android"), exist_ok=True)
open(os.path.join(ROOT, "website", "android", "index.html"), "w", encoding="utf-8").write(page)
print("android/index.html written")
