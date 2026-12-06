<?php
declare(strict_types=1);
function configuration(): array {
    $path = __DIR__ . '/.runtime/config.json';
    if (!is_file($path)) throw new RuntimeException('Run Start-Server.ps1 first');
    $raw = preg_replace('/^\xEF\xBB\xBF/', '', file_get_contents($path));
    return json_decode($raw, true, 32, JSON_THROW_ON_ERROR);
}
function connection(bool $bootstrap = false, string $database = 'calorie_pro'): PDO {
    $c = configuration();
    return new PDO('pgsql:host=127.0.0.1;port=' . $c['port'] . ';dbname=' . $database,
        $bootstrap ? 'postgres' : 'calorie_api', $bootstrap ? $c['rootPassword'] : $c['apiPassword'],
        [PDO::ATTR_ERRMODE => PDO::ERRMODE_EXCEPTION, PDO::ATTR_DEFAULT_FETCH_MODE => PDO::FETCH_ASSOC,
         PDO::ATTR_EMULATE_PREPARES => false]);
}
function query(PDO $db, string $sql, array $parameters = []): PDOStatement {
    $q = $db->prepare($sql);
    $q->execute($parameters);
    return $q;
}
