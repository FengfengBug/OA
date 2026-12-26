[CmdletBinding()]
param(
    [string]$Docker,
    [int]$FrontendPort = 8088,
    [int]$BackendPort = 8080
)

$ErrorActionPreference = 'Stop'

$repoRoot = Split-Path -Parent $PSScriptRoot
$deployDir = Join-Path $repoRoot 'deploy'

function Resolve-DockerCli {
    param([string]$ExplicitPath)
    if ($ExplicitPath) {
        if (Test-Path -LiteralPath $ExplicitPath) { return $ExplicitPath }
        throw "指定的 Docker CLI 不存在：$ExplicitPath"
    }
    $cmd = Get-Command docker -ErrorAction SilentlyContinue
    if ($cmd) { return $cmd.Source }
    $candidates = @(
        'D:\Tools\Docker\resources\bin\docker.exe',
        'C:\Program Files\Docker\Docker\resources\bin\docker.exe'
    )
    foreach ($candidate in $candidates) {
        if (Test-Path -LiteralPath $candidate) { return $candidate }
    }
    throw '未找到 docker 命令，请确认 Docker Desktop 已安装并启动，或通过 -Docker 指定 docker.exe 路径。'
}

$dockerCli = Resolve-DockerCli -ExplicitPath $Docker

Push-Location $deployDir
try {
    Write-Host '[demo-reset] 警告：将删除本 compose 项目的 mysql_data / redis_data / minio_data 数据卷并重建全部容器。'
    & $dockerCli compose down -v --remove-orphans 2>&1 | Out-Null
    if ($LASTEXITCODE -ne 0) { throw 'docker compose down -v 失败，请确认 Docker Desktop 已启动且当前目录存在 deploy/.env。' }

    Write-Host '[demo-reset] 使用已有镜像重建并启动 mysql / redis / minio / backend / frontend...'
    & $dockerCli compose up -d --no-build --wait 2>&1 | Out-Null
    if ($LASTEXITCODE -ne 0) {
        throw 'docker compose up -d --wait 失败：请确认 Docker Desktop 正常运行且已构建过 oa-backend:0.1.0 / oa-frontend:0.1.0 镜像（cd deploy; docker compose up -d --build）。'
    }

    $healthUrls = @(
        "http://localhost:$BackendPort/api/v1/health",
        "http://localhost:$FrontendPort/api/v1/health"
    )
    foreach ($url in $healthUrls) {
        $ready = $false
        for ($i = 0; $i -lt 60; $i++) {
            try {
                $response = Invoke-WebRequest -Uri $url -UseBasicParsing -TimeoutSec 3
                if ($response.StatusCode -eq 200 -and $response.Content -match '"status"\s*:\s*"UP"') {
                    $ready = $true
                    break
                }
            } catch {
                # 容器启动中，继续轮询
            }
            Start-Sleep -Seconds 1
        }
        if (-not $ready) { throw "等待服务恢复超时：$url（可查看 docker compose logs backend）" }
    }

    Write-Host "DEMO_RESET_OK health=$FrontendPort"
} finally {
    Pop-Location
}