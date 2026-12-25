#!/usr/bin/env pwsh
<#
.SYNOPSIS
  Task10.1 Docker Compose 一键部署冒烟检查。
.DESCRIPTION
  检查 deploy 目录下 5 个服务是否全部 healthy，并通过前端入口验证静态页、健康检查、
  同源 /api 代理、OpenAPI/Knife4j 文档与未认证 401 鉴权链路；可选校验后端直连健康检查。
  不修改数据库、不写入业务数据，可重复执行。
.EXAMPLE
  pwsh -NoProfile -File scripts\compose-smoke.ps1
  pwsh -NoProfile -File scripts\compose-smoke.ps1 -FrontendPort 8088 -BackendPort 8080 -SkipDockerStatus
#>
param(
  [string]$Docker = $(if ($env:OA_DOCKER_BIN) { $env:OA_DOCKER_BIN } else { 'D:\Tools\Docker\resources\bin\docker.exe' }),
  [int]$FrontendPort = 8088,
  [int]$BackendPort = 8080,
  [switch]$SkipDockerStatus
)

$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$deployDir = Join-Path $root 'deploy'
$base = "http://127.0.0.1:$FrontendPort"
$backendBase = "http://127.0.0.1:$BackendPort"
$failures = [System.Collections.Generic.List[string]]::new()
$checks = [System.Collections.Generic.List[string]]::new()

function Add-Result([string]$name, [bool]$ok, [string]$detail) {
  if ($ok) {
    $checks.Add("PASS  $name  ($detail)")
    Write-Host "[PASS] $name ($detail)"
  } else {
    $failures.Add("$name ($detail)")
    Write-Host "[FAIL] $name ($detail)" -ForegroundColor Red
  }
}

function Get-Http([string]$url) {
  return Invoke-WebRequest -Uri $url -SkipHttpErrorCheck -TimeoutSec 20
}

if (-not $SkipDockerStatus) {
  if (-not (Test-Path -LiteralPath $Docker)) {
    throw "未找到 Docker CLI：$Docker（可用 -Docker 或 `$env:OA_DOCKER_BIN` 指定）"
  }
  Push-Location $deployDir
  try {
    $raw = & $Docker compose ps --format json 2>&1
    if ($LASTEXITCODE -ne 0) { throw "docker compose ps 失败：$($raw -join ' ')" }
    $lines = @($raw | Where-Object { $_ -and $_.ToString().Trim().StartsWith('{') })
    $services = @($lines | ForEach-Object { $_ | ConvertFrom-Json })
    $expected = @('backend', 'frontend', 'minio', 'mysql', 'redis')
    foreach ($svc in $expected) {
      $found = $services | Where-Object { $_.Service -eq $svc }
      if (-not $found) {
        Add-Result "compose:$svc" $false '未找到服务容器'
      } else {
        $ok = ($found.State -eq 'running') -and ($found.Health -eq 'healthy')
        Add-Result "compose:$svc" $ok "state=$($found.State) health=$($found.Health)"
      }
    }
  } finally {
    Pop-Location
  }
}

# 1. 前端静态首页与关键安全/缓存头
$homeResp = Get-Http "$base/"
$html = [string]$homeResp.Content
Add-Result 'frontend /' ($homeResp.StatusCode -eq 200 -and $html -match '<div id="app"' -and $html -match '/assets/') "HTTP $($homeResp.StatusCode) len=$($html.Length)"
Add-Result 'frontend security headers' (($homeResp.Headers['X-Content-Type-Options'] -eq 'nosniff') -and ($homeResp.Headers['X-Frame-Options'] -eq 'SAMEORIGIN') -and ($homeResp.Headers['Cache-Control'] -eq 'no-cache')) "X-Content-Type-Options=$($homeResp.Headers['X-Content-Type-Options']); Cache-Control=$($homeResp.Headers['Cache-Control'])"

# 2. SPA history 回退
$spa = Get-Http "$base/login"
Add-Result 'frontend SPA fallback /login' ($spa.StatusCode -eq 200 -and ([string]$spa.Content) -match '<div id="app"') "HTTP $($spa.StatusCode)"

# 3. 前端健康检查
$healthz = Get-Http "$base/healthz"
Add-Result 'frontend /healthz' ($healthz.StatusCode -eq 200 -and ([string]$healthz.Content).Trim() -eq 'ok') "HTTP $($healthz.StatusCode) body=$(([string]$healthz.Content).Trim())"

# 4. 前端 Nginx -> 后端健康接口（同源代理）
$proxied = Get-Http "$base/api/v1/health"
$okProxy = $false
if ($proxied.StatusCode -eq 200) {
  try { $json = [string]$proxied.Content | ConvertFrom-Json; $okProxy = ($json.code -eq 0 -and $json.data.status -eq 'UP') } catch { $okProxy = $false }
}
Add-Result 'nginx proxy /api/v1/health' $okProxy "HTTP $($proxied.StatusCode)"

# 5. 后端直连健康接口
$direct = Get-Http "$backendBase/api/v1/health"
$okDirect = $false
if ($direct.StatusCode -eq 200) {
  try { $json2 = [string]$direct.Content | ConvertFrom-Json; $okDirect = ($json2.code -eq 0 -and $json2.data.status -eq 'UP') } catch { $okDirect = $false }
}
Add-Result 'backend direct /api/v1/health' $okDirect "HTTP $($direct.StatusCode)"

# 6. OpenAPI 文档（经前端代理）
$openapi = Get-Http "$base/v3/api-docs"
$okOpenApi = $false
if ($openapi.StatusCode -eq 200) {
  try { $doc = [string]$openapi.Content | ConvertFrom-Json; $okOpenApi = ($doc.openapi -and $doc.info.title) } catch { $okOpenApi = $false }
}
Add-Result 'nginx proxy /v3/api-docs' $okOpenApi "HTTP $($openapi.StatusCode) len=$($openapi.RawContentLength)"

# 7. Knife4j 页面（经前端代理）
$knife = Get-Http "$base/doc.html"
Add-Result 'nginx proxy /doc.html' ($knife.StatusCode -eq 200 -and ([string]$knife.Content) -match 'Knife4j|knife4j|doc\.html') "HTTP $($knife.StatusCode) len=$(([string]$knife.Content).Length)"

# 8. 未认证访问受保护接口应返回 401（证明代理 + Spring Security 鉴权链路）
$unauth = Get-Http "$base/api/v1/auth/menus"
Add-Result 'nginx proxy auth guard' ($unauth.StatusCode -eq 401) "HTTP $($unauth.StatusCode)"

Write-Host ''
if ($failures.Count -gt 0) {
  Write-Host "COMPOSE_SMOKE_FAILED checks=$($checks.Count) failures=$($failures.Count)" -ForegroundColor Red
  $failures | ForEach-Object { Write-Host "  - $_" -ForegroundColor Red }
  exit 1
}
Write-Host "COMPOSE_SMOKE_OK checks=$($checks.Count)"
exit 0