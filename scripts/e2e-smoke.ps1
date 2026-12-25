#requires -Version 7.0
<#
.SYNOPSIS
  一键执行 Task9.2 前端 E2E smoke：启动本地基础设施、灌入临时种子、启动后端 jar 与 Vite、运行 Edge headless CDP smoke，并自动清理。

.DESCRIPTION
  默认复用当前正在运行的 Docker Compose 基础设施；如未运行则启动，结束后仅停止本次启动的容器（保留命名卷）。
  不修改数据库结构，所有测试数据使用固定测试 ID（19800-19899）并在结束时清理。

.PARAMETER KeepInfra
  测试结束后不执行 docker compose down（仅对本次启动的基础设施生效）。

.PARAMETER SkipBackendBuild
  后端 jar 不存在时不自动执行 Maven 打包，直接报错。

.PARAMETER EdgePath
  Edge 可执行文件路径，默认使用系统安装的 Microsoft Edge。

.PARAMETER CdpPort
  Edge 远程调试端口，默认 9333。
#>
[CmdletBinding()]
param(
  [switch]$KeepInfra,
  [switch]$SkipBackendBuild,
  [string]$EdgePath = '',
  [int]$CdpPort = 9333
)

$ErrorActionPreference = 'Stop'
$RepoRoot = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path
$DeployDir = Join-Path $RepoRoot 'deploy'
$ComposeFile = Join-Path $DeployDir 'docker-compose.yml'
$EnvFile = Join-Path $DeployDir '.env'
$FrontendDir = Join-Path $RepoRoot 'frontend'
$BackendDir = Join-Path $RepoRoot 'backend'
$JarPath = Join-Path $BackendDir 'oa-boot\target\oa-boot-0.1.0-SNAPSHOT.jar'
$SeedSql = Join-Path $FrontendDir 'e2e\smoke-seed.sql'
$CleanupSql = Join-Path $FrontendDir 'e2e\smoke-cleanup.sql'
$SmokeScript = Join-Path $FrontendDir 'e2e\smoke.mjs'

$BackendPort = 8080
$FrontendPort = 5173

function Write-Step([string]$Message) {
  Write-Host "[e2e-smoke] $Message"
}

function Read-DotEnv([string]$Path) {
  if (-not (Test-Path -LiteralPath $Path)) {
    throw "缺少环境文件：$Path（请先从 deploy/.env.example 复制并填写本地开发密码）"
  }
  $values = @{}
  foreach ($line in Get-Content -LiteralPath $Path) {
    if ($line -match '^\s*#' -or $line -match '^\s*$') { continue }
    if ($line -match '^\s*([A-Za-z_][A-Za-z0-9_]*)\s*=\s*(.*?)\s*$') {
      $value = $Matches[2].Trim()
      if (($value.StartsWith('"') -and $value.EndsWith('"')) -or ($value.StartsWith("'") -and $value.EndsWith("'"))) {
        $value = $value.Substring(1, $value.Length - 2)
      }
      $values[$Matches[1]] = $value
    }
  }
  return $values
}

function Get-ConfigValue([hashtable]$Config, [string]$Key, [string]$Default) {
  if ($Config.ContainsKey($Key) -and -not [string]::IsNullOrWhiteSpace($Config[$Key])) {
    return $Config[$Key]
  }
  return $Default
}

function Resolve-Docker {
  $cmd = Get-Command docker -ErrorAction SilentlyContinue | Select-Object -First 1
  if ($cmd) { return $cmd.Source }
  $fallback = 'D:\Tools\Docker\resources\bin\docker.exe'
  if (Test-Path -LiteralPath $fallback) { return $fallback }
  throw '未找到 docker 命令或 D:\Tools\Docker\resources\bin\docker.exe'
}

function Invoke-Compose {
  param(
    [string]$Docker,
    [string[]]$Arguments,
    [switch]$Quiet
  )
  Push-Location -LiteralPath $DeployDir
  try {
    if ($Quiet) {
      $output = & $Docker compose @Arguments 2>$null
      return $output
    }
    & $Docker compose @Arguments
    if ($LASTEXITCODE -ne 0) {
      throw "docker compose $($Arguments -join ' ') 失败（exit $LASTEXITCODE）"
    }
  } finally {
    Pop-Location
  }
}

function Get-LogTail([string]$Path, [int]$Lines = 35) {
  if (-not (Test-Path -LiteralPath $Path)) { return '' }
  try {
    return ((Get-Content -LiteralPath $Path -Tail $Lines -ErrorAction SilentlyContinue) -join "`n")
  } catch {
    return ''
  }
}

function Assert-PortFree([int]$Port, [string]$Label) {
  $listeners = Get-NetTCPConnection -State Listen -LocalPort $Port -ErrorAction SilentlyContinue
  if ($listeners) {
    throw "端口 $Port（$Label）已被占用，请先停止占用进程后再运行 E2E smoke"
  }
}

function Stop-ProcessTree([System.Diagnostics.Process]$Process) {
  if ($null -eq $Process) { return }
  try {
    if (-not $Process.HasExited) {
      & taskkill.exe /PID $Process.Id /T /F *> $null
      Start-Sleep -Milliseconds 250
    }
    if (-not $Process.HasExited) {
      Stop-Process -Id $Process.Id -Force -ErrorAction SilentlyContinue
    }
  } catch {
    # 清理阶段不因进程已退出而中断
  }
}

function Wait-HttpOk {
  param(
    [string]$Url,
    [string]$Label,
    [int]$TimeoutSeconds,
    [System.Diagnostics.Process]$Process,
    [string]$LogPath
  )
  $deadline = (Get-Date).AddSeconds($TimeoutSeconds)
  while ((Get-Date) -lt $deadline) {
    if ($null -ne $Process -and $Process.HasExited) {
      $tail = Get-LogTail $LogPath
      throw "$Label 进程提前退出（exit $($Process.ExitCode)）`n$tail"
    }
    try {
      $response = Invoke-WebRequest -Uri $Url -UseBasicParsing -TimeoutSec 3
      if ($response.StatusCode -ge 200 -and $response.StatusCode -lt 400) { return }
    } catch {
      # 尚未就绪，继续等待
    }
    Start-Sleep -Milliseconds 400
  }
  $tail = Get-LogTail $LogPath
  throw "等待 $Label 就绪超时：$Url`n$tail"
}

function Invoke-MySqlFile {
  param(
    [string]$Docker,
    [string]$FilePath,
    [string]$RootPassword,
    [string]$Database
  )
  $sql = Get-Content -Raw -LiteralPath $FilePath
  Push-Location -LiteralPath $DeployDir
  try {
    $sql | & $Docker compose exec -T -e "MYSQL_PWD=$RootPassword" mysql mysql -uroot --default-character-set=utf8mb4 $Database
    if ($LASTEXITCODE -ne 0) {
      throw "执行 SQL 失败：$FilePath（exit $LASTEXITCODE）"
    }
  } finally {
    Pop-Location
  }
}

$config = Read-DotEnv $EnvFile
$mysqlRootPassword = Get-ConfigValue $config 'MYSQL_ROOT_PASSWORD' ''
$database = Get-ConfigValue $config 'MYSQL_DATABASE' 'oa'
$mysqlUser = Get-ConfigValue $config 'MYSQL_USER' 'oa'
$mysqlPassword = Get-ConfigValue $config 'MYSQL_PASSWORD' ''
$mysqlPort = Get-ConfigValue $config 'MYSQL_PORT' '3307'
$redisPort = Get-ConfigValue $config 'REDIS_PORT' '6379'
$redisPassword = Get-ConfigValue $config 'REDIS_PASSWORD' ''
$minioPort = Get-ConfigValue $config 'MINIO_API_PORT' '9000'
$minioUser = Get-ConfigValue $config 'MINIO_ROOT_USER' ''
$minioPassword = Get-ConfigValue $config 'MINIO_ROOT_PASSWORD' ''

if (-not $mysqlRootPassword -or -not $mysqlPassword -or -not $redisPassword -or -not $minioUser -or -not $minioPassword) {
  throw 'deploy/.env 缺少必要的基础设施密码配置'
}

if (-not $EdgePath) {
  $EdgePath = if ($env:OA_E2E_EDGE_PATH) { $env:OA_E2E_EDGE_PATH } else { 'C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe' }
}
if (-not (Test-Path -LiteralPath $EdgePath)) {
  throw "未找到 Edge 可执行文件：$EdgePath（可通过 -EdgePath 指定）"
}

$docker = Resolve-Docker
$java = $null
if ($env:JAVA_HOME) {
  $candidate = Join-Path $env:JAVA_HOME 'bin\java.exe'
  if (Test-Path -LiteralPath $candidate) {
    $version = (& $candidate -version 2>&1 | Out-String)
    if ($version -match 'version "25') { $java = $candidate }
  }
}
if (-not $java) {
  $candidate = 'D:\Tools\Java\jdk-25.0.5.1+2\bin\java.exe'
  if (Test-Path -LiteralPath $candidate) {
    $java = $candidate
  }
}
if (-not $java) {
  throw '未找到 JDK 25（请设置 JAVA_HOME 或安装 Temurin 25 到 D:\Tools\Java\jdk-25.0.5.1+2）'
}
$env:JAVA_HOME = Split-Path -Parent (Split-Path -Parent $java)

if (-not (Test-Path -LiteralPath $JarPath)) {
  if ($SkipBackendBuild) {
    throw "后端 jar 不存在：$JarPath"
  }
  Write-Step '后端 jar 不存在，执行 Maven 打包（跳过测试）'
  Push-Location -LiteralPath $BackendDir
  try {
    & (Join-Path $BackendDir 'mvnw.cmd') -q -DskipTests package
    if ($LASTEXITCODE -ne 0) { throw "后端 Maven 打包失败（exit $LASTEXITCODE）" }
  } finally {
    Pop-Location
  }
}

Assert-PortFree $BackendPort '后端 Spring Boot'
Assert-PortFree $FrontendPort '前端 Vite'
Assert-PortFree $CdpPort 'Edge CDP'

$tempRoot = Join-Path ([System.IO.Path]::GetTempPath()) ("oa-e2e-smoke-" + [Guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $tempRoot -Force | Out-Null
$backendOut = Join-Path $tempRoot 'backend.out.log'
$backendErr = Join-Path $tempRoot 'backend.err.log'
$frontendOut = Join-Path $tempRoot 'frontend.out.log'
$frontendErr = Join-Path $tempRoot 'frontend.err.log'

$startedCompose = $false
$composeReady = $false
$backendProcess = $null
$frontendProcess = $null
$redisBefore = @()
$redisAfter = @()
$failed = $false

try {
  $runningContainers = @(Invoke-Compose -Docker $docker -Arguments @('ps', '--status', 'running', '-q') -Quiet | Where-Object { $_ })
  if ($runningContainers.Count -ge 3) {
    Write-Step '复用正在运行的 Docker Compose 基础设施'
  } else {
    Write-Step '启动 MySQL / Redis / MinIO 基础设施'
    $startedCompose = $true
    Invoke-Compose -Docker $docker -Arguments @('up', '-d')
  }

  Write-Step '等待基础设施健康检查通过'
  $deadline = (Get-Date).AddSeconds(150)
  while ($true) {
    $health = @()
    foreach ($container in @('oa-mysql', 'oa-redis', 'oa-minio')) {
      $status = (& $docker inspect --format '{{.State.Health.Status}}' $container 2>$null | Out-String).Trim()
      $health += $status
    }
    if (($health | Where-Object { $_ -ne 'healthy' }).Count -eq 0) { break }
    if ((Get-Date) -ge $deadline) {
      throw "等待基础设施健康检查超时：$($health -join ', ')"
    }
    Start-Sleep -Milliseconds 800
  }
  $composeReady = $true

  # 记录 Redis 现有键，结束后仅删除本次 smoke 新增的令牌键，避免误删开发会话
  $redisBefore = @(Invoke-Compose -Docker $docker -Arguments @('exec', '-T', 'redis', 'redis-cli', '--scan') -Quiet |
    Where-Object { $_ -and $_.Trim().Length -gt 0 } | ForEach-Object { $_.Trim() })

  Write-Step '写入 E2E smoke 临时种子'
  Invoke-MySqlFile -Docker $docker -FilePath $CleanupSql -RootPassword $mysqlRootPassword -Database $database
  Invoke-MySqlFile -Docker $docker -FilePath $SeedSql -RootPassword $mysqlRootPassword -Database $database

  Write-Step '启动后端 Spring Boot（Java 25）'
  $env:OA_DB_URL = "jdbc:mysql://127.0.0.1:${mysqlPort}/${database}?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai&useSSL=false&allowPublicKeyRetrieval=true"
  $env:OA_DB_USERNAME = $mysqlUser
  $env:OA_DB_PASSWORD = $mysqlPassword
  $env:OA_REDIS_HOST = '127.0.0.1'
  $env:OA_REDIS_PORT = $redisPort
  $env:OA_REDIS_PASSWORD = $redisPassword
  $env:OA_MINIO_ENDPOINT = "http://127.0.0.1:$minioPort"
  $env:OA_MINIO_ACCESS_KEY = $minioUser
  $env:OA_MINIO_SECRET_KEY = $minioPassword
  $jwtBytes = [byte[]]::new(48)
  [System.Security.Cryptography.RandomNumberGenerator]::Fill($jwtBytes)
  $env:OA_JWT_SECRET = [Convert]::ToBase64String($jwtBytes)

  $backendProcess = Start-Process -FilePath $java -ArgumentList @('-jar', $JarPath) -PassThru -WindowStyle Hidden `
    -RedirectStandardOutput $backendOut -RedirectStandardError $backendErr
  Wait-HttpOk -Url "http://127.0.0.1:$BackendPort/api/v1/health" -Label '后端健康检查' -TimeoutSeconds 120 `
    -Process $backendProcess -LogPath $backendErr

  Write-Step '启动前端 Vite 开发服务器'
  $frontendProcess = Start-Process -FilePath 'cmd.exe' `
    -ArgumentList @('/c', "pnpm dev --host 127.0.0.1 --port $FrontendPort --strictPort") `
    -WorkingDirectory $FrontendDir -PassThru -WindowStyle Hidden `
    -RedirectStandardOutput $frontendOut -RedirectStandardError $frontendErr
  Wait-HttpOk -Url "http://127.0.0.1:$FrontendPort/login" -Label '前端 Vite 服务' -TimeoutSeconds 90 `
    -Process $frontendProcess -LogPath $frontendErr

  Write-Step '执行 Edge headless CDP E2E smoke'
  $env:OA_E2E_BASE_URL = "http://127.0.0.1:$FrontendPort"
  $env:OA_E2E_USERNAME = 'e2e_smoke_admin'
  $env:OA_E2E_PASSWORD = 'DashE2e#2026'
  $env:OA_E2E_EDGE_PATH = $EdgePath
  $env:OA_E2E_CDP_PORT = "$CdpPort"

  & node $SmokeScript
  $smokeExit = $LASTEXITCODE
  if ($smokeExit -ne 0) {
    throw "前端 E2E smoke 失败（exit $smokeExit）"
  }
  Write-Step 'E2E smoke 通过'
} catch {
  $failed = $true
  Write-Host "[e2e-smoke] 失败：$($_.Exception.Message)" -ForegroundColor Red
  $backendOutTail = Get-LogTail $backendOut
  if ($backendOutTail) { Write-Host "[e2e-smoke] 后端标准输出尾部：`n$backendOutTail" }
  $backendTail = Get-LogTail $backendErr
  if ($backendTail) { Write-Host "[e2e-smoke] 后端错误日志尾部：`n$backendTail" }
  $frontendOutTail = Get-LogTail $frontendOut
  if ($frontendOutTail) { Write-Host "[e2e-smoke] 前端标准输出尾部：`n$frontendOutTail" }
  $frontendTail = Get-LogTail $frontendErr
  if ($frontendTail) { Write-Host "[e2e-smoke] 前端错误日志尾部：`n$frontendTail" }
} finally {
  Stop-ProcessTree $frontendProcess
  Stop-ProcessTree $backendProcess

  if ($composeReady) {
    try {
      Write-Step '清理 E2E smoke 数据库测试数据'
      Invoke-MySqlFile -Docker $docker -FilePath $CleanupSql -RootPassword $mysqlRootPassword -Database $database
    } catch {
      Write-Warning "清理数据库测试数据失败：$($_.Exception.Message)"
    }
    try {
      $redisAfter = @(Invoke-Compose -Docker $docker -Arguments @('exec', '-T', 'redis', 'redis-cli', '--scan') -Quiet |
        Where-Object { $_ -and $_.Trim().Length -gt 0 } | ForEach-Object { $_.Trim() })
      $newKeys = @($redisAfter | Where-Object { $_ -notin $redisBefore })
      foreach ($key in $newKeys) {
        Push-Location -LiteralPath $DeployDir
        try {
          & $docker compose exec -T redis redis-cli DEL $key *> $null
        } finally {
          Pop-Location
        }
      }
      if ($newKeys.Count -gt 0) {
        Write-Step "已清理本次 smoke 新增的 Redis 键：$($newKeys.Count) 个"
      }
    } catch {
      Write-Warning "清理 Redis 测试键失败：$($_.Exception.Message)"
    }
  }

  if ($startedCompose -and -not $KeepInfra) {
    try {
      Write-Step '停止本次启动的 Docker Compose 基础设施（保留命名卷）'
      Invoke-Compose -Docker $docker -Arguments @('down')
    } catch {
      Write-Warning "停止基础设施失败：$($_.Exception.Message)"
    }
  }

  Remove-Item -LiteralPath $tempRoot -Recurse -Force -ErrorAction SilentlyContinue
}

if ($failed) {
  exit 1
}