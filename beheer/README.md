# beheer.weekdot.com

Beheer van Weekdot: downloads per platform (App Store Connect + Android), actieve Android-installaties per versie,
downloadkliks op weekdot.com, de huidige Android-versie en update-meldingen voor iPhone/iPad en Mac.
Zelfde opzet als api.a-alerts.nl: PHP op de eigen hosting, geheimen in `config.php` buiten de webmap.
Apps: omgeving **Weekdot** in LRbeheer (`LRvdLinden/app.lrvdlinden`, `beheer/LRbeheer/Environments/Weekdot/`) en de losse app
**WeekBeheer** (`apple/`, iPhone/iPad/Mac Catalyst, bundle `app.lrvdlinden.weekbeheer`). De map `apple/WeekBeheer/Weekdot/` is
dezelfde code als in LRbeheer (alleen `BekendrTile` → `WeekdotTile`, `BekendrStats.dayFormatter` → `WeekdotDay.formatter`,
icoon `BrandMark`); wijzig beide tegelijk. Project opnieuw maken: `python3 apple/tools/make_project.py`, teksten: `python3 apple/tools/make_strings.py`.

## Mappen
- `web/` — de volledige site (document root van beheer.weekdot.com): dashboard + API in `web/api/` (`.htaccess` stuurt `/api/…` naar `api/index.php`).
- `config.example.php` — alle instellingen; echte waarden alleen in `<FTP-root>/weekdot-beheer-private/config.php`.
- `apple/` — Xcode-project WeekBeheer.
- `tests/` — `php beheer/tests/run.php` (geen netwerk), `seed.php` + `router.php` voor lokaal bekijken met voorbeelddata.

## API
Openbaar (CORS open, geen persoonsgegevens; zie `/home/claude/shared/CONTRACT.md`):

| Endpoint | Body / antwoord |
| --- | --- |
| `POST /api/track` | `{"event":"download_click","platform":"android","page":"/android/","lang":"nl"}` → 204 |
| `POST /api/ping` | `{"install":"<uuid>","platform":"android","versionName":"1.0.0","versionCode":1,"os":"Android 15","locale":"nl-NL"}` → `{"ok":true,"latestVersionCode":3}` |
| `GET /api/android/latest` | zelfde JSON als `weekdot.com/download/android.json` (404 als er nog geen is) |
| `POST /api/apple/register` | `{"token":"<hex>","platform":"ios|ipados|macos","env":"production|sandbox","version":"1.0.7","build":"102","locale":"nl-NL"}` (+ `"enabled":false` om af te melden) → `{"ok":true,"enabled":true}` |
| `POST /api/track` (pageview) | `{"event":"pageview","platform":"web","page":"/","lang":"nl","ref":"https://google.com"}` → 204; zonder cookies en IP, alleen de host van de verwijzer (`google`, `direct`, …); de site stuurt niets bij Do Not Track |
| `POST /api/ci/tick` | GitHub Actions OIDC (workflow `beheer-tick.yml`, main, elke 15 min): het beheer tikt ook zonder bezoek |
| `POST /api/ci/notify` | GitHub Actions OIDC (workflow `android.yml`, main): melding aan de beheerder als de APK-upload mislukt |
| `GET /api/health` | `{"ok","db","apns","appStoreConnect","beheer"}` |

Beheer (Bearer-token van `POST /api/beheer/login {"user","password"}` → `{"token","user","expires"}`, 30 dagen):
`GET /api/beheer/overview?days=7|30|90|365`, `GET|POST /api/beheer/android` (`{versionName,versionCode,url,size,sha256,notes:{nl,en}}` of `{reset:true}`),
`GET|POST /api/beheer/apple` (`{autoPush:bool}`), `POST /api/beheer/apple/check`, `POST /api/beheer/apple/send {platform:"ios"|"macos"}`,
`POST /api/beheer/apple/test {tokenEnd}`, `POST /api/beheer/sync`.

Sinds 1.1: `POST /api/beheer/android` ook met `{minVersionCode, urgent:{nl,en}, notesFor:{versionCode,nl,en}}` (alleen die velden laat
de versie zelf staan; `/api/android/latest` krijgt dan `minVersionCode` en `urgent`), `GET|POST /api/beheer/feedback` (`{id,handled}`),
`POST /api/beheer/feedback/sync`, `GET /api/beheer/feedback/crashlog?id=`, `GET /api/beheer/reviews`, `POST /api/beheer/reviews/sync`,
`POST /api/beheer/reviews/reply {id,body}`, `POST /api/beheer/reviews/delete {id}`, `GET /api/beheer/testflight[?force=1]`,
`GET /api/beheer/website?days=`, `POST /api/beheer/push/register {token,topic,env,name,kinds?,enabled?}`, `GET /api/beheer/push/notices`,
`POST /api/beheer/push/test`, `GET /api/beheer/report`, `POST /api/beheer/report/send`, `GET /api/beheer/export?type=daily|sales|android|pages|reviews|feedback&days=`
(CSV met BOM). Het overzicht heeft daarnaast `adoption`, `delivery`, `website` en `counts`.

Meldingen voor de beheerder (WeekBeheer `app.lrvdlinden.weekbeheer` en LRbeheer `app.lrvdlinden.lrbeheer`, eigen APNs-topic per
app): `{aps, lrenv:"weekdot", url:"https://beheer.weekdot.com/#<onderdeel>", kind}` met soorten `feedback`, `review`, `live`,
`android`, `error` en `report`, per apparaat aan of uit.

## Doorsturen naar stats.lrvdlinden.app
Sinds 14-12-2026 staan de cijfers van Weekdot in LRbeheer via **stats.lrvdlinden.app** (repo `LRvdLinden/app.lrvdlinden.stats`,
cijfers van alle apps). Dit beheer blijft het adres voor de Weekdot-app en weekdot.com (`track`, `ping`, `android/latest`,
`apple/register`) en stuurt elk binnenkomend `track`, `ping` en `apple/register` na het antwoord door met `app=weekdot`.
Eén keer zet de tik de bestaande installaties, kliks, paginaweergaven en Apple-apparaten over (`POST /api/beheer/import`,
met de gedeelde beheer-inlog). Zolang dit aan staat verstuurt stats de update-meldingen aan gebruikers en de meldingen aan
LRbeheer; dit beheer doet dat dan niet meer (WeekBeheer krijgt zijn meldingen nog van hier, de Homey-wekker blijft hier).
Code: `web/api/_lib/stats.php`, status in `/api/beheer/overview` → `status.stats`. Uitzetten: `'STATS_FORWARD' => '0'` in config.php.

## Achtergrondwerk
Elke 15 min: live versie per platform (App Store Connect `appStoreVersions`, IOS en MAC_OS apart; READY_FOR_SALE /
READY_FOR_DISTRIBUTION) → bij een nieuwe versie één APNs-melding naar de apparaten van dát platform met een oudere build
(de eerste versie die het beheer ziet is alleen een nulpunt). Elk uur: Sales & Trends-dagrapporten (tot 365 dagen terug).
Elke 30 min TestFlight-feedback en -crashes, elk uur reviews en sterren (iTunes lookup nl, be, us, gb, de), TestFlight-builds
(waarschuwing 7 dagen voor het verlopen), dode push-tokens na 30 dagen opruimen, en op maandag vanaf 08:00 (Amsterdam) het
weekoverzicht van de vorige week (melding, en e-mail als `REPORT_EMAIL` in config.php staat).
Elk uur (1.1.1) een stille push (`apns-push-type: background`, prioriteit 5, `{"aps":{"content-available":1},"wd":"homey"}`)
naar Apple-apparaten die bij `POST /api/apple/register` `"homey": true` meesturen (Weekdot 1.0.9 build 105+): Weekdot stuurt
dan op de achtergrond zijn agenda naar Homey. De tik komt van de workflow `beheer-tick.yml` (elke 15 minuten, OIDC, geen geheim).
Zonder cron loopt dit mee met binnenkomende verzoeken; met `CRON_SECRET` via cPanel-cron:
`php ~/beheer.weekdot.com/api/cron.php` of `curl https://beheer.weekdot.com/api/cron?key=…`.

## Online zetten (na akkoord)
1. Subdomein beheer.weekdot.com aanmaken (cPanel), SSL aan.
2. Inhoud van `web/` uploaden (ZIP `beheer.weekdot.com.zip`).
3. In `LRvdLinden/app.lrvdlinden.secrets`: Actions → *Weekdot beheer* → Run (zet de secrets hier en start *Beheer-config*, dat alleen `config.php` uploadt).
