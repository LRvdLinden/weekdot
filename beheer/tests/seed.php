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
foreach (['asc_sales', 'track_daily', 'installs', 'install_days', 'apple_devices', 'push_runs', 'push_log'] as $t) $db->exec("DELETE FROM $t");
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
