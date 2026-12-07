<?php
// Lokaal draaien zonder Apache:  WEEKDOT_BEHEER_PRIVATE=/tmp/wdb php -S localhost:8099 -t web tests/router.php
$p = parse_url($_SERVER['REQUEST_URI'], PHP_URL_PATH);
if (preg_match('#^/api(/|$)#', $p)) { require __DIR__ . '/../web/api/index.php'; return true; }
return false;
