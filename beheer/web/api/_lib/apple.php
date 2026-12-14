<?php
declare(strict_types=1);
/**
 * Apple: App Store Connect (Sales & Trends-downloads en de live versie per platform) en APNs (update-meldingen).
 *
 * Geheimen (config.php, namen zoals in LRvdLinden/app.lrvdlinden.secrets):
 *   APN_KEY_ID, APN_P8_CERT, TEAM_ID                         APNs-sleutel (.p8 met APNs-rechten, voor het hele team)
 *   KEY_ID_APPSTORE_CONNECT, ISSUER_ID_APPSTORE_CONNECT,
 *   APPSTORE_CONNECT_P8, VENDOR_APPSTORE_CONNECT              App Store Connect API-sleutel + vendornummer
 *
 * Update-meldingen: iOS (iPhone en iPad) en macOS elk apart. Pas als App Store Connect voor dat platform een nieuwe
 * versie op READY_FOR_SALE / READY_FOR_DISTRIBUTION zet, krijgen de apparaten van dát platform met een oudere build één
 * melding met de App Store-link. De eerste versie die het beheer ziet is alleen een nulpunt (geen melding).
 */
require_once __DIR__ . '/core.php';

const WD_PUSH_PLATFORMS = ['ios' => ['asc' => 'IOS', 'devices' => ['ios', 'ipados']], 'macos' => ['asc' => 'MAC_OS', 'devices' => ['macos']]];

// ------------------------------------------------------------------ APNs

function wdTeamId(): string { return setting('APN_TEAM_ID') ?: setting('TEAM_ID'); }
function wdApnsConfigured(): bool { return wdHasKey(setting('APN_KEY_ID'), wdTeamId(), setting('APN_P8_CERT')); }
function wdApnsJwt(): string {
    $row = kvJson('apns_jwt');
    if ($row && wdNow() - (int)$row['at'] < 45 * 60 && ($row['kid'] ?? '') === setting('APN_KEY_ID')) return (string)$row['t'];
    $t = wdEs256(['alg' => 'ES256', 'kid' => setting('APN_KEY_ID')], ['iss' => wdTeamId(), 'iat' => wdNow()], setting('APN_P8_CERT'));
    kvSet('apns_jwt', wdJson(['t' => $t, 'at' => wdNow(), 'kid' => setting('APN_KEY_ID')]));
    return $t;
}

/** Eén melding naar één apparaat: ['ok','status','reason']. */
function wdApnsSend(array $device, array $payload, string $collapse = '', mixed $curl = null, string $topic = '', bool $background = false): array {
    if (!wdApnsConfigured()) return ['ok' => false, 'status' => 0, 'reason' => 'APNs niet ingesteld'];
    $host = $device['env'] === 'sandbox' ? 'https://api.sandbox.push.apple.com' : 'https://api.push.apple.com';
    try {
        // stille push (content-available): Apple eist push-type background en prioriteit 5
        $h = ['authorization: bearer ' . wdApnsJwt(), 'apns-topic: ' . ($topic !== '' ? $topic : (setting('APN_TOPIC') ?: WD_BUNDLE)),
            'apns-push-type: ' . ($background ? 'background' : 'alert'), 'apns-priority: ' . ($background ? '5' : '10'),
            'apns-expiration: ' . (wdNow() + ($background ? 3600 : 3 * 86400)), 'content-type: application/json'];
        if ($collapse !== '') $h[] = 'apns-collapse-id: ' . substr($collapse, 0, 64);
        $r = wdHttp('POST', $host . '/3/device/' . $device['token'], $h, wdJson($payload), 15, true, $curl);
        if ($r['error']) return ['ok' => false, 'status' => 0, 'reason' => substr($r['error'], 0, 80)];
        $reason = null;
        if ($r['status'] !== 200) $reason = json_decode($r['body'], true)['reason'] ?? null;
        return ['ok' => $r['status'] === 200, 'status' => $r['status'], 'reason' => $reason];
    } catch (Throwable $e) {
        return ['ok' => false, 'status' => 0, 'reason' => substr($e->getMessage(), 0, 80)];
    }
}
function wdDeadToken(array $r): bool {
    return $r['status'] === 410 || in_array($r['reason'], ['BadDeviceToken', 'Unregistered', 'DeviceTokenNotForTopic'], true);
}

/** Tekst van de update-melding in de taal van het apparaat (nl of anders Engels). */
function wdUpdatePayload(string $pf, string $version, ?string $locale): array {
    $nl = str_starts_with(strtolower((string)$locale), 'nl');
    $title = $nl ? "Weekdot $version staat klaar" : "Weekdot $version is available";
    $body = $pf === 'macos'
        ? ($nl ? 'Er is een nieuwe versie voor de Mac in de App Store. Tik om bij te werken.' : 'A new version for Mac is in the App Store. Tap to update.')
        : ($nl ? 'Er is een nieuwe versie voor iPhone en iPad in de App Store. Tik om bij te werken.' : 'A new version for iPhone and iPad is in the App Store. Tap to update.');
    return ['aps' => ['alert' => ['title' => $title, 'body' => $body], 'sound' => 'default', 'thread-id' => 'weekdot-update'],
        'type' => 'app_update', 'platform' => $pf, 'version' => $version, 'url' => WD_STORE_URL];
}

// ------------------------------------------------------------------ App Store Connect

function wdAscP8(): string {
    $p8 = setting('APPSTORE_CONNECT_P8') ?: setting('P8_APPSTORE_CONNECT');
    if ($p8 === '' && setting('KEY_ID_APPSTORE_CONNECT') !== '' && setting('KEY_ID_APPSTORE_CONNECT') === setting('APN_KEY_ID')) $p8 = setting('APN_P8_CERT');
    return $p8;
}
function wdAscConfigured(): bool { return wdHasKey(setting('KEY_ID_APPSTORE_CONNECT'), setting('ISSUER_ID_APPSTORE_CONNECT'), wdAscP8()); }
function wdVendor(): string { return setting('VENDOR_APPSTORE_CONNECT') ?: setting('VENDOR_NUMBER_APPSTORE_CONNECT'); }
function wdAscJwt(): string {
    $t = wdNow();
    return wdEs256(['alg' => 'ES256', 'kid' => setting('KEY_ID_APPSTORE_CONNECT'), 'typ' => 'JWT'],
        ['iss' => setting('ISSUER_ID_APPSTORE_CONNECT'), 'iat' => $t, 'exp' => $t + 15 * 60, 'aud' => 'appstoreconnect-v1'], wdAscP8());
}

/** Product Type Identifier → soort (apps: 1/3/7 iPhone, F iPad/universeel, T iPad, F1/F3/F7 Mac). */
function wdSalesKind(string $type): ?string {
    $t = strtoupper(trim($type));
    if (in_array($t, ['1', '1F', '1T', 'F1', '1E', '1EP', '1EU'], true)) return 'download';
    if (in_array($t, ['3', '3F', '3T', 'F3'], true)) return 'redownload';
    if (in_array($t, ['7', '7F', '7T', 'F7'], true)) return 'update';
    return null;
}
function wdSalesDevice(string $device, string $type): string {
    $d = strtolower(trim($device));
    if (in_array($d, ['iphone', 'ipod touch', 'ipod'], true)) return 'iPhone';
    if ($d === 'ipad') return 'iPad';
    if ($d === 'desktop' || $d === 'mac' || str_starts_with(strtoupper(trim($type)), 'F')) return 'Mac';
    if ($d === 'apple watch' || $d === 'watch') return 'Apple Watch';
    if ($d === 'apple tv') return 'Apple TV';
    if ($d === 'apple vision' || $d === 'vision') return 'Vision';
    return 'Overig';
}

/** SALES/SUMMARY-rapport (tab-gescheiden) → rijen van Weekdot per apparaat/soort/versie/land. */
function wdParseSales(string $tsv): array {
    $lines = array_values(array_filter(preg_split('/\r?\n/', $tsv), fn($l) => trim($l) !== ''));
    if (!$lines) return [];
    $head = array_map(fn($h) => strtolower(trim($h)), explode("\t", $lines[0]));
    $col = fn(string $n) => ($i = array_search($n, $head, true)) === false ? -1 : $i;
    [$iType, $iUnits, $iDevice, $iParent, $iApple, $iSku, $iTitle, $iVer, $iCountry] = [$col('product type identifier'), $col('units'),
        $col('device'), $col('parent identifier'), $col('apple identifier'), $col('sku'), $col('title'), $col('version'), $col('country code')];
    if ($iType < 0 || $iUnits < 0) return [];
    $appleId = setting('ASC_APPLE_ID') ?: WD_APP_ID;
    $sum = [];
    foreach (array_slice($lines, 1) as $line) {
        $c = explode("\t", $line);
        $g = fn(int $i) => $i >= 0 ? trim($c[$i] ?? '') : '';
        if ($g($iParent) !== '') continue; // in-app aankopen
        $isOurs = $iApple >= 0 ? $g($iApple) === $appleId
            : (strtolower($g($iSku)) === strtolower(WD_BUNDLE) || strtolower($g($iTitle)) === 'weekdot');
        if (!$isOurs) continue;
        $kind = wdSalesKind($g($iType));
        $units = (int)$g($iUnits);
        if (!$kind || $units === 0) continue;
        $device = wdSalesDevice($g($iDevice), $g($iType));
        $version = $g($iVer) !== '' ? substr($g($iVer), 0, 32) : '?';
        $country = strtoupper(substr($g($iCountry), 0, 2)) ?: '??';
        $k = "$device|$kind|$version|$country";
        $sum[$k] ??= ['device' => $device, 'kind' => $kind, 'version' => $version, 'country' => $country, 'units' => 0];
        $sum[$k]['units'] += $units;
    }
    return array_values($sum);
}

/** Dagen (nieuwste eerst) waarvan het rapport nog opgehaald moet worden. */
function wdDaysToFetch(string $today, array $have, int $back = 365, int $max = 10): array {
    $out = [];
    $t = strtotime($today . 'T00:00:00Z');
    for ($i = 1; $i <= $back && count($out) < $max; $i++) {
        $d = gmdate('Y-m-d', $t - $i * 86400);
        if (!isset($have[$d])) $out[] = $d;
    }
    return $out;
}

/** Ontbrekende dagrapporten ophalen (max. 10 per keer, tot een jaar terug). */
function wdSyncSales(bool $force = false): array {
    if (!wdAscConfigured() || wdVendor() === '') return ['skipped' => 'App Store Connect niet ingesteld'];
    if (!$force && wdNow() - kvAt('asc_sync') < 3600) return ['skipped' => 'recent'];
    kvSet('asc_sync', (string)wdNow());
    $have = kvJson('asc_days') ?? [];
    $today = wdDay();
    $todo = wdDaysToFetch($today, $have);
    if (!$todo) return ['fetched' => 0];
    $jwt = wdAscJwt();
    $fetched = 0; $errors = [];
    foreach ($todo as $day) {
        $q = http_build_query(['filter[frequency]' => 'DAILY', 'filter[reportDate]' => $day, 'filter[reportSubType]' => 'SUMMARY',
            'filter[reportType]' => 'SALES', 'filter[vendorNumber]' => wdVendor(), 'filter[version]' => '1_1']);
        $r = wdHttp('GET', 'https://api.appstoreconnect.apple.com/v1/salesReports?' . $q, ['authorization: Bearer ' . $jwt, 'accept: application/a-gzip'], null, 40);
        $age = (int)round((strtotime($today) - strtotime($day)) / 86400);
        if ($r['status'] === 404) { if ($age >= 3) $have[$day] = 1; continue; } // geen rapport: geen downloads die dag
        if ($r['status'] !== 200) { $errors[] = "$day: HTTP {$r['status']}"; if ($r['status'] === 401 || $r['status'] === 403) break; continue; }
        $tsv = @gzdecode($r['body']);
        if ($tsv === false) $tsv = $r['body'];
        db()->beginTransaction();
        db()->prepare('DELETE FROM asc_sales WHERE day = ?')->execute([$day]);
        foreach (wdParseSales($tsv) as $row) wdUpsert('asc_sales', ['day' => $day] + $row, ['day', 'device', 'kind', 'version', 'country'], ['units']);
        db()->commit();
        if ($age >= 2) $have[$day] = 1; // de laatste dagen kunnen nog veranderen
        $fetched++;
    }
    $cut = gmdate('Y-m-d', strtotime($today) - 400 * 86400);
    $have = array_filter($have, fn($v, $d) => $d > $cut, ARRAY_FILTER_USE_BOTH);
    kvSet('asc_days', wdJson($have));
    kvSet('asc_sync_result', wdJson(['fetched' => $fetched, 'errors' => $errors, 'at' => wdNow()]));
    return ['fetched' => $fetched, 'errors' => $errors];
}

function wdVersionCmp(string $a, string $b): int {
    $x = array_map('intval', explode('.', $a)); $y = array_map('intval', explode('.', $b));
    for ($i = 0; $i < 4; $i++) if (($x[$i] ?? 0) !== ($y[$i] ?? 0)) return ($x[$i] ?? 0) <=> ($y[$i] ?? 0);
    return 0;
}

/** Nieuwste versie van één platform (IOS of MAC_OS) die live is in de App Store, met build; null als er geen is. */
function wdAscLive(string $ascPlatform, string $jwt): ?array {
    $url = 'https://api.appstoreconnect.apple.com/v1/apps/' . WD_APP_ID . '/appStoreVersions?filter[platform]=' . $ascPlatform
        . '&limit=10&include=build&fields[builds]=version&fields[appStoreVersions]=versionString,appStoreState,appVersionState,build';
    $r = wdHttp('GET', $url, ['authorization: Bearer ' . $jwt], null, 20);
    if ($r['status'] !== 200) throw new RuntimeException("App Store Connect $ascPlatform HTTP {$r['status']}");
    $j = json_decode($r['body'], true) ?: [];
    $builds = [];
    foreach ($j['included'] ?? [] as $i) if (($i['type'] ?? '') === 'builds') $builds[$i['id']] = $i['attributes']['version'] ?? null;
    $live = array_values(array_filter($j['data'] ?? [], fn($v) => in_array($v['attributes']['appStoreState'] ?? '', ['READY_FOR_SALE', 'READY_FOR_DISTRIBUTION'], true)
        || ($v['attributes']['appVersionState'] ?? '') === 'READY_FOR_DISTRIBUTION'));
    usort($live, fn($a, $b) => wdVersionCmp($b['attributes']['versionString'], $a['attributes']['versionString']));
    $states = array_map(fn($v) => ['version' => $v['attributes']['versionString'] ?? '?', 'state' => $v['attributes']['appVersionState'] ?? $v['attributes']['appStoreState'] ?? '?'],
        array_slice($j['data'] ?? [], 0, 3));
    if (!$live) return ['version' => null, 'build' => null, 'states' => $states];
    $v = $live[0];
    $bid = $v['relationships']['build']['data']['id'] ?? null;
    return ['version' => $v['attributes']['versionString'], 'build' => $bid && is_numeric($builds[$bid] ?? null) ? (int)$builds[$bid] : null, 'states' => $states];
}

function wdAutoPush(): bool { $v = kvGet('apple_push_auto'); return $v === null ? setting('APPLE_PUSH_AUTO') !== '0' : $v === '1'; }

/**
 * Controleert per platform de live versie. Nieuw (andere versie/build dan bij de vorige melding)? Dan een melding naar de
 * apparaten van dat platform met een oudere build. Met automatisch versturen uit: alleen 'klaar om te versturen'.
 */
function wdAppleCheck(bool $force = false): array {
    if (!wdAscConfigured()) return ['skipped' => 'App Store Connect niet ingesteld'];
    if (!$force && wdNow() - kvAt('apple_check') < 15 * 60) return ['skipped' => 'recent'];
    kvSet('apple_check', (string)wdNow());
    $jwt = wdAscJwt();
    $out = [];
    foreach (WD_PUSH_PLATFORMS as $pf => $cfg) {
        try { $live = wdAscLive($cfg['asc'], $jwt); }
        catch (Throwable $e) { $out[$pf] = ['error' => $e->getMessage()]; continue; }
        $prev = kvJson("apple_live:$pf");
        $since = $prev && ($prev['version'] ?? null) === $live['version'] && ($prev['build'] ?? null) === $live['build'] ? ($prev['since'] ?? wdNow()) : wdNow();
        kvSet("apple_live:$pf", wdJson($live + ['since' => $since, 'checked' => wdNow()]));
        if (!$live['version']) { $out[$pf] = ['live' => null]; continue; }
        $key = $live['version'] . ' (' . ($live['build'] ?? '?') . ')';
        $pushed = kvGet("apple_pushed:$pf");
        if ($pushed === $key) { $out[$pf] = ['live' => $key, 'new' => false]; continue; }
        if ($pushed === null) { kvSet("apple_pushed:$pf", $key); $out[$pf] = ['live' => $key, 'baseline' => true]; continue; }
        // stats.lrvdlinden.app verstuurt de update-melding (en meldt LRbeheer); hier alleen bijhouden.
        if (function_exists('wdStatsOn') && wdStatsOn()) { kvSet("apple_pushed:$pf", $key); kvDel("apple_pending:$pf"); $out[$pf] = ['live' => $key, 'via' => 'stats']; continue; }
        if (!wdAutoPush() || !wdApnsConfigured()) {
            if (kvGet("apple_pending:$pf") !== $key && function_exists('wdAdminNotify'))
                wdAdminNotify('live', ($pf === 'macos' ? 'Mac' : 'iPhone/iPad') . " $key is live", 'De update-melding staat klaar om te versturen.', 'updates');
            kvSet("apple_pending:$pf", $key);
            $out[$pf] = ['live' => $key, 'pending' => true];
            continue;
        }
        $run = wdQueueUpdate($pf, $live['version'], $live['build'], 'auto');
        kvSet("apple_pushed:$pf", $key);
        kvDel("apple_pending:$pf");
        $out[$pf] = ['live' => $key, 'run' => $run];
        if (function_exists('wdAdminNotify')) wdAdminNotify('live', ($pf === 'macos' ? 'Mac' : 'iPhone/iPad') . " $key is live",
            "Update-melding gaat naar {$run['recipients']} apparaten.", 'updates');
    }
    kvSet('apple_check_result', wdJson($out + ['at' => wdNow()]));
    return $out;
}

/** Zet een update-melding klaar voor alle apparaten van het platform met een oudere build. Geeft de run terug. */
function wdQueueUpdate(string $pf, string $version, ?int $build, string $kind): array {
    $devs = WD_PUSH_PLATFORMS[$pf]['devices'];
    $in = implode(',', array_fill(0, count($devs), '?'));
    $rows = wdAll("SELECT token, version, build FROM apple_devices WHERE enabled = 1 AND platform IN ($in)", $devs);
    $tokens = [];
    foreach ($rows as $d) {
        if ($build !== null && $d['build'] !== null && (int)$d['build'] >= $build) continue;
        if ($build === null && $d['version'] !== null && wdVersionCmp((string)$d['version'], $version) >= 0) continue;
        $tokens[] = $d['token'];
    }
    db()->prepare('INSERT INTO push_runs (at, platform, version, build, kind, recipients) VALUES (?, ?, ?, ?, ?, ?)')
        ->execute([wdNow(), $pf, $version, $build, $kind, count($tokens)]);
    $id = (int)db()->lastInsertId();
    $ins = db()->prepare(wdUpsertSql('push_queue', ['run_id', 'token'], ['run_id', 'token']));
    foreach ($tokens as $t) $ins->execute([$id, $t]);
    return ['id' => $id, 'platform' => $pf, 'version' => $version, 'build' => $build, 'recipients' => count($tokens)];
}

/** Verstuurt de wachtrij (binnen een tijdsbudget; de rest volgt bij de volgende tik). */
function wdDrainQueue(int $budget = 20): array {
    if (!wdApnsConfigured()) return ['skipped' => 'APNs niet ingesteld'];
    $end = microtime(true) + $budget;
    $sent = 0; $ok = 0;
    $curl = curl_init();
    $runs = [];
    while (microtime(true) < $end) {
        $batch = wdAll('SELECT q.run_id, q.token, r.platform AS pf, r.version, d.env, d.locale, d.platform FROM push_queue q
            JOIN push_runs r ON r.id = q.run_id LEFT JOIN apple_devices d ON d.token = q.token ORDER BY q.run_id LIMIT 50');
        if (!$batch) break;
        foreach ($batch as $b) {
            if (microtime(true) >= $end) break;
            db()->prepare('DELETE FROM push_queue WHERE run_id = ? AND token = ?')->execute([$b['run_id'], $b['token']]);
            if ($b['env'] === null) continue; // apparaat inmiddels weg
            $res = wdApnsSend(['token' => $b['token'], 'env' => $b['env']], wdUpdatePayload($b['pf'], $b['version'], $b['locale']), 'weekdot-update-' . $b['pf'], $curl);
            wdLogPush((int)$b['run_id'], $b, $res);
            $sent++; if ($res['ok']) $ok++;
            $runs[(int)$b['run_id']] = true;
        }
    }
    curl_close($curl);
    return ['sent' => $sent, 'ok' => $ok, 'runs' => array_keys($runs)];
}

function wdLogPush(int $runId, array $device, array $res): void {
    db()->prepare('INSERT INTO push_log (run_id, at, platform, token_end, env, status, reason, ok) VALUES (?, ?, ?, ?, ?, ?, ?, ?)')
        ->execute([$runId, wdNow(), $device['platform'] ?? null, substr((string)$device['token'], -8), $device['env'] ?? null, $res['status'], $res['reason'], $res['ok'] ? 1 : 0]);
    if ($runId > 0) db()->prepare('UPDATE push_runs SET ' . ($res['ok'] ? 'ok = ok + 1' : 'failed = failed + 1') . ' WHERE id = ?')->execute([$runId]);
    if (!$res['ok'] && wdDeadToken($res)) db()->prepare('UPDATE apple_devices SET enabled = 0, fails = fails + 1 WHERE token = ?')->execute([$device['token']]);
}

/** Testmelding naar één apparaat (op het einde van het token gekozen in het beheer). */
function wdTestPush(string $tokenEnd): array {
    if (!preg_match('/^[0-9a-f]{6,12}$/', $tokenEnd)) throw new HttpError(400, 'Kies een apparaat');
    $d = wdAll('SELECT token, platform, env, locale, version FROM apple_devices WHERE token LIKE ? ORDER BY last_seen DESC LIMIT 1', ['%' . $tokenEnd]);
    if (!$d) throw new HttpError(404, 'Apparaat niet gevonden');
    $d = $d[0];
    $pf = $d['platform'] === 'macos' ? 'macos' : 'ios';
    $live = kvJson("apple_live:$pf");
    $payload = wdUpdatePayload($pf, (string)($live['version'] ?? $d['version'] ?? '1.0'), $d['locale']);
    $payload['aps']['alert']['title'] = '[Test] ' . $payload['aps']['alert']['title'];
    $res = wdApnsSend($d, $payload);
    db()->prepare('INSERT INTO push_runs (at, platform, version, build, kind, recipients) VALUES (?, ?, ?, NULL, ?, 1)')
        ->execute([wdNow(), $pf, (string)($live['version'] ?? '-'), 'test']);
    wdLogPush((int)db()->lastInsertId(), $d, $res);
    return $res;
}
