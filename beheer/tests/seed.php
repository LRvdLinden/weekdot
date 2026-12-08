<?php
declare(strict_types=1);
// Voorbeeldgegevens voor lokaal bekijken/screenshots:  WEEKDOT_BEHEER_PRIVATE=/tmp/wdb php beheer/tests/seed.php
// Schrijft ook een test-config.php met inlog demo / demo1234 (alleen in die tijdelijke map).
$dir = getenv('WEEKDOT_BEHEER_PRIVATE') ?: exit("Zet WEEKDOT_BEHEER_PRIVATE\n");
@mkdir($dir, 0700, true);
file_put_contents("$dir/config.php", "<?php return ['BEHEER_USER' => 'demo', 'BEHEER_PASSWORD' => 'demo1234', 'CRON_SECRET' => 'lokaal'];\n");
require __DIR__ . '/../web/api/_lib/beheer.php';
mt_srand(7);
$db = db();
foreach (['asc_sales', 'track_daily', 'installs', 'install_days', 'apple_devices', 'push_runs', 'push_log', 'feedback', 'reviews', 'page_daily', 'admin_notices'] as $t) $db->exec("DELETE FROM $t");
for ($i = 1; $i < 365; $i++) {
    $day = wdDaysAgo($i); $boost = $i < 20 ? 2.2 : 1; $ver = $i < 9 ? '1.0.7' : ($i < 40 ? '1.0.6' : '1.0.5');
    foreach (['iPhone' => 14, 'iPad' => 5, 'Mac' => 4] as $dev => $base) foreach (['NL' => 0.7, 'BE' => 0.2, 'DE' => 0.1] as $cc => $f) {
        $n = (int)round(mt_rand(50, 150) / 100 * $base * $boost * $f);
        if ($n) wdUpsert('asc_sales', ['day' => $day, 'device' => $dev, 'kind' => 'download', 'version' => $ver, 'country' => $cc, 'units' => $n], ['day', 'device', 'kind', 'version', 'country'], ['units']);
        if ($i === 8 || $i === 9) wdUpsert('asc_sales', ['day' => $day, 'device' => $dev, 'kind' => 'update', 'version' => '1.0.7', 'country' => $cc, 'units' => (int)($base * 6 * $f)], ['day', 'device', 'kind', 'version', 'country'], ['units']);
    }
    if ($i < 60) foreach ([['/android/', 'nl', 6], ['/en/android/', 'en', 2], ['/', 'nl', 3]] as [$p, $l, $b]) {
        $n = mt_rand(0, $b * 2); if ($n) wdUpsert('track_daily', ['day' => $day, 'event' => 'download_click', 'platform' => 'android', 'page' => $p, 'lang' => $l, 'n' => $n], ['day', 'event', 'platform', 'page', 'lang'], ['n']);
    }
    if ($i < 60) { $n = mt_rand(2, 9); wdUpsert('track_daily', ['day' => $day, 'event' => 'download_click', 'platform' => 'ios', 'page' => '/', 'lang' => 'nl', 'n' => $n], ['day', 'event', 'platform', 'page', 'lang'], ['n']); }
}
kvSet('asc_sync', (string)time()); kvSet('tick', (string)time()); kvSet('apple_check', (string)time());
for ($k = 0; $k < 140; $k++) {
    $id = sprintf('%08x-0000-4000-8000-%012x', $k, $k); $start = mt_rand(1, 55); $code = $start < 6 ? 3 : ($start < 25 ? 2 : 1);
    $name = ['1.0.0', '1.0.1', '1.1.0'][$code - 1]; $last = mt_rand(0, min($start, 20));
    wdUpsert('installs', ['install' => $id, 'platform' => 'android', 'version_name' => $name, 'version_code' => $code, 'os' => 'Android 15', 'locale' => 'nl-NL',
        'first_seen' => time() - $start * 86400, 'last_seen' => time() - $last * 86400], ['install']);
    for ($d = $last; $d <= $start; $d++) if (mt_rand(0, 3)) {
        $c = $d < 6 ? $code : min($code, $d < 25 ? 2 : 1);
        wdUpsert('install_days', ['day' => wdDaysAgo($d), 'install' => $id, 'platform' => 'android', 'version_name' => ['1.0.0', '1.0.1', '1.1.0'][$c - 1], 'version_code' => $c], ['day', 'install']);
    }
}
kvSet('android_latest', wdJson(wdAndroidValidate(['versionName' => '1.1.0', 'versionCode' => 3, 'url' => 'https://weekdot.com/download/weekdot.apk',
    'notes' => ['nl' => 'Widgets en een snellere weekweergave.', 'en' => 'Widgets and a faster week view.']])));
kvSet('android_remote', wdJson(wdAndroidValidate(['versionName' => '1.0.1', 'versionCode' => 2, 'url' => 'https://weekdot.com/download/weekdot.apk'])));
foreach (range(1, 60) as $k) {
    $pf = ['ios', 'ios', 'ios', 'ipados', 'macos'][$k % 5]; $b = $k % 4 ? 102 : 101;
    wdUpsert('apple_devices', ['token' => hash('sha256', "dev$k"), 'platform' => $pf, 'env' => $k % 13 ? 'production' : 'sandbox', 'version' => $b === 102 ? '1.0.8' : '1.0.7',
        'build' => $b, 'locale' => $k % 3 ? 'nl-NL' : 'en-US', 'first_seen' => time() - $k * 86400, 'last_seen' => time() - $k * 3000, 'enabled' => 1, 'fails' => 0], ['token']);
}
kvSet('apple_live:ios', wdJson(['version' => '1.0.8', 'build' => 102, 'states' => [['version' => '1.0.9', 'state' => 'WAITING_FOR_REVIEW'], ['version' => '1.0.8', 'state' => 'READY_FOR_DISTRIBUTION']], 'since' => time() - 86400, 'checked' => time()]));
kvSet('apple_live:macos', wdJson(['version' => '1.0.8', 'build' => 102, 'states' => [['version' => '1.0.8', 'state' => 'READY_FOR_DISTRIBUTION']], 'since' => time() - 3600, 'checked' => time()]));
kvSet('apple_pushed:ios', '1.0.8 (102)'); kvSet('apple_pushed:macos', '1.0.7 (101)'); kvSet('apple_pending:macos', '1.0.8 (102)'); kvSet('apple_push_auto', '0');
$db->exec("INSERT INTO push_runs (at, platform, version, build, kind, recipients, ok, failed) VALUES (" . (time() - 86400) . ", 'ios', '1.0.8', 102, 'auto', 41, 40, 1)");
$db->exec("INSERT INTO push_runs (at, platform, version, build, kind, recipients, ok, failed) VALUES (" . (time() - 30 * 86400) . ", 'ios', '1.0.7', 101, 'auto', 22, 22, 0)");
foreach (range(1, 8) as $k) $db->exec("INSERT INTO push_log (run_id, at, platform, token_end, env, status, reason, ok) VALUES (1, " . (time() - 86400 + $k) . ", 'ios', '" . substr(hash('sha256', "dev$k"), -8) . "', 'production', " . ($k === 3 ? "410, 'Unregistered', 0" : "200, NULL, 1") . ")");
echo "Klaar: inloggen met demo / demo1234\n";

// 1.1: paginaweergaven, feedback, reviews, TestFlight, beheermeldingen
for ($i = 0; $i < 60; $i++) foreach ([['/', 'nl', 40], ['/android/', 'nl', 18], ['/', 'en', 12], ['/support/', 'nl', 6]] as [$p, $l, $b])
    foreach (['' => 0.5, 'google' => 0.3, 'community.homey.app' => 0.15, 'tweakers.net' => 0.05] as $ref => $f) {
        $n = (int)round(mt_rand(60, 140) / 100 * $b * $f); if ($n) wdUpsert('page_daily', ['day' => wdDaysAgo($i), 'page' => $p, 'lang' => $l, 'ref' => $ref, 'n' => $n], ['day', 'page', 'lang', 'ref'], ['n']);
    }
wdUpsert('feedback', ['id' => 'fb-demo-1', 'kind' => 'screenshot', 'created' => time() - 3600, 'comment' => "There doesn't appear to be a way to enable alerts only for specific calendars, from the settings page it seems to be all or none",
    'email' => 'tester@example.org', 'device' => 'iPhone16,2', 'os' => '26.1', 'platform' => 'IOS', 'app_version' => '1.0.7', 'build' => '102', 'shots' => '[]', 'handled' => 0, 'first_seen' => time()], ['id']);
wdUpsert('feedback', ['id' => 'fb-demo-2', 'kind' => 'crash', 'created' => time() - 86400 * 2, 'comment' => null, 'email' => null, 'device' => 'iPad14,1', 'os' => '26.0',
    'platform' => 'IOS', 'app_version' => '1.0.7', 'build' => '101', 'shots' => '[]', 'handled' => 1, 'handled_at' => time() - 86400, 'first_seen' => time()], ['id']);
foreach ([['r1', 5, 'Eindelijk WeekCal-vervanger', 'Precies wat ik zocht, en de Homey-koppeling is top.', 'NLD', null], ['r2', 4, 'Great app', 'Love the week grid. Would like per-calendar alerts.', 'GBR', 'Thanks! Per-calendar alerts are in 1.0.9.'],
             ['r3', 2, 'Mist iCloud-sync op Android', 'Op Android zie ik mijn iCloud niet.', 'BEL', null]] as $k => [$id, $st, $ti, $bo, $te, $resp])
    wdUpsert('reviews', ['id' => $id, 'created' => time() - $k * 86400 * 3, 'rating' => $st, 'title' => $ti, 'body' => $bo, 'nickname' => 'gebruiker' . $k, 'territory' => $te,
        'response_id' => $resp ? 'resp' . $k : null, 'response_body' => $resp, 'response_state' => $resp ? 'PUBLISHED' : null, 'response_at' => $resp ? time() - 3600 : null, 'first_seen' => time()], ['id']);
kvSet('ratings', wdJson([['country' => 'NL', 'average' => 4.8, 'count' => 23, 'version' => '1.0.7'], ['country' => 'BE', 'average' => 4.5, 'count' => 6, 'version' => '1.0.7'],
    ['country' => 'US', 'average' => 4.0, 'count' => 2, 'version' => '1.0.7'], ['country' => 'GB', 'average' => 0, 'count' => 0, 'version' => '1.0.7'], ['country' => 'DE', 'average' => 5, 'count' => 1, 'version' => '1.0.7']]));
kvSet('testflight', wdJson(['builds' => [['version' => '1.0.9', 'platform' => 'IOS', 'build' => '103', 'uploaded' => time() - 7200, 'expires' => time() + 89 * 86400, 'expired' => false, 'daysLeft' => 89, 'processing' => 'VALID', 'internal' => 'IN_BETA_TESTING', 'external' => 'IN_BETA_TESTING'],
    ['version' => '1.0.7', 'platform' => 'IOS', 'build' => '102', 'uploaded' => time() - 86400 * 85, 'expires' => time() + 5 * 86400, 'expired' => false, 'daysLeft' => 5, 'processing' => 'VALID', 'internal' => 'IN_BETA_TESTING', 'external' => 'IN_BETA_TESTING']],
    'testers' => 87, 'groups' => [['name' => 'Openbare beta', 'internal' => false, 'publicLink' => 'https://testflight.apple.com/join/kaFEvrXd'], ['name' => 'Intern', 'internal' => true, 'publicLink' => null]], 'at' => time()]));
kvSet('feedback_sync', (string)time()); kvSet('reviews_sync', (string)time());
foreach ([['feedback', 'Nieuwe TestFlight-feedback', 'There doesn\'t appear to be a way…'], ['live', 'iPhone/iPad 1.0.7 (102) is live', 'Update-melding gaat naar 41 apparaten.'], ['report', 'Weekdot · week 49', 'App Store: 120 downloads (+14)']] as $k => [$kind, $ti, $bo])
    $db->prepare('INSERT INTO admin_notices (at, kind, title, body, url, sent) VALUES (?, ?, ?, ?, ?, 2)')->execute([time() - $k * 7200, $kind, $ti, $bo, 'https://beheer.weekdot.com/']);
kvSet('apple_live:ios', wdJson(['version' => '1.0.7', 'build' => 102, 'states' => [], 'since' => time(), 'checked' => time()]));
kvSet('apple_live:macos', wdJson(['version' => '1.0.7', 'build' => 102, 'states' => [], 'since' => time(), 'checked' => time()]));
echo "1.1-gegevens toegevoegd\n";
