param([string]$OpenServer='C:\OSPanel')
$data=Join-Path $PSScriptRoot '.runtime\pgdata'
if (Test-Path -LiteralPath (Join-Path $data 'PG_VERSION')) {
    & (Join-Path $OpenServer 'modules\PostgreSQL-17\bin\pg_ctl.exe') -D $data -m fast -w stop
}
