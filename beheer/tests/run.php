<?php
declare(strict_types=1);
// Tests van de Weekdot-beheer API:  php beheer/tests/run.php   (geen netwerk: Apple en weekdot.com worden nagebootst)
$tmp = sys_get_temp_dir() . '/wdb-test-' . getmypid();
@mkdir($tmp, 0700, true);
putenv("WEEKDOT_BEHEER_PRIVATE=$tmp");
$key = openssl_pkey_new(['curve_name' => 'prime256v1', 'private_key_type' => OPENSSL_KEYTYPE_EC]);
openssl_pkey_export($key, $pem);
$GLOBALS['WD_TEST_CONFIG'] = ['BEHEER_USER' => 'tester', 'BEHEER_PASSWORD' => 'geheim123', 'APN_KEY_ID' => 'APNKEY1234', 'APN_P8_CERT' => str_replace("\n", '\n', $pem),
    'TEAM_ID' => 'EU3UY476T6', 'KEY_ID_APPSTORE_CONNECT' => 'ASCKEY1234', 'ISSUER_ID_APPSTORE_CONNECT' => '00000000-0000-0000-0000-000000000000',
    'APPSTORE_CONNECT_P8' => $pem, 'VENDOR_APPSTORE_CONNECT' => '80000000'];
require __DIR__ . '/../web/api/_lib/beheer.php';

$fail = 0; $n = 0;
function ok(bool $c, string $m): void { global $fail, $n; $n++; if (!$c) { $fail++; echo "FOUT: $m\n"; } }
function throwsStatus(callable $f, int $st, string $m): void { try { $f(); ok(false, "$m (geen fout)"); } catch (HttpError $e) { ok($e->status === $st, "$m (kreeg {$e->status})"); } }

// --- nagebootst internet
$live = ['IOS' => ['1.0.7', '101'], 'MAC_OS' => ['1.0.7', '101']];
$apns = []; $android = ['versionName' => '1.0.0', 'versionCode' => 1, 'url' => 'https://weekdot.com/download/weekdot.apk', 'notes' => ['nl' => 'Eerste', 'en' => 'First']];
$GLOBALS['WD_HTTP_MOCK'] = function ($method, $url, $headers, $body) use (&$live, &$apns, &$android) {
    if (str_starts_with($url, WD_ANDROID_JSON)) return ['status' => 200, 'body' => json_encode($android), 'error' => null];
    if (str_contains($url, '/appStoreVersions')) {
        preg_match('/platform\]=([A-Z_]+)/', $url, $m); [$v, $b] = $live[$m[1]];
        return ['status' => 200, 'error' => null, 'body' => json_encode([
            'data' => [['id' => 'v2', 'attributes' => ['versionString' => '9.9.9', 'appStoreState' => 'WAITING_FOR_REVIEW'], 'relationships' => ['build' => ['data' => ['id' => 'b9']]]],
                       ['id' => 'v1', 'attributes' => ['versionString' => $v, 'appStoreState' => 'READY_FOR_SALE', 'appVersionState' => 'READY_FOR_DISTRIBUTION'], 'relationships' => ['build' => ['data' => ['id' => 'b1']]]]],
            'included' => [['type' => 'builds', 'id' => 'b1', 'attributes' => ['version' => $b]], ['type' => 'builds', 'id' => 'b9', 'attributes' => ['version' => '999']]]])];
    }
    if (str_contains($url, '/salesReports')) {
        preg_match('/reportDate%5D=([0-9-]+)/', $url, $m);
        if ($m[1] !== wdDaysAgo(1) && $m[1] !== wdDaysAgo(2)) return ['status' => 404, 'body' => '', 'error' => null];
        $tsv = "Provider\tSKU\tTitle\tVersion\tProduct Type Identifier\tUnits\tCountry Code\tApple Identifier\tParent Identifier\tDevice\n"
             . "APPLE\tnl.lrvdlinden.weekdot\tWeekdot\t1.0.7\t1F\t5\tNL\t6826670273\t\tiPhone\n"
             . "APPLE\tnl.lrvdlinden.weekdot\tWeekdot\t1.0.7\t1F\t2\tBE\t6826670273\t\tiPad\n"
             . "APPLE\tnl.lrvdlinden.weekdot\tWeekdot\t1.0.7\tF1\t3\tNL\t6826670273\t\tDesktop\n"
             . "APPLE\tnl.lrvdlinden.weekdot\tWeekdot\t1.0.7\t7F\t9\tNL\t6826670273\t\tiPhone\n"
             . "APPLE\tother\tAndere app\t2.0\t1F\t50\tNL\t111\t\tiPhone\n";
        return ['status' => 200, 'body' => gzencode($tsv), 'error' => null];
    }
    if (str_contains($url, 'push.apple.com/3/device/')) {
        $apns[] = ['url' => $url, 'headers' => $headers, 'body' => json_decode($body, true)];
        return str_contains($url, 'dead') || str_ends_with($url, str_repeat('d', 64)) ? ['status' => 410, 'body' => '{"reason":"Unregistered"}', 'error' => null]
            : ['status' => 200, 'body' => '', 'error' => null];
    }
    return ['status' => 599, 'body' => '', 'error' => "onverwacht: $url"];
};

// --- track
$_SERVER['HTTP_USER_AGENT'] = 'Mozilla/5.0 (iPhone)';
wdTrack(['event' => 'download_click', 'platform' => 'android', 'page' => '/android/', 'lang' => 'nl']);
wdTrack(['event' => 'download_click', 'platform' => 'android', 'page' => '/android/', 'lang' => 'nl']);
wdTrack(['event' => 'download_click', 'platform' => 'ios', 'page' => '/<script>', 'lang' => 'de']);
ok((int)wdOne("SELECT n FROM track_daily WHERE platform = 'android'") === 2, 'track telt op');
ok(wdOne("SELECT page || lang FROM track_daily WHERE platform = 'ios'") === '/other', 'track schoont pagina en taal op');
throwsStatus(fn() => wdTrack(['event' => 'x', 'platform' => 'android']), 400, 'track: onbekend event');
$_SERVER['HTTP_USER_AGENT'] = 'Googlebot';
wdTrack(['event' => 'download_click', 'platform' => 'android', 'page' => '/android/', 'lang' => 'nl']);
ok((int)wdOne("SELECT n FROM track_daily WHERE platform = 'android'") === 2, 'track: bots tellen niet');

// --- ping
$id = '3f2b8c1e-1111-4222-8333-123456789abc';
$r = wdPing(['install' => $id, 'platform' => 'android', 'versionName' => '1.0.0', 'versionCode' => 1, 'os' => 'Android 15', 'locale' => 'nl-NL']);
ok($r['ok'] === true && $r['latestVersionCode'] === 1, 'ping geeft ok en de laatste versionCode');
$first = (int)wdOne('SELECT first_seen FROM installs');
wdPing(['install' => $id, 'platform' => 'android', 'versionName' => '1.0.1', 'versionCode' => 2]);
ok((int)wdOne('SELECT COUNT(*) FROM install_days') === 1 && wdOne('SELECT version_name FROM installs') === '1.0.1', 'ping: één per dag, versie bijgewerkt');
ok((int)wdOne('SELECT first_seen FROM installs') === $first, 'ping: first_seen blijft');
throwsStatus(fn() => wdPing(['install' => 'abc']), 400, 'ping: ongeldige id');

// --- Android-versie
ok(wdAndroidLatest()['versionCode'] === 1 && wdAndroidLatest()['source'] === 'weekdot.com', 'android/latest volgt android.json');
throwsStatus(fn() => wdAndroidSet(['versionName' => '1.1.0', 'versionCode' => 3, 'url' => 'https://evil.example/x.apk']), 400, 'android: alleen weekdot.com-URL');
wdAndroidSet(['versionName' => '1.1.0', 'versionCode' => 3, 'url' => 'https://weekdot.com/download/weekdot.apk', 'notes' => ['nl' => 'Nieuw', 'en' => 'New']]);
$l = wdAndroidLatest();
ok($l['versionCode'] === 3 && $l['source'] === 'beheer' && $l['notes']['en'] === 'New', 'android: beheer-versie wint');
$android['versionCode'] = 4; $android['versionName'] = '1.2.0'; wdAndroidRemote(true);
ok(wdAndroidLatest()['versionCode'] === 4, 'android: hogere android.json wint van beheer');
foreach (['versionName', 'versionCode', 'url', 'published', 'minSdk', 'notes'] as $k) ok(array_key_exists($k, wdAndroidLatest()), "android/latest heeft $k");

// --- Apple-registratie
$tok = fn($c) => str_repeat($c, 64);
wdAppleRegister(['token' => $tok('a'), 'platform' => 'ios', 'env' => 'production', 'version' => '1.0.6', 'build' => '99', 'locale' => 'nl-NL']);
wdAppleRegister(['token' => $tok('b'), 'platform' => 'ipados', 'env' => 'sandbox', 'version' => '1.0.7', 'build' => '101', 'locale' => 'en-US']);
wdAppleRegister(['token' => $tok('c'), 'platform' => 'macos', 'env' => 'production', 'version' => '1.0.6', 'build' => '99', 'locale' => 'en-GB']);
wdAppleRegister(['token' => $tok('d'), 'platform' => 'ios', 'env' => 'production', 'version' => '1.0.6', 'build' => '99', 'locale' => 'nl-BE']);
throwsStatus(fn() => wdAppleRegister(['token' => 'xyz', 'platform' => 'ios']), 400, 'register: ongeldig token');
ok((int)wdOne('SELECT COUNT(*) FROM apple_devices') === 4, 'register: 4 apparaten');

// --- App Store-versie en meldingen
$r = wdAppleCheck(true);
ok(!empty($r['ios']['baseline']) && !empty($r['macos']['baseline']) && !$apns, 'eerste controle = nulpunt, geen melding');
$live['IOS'] = ['1.0.8', '102'];
$r = wdAppleCheck(true);
ok(($r['ios']['run']['recipients'] ?? -1) === 3 && ($r['macos']['new'] ?? null) === false, 'nieuwe iOS-versie: 3 iPhones/iPads met oudere build, Mac niet');
$d = wdDrainQueue(5);
ok($d['sent'] === 3 && count($apns) === 3, 'wachtrij verstuurd');
ok(!array_filter($apns, fn($a) => str_contains($a['url'], $tok('c'))), 'Mac kreeg geen iOS-melding');
$nl = array_values(array_filter($apns, fn($a) => str_contains($a['url'], $tok('a'))))[0];
ok($nl['body']['aps']['alert']['title'] === 'Weekdot 1.0.8 staat klaar' && $nl['body']['url'] === WD_STORE_URL, 'melding in het Nederlands met App Store-link');
ok(in_array('apns-topic: nl.lrvdlinden.weekdot', $nl['headers'], true), 'APNs-topic is de bundle-id');
ok((int)wdOne('SELECT enabled FROM apple_devices WHERE token = ?', [$tok('d')]) === 0, 'dood token (410) wordt uitgezet');
$apns = [];
wdAppleCheck(true);
ok(!$apns && (int)wdOne('SELECT COUNT(*) FROM push_queue') === 0, 'zelfde versie: geen tweede melding');
kvSet('apple_push_auto', '0');
$live['MAC_OS'] = ['1.0.8', '102'];
$r = wdAppleCheck(true);
ok(!empty($r['macos']['pending']) && !wdDrainQueue(2)['sent'], 'automatisch uit: macOS alleen klaargezet');
$s = wdAppleSendNow(['platform' => 'macos']);
ok($s['run']['recipients'] === 1 && $s['drain']['sent'] === 1 && str_contains($apns[0]['body']['aps']['alert']['body'], 'Mac'), 'handmatig versturen naar de Mac');
$t = wdTestPush(substr($tok('b'), -8));
ok($t['ok'] && str_contains(end($apns)['url'], 'sandbox'), 'testmelding naar sandbox-apparaat');

// --- downloads uit App Store Connect
ok(count(wdParseSales("Title\tUnits\n")) === 0, 'sales: zonder kolommen leeg');
$r = wdSyncSales(true);
ok($r['fetched'] === 2, 'sales: 2 dagen opgehaald');
ok((int)wdOne("SELECT SUM(units) FROM asc_sales WHERE kind = 'download'") === 20, 'sales: alleen Weekdot (2 dagen x 10)');
ok((int)wdOne("SELECT SUM(units) FROM asc_sales WHERE device = 'Mac'") === 6, 'sales: Mac herkend');

// --- inloggen en dashboard
throwsStatus(fn() => wdLogin(['user' => 'tester', 'password' => 'fout']), 401, 'login: fout wachtwoord');
$login = wdLogin(['user' => 'Tester', 'password' => 'geheim123']);
$_SERVER['HTTP_AUTHORIZATION'] = 'Bearer ' . $login['token'];
wdRequireAdmin(); ok(true, 'token geldig');
$_SERVER['HTTP_AUTHORIZATION'] = 'Bearer ' . $login['token'] . 'x';
throwsStatus(fn() => wdRequireAdmin(), 401, 'gewijzigd token geweigerd');
$o = wdOverview(30);
ok($o['totals']['appleDownloads'] === 20 && $o['totals']['androidClicks'] === 2 && $o['totals']['androidActive7'] === 1, 'overview: totalen');
ok(count($o['perDay']) === 30 && $o['platforms'][0]['platform'] === 'ios' && $o['platforms'][0]['downloads'] === 10, 'overview: per dag en per platform');
ok($o['androidVersions'][0]['versionName'] === '1.0.1' && $o['appleVersions'][0]['version'] === '1.0.7', 'overview: per versie');
ok($o['live']['ios']['live']['version'] === '1.0.8' && $o['live']['ios']['live']['build'] === 102, 'overview: live versie');
$a = wdAppleAdmin();
ok(count($a['devices']) === 4 && count($a['runs']) >= 3, 'apple-beheer: apparaten en runs');
ok(!str_contains(wdJson($a), $tok('a')), 'apple-beheer toont geen volledige tokens');

// --- schema werkt ook in MySQL-vorm (alleen de SQL-opbouw)
$GLOBALS['WD_TEST_CONFIG']['DB_DSN'] = 'mysql:host=x';
ok(str_contains(wdUpsertSql('kv', ['k', 'v'], ['k']), 'ON DUPLICATE KEY UPDATE v = VALUES(v)'), 'MySQL-upsert');
unset($GLOBALS['WD_TEST_CONFIG']['DB_DSN']);

array_map('unlink', glob("$tmp/*")); @rmdir($tmp);
echo $fail ? "$fail van $n tests mislukt\n" : "Alle $n tests geslaagd\n";
exit($fail ? 1 : 0);
