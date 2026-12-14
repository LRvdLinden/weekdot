<?php
declare(strict_types=1);
/**
 * Doorsturen naar stats.lrvdlinden.app (centrale cijfers van alle apps, gebruikt door LRbeheer).
 *
 * - Elk binnenkomend `track`, `ping` en `apple/register` wordt na het antwoord ook naar stats gestuurd (`app=weekdot`).
 * - Eén keer worden de bestaande gegevens (installaties, kliks, paginaweergaven, Apple-apparaten) overgezet, via de
 *   gedeelde beheer-inlog (BEHEER_USER / BEHEER_PASSWORD) en POST /api/beheer/import.
 * - Zolang dit aan staat (STATS_FORWARD, standaard aan) verstuurt stats de update-meldingen aan gebruikers en de
 *   meldingen aan LRbeheer; dit beheer doet dat dan niet meer zelf (geen dubbele meldingen). WeekBeheer krijgt zijn
 *   meldingen nog wel van hier, en de Homey-wekker blijft hier.
 *
 * Uitzetten: 'STATS_FORWARD' => '0' in config.php.
 */
require_once __DIR__ . '/core.php';

const WD_STATS_API = 'https://stats.lrvdlinden.app/api';
const WD_STATS_TABLES = ['installs' => 'install', 'install_days' => 'day, install', 'track_daily' => 'day, event, platform, page, lang',
    'page_daily' => 'day, page, lang, ref', 'apple_devices' => 'token'];

function wdStatsOn(): bool { return setting('STATS_FORWARD') !== '0'; }
function wdStatsApi(): string { return rtrim(setting('STATS_API') ?: WD_STATS_API, '/'); }

/** Doorsturen van één openbaar verzoek (na het antwoord aan de app; fouten worden alleen gelogd). */
function wdStatsForward(string $path, array $body): void {
    if (!wdStatsOn()) return;
    try {
        $ua = substr((string)($_SERVER['HTTP_USER_AGENT'] ?? 'Weekdot'), 0, 200);
        $r = wdHttp('POST', wdStatsApi() . $path . '?app=weekdot', ['content-type: application/json', 'user-agent: ' . $ua],
            wdJson(['app' => 'weekdot'] + $body), 6);
        if ($r['status'] >= 400 || $r['error']) kvSet('stats_forward_error', wdJson(['path' => $path, 'status' => $r['status'], 'error' => $r['error'], 'at' => wdNow()]));
    } catch (Throwable $e) {
        error_log('[weekdot-beheer stats] ' . $e->getMessage());
    }
}

/** Bearer-token van stats (gedeelde beheer-inlog), 25 dagen bewaard. */
function wdStatsToken(): ?string {
    $t = kvJson('stats_token');
    if ($t && ($t['exp'] ?? 0) > wdNow() + 86400) return (string)$t['token'];
    $r = wdHttp('POST', wdStatsApi() . '/beheer/login', ['content-type: application/json'],
        wdJson(['user' => setting('BEHEER_USER'), 'password' => setting('BEHEER_PASSWORD')]), 15);
    $j = json_decode($r['body'], true);
    if ($r['status'] !== 200 || empty($j['token'])) return null;
    kvSet('stats_token', wdJson(['token' => $j['token'], 'exp' => wdNow() + 25 * 86400]));
    return (string)$j['token'];
}

/** Eenmalig de bestaande gegevens overzetten, in stukken van 500 rijen (gaat verder waar hij gebleven was). */
function wdStatsMigrate(bool $force = false): array {
    if (!wdStatsOn()) return ['skipped' => 'uit'];
    if (!$force && kvGet('stats_migrated') !== null) return ['skipped' => 'al gedaan'];
    if (!$force && wdNow() - kvAt('stats_migrate_try') < 15 * 60) return ['skipped' => 'recent'];
    kvSet('stats_migrate_try', (string)wdNow());
    $token = wdStatsToken();
    if (!$token) return ['error' => 'Inloggen bij stats.lrvdlinden.app lukt niet (staat de site online en is Stats-config gedraaid?)'];
    $pos = kvJson('stats_migrate_pos') ?? [];
    $end = microtime(true) + 40;
    $sent = [];
    foreach (WD_STATS_TABLES as $t => $order) {
        $off = (int)($pos[$t] ?? 0);
        while (microtime(true) < $end) {
            $rows = wdAll("SELECT * FROM $t ORDER BY $order LIMIT 500 OFFSET $off");
            if (!$rows) { $pos[$t] = -1; break; }
            $r = wdHttp('POST', wdStatsApi() . '/beheer/import?app=weekdot', ['content-type: application/json', 'authorization: Bearer ' . $token],
                wdJson(['table' => $t, 'rows' => $rows]), 30);
            if ($r['status'] === 401) { kvDel('stats_token'); return ['error' => 'stats: sessie verlopen, volgende keer opnieuw']; }
            if ($r['status'] !== 200) { kvSet('stats_migrate_pos', wdJson($pos)); return ['error' => "stats import $t: HTTP {$r['status']}"]; }
            $off += count($rows);
            $pos[$t] = $off;
            $sent[$t] = ($sent[$t] ?? 0) + count($rows);
            if (count($rows) < 500) { $pos[$t] = -1; break; }
        }
        if (($pos[$t] ?? 0) !== -1) { kvSet('stats_migrate_pos', wdJson($pos)); return ['partial' => $sent]; }
    }
    kvSet('stats_migrate_pos', wdJson($pos));
    kvSet('stats_migrated', (string)wdNow());
    return ['done' => $sent];
}

function wdStatsStatus(): array {
    return ['on' => wdStatsOn(), 'migrated' => kvAt('stats_migrated') ?: null, 'lastError' => kvJson('stats_forward_error')];
}
