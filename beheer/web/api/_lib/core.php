<?php
declare(strict_types=1);
/**
 * Weekdot-beheer (beheer.weekdot.com): configuratie, database en hulpfuncties. Zelfde opzet als api.a-alerts.nl:
 * PHP op de eigen hosting, geheimen in een privé config.php buiten de webmap (nooit in de repo of de ZIP).
 */

const WD_APP_ID = '6826670273';
const WD_BUNDLE = 'nl.lrvdlinden.weekdot';
const WD_STORE_URL = 'https://apps.apple.com/us/app/weekdot/id6826670273';
const WD_ANDROID_JSON = 'https://weekdot.com/download/android.json';
const WD_ANDROID_APK = 'https://weekdot.com/download/weekdot.apk';
const WD_PLATFORMS = ['android', 'ios', 'ipados', 'macos', 'watchos'];

final class HttpError extends RuntimeException {
    public function __construct(public int $status, string $message) { parent::__construct($message); }
}

/** De map met config.php en de SQLite-database: buiten de webmap. */
function wdPrivateDir(): string {
    static $dir = null;
    if ($dir !== null) return $dir;
    $env = getenv('WEEKDOT_BEHEER_PRIVATE') ?: '';
    if ($env !== '') return $dir = rtrim($env, '/');
    $web = dirname(__DIR__, 2); // .../web (document root van beheer.weekdot.com)
    $candidates = [dirname($web) . '/weekdot-beheer-private', $web . '/api/_private'];
    foreach ($candidates as $c) if (is_file($c . '/config.php')) return $dir = $c;
    return $dir = $candidates[0];
}

/** Instelling uit config.php (array), anders uit de omgeving. Nooit loggen. */
function setting(string $key): string {
    static $cfg = null;
    if ($cfg === null) {
        $cfg = [];
        $file = wdPrivateDir() . '/config.php';
        if (is_file($file)) { $c = require $file; if (is_array($c)) $cfg = $c; }
    }
    $test = isset($GLOBALS['WD_TEST_CONFIG']) && is_array($GLOBALS['WD_TEST_CONFIG']) ? $GLOBALS['WD_TEST_CONFIG'] : [];
    $v = $test[$key] ?? $cfg[$key] ?? getenv($key);
    return is_string($v) ? trim($v) : (is_scalar($v) ? (string)$v : '');
}

function wdNow(): int { return time(); }
function wdDay(?int $t = null): string {
    return (new DateTimeImmutable('@' . ($t ?? wdNow())))->setTimezone(new DateTimeZone('Europe/Amsterdam'))->format('Y-m-d');
}
function wdDaysAgo(int $n): string { return wdDay(wdNow() - $n * 86400); }
function wdJson(mixed $v): string { return json_encode($v, JSON_UNESCAPED_UNICODE | JSON_UNESCAPED_SLASHES | JSON_INVALID_UTF8_SUBSTITUTE); }
function wdB64url(string $s): string { return rtrim(strtr(base64_encode($s), '+/', '-_'), '='); }
function wdStr(mixed $v, int $max): ?string {
    if (!is_string($v) && !is_int($v) && !is_float($v)) return null;
    $s = trim(preg_replace('/[\x00-\x1F\x7F]/u', '', (string)$v) ?? '');
    return $s === '' ? null : mb_substr($s, 0, $max);
}

// ------------------------------------------------------------------ database (SQLite standaard, MySQL/MariaDB optioneel)

function db(): PDO {
    static $pdo = null;
    if ($pdo) return $pdo;
    $dsn = setting('DB_DSN');
    if ($dsn === '') {
        $dir = wdPrivateDir();
        if (!is_dir($dir)) @mkdir($dir, 0700, true);
        if (!is_file($dir . '/.htaccess')) @file_put_contents($dir . '/.htaccess', "Require all denied\n");
        $dsn = 'sqlite:' . $dir . '/weekdot-beheer.sqlite';
    }
    $pdo = new PDO($dsn, setting('DB_USER') ?: null, setting('DB_PASS') ?: null, [
        PDO::ATTR_ERRMODE => PDO::ERRMODE_EXCEPTION, PDO::ATTR_DEFAULT_FETCH_MODE => PDO::FETCH_ASSOC,
    ]);
    if (wdSqlite()) { $pdo->exec('PRAGMA busy_timeout = 5000'); $pdo->exec('PRAGMA journal_mode = WAL'); }
    wdEnsureSchema($pdo);
    return $pdo;
}
function wdSqlite(): bool { return db_driver() === 'sqlite'; }
function db_driver(): string {
    $dsn = setting('DB_DSN');
    return $dsn === '' ? 'sqlite' : strtolower(explode(':', $dsn, 2)[0]);
}
function wdEnsureSchema(PDO $pdo): void {
    $sql = (string)file_get_contents(__DIR__ . '/schema.sql');
    $ver = substr(hash('sha256', $sql), 0, 16);
    try {
        $q = $pdo->query("SELECT v FROM kv WHERE k = 'schema'");
        if ($q && $q->fetchColumn() === $ver) return;
    } catch (Throwable) {}
    $auto = db_driver() === 'sqlite' ? 'INTEGER PRIMARY KEY AUTOINCREMENT' : 'BIGINT PRIMARY KEY AUTO_INCREMENT';
    foreach (preg_split('/;\s*\n/', str_replace('{AUTO}', $auto, $sql)) as $st) {
        $st = trim((string)preg_replace('/^\s*--[^\n]*$/m', '', $st));
        if ($st !== '') $pdo->exec($st);
    }
    $pdo->prepare(wdUpsertSql('kv', ['k', 'v', 'at'], ['k']))->execute(['schema', $ver, wdNow()]);
}

/** INSERT … ON CONFLICT/ON DUPLICATE KEY. $add: kolommen die opgeteld worden in plaats van vervangen. */
function wdUpsertSql(string $table, array $cols, array $keys, array $add = []): string {
    $ph = implode(', ', array_fill(0, count($cols), '?'));
    $sets = [];
    foreach ($cols as $c) {
        if (in_array($c, $keys, true)) continue;
        if (db_driver() === 'sqlite') $sets[] = in_array($c, $add, true) ? "$c = $table.$c + excluded.$c" : "$c = excluded.$c";
        else $sets[] = in_array($c, $add, true) ? "$c = $c + VALUES($c)" : "$c = VALUES($c)";
    }
    $base = "INSERT INTO $table (" . implode(', ', $cols) . ") VALUES ($ph)";
    if (!$sets) return (db_driver() === 'sqlite' ? 'INSERT OR IGNORE' : 'INSERT IGNORE') . substr($base, 6);
    return db_driver() === 'sqlite'
        ? $base . ' ON CONFLICT(' . implode(', ', $keys) . ') DO UPDATE SET ' . implode(', ', $sets)
        : $base . ' ON DUPLICATE KEY UPDATE ' . implode(', ', $sets);
}
function wdUpsert(string $table, array $row, array $keys, array $add = []): void {
    db()->prepare(wdUpsertSql($table, array_keys($row), $keys, $add))->execute(array_values($row));
}
function wdAll(string $sql, array $args = []): array { $q = db()->prepare($sql); $q->execute($args); return $q->fetchAll(); }
function wdOne(string $sql, array $args = []): mixed { $q = db()->prepare($sql); $q->execute($args); return $q->fetchColumn(); }

function kvGet(string $k): ?string { $v = wdOne('SELECT v FROM kv WHERE k = ?', [$k]); return $v === false || $v === null ? null : (string)$v; }
function kvAt(string $k): int { return (int)(wdOne('SELECT at FROM kv WHERE k = ?', [$k]) ?: 0); }
function kvSet(string $k, string $v): void { wdUpsert('kv', ['k' => $k, 'v' => $v, 'at' => wdNow()], ['k']); }
function kvJson(string $k): ?array { $v = kvGet($k); $d = $v === null ? null : json_decode($v, true); return is_array($d) ? $d : null; }
function kvDel(string $k): void { db()->prepare('DELETE FROM kv WHERE k = ?')->execute([$k]); }

// ------------------------------------------------------------------ HTTP naar buiten

/** ['status','body','error']. $http2 voor APNs; $curl hergebruikt een handle (zelfde HTTP/2-verbinding). */
function wdHttp(string $method, string $url, array $headers = [], ?string $body = null, int $timeout = 20, bool $http2 = false, mixed $curl = null): array {
    if (isset($GLOBALS['WD_HTTP_MOCK']) && is_callable($GLOBALS['WD_HTTP_MOCK'])) return ($GLOBALS['WD_HTTP_MOCK'])($method, $url, $headers, $body);
    $ch = $curl ?: curl_init();
    curl_setopt_array($ch, [
        CURLOPT_URL => $url, CURLOPT_RETURNTRANSFER => true, CURLOPT_CUSTOMREQUEST => $method, CURLOPT_TIMEOUT => $timeout,
        CURLOPT_CONNECTTIMEOUT => 8, CURLOPT_HTTPHEADER => $headers, CURLOPT_FOLLOWLOCATION => !$http2,
        CURLOPT_USERAGENT => 'Weekdot-beheer/1.0 (+https://weekdot.com)', CURLOPT_POSTFIELDS => $body ?? '',
    ] + ($http2 ? [CURLOPT_HTTP_VERSION => CURL_HTTP_VERSION_2_0] : []));
    if ($body === null) curl_setopt($ch, CURLOPT_POSTFIELDS, null);
    if ($method === 'GET') curl_setopt($ch, CURLOPT_HTTPGET, true);
    $b = curl_exec($ch);
    $st = (int)curl_getinfo($ch, CURLINFO_HTTP_CODE);
    $err = $b === false ? curl_error($ch) : null;
    if (!$curl) curl_close($ch);
    return ['status' => $st, 'body' => is_string($b) ? $b : '', 'error' => $err];
}

// ------------------------------------------------------------------ ES256 (APNs en App Store Connect)

function wdPem(string $p8): string {
    $pem = trim(str_replace('\n', "\n", $p8));
    if ($pem === '') return '';
    if (!str_contains($pem, "\n") || !str_contains($pem, 'BEGIN')) {
        $body = preg_replace('/-----[^-]+-----|\s+/', '', $pem);
        $pem = "-----BEGIN PRIVATE KEY-----\n" . chunk_split((string)$body, 64, "\n") . "-----END PRIVATE KEY-----";
    }
    return $pem;
}
function wdHasKey(string $kid, string $iss, string $p8): bool { return $kid !== '' && $iss !== '' && str_contains(wdPem($p8), 'PRIVATE KEY'); }
function wdDerToRaw(string $der): string {
    $o = 2; if (ord($der[1]) & 0x80) $o += ord($der[1]) & 0x7f;
    $lr = ord($der[$o + 1]); $r = substr($der, $o + 2, $lr); $o += 2 + $lr;
    $ls = ord($der[$o + 1]); $s = substr($der, $o + 2, $ls);
    return str_pad(ltrim($r, "\x00"), 32, "\x00", STR_PAD_LEFT) . str_pad(ltrim($s, "\x00"), 32, "\x00", STR_PAD_LEFT);
}
function wdEs256(array $header, array $claims, string $p8): string {
    $data = wdB64url(json_encode($header, JSON_UNESCAPED_SLASHES)) . '.' . wdB64url(json_encode($claims, JSON_UNESCAPED_SLASHES));
    $key = openssl_pkey_get_private(wdPem($p8));
    if (!$key) throw new RuntimeException('ES256-sleutel onleesbaar');
    if (!openssl_sign($data, $der, $key, OPENSSL_ALGO_SHA256)) throw new RuntimeException('ES256 ondertekenen mislukt');
    return $data . '.' . wdB64url(wdDerToRaw($der));
}
