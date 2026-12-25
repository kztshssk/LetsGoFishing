#Requires -Version 7
<#
.SYNOPSIS
ローカルで本番相当のアプリをデプロイする（ADR-0026）。

.DESCRIPTION
master を最新にする → DB のダンプを取る → イメージを作る → 起動し直す → health を確かめる、を順に行う。
-Tag を指定すると、master の更新とイメージの作成を飛ばし、そのタグ（コミット SHA）のイメージで起動し直す（戻すとき）。
手順の説明は docs/operations/local-deployment.md を見る。

.PARAMETER Tag
起動し直すイメージのタグ（コミット SHA の先頭 12 文字）。省くと master の最新を作ってデプロイする。

.EXAMPLE
pwsh deploy/local/deploy.ps1

.EXAMPLE
pwsh deploy/local/deploy.ps1 -Tag 5a4002a540ea
#>
param(
    [string]$Tag
)

$ErrorActionPreference = 'Stop'
$PSNativeCommandUseErrorActionPreference = $true

$deployDir = $PSScriptRoot
$repoRoot = (Resolve-Path (Join-Path $deployDir '../..')).Path
$composeFile = Join-Path $deployDir 'compose.yaml'
$envFile = Join-Path $deployDir '.env'
$imageRepository = 'letsgofishing'
$healthUrl = 'http://127.0.0.1:18080/actuator/health'
$keepBackups = 10

function Invoke-Compose {
    docker compose -f $composeFile @args
}

function Read-EnvValue([string]$name) {
    $line = Get-Content $envFile | Where-Object { $_ -match "^\s*$name\s*=" } | Select-Object -Last 1
    if ($line) { return ($line -split '=', 2)[1].Trim().Trim('"', "'") }
    return $null
}

if (-not (Test-Path $envFile)) {
    throw "$envFile がない。docs/operations/local-deployment.md の「.env を作る」に従って作る"
}

# 1. master を最新にする（-Tag のときは飛ばす）
if (-not $Tag) {
    $branch = git -C $repoRoot branch --show-current
    if ($branch -ne 'master') {
        throw "master でない（$branch）。作業中のブランチを切り替えずに止める"
    }
    if (git -C $repoRoot status --porcelain) {
        throw '作業ツリーに変更がある。片付けてから実行する'
    }
    git -C $repoRoot pull --ff-only origin master
    $Tag = (git -C $repoRoot rev-parse --short=12 HEAD).Trim()
}
$image = "${imageRepository}:$Tag"
Write-Host "デプロイするイメージ: $image"

# 2. DB のダンプを取る（初回は空の DB のダンプになる）
$backupDir = Read-EnvValue 'BACKUP_DIR'
if (-not $backupDir) { $backupDir = Join-Path $deployDir 'backups' }
New-Item -ItemType Directory -Force $backupDir | Out-Null
Invoke-Compose up -d --wait db
$dumpName = "letsgofishing-$(Get-Date -Format 'yyyyMMdd-HHmmss').dump"
Invoke-Compose exec -T db pg_dump -U letsgofishing -d letsgofishing -Fc -f "/tmp/$dumpName"
Invoke-Compose cp "db:/tmp/$dumpName" (Join-Path $backupDir $dumpName)
Invoke-Compose exec -T db rm "/tmp/$dumpName"
Write-Host "ダンプ: $(Join-Path $backupDir $dumpName)"
Get-ChildItem $backupDir -Filter 'letsgofishing-*.dump' |
    Sort-Object Name -Descending |
    Select-Object -Skip $keepBackups |
    Remove-Item

# 3. イメージを作る（同じタグがあれば作り直さない）
if (-not (docker images -q $image)) {
    if ($PSBoundParameters.ContainsKey('Tag')) {
        throw "イメージ $image がない。docker images $imageRepository で残っているタグを確かめる"
    }
    & (Join-Path $repoRoot 'gradlew.bat') -p $repoRoot bootBuildImage "--imageName=$image"
}

# 4. 起動し直す
docker tag $image "${imageRepository}:deployed"
Invoke-Compose up -d

# 5. health を確かめる
$deadline = (Get-Date).AddMinutes(3)
while ($true) {
    try {
        $health = Invoke-RestMethod $healthUrl -TimeoutSec 5
        if ($health.status -eq 'UP') { break }
    } catch {
        # 起動中は接続を拒否される
    }
    if ((Get-Date) -gt $deadline) {
        Invoke-Compose logs --tail 50 app
        throw "health が UP にならない（$healthUrl）。上のログを確かめ、前のタグで起動し直す"
    }
    Start-Sleep -Seconds 3
}
Write-Host "デプロイした: $image（$healthUrl が UP）"
