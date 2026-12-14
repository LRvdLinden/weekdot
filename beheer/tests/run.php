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
    'APPSTORE_CONNECT_P8' => $pem, 'VENDOR_APPSTORE_CONNECT' => '80000000', 'STATS_FORWARD' => '0'];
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
    if (str_contains($url, 'betaFeedbackScreenshotSubmissions')) return ['status' => 200, 'error' => null, 'body' => json_encode(['data' => [
        ['id' => 'fb1', 'attributes' => ['createdDate' => '2026-12-08T08:22:00Z', 'comment' => 'Alerts per calendar please', 'email' => 't@x.uk', 'deviceModel' => 'iPhone16,2',
            'osVersion' => '26.1', 'appPlatform' => 'IOS', 'screenshots' => [['url' => 'https://example.com/s.png', 'width' => 1, 'height' => 2, 'expirationDate' => '2026-12-20T00:00:00Z']]],
         'relationships' => ['build' => ['data' => ['id' => 'b1']]]]], 'included' => [['type' => 'builds', 'id' => 'b1', 'attributes' => ['version' => '103']]]])];
    if (str_contains($url, 'betaFeedbackCrashSubmissions/fbc1/crashLog')) return ['status' => 200, 'error' => null, 'body' => json_encode(['data' => ['attributes' => ['logText' => 'Thread 0 crashed']]])];
    if (str_contains($url, 'betaFeedbackCrashSubmissions')) return ['status' => 200, 'error' => null, 'body' => json_encode(['data' => $GLOBALS['crashes'] ?? []])];
    if (str_contains($url, '/customerReviewResponses')) { $GLOBALS['replied'][] = [$method, json_decode((string)$body, true)];
        return $method === 'DELETE' ? ['status' => 204, 'body' => '', 'error' => null] : ['status' => 201, 'error' => null, 'body' => json_encode(['data' => ['id' => 'resp9', 'attributes' => ['state' => 'PENDING_PUBLISH']]])]; }
    if (str_contains($url, '/customerReviews')) return ['status' => 200, 'error' => null, 'body' => json_encode(['data' => [
        ['id' => 'rv1', 'attributes' => ['createdDate' => '2026-12-07T10:00:00Z', 'rating' => 5, 'title' => 'Top', 'body' => 'Mooie app', 'reviewerNickname' => 'a', 'territory' => 'NLD']],
        ['id' => 'rv2', 'attributes' => ['createdDate' => '2026-12-06T10:00:00Z', 'rating' => 2, 'title' => '=cmd', 'body' => 'Mist iets', 'reviewerNickname' => 'b', 'territory' => 'GBR'],
         'relationships' => ['response' => ['data' => ['id' => 'resp1']]]]],
        'included' => [['type' => 'customerReviewResponses', 'id' => 'resp1', 'attributes' => ['responseBody' => 'Dank!', 'state' => 'PUBLISHED', 'lastModifiedDate' => '2026-12-07T11:00:00Z']]]])];
    if (str_contains($url, 'itunes.apple.com/lookup')) return ['status' => 200, 'error' => null, 'body' => json_encode(['results' => [['averageUserRating' => 4.6, 'userRatingCount' => 12, 'version' => '1.0.7']]])];
    if (str_contains($url, '/v1/builds?')) return ['status' => 200, 'error' => null, 'body' => json_encode(['data' => [
        ['id' => 'b103', 'attributes' => ['version' => '103', 'uploadedDate' => '2026-12-08T09:00:00Z', 'expirationDate' => gmdate('c', time() + 5 * 86400), 'expired' => false, 'processingState' => 'VALID'],
         'relationships' => ['preReleaseVersion' => ['data' => ['id' => 'p1']], 'buildBetaDetail' => ['data' => ['id' => 'd1']]]]],
        'included' => [['type' => 'preReleaseVersions', 'id' => 'p1', 'attributes' => ['version' => '1.0.9', 'platform' => 'IOS']],
                       ['type' => 'buildBetaDetails', 'id' => 'd1', 'attributes' => ['internalBuildState' => 'IN_BETA_TESTING', 'externalBuildState' => 'IN_BETA_TESTING']]]])];
    if (str_contains($url, '/v1/betaTesters')) return ['status' => 200, 'error' => null, 'body' => json_encode(['data' => [], 'meta' => ['paging' => ['total' => 42]]])];
    if (str_contains($url, '/betaGroups')) return ['status' => 200, 'error' => null, 'body' => json_encode(['data' => [['attributes' => ['name' => 'Publiek', 'isInternalGroup' => false,
        'publicLinkEnabled' => true, 'publicLink' => 'https://testflight.apple.com/join/kaFEvrXd']]]])];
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


// ================================================================== 1.1-uitbreidingen
// (9) paginaweergaven
$_SERVER['HTTP_USER_AGENT'] = 'Mozilla/5.0 (iPhone)';
wdTrack(['event' => 'pageview', 'platform' => 'web', 'page' => '/android/', 'lang' => 'nl', 'ref' => 'https://www.google.nl/search?q=weekdot']);
wdTrack(['event' => 'pageview', 'platform' => 'web', 'page' => '/android/', 'lang' => 'nl', 'ref' => 'https://community.homey.app/t/x/1?y=2']);
wdTrack(['event' => 'pageview', 'platform' => 'web', 'page' => '/', 'lang' => 'en', 'ref' => '']);
ok((int)wdOne("SELECT SUM(n) FROM page_daily") === 3, 'pageview telt');
ok(wdOne("SELECT ref FROM page_daily WHERE ref LIKE 'community%'") === 'community.homey.app', 'pageview: alleen host van verwijzer');
ok(wdRefHost('https://www.google.com/x') === 'google' && wdRefHost('https://t.co/abc') === 'x.com' && wdRefHost('https://weekdot.com/') === '', 'refHost');
$w = wdWebsiteStats(7);
ok($w['views'] === 3 && $w['pages'][0]['page'] === '/android/' && $w['pages'][0]['clicks'] === 2, 'website-statistiek met conversie');

// (4) TestFlight-feedback
$GLOBALS['crashes'] = [];
$fb = wdSyncFeedback(true);
ok($fb['new'] === 1 && wdFeedbackList()['open'] === 1, 'feedback opgehaald');
$GLOBALS['crashes'] = [['id' => 'fbc1', 'attributes' => ['createdDate' => '2026-12-08T09:00:00Z', 'deviceModel' => 'iPad', 'osVersion' => '26.1']]];
$apnsBefore = count($apns);
wdAdminRegister(['token' => str_repeat('c', 64), 'topic' => 'app.lrvdlinden.lrbeheer', 'env' => 'production']);
$fb = wdSyncFeedback(true);
ok($fb['new'] === 1 && count($apns) === $apnsBefore + 1, 'nieuwe crash geeft melding aan beheerder');
$last = end($apns);
ok(in_array('apns-topic: app.lrvdlinden.lrbeheer', $last['headers'], true) && $last['body']['lrenv'] === 'weekdot' && $last['body']['kind'] === 'feedback', 'beheermelding: topic, lrenv, soort');
$l = wdFeedbackHandle(['id' => 'fb1', 'handled' => true]);
ok($l['open'] === 1 && $l['items'][1]['handled'] === true, 'feedback afvinken');
ok(wdCrashLog('fbc1')['log'] === 'Thread 0 crashed', 'crashlog ophalen');

// (7) per soort uitzetten
wdAdminRegister(['token' => str_repeat('c', 64), 'topic' => 'app.lrvdlinden.lrbeheer', 'kinds' => ['review' => false]]);
throwsStatus(fn() => wdAdminRegister(['token' => str_repeat('c', 64), 'topic' => 'com.evil']), 400, 'onbekende app geweigerd');

// (5) reviews
$n0 = count($apns);
$rv = wdSyncReviews(true);
ok($rv['new'] === 2 && count($apns) === $n0, 'reviews opgehaald; eerste keer geen melding');
$list = wdReviewList();
ok($list['unanswered'] === 1 && $list['distribution']['5'] === 1 && $list['ratings'][0]['average'] === 4.6, 'reviews: onbeantwoord, verdeling, sterren');
$list = wdReviewReply(['id' => 'rv1', 'body' => 'Dank je wel!']);
ok($list['unanswered'] === 0 && $GLOBALS['replied'][0][1]['data']['relationships']['review']['data']['id'] === 'rv1', 'review beantwoorden');
throwsStatus(fn() => wdReviewReply(['id' => 'rv1', 'body' => '']), 400, 'leeg antwoord geweigerd');
wdReviewDelete(['id' => 'rv1']);
ok(wdReviewList()['unanswered'] === 1 && $GLOBALS['replied'][1][0] === 'DELETE', 'antwoord verwijderen');

// (6) TestFlight
$n0 = count($apns);
$tf = wdTestflight(true);
ok($tf['testers'] === 42 && $tf['builds'][0]['version'] === '1.0.9' && $tf['groups'][0]['publicLink'] !== null, 'TestFlight-overzicht');
ok(count($apns) === $n0 + 1 && wdTestflight(true) && count($apns) === $n0 + 1, 'verloopt-bijna-melding één keer');

// (8) Android minimumversie en notities
wdAndroidSet(['minVersionCode' => 2, 'urgent' => ['nl' => 'Werk bij', 'en' => 'Please update'], 'notesFor' => ['versionCode' => (int)wdAndroidLatest()['versionCode'], 'nl' => 'Nieuw!', 'en' => '']]);
$al = wdAndroidLatest();
ok($al['minVersionCode'] === 2 && $al['urgent']['nl'] === 'Werk bij' && $al['notes']['nl'] === 'Nieuw!' && $al['notes']['en'] !== '', 'android: minimumversie en notities');

// (1)(2)(3) overstap en opruimen
$ad = wdAdoption();
ok(isset($ad['ios']['share'], $ad['android']['active']) && $ad['ios']['active'] >= 1, 'overstap per platform');
db()->prepare('UPDATE apple_devices SET last_seen = ? WHERE enabled = 0')->execute([wdNow() - 40 * 86400]);
$gone = wdCleanDevices();
ok($gone >= 1 && wdDelivery()['cleaned'] === $gone, 'uitgeschakelde apparaten opgeruimd en geteld');

// (10) weekoverzicht en export
$r = wdMaybeWeekReport(true);
ok(isset($r['sent']) && wdReports()['history'][0]['week'] === $r['sent'], 'weekoverzicht bewaard');
[$name, $csv] = wdExport('reviews', 30);
ok(str_starts_with($name, 'weekdot-reviews-') && str_contains($csv, "'=cmd") && !str_contains($csv, ',=cmd'), 'CSV-export, geen formules');
[$name, $csv] = wdExport('daily', 30);
ok(count(explode("\n", trim($csv))) === 31, 'CSV per dag');
throwsStatus(fn() => wdExport('x', 7), 400, 'onbekende export');
$o = wdOverview(7);
ok(isset($o['adoption'], $o['delivery'], $o['website'], $o['counts']['openFeedback']), 'overview bevat de nieuwe onderdelen');

// (1.1.1) Homey-wekker: stille push naar gekoppelde Apple-apparaten
wdAppleRegister(['token' => $tok('e'), 'platform' => 'ios', 'env' => 'production', 'version' => '1.0.9', 'build' => '105', 'homey' => true]);
wdAppleRegister(['token' => $tok('a'), 'platform' => 'ios', 'env' => 'production', 'version' => '1.0.9', 'build' => '104']);
ok((int)wdOne('SELECT COUNT(*) FROM homey_devices') === 1, 'alleen apparaat met Homey in de wekker');
$n0 = count($apns);
$w = wdHomeyWake(true);
$last = end($apns);
ok($w['ok'] === 1 && count($apns) === $n0 + 1 && str_contains($last['url'], $tok('e')), 'stille push naar het Homey-apparaat');
ok(in_array('apns-push-type: background', $last['headers'], true) && in_array('apns-priority: 5', $last['headers'], true)
    && $last['body']['aps']['content-available'] === 1 && !isset($last['body']['aps']['alert']) && $last['body']['wd'] === 'homey', 'stille push: background, prioriteit 5, geen tekst');
ok(isset(wdHomeyWake()['skipped']), 'niet vaker dan elk uur');
ok(wdDelivery()['homey']['devices'] === 1 && wdDelivery()['homey']['lastOk'] === 1, 'wekker in de aflevering');
wdAppleRegister(['token' => $tok('e'), 'platform' => 'ios', 'env' => 'production', 'version' => '1.0.9', 'build' => '105', 'homey' => false]);
ok((int)wdOne('SELECT COUNT(*) FROM homey_devices') === 0, 'ontkoppeld: uit de wekker');
// 1.1.1 (111): koppel-hash en directe push op verzoek van de Homey-app
$hl = str_repeat('ab', 32);
wdAppleRegister(['token' => $tok('e'), 'platform' => 'ios', 'env' => 'production', 'version' => '1.1.1', 'build' => '111', 'homey' => true, 'homeyLink' => $hl]);
ok(wdOne('SELECT link FROM homey_links WHERE token = ?', [$tok('e')]) === $hl, 'koppel-hash opgeslagen');
$before = count($apns);
$r = wdHomeyWakeLink(['link' => $hl]);
ok($r['sent'] === 1 && count($apns) === $before + 1, 'directe push naar het gekoppelde apparaat');
$lastW = end($apns);
ok($lastW['body']['aps']['content-available'] === 1 && $lastW['body']['wd'] === 'homey', 'directe push is stil');
ok(wdHomeyWakeLink(['link' => $hl])['skipped'] === 'te snel', 'directe push: niet vaker dan eens per minuut');
ok(wdHomeyWakeLink(['link' => str_repeat('cd', 32)])['sent'] === 0, 'onbekende koppeling: niets verstuurd');
throwsStatus(fn() => wdHomeyWakeLink(['link' => 'kort']), 400, 'ongeldige koppeling');
ok(wdHomeyWakeStats()['directToday'] === 1, 'directe pushes in de statistiek');
wdAppleRegister(['token' => $tok('e'), 'platform' => 'ios', 'env' => 'production', 'version' => '1.1.1', 'build' => '111', 'homey' => false, 'homeyLink' => '']);
ok((int)wdOne('SELECT COUNT(*) FROM homey_links') === 0, 'ontkoppeld: koppel-hash weg');
unset($_SERVER['HTTP_AUTHORIZATION'], $_SERVER['REDIRECT_HTTP_AUTHORIZATION']);
throwsStatus(fn() => wdCiTick(), 401, 'ci/tick zonder token');

// --- schema werkt ook in MySQL-vorm (alleen de SQL-opbouw)
$GLOBALS['WD_TEST_CONFIG']['DB_DSN'] = 'mysql:host=x';
ok(str_contains(wdUpsertSql('kv', ['k', 'v'], ['k']), 'ON DUPLICATE KEY UPDATE v = VALUES(v)'), 'MySQL-upsert');
unset($GLOBALS['WD_TEST_CONFIG']['DB_DSN']);

// --- doorsturen naar stats.lrvdlinden.app
$GLOBALS['WD_TEST_CONFIG']['STATS_FORWARD'] = '1';
$statsCalls = [];
$prevMock = $GLOBALS['WD_HTTP_MOCK'];
$GLOBALS['WD_HTTP_MOCK'] = function ($method, $url, $headers, $body) use (&$statsCalls, $prevMock) {
    if (!str_starts_with($url, WD_STATS_API)) return $prevMock($method, $url, $headers, $body);
    $statsCalls[] = [$url, json_decode((string)$body, true), $headers];
    if (str_ends_with($url, '/beheer/login')) return ['status' => 200, 'error' => null, 'body' => json_encode(['token' => 'tok'])];
    return ['status' => 200, 'error' => null, 'body' => '{"ok":true}'];
};
wdStatsForward('/ping', ['install' => 'x', 'platform' => 'android']);
ok(str_ends_with($statsCalls[0][0], '/ping?app=weekdot') && $statsCalls[0][1]['app'] === 'weekdot' && $statsCalls[0][1]['install'] === 'x', 'doorsturen met app=weekdot');
$statsCalls = [];
$m = wdStatsMigrate(true);
$tables = array_values(array_unique(array_map(fn($c) => $c[1]['table'] ?? null, array_filter($statsCalls, fn($c) => str_contains($c[0], '/beheer/import')))));
ok(isset($m['done']) && kvGet('stats_migrated') !== null && in_array('installs', $tables, true) && in_array('apple_devices', $tables, true), 'bestaande gegevens overgezet');
ok(in_array('authorization: Bearer tok', end($statsCalls)[2], true), 'overzetten met de beheer-inlog van stats');
ok(isset(wdStatsMigrate()['skipped']), 'overzetten maar één keer');
$n0 = count($apns);
$live['IOS'] = ['2.0.0', '300'];
$r = wdAppleCheck(true);
ok(($r['ios']['via'] ?? '') === 'stats' && count($apns) === $n0 && (int)wdOne('SELECT COUNT(*) FROM push_queue') === 0, 'met stats: geen eigen update-melding');
wdAdminRegister(['token' => str_repeat('f', 64), 'topic' => 'app.lrvdlinden.weekbeheer', 'env' => 'production']);
$n0 = count($apns);
wdAdminNotify('report', 'x');
ok(count($apns) === $n0 + 1 && in_array('apns-topic: app.lrvdlinden.weekbeheer', end($apns)['headers'], true), 'met stats: alleen WeekBeheer krijgt nog meldingen van hier');
$GLOBALS['WD_HTTP_MOCK'] = $prevMock;

array_map('unlink', glob("$tmp/*")); @rmdir($tmp);
echo $fail ? "$fail van $n tests mislukt\n" : "Alle $n tests geslaagd\n";
exit($fail ? 1 : 0);
