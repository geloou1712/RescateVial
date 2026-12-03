param(
    [Parameter(Mandatory = $true)]
    [string]$PostgresBin
)
$ErrorActionPreference = 'Stop'
$repoPath = Split-Path $PSScriptRoot -Parent
$pgBin = (Resolve-Path -LiteralPath $PostgresBin).Path
$pgWork = Join-Path (Split-Path $repoPath -Parent) 'tmp/postgres-estados'
$pgData = Join-Path $pgWork 'cluster'
$databaseName = 'rescatevial_estados_test'
$startedHere = $false
$oldRemoteTests = $env:RV_DB_TESTS
$oldLocalTests = $env:RV_LOCAL_DB_TESTS
$testCode = 1
New-Item -ItemType Directory -Path $pgWork -Force | Out-Null
function Check-Exit([string]$step) {
    if ($LASTEXITCODE -ne 0) { throw "Falló: $step" }
}
try {
    if (-not (Test-Path -LiteralPath (Join-Path $pgData 'PG_VERSION'))) {
        & (Join-Path $pgBin 'initdb.exe') -D $pgData -U rv_test -A trust --encoding=UTF8 --locale=C
        Check-Exit 'inicializar cluster local'
    }
    & (Join-Path $pgBin 'pg_ctl.exe') -D $pgData status *> $null
    if ($LASTEXITCODE -ne 0) {
        & (Join-Path $pgBin 'pg_ctl.exe') -D $pgData -l (Join-Path $pgWork 'postgres.log') -o '-h 127.0.0.1 -p 55439' -w start
        Check-Exit 'iniciar PostgreSQL local'
        $startedHere = $true
    }
    $psql = Join-Path $pgBin 'psql.exe'
    $exists = & $psql -h 127.0.0.1 -p 55439 -U rv_test -d postgres -tAc "SELECT 1 FROM pg_database WHERE datname='rescatevial_estados_test'"
    Check-Exit 'consultar base local'
    if ($exists -ne '1') {
        & (Join-Path $pgBin 'createdb.exe') -h 127.0.0.1 -p 55439 -U rv_test $databaseName
        Check-Exit 'crear base local'
    }
    $schema = & $psql -h 127.0.0.1 -p 55439 -U rv_test -d $databaseName -tAc "SELECT to_regclass('public.roles') IS NOT NULL"
    Check-Exit 'consultar esquema local'
    if ($schema -eq 'f') {
        & $psql -h 127.0.0.1 -p 55439 -U rv_test -d $databaseName -v ON_ERROR_STOP=1 -f (Join-Path $repoPath 'sql/001_roles_usuarios.sql')
        Check-Exit 'crear usuarios y roles locales'
    }
    $schema = & $psql -h 127.0.0.1 -p 55439 -U rv_test -d $databaseName -tAc "SELECT to_regclass('public.asignaciones') IS NOT NULL"
    Check-Exit 'consultar esquema de asignaciones local'
    if ($schema -eq 'f') {
        & $psql -h 127.0.0.1 -p 55439 -U rv_test -d $databaseName -v ON_ERROR_STOP=1 -f (Join-Path $repoPath 'sql/002_operacion_rescatevial.sql')
        Check-Exit 'crear esquema operativo local'
    }
    # Esta suite nunca activa las clases que usan la conexión de .env / Neon.
    $env:RV_DB_TESTS = 'false'
    $env:RV_LOCAL_DB_TESTS = 'true'
    Push-Location -LiteralPath $repoPath
    try {
        # Las banderas de entorno no invalidan por sí solas la caché de test.
        & .\gradlew.bat --no-daemon test bootJar --rerun-tasks
        $testCode = $LASTEXITCODE
    } finally { Pop-Location }
} finally {
    $env:RV_DB_TESTS = $oldRemoteTests
    $env:RV_LOCAL_DB_TESTS = $oldLocalTests
    if ($startedHere) {
        & (Join-Path $pgBin 'pg_ctl.exe') -D $pgData -m fast -w stop
    }
}
if ($testCode -ne 0) { throw "Las pruebas fallaron (código $testCode)" }
