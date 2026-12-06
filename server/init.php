<?php
declare(strict_types=1);
if (PHP_SAPI !== 'cli') exit(1);
require __DIR__ . '/db.php';
$config = configuration();
$root = connection(true, 'postgres');
if (!query($root, "SELECT 1 FROM pg_roles WHERE rolname='calorie_api'")->fetch()) {
    $root->exec('CREATE ROLE calorie_api LOGIN PASSWORD ' . $root->quote($config['apiPassword']));
}
if (!query($root, "SELECT 1 FROM pg_database WHERE datname='calorie_pro'")->fetch()) {
    $root->exec('CREATE DATABASE calorie_pro');
}
$db = connection(true);
$db->exec(file_get_contents(__DIR__ . '/schema.sql'));
$db->beginTransaction();
try {
    if (!query($db, "SELECT 1 FROM metadata WHERE key='seed_v1'")->fetch()) {
        foreach (json_decode(file_get_contents(__DIR__ . '/seed.json'), true, 32, JSON_THROW_ON_ERROR) as $f) {
            query($db, 'INSERT INTO foods(id,name,category,kcal,protein,fat,carbs) VALUES(?,?,?,?,?,?,?)',
                [$f['id'], $f['name'], $f['category'], $f['kcal'], $f['protein'], $f['fat'], $f['carbs']]);
        }
        query($db, "INSERT INTO metadata VALUES('seed_v1','1')");
    }
    if (!query($db, "SELECT 1 FROM app_users WHERE role='admin'")->fetch()) {
        $password = bin2hex(random_bytes(12));
        $code = bin2hex(random_bytes(16));
        $u = query($db, "INSERT INTO app_users(login,password_hash,recovery_hash,role) VALUES('admin',?,?,'admin') RETURNING id",
            [password_hash($password, PASSWORD_DEFAULT), password_hash($code, PASSWORD_DEFAULT)])->fetch();
        query($db, 'INSERT INTO profiles(user_id,name) VALUES(?,?)', [$u['id'], 'Администратор']);
        file_put_contents(__DIR__ . '/.runtime/admin-credentials.txt', "Login: admin\nPassword: $password\nRecovery: $code\n");
    }
    $db->commit();
} catch (Throwable $e) { $db->rollBack(); throw $e; }
$db->exec('GRANT CONNECT ON DATABASE calorie_pro TO calorie_api');
$db->exec('GRANT USAGE ON SCHEMA public TO calorie_api');
$db->exec('GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA public TO calorie_api');
$db->exec('GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA public TO calorie_api');
echo "PostgreSQL database ready. Admin credentials: server/.runtime/admin-credentials.txt\n";
