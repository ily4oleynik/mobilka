param(
    [string]$OpenServer = 'C:\OSPanel',
    [int]$DatabasePort = 55432,
    [int]$ApiPort = 8088
)
$ErrorActionPreference = 'Stop'
$pgbin = Join-Path $OpenServer 'modules\PostgreSQL-17\bin'
$phpdir = Join-Path $OpenServer 'modules\PHP-8.4\PHP'
$php = Join-Path $phpdir 'php.exe'
$pgctl = Join-Path $pgbin 'pg_ctl.exe'
foreach ($executable in @($php, $pgctl)) {
    if (!(Test-Path -LiteralPath $executable)) { throw "Not found: $executable. Pass -OpenServer with the Open Server path." }
}
$runtime = Join-Path $PSScriptRoot '.runtime'
New-Item -ItemType Directory -Force -Path $runtime | Out-Null
$configPath = Join-Path $runtime 'config.json'
if (!(Test-Path -LiteralPath $configPath)) {
    function New-Secret { $bytes=New-Object byte[] 32; $rng=[Security.Cryptography.RandomNumberGenerator]::Create();$rng.GetBytes($bytes);$rng.Dispose();return [Convert]::ToBase64String($bytes) }
    @{port=$DatabasePort;rootPassword=(New-Secret);apiPassword=(New-Secret)} | ConvertTo-Json | Set-Content -LiteralPath $configPath -Encoding utf8
}
$config = Get-Content -LiteralPath $configPath -Raw | ConvertFrom-Json
if ($config.port -ne $DatabasePort) { throw 'This database has a different port in .runtime/config.json. Use that port.' }
$data = Join-Path $runtime 'pgdata'
if (!(Test-Path -LiteralPath (Join-Path $data 'PG_VERSION'))) {
    $pwfile=Join-Path $runtime 'init-password.txt'
    [IO.File]::WriteAllText($pwfile, $config.rootPassword)
    try {
        & (Join-Path $pgbin 'initdb.exe') -D $data -U postgres --encoding=UTF8 --locale=C -A scram-sha-256 --pwfile=$pwfile
        if ($LASTEXITCODE -ne 0) { throw 'PostgreSQL initialization failed' }
    } finally { Remove-Item -LiteralPath $pwfile -Force -ErrorAction SilentlyContinue }
}
& $pgctl -D $data status *> $null
if ($LASTEXITCODE -ne 0) {
    & $pgctl -D $data -l (Join-Path $runtime 'postgres.log') -o "-h 127.0.0.1 -p $DatabasePort" -w -t 30 start
    if ($LASTEXITCODE -ne 0) { throw 'PostgreSQL startup failed. See .runtime/postgres.log' }
}
$phpArguments=@('-n','-d',"extension_dir=$phpdir\ext",'-d','extension=pdo_pgsql')
& $php @phpArguments (Join-Path $PSScriptRoot 'init.php')
if ($LASTEXITCODE -ne 0) { throw 'Database preparation failed' }
$adb = Join-Path $env:LOCALAPPDATA 'Android\Sdk\platform-tools\adb.exe'
if (Test-Path -LiteralPath $adb) { & $adb reverse "tcp:$ApiPort" "tcp:$ApiPort" }
Write-Output "API: http://127.0.0.1:$ApiPort  PostgreSQL: 127.0.0.1:$DatabasePort/calorie_pro"
Write-Output 'Keep this terminal open while using the app. Stop the API with Ctrl+C.'
& $php @phpArguments -S "127.0.0.1:$ApiPort" (Join-Path $PSScriptRoot 'router.php')
