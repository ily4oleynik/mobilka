<?php
declare(strict_types=1);

function canonicalSyncValue(mixed $value): mixed {
    if (!is_array($value)) return $value;
    if (!array_is_list($value)) ksort($value);
    foreach ($value as $key => $child) $value[$key] = canonicalSyncValue($child);
    return $value;
}
/** One atomic batch per owner; operation IDs make retries safe after a lost response. */
function synchronize(PDO $db, array $user, array $b): never {
    $operations = $b['operations'] ?? null;
    $base = $b['baseRevision'] ?? null;
    if (!is_int($base) || $base < 0 || !is_array($operations) || count($operations) < 1 || count($operations) > 200) fail('Некорректный пакет синхронизации', 422);
    $ids = [];
    foreach ($operations as $op) {
        if (!is_array($op)) fail('Некорректная операция', 422);
        $id = text($op, 'id', 36);
        if (!preg_match('/^[a-f0-9]{8}-(?:[a-f0-9]{4}-){3}[a-f0-9]{12}$/D', $id) || isset($ids[$id])) fail('Некорректный идентификатор операции', 422);
        $ids[$id] = hash('sha256', json_encode(canonicalSyncValue($op), JSON_THROW_ON_ERROR));
    }
    $db->beginTransaction();
    $revision = (int)query($db, 'SELECT revision FROM app_users WHERE id=? FOR UPDATE', [$user['id']])->fetchColumn();
    $seen = [];
    foreach ($ids as $id => $hash) {
        $stored = query($db, 'SELECT payload_hash FROM sync_operations WHERE user_id=? AND id=?', [$user['id'], $id])->fetchColumn();
        if ($stored !== false) {
            if (!hash_equals($stored, $hash)) { $db->rollBack(); fail('Идентификатор операции уже использован для других данных', 409); }
            $seen[$id] = true;
        }
    }
    if (count($seen) === count($ids)) { $db->commit(); respond(snapshot($db, $user) + ['acknowledged' => array_keys($ids)]); }
    if ($revision !== $base) {
        $db->rollBack();
        respond(['error' => 'Данные на сервере изменились. Выберите способ разрешения конфликта.', 'conflict' => true, 'serverState' => snapshot($db, $user)], 409);
    }
    foreach ($operations as $op) {
        if (isset($seen[$op['id']])) continue;
        $v = $op['body'] ?? [];
        if (!is_array($v)) { $db->rollBack(); fail('Некорректные данные операции', 422); }
        switch ($op['kind'] ?? '') {
            case 'meal_save':
                $id = text($v, 'id', 36); $date = text($v, 'date', 10);
                $d = DateTimeImmutable::createFromFormat('!Y-m-d', $date);
                if (!preg_match('/^[a-f0-9]{8}-(?:[a-f0-9]{4}-){3}[a-f0-9]{12}$/D', $id) || !$d || $d->format('Y-m-d') !== $date) fail('Некорректная запись дневника', 422);
                $type = number($v, 'type', 0, 3); $food = number($v, 'food', 0, 2147483647); $grams = number($v, 'grams', 1, 5000);
                if ($type != (int)$type || $food != (int)$food) fail('Неверный тип записи', 422);
                $existing = query($db, 'SELECT user_id,food FROM meals WHERE id=?', [$id])->fetch();
                if ($existing && $existing['user_id'] != $user['id']) fail('Запись недоступна', 403);
                // An archived product remains editable only in its existing diary entry.
                if (!query($db, 'SELECT 1 FROM foods WHERE id=? AND (owner_id IS NULL OR owner_id=?) AND (active OR ?)', [$food,$user['id'],($existing && $existing['food']==$food) ? 'true' : 'false'])->fetch()) fail('Продукт недоступен', 422);
                query($db, 'INSERT INTO meals(id,user_id,date,type,food,grams) VALUES(?,?,?,?,?,?) ON CONFLICT(id) DO UPDATE SET date=excluded.date,type=excluded.type,food=excluded.food,grams=excluded.grams WHERE meals.user_id=excluded.user_id', [$id,$user['id'],$date,$type,$food,$grams]);
                break;
            case 'meal_delete':
                $id = text($v, 'id', 36);
                if (!preg_match('/^[a-f0-9]{8}-(?:[a-f0-9]{4}-){3}[a-f0-9]{12}$/D', $id)) fail('Неверный идентификатор', 422);
                query($db, 'DELETE FROM meals WHERE id=? AND user_id=?', [$id,$user['id']]); break;
            case 'meal_clear':
                query($db, 'DELETE FROM meals WHERE user_id=?', [$user['id']]); break;
            case 'profile':
                $values=[text($v,'name',32,true)];
                foreach (['weight','target','height'] as $field) $values[]=!isset($v[$field]) ? null : number($v,$field,$field==='height'?100:20,$field==='height'?250:400);
                query($db,'UPDATE profiles SET name=?,weight=?,target=?,height=? WHERE user_id=?',[...$values,$user['id']]); break;
            case 'preferences':
                $k=number($v,'goal',500,4000);$p=number($v,'protein',10,60);$f=number($v,'fat',10,50);
                if ($k!=(int)$k || $p!=(int)$p || $f!=(int)$f || $p+$f>90) fail('Неверные цели питания',422);
                $prefs=['goal'=>(int)$k,'protein'=>(int)$p,'fat'=>(int)$f];
                foreach (['kj','macros','reminder'] as $field) { if (!isset($v[$field]) || !is_bool($v[$field])) fail('Неверный параметр',422);$prefs[$field]=$v[$field]; }
                query($db,'UPDATE profiles SET preferences=?::jsonb WHERE user_id=?',[json_encode($prefs),$user['id']]); break;
            default: fail('Неподдерживаемая операция',422);
        }
        query($db,'INSERT INTO sync_operations(user_id,id,payload_hash) VALUES(?,?,?)',[$user['id'],$op['id'],$ids[$op['id']]]);
    }
    query($db,'UPDATE app_users SET revision=revision+1 WHERE id=?',[$user['id']]);
    $db->commit();
    respond(snapshot($db,$user)+['acknowledged'=>array_keys($ids)]);
}
