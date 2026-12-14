<?php
declare(strict_types=1);
// Weekdot-beheer API (beheer.weekdot.com/api/…). Alle routes komen hier binnen via .htaccess.
require_once __DIR__ . '/_lib/beheer.php';

function wdRespond(int $status, mixed $data = null, array $headers = []): void {
    http_response_code($status);
    header('cache-control: no-store');
    foreach ($headers as $h) header($h);
    if ($status !== 204) { header('content-type: application/json; charset=utf-8'); echo wdJson($data); }
}
function wdBody(): array {
    $raw = (string)file_get_contents('php://input', false, null, 0, 65536);
    if ($raw === '') return $_POST ?: [];
    $j = json_decode($raw, true);
    if (!is_array($j)) throw new HttpError(400, 'Ongeldige JSON');
    return $j;
}

$method = $_SERVER['REQUEST_METHOD'] ?? 'GET';
$path = '/' . trim(explode('?', (string)($_SERVER['REQUEST_URI'] ?? '/'), 2)[0], '/');
$path = preg_replace('#^/api#', '', $path) ?: '/';
$public = in_array($path, ['/track', '/ping', '/android/latest', '/apple/register', '/homey/wake', '/health', '/setup', '/ci/notify', '/ci/tick'], true);

header('Access-Control-Allow-Origin: *');
header('Access-Control-Allow-Methods: GET, POST, OPTIONS');
header('Access-Control-Allow-Headers: content-type, authorization');
header('X-Robots-Tag: noindex');
if ($method === 'OPTIONS') { wdRespond(204, null, ['Access-Control-Max-Age: 86400']); exit; }

$tick = false;
$forward = null; // [pad, body]: na het antwoord doorsturen naar stats.lrvdlinden.app (zie _lib/stats.php)
try {
    $route = "$method $path";
    switch (true) {
        case $route === 'POST /track': $fb = wdBody(); wdTrack($fb); wdRespond(204); $tick = true; $forward = ['/track', $fb]; break;
        case $route === 'POST /ping': $fb = wdBody(); wdRespond(200, wdPing($fb)); $tick = true; $forward = ['/ping', $fb]; break;
        case $route === 'GET /android/latest':
            $l = wdAndroidLatest(); unset($l['source']);
            if (empty($l['versionCode'])) throw new HttpError(404, 'Nog geen Android-versie');
            http_response_code(200); header('content-type: application/json; charset=utf-8'); header('cache-control: public, max-age=300');
            echo wdJson($l); $tick = true; break;
        case $route === 'POST /homey/wake': wdRespond(200, wdHomeyWakeLink(wdBody())); break;
        case $route === 'POST /apple/register': $fb = wdBody(); wdRespond(200, wdAppleRegister($fb)); $tick = true; $forward = ['/apple/register', $fb]; break;
        case $route === 'GET /health': wdRespond(200, wdHealth()); break;
        case $route === 'POST /setup': wdRespond(200, wdSetup(wdBody())); break;
        case $route === 'POST /ci/notify': wdRespond(200, wdCiNotify(wdBody())); break;
        case $route === 'POST /ci/tick': wdRespond(200, wdCiTick()); break;
        case $route === 'GET /cron' || $route === 'POST /cron':
            $secret = setting('CRON_SECRET');
            if ($secret === '' || !hash_equals($secret, (string)($_GET['key'] ?? ''))) throw new HttpError(403, 'Geen toegang');
            @set_time_limit(120);
            wdRespond(200, wdTick(isset($_GET['force']))); break;

        case $route === 'POST /beheer/login': wdRespond(200, wdLogin(wdBody())); break;
        case str_starts_with($path, '/beheer/'):
            wdRequireAdmin();
            switch ($route) {
                case 'GET /beheer/overview': wdRespond(200, wdOverview((int)($_GET['days'] ?? 30))); $tick = true; break;
                case 'GET /beheer/android': wdRespond(200, wdAndroidAdmin()); break;
                case 'POST /beheer/android': wdRespond(200, wdAndroidSet(wdBody())); break;
                case 'GET /beheer/apple': wdRespond(200, wdAppleAdmin()); break;
                case 'POST /beheer/apple':
                    $b = wdBody();
                    if (array_key_exists('autoPush', $b)) kvSet('apple_push_auto', $b['autoPush'] ? '1' : '0');
                    wdRespond(200, wdAppleAdmin()); break;
                case 'POST /beheer/apple/check': @set_time_limit(90); $r = wdAppleCheck(true); $q = wdDrainQueue(20);
                    wdRespond(200, ['check' => $r, 'queue' => $q] + wdAppleAdmin()); break;
                case 'POST /beheer/apple/send': @set_time_limit(90); wdRespond(200, wdAppleSendNow(wdBody())); break;
                case 'POST /beheer/apple/test': wdRespond(200, wdTestPush((string)(wdBody()['tokenEnd'] ?? ''))); break;
                case 'POST /beheer/sync': @set_time_limit(120); wdRespond(200, wdTick(true)); break;
                case 'GET /beheer/feedback': wdRespond(200, wdFeedbackList()); break;
                case 'POST /beheer/feedback': wdRespond(200, wdFeedbackHandle(wdBody())); break;
                case 'POST /beheer/feedback/sync': @set_time_limit(90); wdSyncFeedback(true); wdRespond(200, wdFeedbackList()); break;
                case 'GET /beheer/feedback/crashlog': wdRespond(200, wdCrashLog((string)($_GET['id'] ?? ''))); break;
                case 'GET /beheer/reviews': wdRespond(200, wdReviewList()); break;
                case 'POST /beheer/reviews/sync': @set_time_limit(90); wdSyncReviews(true); wdRespond(200, wdReviewList()); break;
                case 'POST /beheer/reviews/reply': wdRespond(200, wdReviewReply(wdBody())); break;
                case 'POST /beheer/reviews/delete': wdRespond(200, wdReviewDelete(wdBody())); break;
                case 'GET /beheer/testflight': wdRespond(200, wdTestflight(isset($_GET['force']))); break;
                case 'GET /beheer/website': wdRespond(200, wdWebsiteStats((int)($_GET['days'] ?? 30))); break;
                case 'POST /beheer/push/register': wdRespond(200, wdAdminRegister(wdBody())); break;
                case 'GET /beheer/push/notices': wdRespond(200, ['notices' => wdAdminNotices(), 'kinds' => WD_ADMIN_KINDS]); break;
                case 'POST /beheer/push/test': wdRespond(200, wdAdminNotify((string)(wdBody()['kind'] ?? 'report'), 'Testmelding Weekdot-beheer', 'Meldingen werken op dit apparaat.', '')); break;
                case 'GET /beheer/report': wdRespond(200, wdReports()); break;
                case 'POST /beheer/report/send': wdRespond(200, wdMaybeWeekReport(true)); break;
                case 'GET /beheer/export':
                    [$name, $csv] = wdExport((string)($_GET['type'] ?? 'daily'), (int)($_GET['days'] ?? 365));
                    http_response_code(200); header('content-type: text/csv; charset=utf-8'); header('cache-control: no-store');
                    header('content-disposition: attachment; filename="' . $name . '"'); echo $csv; break;
                default: throw new HttpError(404, 'Niet gevonden');
            }
            break;
        default: throw new HttpError(404, 'Niet gevonden');
    }
} catch (HttpError $e) {
    wdRespond($e->status, ['error' => $e->getMessage()]);
} catch (Throwable $e) {
    error_log('[weekdot-beheer] ' . $e->getMessage());
    wdRespond(500, ['error' => str_contains($e->getMessage(), 'SQLSTATE') ? 'Databasefout' : 'Serverfout']);
}
if ($forward) {
    if (function_exists('fastcgi_finish_request')) fastcgi_finish_request();
    wdStatsForward($forward[0], $forward[1]);
}
if ($tick && setting('CRON_SECRET') === '') wdMaybeTick();
