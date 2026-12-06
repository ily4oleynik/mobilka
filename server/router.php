<?php
declare(strict_types=1);
require __DIR__ . '/db.php';
require __DIR__ . '/sync.php';
header('Content-Type: application/json; charset=utf-8');
header('Cache-Control: no-store');
header('X-Content-Type-Options: nosniff');
function respond(array $body, int $status = 200): never {
    http_response_code($status);
    echo json_encode($body, JSON_UNESCAPED_UNICODE | JSON_THROW_ON_ERROR);
    exit;
}
function fail(string $message, int $status): never { respond(['error' => $message], $status); }
function body(): array {
    $raw = file_get_contents('php://input', false, null, 0, 262145);
    if (strlen($raw) > 262144) fail('Слишком большой запрос', 413);
    try { $b = json_decode($raw ?: '{}', true, 32, JSON_THROW_ON_ERROR); }
    catch (JsonException) { fail('Некорректный JSON', 400); }
    if (!is_array($b)) fail('Ожидается объект JSON', 400);
    return $b;
}
function number(array $a, string $key, float $min, float $max): float {
    $n = $a[$key] ?? null;
    if ((!is_int($n) && !is_float($n)) || !is_finite((float)$n) || $n < $min || $n > $max) fail('Некорректное поле: ' . $key, 422);
    return (float)$n;
}
function text(array $a, string $key, int $max, bool $empty = false): string {
    $s = $a[$key] ?? null;
    if (!is_string($s) || iconv_strlen($s, 'UTF-8') > $max || (!$empty && trim($s) === '')) fail('Некорректное поле: ' . $key, 422);
    return trim($s);
}
function authenticate(PDO $db, bool $required = true): ?array {
    $header = $_SERVER['HTTP_AUTHORIZATION'] ?? '';
    if (!preg_match('/^Bearer ([a-f0-9]{64})$/D', $header, $m)) {
        if ($required) fail('Для этого действия войдите в аккаунт', 401);
        return null;
    }
    $user = query($db, 'SELECT u.id,u.login,u.role FROM sessions s JOIN app_users u ON u.id=s.user_id WHERE s.token_hash=? AND s.expires_at>now()', [hash('sha256', $m[1])])->fetch();
    if (!$user) fail('Сеанс завершён. Войдите снова.', 401);
    return $user;
}
function snapshot(PDO $db, ?array $u): array {
    $foods = query($db, 'SELECT * FROM foods WHERE owner_id IS NULL OR owner_id=? ORDER BY id', [$u['id'] ?? -1])->fetchAll();
    foreach ($foods as &$food) $food['active'] = in_array($food['active'], [true, 't', '1', 1], true);
    $profile = $u ? query($db, 'SELECT name,weight,target,height,preferences FROM profiles WHERE user_id=?', [$u['id']])->fetch() : null;
    if ($profile) $profile['preferences'] = json_decode($profile['preferences'], true, 32, JSON_THROW_ON_ERROR);
    return ['revision' => $u ? (int)query($db, 'SELECT revision FROM app_users WHERE id=?', [$u['id']])->fetchColumn() : 0, 'user' => $u, 'profile' => $profile, 'foods' => $foods,
        'meals' => $u ? query($db, 'SELECT id,date,type,food,grams FROM meals WHERE user_id=? ORDER BY date,type,created_at,id', [$u['id']])->fetchAll() : []];
}
function respondMutation(PDO $db, array $user): never {
    query($db,'UPDATE app_users SET revision=revision+1 WHERE id=?',[$user['id']]);
    if ($db->inTransaction()) $db->commit();
    respond(snapshot($db,$user));
}
function createSession(PDO $db, array $user, ?string $code = null): never {
    $token = bin2hex(random_bytes(32));
    query($db, 'DELETE FROM sessions WHERE expires_at<now()');
    query($db, 'INSERT INTO sessions(token_hash,user_id) VALUES(?,?)', [hash('sha256', $token), $user['id']]);
    respond(snapshot($db, $user) + ['token' => $token, 'recoveryCode' => $code]);
}
function foodValues(array $b): array {
    $category = number($b, 'category', 1, 9);
    if ($category != (int)$category) fail('Неверная категория', 422);
    return [text($b, 'name', 120), (int)$category, number($b, 'kcal', 0, 2000),
        number($b, 'protein', 0, 100), number($b, 'fat', 0, 100), number($b, 'carbs', 0, 100)];
}
try {
    $db = connection();
    $path = parse_url($_SERVER['REQUEST_URI'], PHP_URL_PATH);
    $method = $_SERVER['REQUEST_METHOD'];
    if ($path === '/health' && $method === 'GET') {
        query($db, 'SELECT 1'); respond(['ok' => true, 'database' => 'PostgreSQL', 'version' => 4]);
    }
    if ($path === '/state' && $method === 'GET') respond(snapshot($db, authenticate($db, false)));
    if (in_array($path, ['/auth/register', '/auth/login', '/auth/reset'], true) && $method === 'POST') {
        $b = body(); $login = strtolower(text($b, 'login', 32)); $password = $b['password'] ?? null;
        if (!is_string($password)) fail('Некорректный пароль', 422);
        if (!preg_match('/^[a-z0-9_]{3,32}$/D', $login) || $login === 'guest' || strlen($password) < 8 || strlen($password) > 72) fail('Логин: 3–32 латинских символа. Пароль: 8–72 байта.', 422);
        $key = hash('sha256', ($_SERVER['REMOTE_ADDR'] ?? '') . ':' . $login);
        query($db, "DELETE FROM auth_attempts WHERE started_at < now() - interval '15 minutes'");
        $attempt = query($db, 'SELECT attempts FROM auth_attempts WHERE key=?', [$key])->fetch();
        if (($attempt['attempts'] ?? 0) >= 8) fail('Слишком много попыток. Повторите через 15 минут.', 429);
        query($db, 'INSERT INTO auth_attempts(key,attempts) VALUES(?,1) ON CONFLICT(key) DO UPDATE SET attempts=auth_attempts.attempts+1', [$key]);
        if ($path === '/auth/register') {
            $code = bin2hex(random_bytes(16));
            $db->beginTransaction();
            $u = query($db, "INSERT INTO app_users(login,password_hash,recovery_hash,role) VALUES(?,?,?,'user') RETURNING id,login,role",
                [$login, password_hash($password, PASSWORD_DEFAULT), password_hash($code, PASSWORD_DEFAULT)])->fetch();
            query($db, 'INSERT INTO profiles(user_id) VALUES(?)', [$u['id']]);
            $db->commit();
            query($db, 'DELETE FROM auth_attempts WHERE key=?', [$key]);
            createSession($db, $u, $code);
        }
        $row = query($db, 'SELECT * FROM app_users WHERE login=?', [$login])->fetch();
        $valid = $path === '/auth/reset'
            ? $row && password_verify(text($b, 'code', 128), $row['recovery_hash'])
            : $row && password_verify($password, $row['password_hash']);
        if (!$valid) fail('Неверный логин, пароль или резервный код', 401);
        if ($path === '/auth/reset') {
            $db->beginTransaction();
            query($db, 'UPDATE app_users SET password_hash=? WHERE id=?', [password_hash($password, PASSWORD_DEFAULT), $row['id']]);
            query($db, 'DELETE FROM sessions WHERE user_id=?', [$row['id']]);
            $db->commit();
        }
        query($db, 'DELETE FROM auth_attempts WHERE key=?', [$key]);
        createSession($db, ['id' => $row['id'], 'login' => $row['login'], 'role' => $row['role']]);
    }
    $user = authenticate($db);
    if ($path === '/sync' && $method === 'POST') synchronize($db, $user, body());
    if (in_array($method, ['POST','PUT','DELETE'], true) && !str_starts_with((string)$path, '/auth/')) {
        $db->beginTransaction();
        query($db, 'SELECT revision FROM app_users WHERE id=? FOR UPDATE', [$user['id']]);
    }
    if ($path === '/auth/logout' && $method === 'POST') {
        query($db, 'DELETE FROM sessions WHERE token_hash=?', [hash('sha256', substr($_SERVER['HTTP_AUTHORIZATION'], 7))]); respond(['ok' => true]);
    }
    if ($path === '/profile' && $method === 'PUT') {
        $b = body(); $values = [text($b, 'name', 32, true)];
        foreach (['weight', 'target', 'height'] as $field) $values[] = !isset($b[$field]) ? null : number($b, $field, $field === 'height' ? 100 : 20, $field === 'height' ? 250 : 400);
        $values[] = $user['id']; query($db, 'UPDATE profiles SET name=?,weight=?,target=?,height=? WHERE user_id=?', $values);
        respondMutation($db, $user);
    }
    if ($path === '/preferences' && $method === 'PUT') {
        $b = body(); $k = number($b, 'goal', 500, 4000); $p = number($b, 'protein', 10, 60); $f = number($b, 'fat', 10, 50);
        if ($k != (int)$k || $p != (int)$p || $f != (int)$f || $p + $f > 90) fail('Неверные цели питания', 422);
        $prefs = ['goal' => (int)$k, 'protein' => (int)$p, 'fat' => (int)$f];
        foreach (['kj','macros','reminder'] as $field) {
            if (!isset($b[$field]) || !is_bool($b[$field])) fail('Неверный параметр: ' . $field, 422);
            $prefs[$field] = $b[$field];
        }
        query($db, 'UPDATE profiles SET preferences=?::jsonb WHERE user_id=?', [json_encode($prefs), $user['id']]); respondMutation($db, $user);
    }
    if ($path === '/foods' && $method === 'POST') {
        $b = body(); $barcode = text($b, 'barcode', 14);
        if (!preg_match('/^(?:[0-9]{8}|[0-9]{12,14})$/D', $barcode)) fail('Неверный штрихкод', 422);
        $values = foodValues($b);
        query($db, 'INSERT INTO foods(name,category,kcal,protein,fat,carbs,owner_id,barcode) VALUES(?,?,?,?,?,?,?,?) ON CONFLICT(owner_id,barcode) DO NOTHING', [...$values, $user['id'], $barcode]);
        respondMutation($db, $user);
    }
    if ($path === '/meals' && $method === 'DELETE') {
        query($db, 'DELETE FROM meals WHERE user_id=?', [$user['id']]); respondMutation($db, $user);
    }
    if (($path === '/meals' && $method === 'POST') || (preg_match('~^/meals/([a-f0-9-]{36})$~D', (string)$path, $match) && in_array($method, ['PUT','DELETE'], true))) {
        $id = $method === 'POST' ? text($b = body(), 'id', 36) : $match[1];
        if (!preg_match('/^[a-f0-9]{8}-(?:[a-f0-9]{4}-){3}[a-f0-9]{12}$/D', $id)) fail('Неверный идентификатор', 422);
        if ($method !== 'POST' && !query($db, 'SELECT 1 FROM meals WHERE id=? AND user_id=?', [$id, $user['id']])->fetch()) fail('Запись не найдена', 404);
        if ($method === 'DELETE') {
            query($db, 'DELETE FROM meals WHERE id=? AND user_id=?', [$id, $user['id']]); respondMutation($db, $user);
        }
        $b = $method === 'POST' ? $b : body(); $date = text($b, 'date', 10);
        $d = DateTimeImmutable::createFromFormat('!Y-m-d', $date);
        if (!$d || $d->format('Y-m-d') !== $date) fail('Неверная дата', 422);
        $type = number($b, 'type', 0, 3); $food = number($b, 'food', 0, 2147483647); $grams = number($b, 'grams', 1, 5000);
        if ($type != (int)$type || $food != (int)$food) fail('Неверный тип записи', 422);
        if (!query($db, 'SELECT 1 FROM foods WHERE id=? AND (owner_id IS NULL OR owner_id=?) AND active', [$food, $user['id']])->fetch()) fail('Продукт недоступен', 422);
        if ($method === 'POST') query($db, 'INSERT INTO meals(id,user_id,date,type,food,grams) VALUES(?,?,?,?,?,?)', [$id, $user['id'], $date, $type, $food, $grams]);
        else query($db, 'UPDATE meals SET date=?,type=?,food=?,grams=? WHERE id=? AND user_id=?', [$date,$type,$food,$grams,$id,$user['id']]);
        respondMutation($db, $user);
    }
    if (str_starts_with((string)$path, '/admin/')) {
        if ($user['role'] !== 'admin') fail('Доступ разрешён только администратору', 403);
        if ($path === '/admin/foods' && $method === 'POST') {
            query($db, 'INSERT INTO foods(name,category,kcal,protein,fat,carbs) VALUES(?,?,?,?,?,?)', foodValues(body())); respondMutation($db, $user);
        }
        if (preg_match('~^/admin/foods/([0-9]+)$~D', (string)$path, $match) && in_array($method, ['PUT','DELETE'], true)) {
            $id = (int)$match[1];
            if (!query($db, 'SELECT 1 FROM foods WHERE id=? AND owner_id IS NULL', [$id])->fetch()) fail('Общий продукт не найден', 404);
            if ($method === 'DELETE') query($db, 'UPDATE foods SET active=false WHERE id=?', [$id]);
            else { $b = body(); $values = foodValues($b); query($db, 'UPDATE foods SET name=?,category=?,kcal=?,protein=?,fat=?,carbs=?,active=true WHERE id=?', [...$values, $id]); }
            respondMutation($db, $user);
        }
    }
    fail('Маршрут не найден', 404);
} catch (PDOException $e) {
    if (isset($db) && $db->inTransaction()) $db->rollBack();
    $code = $e->getCode();
    if ($code === '23505') fail('Такая запись уже существует', 409);
    if (in_array($code, ['23503','23514','22P02'], true)) fail('Некорректные данные', 422);
    error_log('Database request failed: ' . $code); fail('Не удалось выполнить операцию с базой', 503);
} catch (Throwable $e) {
    if (isset($db) && $db->inTransaction()) $db->rollBack();
    error_log('API request failed: ' . get_class($e)); fail('Сервер временно недоступен', 503);
}
