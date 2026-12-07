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
| `GET /api/health` | `{"ok","db","apns","appStoreConnect","beheer"}` |

Beheer (Bearer-token van `POST /api/beheer/login {"user","password"}` → `{"token","user","expires"}`, 30 dagen):
`GET /api/beheer/overview?days=7|30|90|365`, `GET|POST /api/beheer/android` (`{versionName,versionCode,url,size,sha256,notes:{nl,en}}` of `{reset:true}`),
`GET|POST /api/beheer/apple` (`{autoPush:bool}`), `POST /api/beheer/apple/check`, `POST /api/beheer/apple/send {platform:"ios"|"macos"}`,
`POST /api/beheer/apple/test {tokenEnd}`, `POST /api/beheer/sync`.

## Achtergrondwerk
Elke 15 min: live versie per platform (App Store Connect `appStoreVersions`, IOS en MAC_OS apart; READY_FOR_SALE /
READY_FOR_DISTRIBUTION) → bij een nieuwe versie één APNs-melding naar de apparaten van dát platform met een oudere build
(de eerste versie die het beheer ziet is alleen een nulpunt). Elk uur: Sales & Trends-dagrapporten (tot 365 dagen terug).
Zonder cron loopt dit mee met binnenkomende verzoeken; met `CRON_SECRET` via cPanel-cron:
`php ~/beheer.weekdot.com/api/cron.php` of `curl https://beheer.weekdot.com/api/cron?key=…`.

## Online zetten (na akkoord)
1. Subdomein beheer.weekdot.com aanmaken (cPanel), SSL aan.
2. Inhoud van `web/` uploaden (ZIP `beheer.weekdot.com.zip`).
3. In `LRvdLinden/app.lrvdlinden.secrets`: Actions → *Weekdot beheer* → Run (zet de secrets hier en start *Beheer-config*, dat alleen `config.php` uploadt).
