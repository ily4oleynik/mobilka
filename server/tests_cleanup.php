<?php
declare(strict_types=1);
if (PHP_SAPI !== 'cli') exit(1);
require __DIR__ . '/db.php';
$prefix = $argv[1] ?? '';
if (!preg_match('/^(?:itest|android)_[a-f0-9]{8}$/D', $prefix)) exit(2);
$db = connection(true);
$db->beginTransaction();
query($db, 'DELETE FROM app_users WHERE starts_with(login, ?)', [$prefix . '_']);
query($db, 'DELETE FROM foods WHERE starts_with(name, ?)', [$prefix . '_']);
$db->commit();
echo "Temporary test fixtures removed\n";
