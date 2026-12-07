-- Weekdot-beheer. Werkt op SQLite (standaard) en MySQL/MariaDB; {AUTO} wordt per database ingevuld.
-- Geen persoonsgegevens: geen IP-adressen, alleen tellers, een willekeurige installatie-id (Android) en APNs-tokens.
CREATE TABLE IF NOT EXISTS kv (k VARCHAR(100) NOT NULL PRIMARY KEY, v TEXT, at BIGINT NOT NULL DEFAULT 0);

-- Klikken op de website (download_click …), per dag opgeteld.
CREATE TABLE IF NOT EXISTS track_daily (day CHAR(10) NOT NULL, event VARCHAR(32) NOT NULL, platform VARCHAR(16) NOT NULL,
  page VARCHAR(120) NOT NULL, lang VARCHAR(8) NOT NULL, n INT NOT NULL DEFAULT 0, PRIMARY KEY (day, event, platform, page, lang));

-- Android: actieve installaties (ping max 1x per dag per installatie).
CREATE TABLE IF NOT EXISTS installs (install CHAR(36) NOT NULL PRIMARY KEY, platform VARCHAR(16) NOT NULL, version_name VARCHAR(32),
  version_code INT, os VARCHAR(40), locale VARCHAR(16), first_seen BIGINT NOT NULL, last_seen BIGINT NOT NULL);
CREATE TABLE IF NOT EXISTS install_days (day CHAR(10) NOT NULL, install CHAR(36) NOT NULL, platform VARCHAR(16) NOT NULL,
  version_name VARCHAR(32), version_code INT, PRIMARY KEY (day, install));

-- Apple: apparaten die een melding willen bij een nieuwe App Store-versie.
CREATE TABLE IF NOT EXISTS apple_devices (token VARCHAR(200) NOT NULL PRIMARY KEY, platform VARCHAR(16) NOT NULL, env VARCHAR(12) NOT NULL,
  version VARCHAR(32), build INT, locale VARCHAR(16), first_seen BIGINT NOT NULL, last_seen BIGINT NOT NULL,
  enabled INT NOT NULL DEFAULT 1, fails INT NOT NULL DEFAULT 0);

-- App Store Connect Sales & Trends (dagrapport), per dag/apparaat/soort/versie/land.
CREATE TABLE IF NOT EXISTS asc_sales (day CHAR(10) NOT NULL, device VARCHAR(20) NOT NULL, kind VARCHAR(12) NOT NULL,
  version VARCHAR(32) NOT NULL, country CHAR(2) NOT NULL, units INT NOT NULL DEFAULT 0, PRIMARY KEY (day, device, kind, version, country));

-- Pushmeldingen bij een nieuwe versie: één run per platform/versie, wachtrij en log met het antwoord van Apple.
CREATE TABLE IF NOT EXISTS push_runs (id {AUTO}, at BIGINT NOT NULL, platform VARCHAR(8) NOT NULL, version VARCHAR(32) NOT NULL,
  build INT, kind VARCHAR(12) NOT NULL, recipients INT NOT NULL DEFAULT 0, ok INT NOT NULL DEFAULT 0, failed INT NOT NULL DEFAULT 0, note TEXT);
CREATE TABLE IF NOT EXISTS push_queue (run_id BIGINT NOT NULL, token VARCHAR(200) NOT NULL, PRIMARY KEY (run_id, token));
CREATE TABLE IF NOT EXISTS push_log (id {AUTO}, run_id BIGINT NOT NULL, at BIGINT NOT NULL, platform VARCHAR(16), token_end VARCHAR(12),
  env VARCHAR(12), status INT, reason VARCHAR(80), ok INT NOT NULL DEFAULT 0);
