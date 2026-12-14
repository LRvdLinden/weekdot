<?php
declare(strict_types=1);
/**
 * Openbare endpoints (CORS open, geen persoonsgegevens), volgens het contract tussen de Weekdot-agents:
 *   POST /api/track            klik op de website (download_click …)
 *   POST /api/ping             Android-app, max 1x per dag: actieve installaties per versie
 *   GET  /api/android/latest   huidige Android-versie (zelfde JSON als weekdot.com/download/android.json)
 *   POST /api/apple/register   APNs-token van de iOS/iPadOS/macOS-app voor update-meldingen
 *   GET  /api/health           status zonder geheimen
 */
require_once __DIR__ . '/core.php';
require_once __DIR__ . '/apple.php';
require_once __DIR__ . '/extra.php';
require_once __DIR__ . '/setup.php';
require_once __DIR__ . '/stats.php';

const WD_TRACK_EVENTS = ['download_click', 'store_click', 'testflight_click', 'pageview'];

function wdIsBot(): bool {
    $ua = (string)($_SERVER['HTTP_USER_AGENT'] ?? '');
    return $ua === '' || preg_match('/bot|crawl|spider|slurp|preview|facebookexternalhit|headless|lighthouse|monitor|curl|wget|python-requests|node-fetch/i', $ua) === 1;
}

/** POST /api/track {"event","platform","page","lang"} → 204. Bots en onbekende waarden tellen niet mee. */
function wdTrack(array $b): void {
    $event = (string)($b['event'] ?? '');
    $platform = (string)($b['platform'] ?? '');
    if (!in_array($event, WD_TRACK_EVENTS, true)) throw new HttpError(400, 'Onbekend event');
    if ($event === 'pageview') { wdPageview($b); return; }
    if (!in_array($platform, WD_PLATFORMS, true)) throw new HttpError(400, 'Onbekend platform');
    if (wdIsBot()) return;
    $page = (string)($b['page'] ?? '/');
    $page = preg_match('#^/[A-Za-z0-9/_.\-]{0,118}$#', $page) ? $page : '/';
    $lang = strtolower(substr((string)($b['lang'] ?? ''), 0, 2));
    $lang = in_array($lang, ['nl', 'en'], true) ? $lang : 'other';
    wdUpsert('track_daily', ['day' => wdDay(), 'event' => $event, 'platform' => $platform, 'page' => $page, 'lang' => $lang, 'n' => 1],
        ['day', 'event', 'platform', 'page', 'lang'], ['n']);
}

/** POST /api/ping {"install","platform","versionName","versionCode","os","locale"} → {"ok":true,"latestVersionCode":n}. */
function wdPing(array $b): array {
    $id = strtolower((string)($b['install'] ?? ''));
    if (!preg_match('/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/', $id)) throw new HttpError(400, 'Ongeldige install-id');
    $platform = in_array($b['platform'] ?? null, WD_PLATFORMS, true) ? $b['platform'] : 'android';
    $vn = wdStr($b['versionName'] ?? null, 32);
    if ($vn !== null && !preg_match('/^[0-9A-Za-z.\-+_ ()]+$/', $vn)) $vn = null;
    $vc = is_numeric($b['versionCode'] ?? null) ? max(0, min(2_000_000_000, (int)$b['versionCode'])) : null;
    $now = wdNow();
    $first = wdOne('SELECT first_seen FROM installs WHERE install = ?', [$id]);
    wdUpsert('installs', ['install' => $id, 'platform' => $platform, 'version_name' => $vn, 'version_code' => $vc,
        'os' => wdStr($b['os'] ?? null, 40), 'locale' => wdStr($b['locale'] ?? null, 16),
        'first_seen' => $first ? (int)$first : $now, 'last_seen' => $now], ['install']);
    wdUpsert('install_days', ['day' => wdDay(), 'install' => $id, 'platform' => $platform, 'version_name' => $vn, 'version_code' => $vc], ['day', 'install']);
    $latest = wdAndroidLatest();
    return ['ok' => true, 'latestVersionCode' => (int)($latest['versionCode'] ?? 0)];
}

// ------------------------------------------------------------------ Android-versie

/** Controleert en normaliseert een android.json-achtig object; null als het niet klopt. */
function wdAndroidValidate(mixed $j): ?array {
    if (!is_array($j)) return null;
    $vn = trim((string)($j['versionName'] ?? ''));
    $vc = (int)($j['versionCode'] ?? 0);
    $url = trim((string)($j['url'] ?? ''));
    if (!preg_match('/^\d+(\.\d+){0,3}([-.][0-9A-Za-z]+)?$/', $vn) || $vc < 1) return null;
    if (!preg_match('#^https://(www\.)?weekdot\.com/[A-Za-z0-9/_.\-]+\.apk$#', $url)) return null;
    $notes = is_array($j['notes'] ?? null) ? $j['notes'] : [];
    $out = ['versionName' => $vn, 'versionCode' => $vc, 'url' => $url];
    if (is_numeric($j['size'] ?? null) && (int)$j['size'] > 0) $out['size'] = (int)$j['size'];
    if (is_string($j['sha256'] ?? null) && preg_match('/^[0-9a-fA-F]{64}$/', $j['sha256'])) $out['sha256'] = strtolower($j['sha256']);
    $pub = is_string($j['published'] ?? null) ? $j['published'] : '';
    $out['published'] = $pub !== '' && strtotime($pub) ? gmdate('Y-m-d\TH:i:s\Z', (int)strtotime($pub)) : gmdate('Y-m-d\TH:i:s\Z');
    $out['minSdk'] = is_numeric($j['minSdk'] ?? null) ? (int)$j['minSdk'] : 26;
    $out['notes'] = ['nl' => (string)(wdStr($notes['nl'] ?? '', 2000) ?? ''), 'en' => (string)(wdStr($notes['en'] ?? '', 2000) ?? '')];
    return $out;
}

/** weekdot.com/download/android.json, hooguit elke 10 minuten opgehaald (cache in kv). */
function wdAndroidRemote(bool $force = false): ?array {
    $cached = kvJson('android_remote');
    if (!$force && $cached !== null && wdNow() - kvAt('android_remote') < 600) return $cached ?: null;
    $r = wdHttp('GET', WD_ANDROID_JSON . '?t=' . wdNow(), ['Accept: application/json'], null, 10);
    $j = $r['status'] === 200 ? wdAndroidValidate(json_decode($r['body'], true)) : null;
    kvSet('android_remote', wdJson($j ?? ($cached ?: [])));
    kvSet('android_remote_status', wdJson(['status' => $r['status'], 'ok' => $j !== null, 'at' => wdNow()]));
    return $j ?? ($cached ?: null);
}

/**
 * De huidige Android-versie: de versie die in het beheer is gezet, of anders android.json van weekdot.com. Als
 * android.json een hogere versionCode heeft dan de beheer-versie, wint android.json (Léon uploadt die naast de APK).
 */
function wdAndroidLatest(): array {
    $own = kvJson('android_latest');
    $remote = wdAndroidRemote();
    if ($own && (!$remote || (int)$own['versionCode'] >= (int)$remote['versionCode'])) return wdAndroidDecorate($own + ['source' => 'beheer']);
    if ($remote) return wdAndroidDecorate($remote + ['source' => 'weekdot.com']);
    return ['versionName' => '', 'versionCode' => 0, 'url' => WD_ANDROID_APK, 'notes' => ['nl' => '', 'en' => ''], 'source' => 'geen'];
}

// ------------------------------------------------------------------ Apple-registratie

/** POST /api/apple/register {"token","platform","env","version","build","locale"[, "enabled":false]}. */
function wdAppleRegister(array $b): array {
    $token = strtolower(preg_replace('/[^0-9a-fA-F]/', '', (string)($b['token'] ?? '')) ?? '');
    if (strlen($token) < 64 || strlen($token) > 200) throw new HttpError(400, 'Ongeldig token');
    $platform = (string)($b['platform'] ?? '');
    if (!in_array($platform, ['ios', 'ipados', 'macos', 'watchos'], true)) throw new HttpError(400, 'Onbekend platform');
    $env = ($b['env'] ?? '') === 'sandbox' ? 'sandbox' : 'production';
    $enabled = !array_key_exists('enabled', $b) || $b['enabled'] !== false;
    $build = is_numeric($b['build'] ?? null) ? (int)$b['build'] : null;
    $now = wdNow();
    $first = wdOne('SELECT first_seen FROM apple_devices WHERE token = ?', [$token]);
    wdUpsert('apple_devices', ['token' => $token, 'platform' => $platform, 'env' => $env, 'version' => wdStr($b['version'] ?? null, 32),
        'build' => $build, 'locale' => wdStr($b['locale'] ?? null, 16), 'first_seen' => $first ? (int)$first : $now, 'last_seen' => $now,
        'enabled' => $enabled ? 1 : 0, 'fails' => 0], ['token']);
    // Weekdot 1.0.9 (105)+: gekoppeld aan Homey? Dan elk uur een stille push (oudere versies sturen dit veld niet)
    if (array_key_exists('homey', $b)) {
        if ($b['homey'] === true && $enabled) {
            if (!wdOne('SELECT token FROM homey_devices WHERE token = ?', [$token])) wdUpsert('homey_devices', ['token' => $token, 'since' => $now], ['token']);
        } else {
            db()->prepare('DELETE FROM homey_devices WHERE token = ?')->execute([$token]);
        }
    }
    // Weekdot 1.1.1 (111)+: SHA-256 van de Homey-koppelsleutel, zodat de Homey-app dit apparaat direct kan wekken
    if (array_key_exists('homeyLink', $b)) {
        $link = strtolower((string)$b['homeyLink']);
        if ($b['homey'] === true && $enabled && preg_match('/^[0-9a-f]{64}$/', $link)) {
            wdUpsert('homey_links', ['token' => $token, 'link' => $link, 'since' => $now], ['token']);
        } else {
            db()->prepare('DELETE FROM homey_links WHERE token = ?')->execute([$token]);
        }
    }
    return ['ok' => true, 'enabled' => $enabled];
}

const WD_HOMEY_DIRECT_GAP = 60;      // seconden tussen twee directe pushes per koppeling
const WD_HOMEY_DIRECT_PER_DAY = 200; // en hoogstens zoveel per koppeling per dag

/**
 * POST /api/homey/wake {"link": SHA-256 van de koppelsleutel} (publiek): de Weekdot-app op Homey vraagt dit zodra een
 * Flow een afspraak klaarzet. Beheer stuurt dan meteen een stille push naar de Apple-apparaten met die koppeling, zodat
 * Weekdot de afspraak ophaalt (en niet wacht op de wekker van elk uur). Alleen wie de sleutel kent, kent de hash.
 */
function wdHomeyWakeLink(array $b): array {
    $link = strtolower((string)($b['link'] ?? ''));
    if (!preg_match('/^[0-9a-f]{64}$/', $link)) throw new HttpError(400, 'Ongeldige koppeling');
    if (!wdApnsConfigured()) return ['ok' => true, 'sent' => 0, 'skipped' => 'APNs niet ingesteld'];
    $k = 'homey_direct_' . substr($link, 0, 24);
    $st = kvJson($k) ?: ['at' => 0, 'day' => '', 'n' => 0];
    $day = gmdate('Y-m-d', wdNow());
    if ($st['day'] !== $day) { $st['day'] = $day; $st['n'] = 0; }
    if (wdNow() - (int)$st['at'] < WD_HOMEY_DIRECT_GAP) return ['ok' => true, 'sent' => 0, 'skipped' => 'te snel'];
    if ((int)$st['n'] >= WD_HOMEY_DIRECT_PER_DAY) return ['ok' => true, 'sent' => 0, 'skipped' => 'daglimiet'];
    $rows = wdAll('SELECT d.token, d.env, d.platform FROM homey_links l JOIN apple_devices d ON d.token = l.token
        WHERE l.link = ? AND d.enabled = 1 LIMIT 10', [$link]);
    $st['at'] = wdNow(); $st['n'] = (int)$st['n'] + 1;
    kvSet($k, wdJson($st));
    $sent = 0;
    $curl = function_exists('curl_init') ? curl_init() : null;
    foreach ($rows as $d) {
        $r = wdApnsSend($d, ['aps' => ['content-available' => 1], 'wd' => 'homey'], '', $curl, '', true);
        if ($r['ok']) $sent++;
        elseif (wdDeadToken($r)) {
            db()->prepare('UPDATE apple_devices SET enabled = 0 WHERE token = ?')->execute([$d['token']]);
            db()->prepare('DELETE FROM homey_links WHERE token = ?')->execute([$d['token']]);
        }
    }
    $tot = kvJson('homey_direct_total') ?: ['day' => $day, 'n' => 0];
    if ($tot['day'] !== $day) $tot = ['day' => $day, 'n' => 0];
    $tot['n'] += $sent;
    kvSet('homey_direct_total', wdJson($tot));
    return ['ok' => true, 'sent' => $sent];
}

function wdHealth(): array {
    $ok = true;
    try { db()->query('SELECT 1'); } catch (Throwable) { $ok = false; }
    return ['ok' => $ok, 'db' => $ok ? db_driver() : 'fout', 'apns' => wdApnsConfigured(), 'appStoreConnect' => wdAscConfigured(),
        'beheer' => wdBeheerConfigured(), 'time' => gmdate('c')];
}

function wdBeheerConfigured(): bool { return setting('BEHEER_USER') !== '' && mb_strlen(setting('BEHEER_PASSWORD')) >= 6; }
