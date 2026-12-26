[CmdletBinding()]
param(
    [switch]$SkipFrontend,
    [switch]$SkipBackend,
    [switch]$NoPortableZip
)

$ErrorActionPreference = 'Stop'
$repoRoot = Split-Path -Parent $PSScriptRoot
$frontendDir = Join-Path $repoRoot 'frontend'
$backendDir = Join-Path $repoRoot 'backend'
$templateDir = Join-Path $PSScriptRoot 'desktop'
$releaseRoot = Join-Path $repoRoot 'release'
$releaseDir = Join-Path $releaseRoot 'OA-Desktop'
$utf8NoBom = [System.Text.UTF8Encoding]::new($false)
$OutputEncoding = $utf8NoBom

if (-not $env:JAVA_HOME -or -not (Test-Path (Join-Path $env:JAVA_HOME 'bin\java.exe'))) {
    $fallbackJdk = 'D:\Tools\Java\jdk-25.0.5.1+2'
    if (Test-Path (Join-Path $fallbackJdk 'bin\java.exe')) {
        $env:JAVA_HOME = $fallbackJdk
    }
}

if (-not $SkipFrontend) {
    Write-Host '[1/5] 构建前端静态资源（pnpm build）...'
    Push-Location $frontendDir
    try {
        & pnpm build
        if ($LASTEXITCODE -ne 0) { throw '前端构建失败' }
    } finally {
        Pop-Location
    }
} else {
    Write-Host '[1/5] 跳过后端前端构建'
}

if (-not (Test-Path (Join-Path $frontendDir 'dist\index.html'))) {
    throw '未找到 frontend\dist\index.html，请先执行前端构建'
}

if (-not $SkipBackend) {
    Write-Host '[2/5] 构建桌面单 JAR（mvnw -Pdesktop-package）...'
    Push-Location $backendDir
    try {
        & .\mvnw.cmd -B -ntp -Pdesktop-package -DskipTests package
        if ($LASTEXITCODE -ne 0) { throw '后端桌面版构建失败' }
    } finally {
        Pop-Location
    }
} else {
    Write-Host '[2/5] 跳过 JAR 构建'
}

$builtJar = Join-Path $backendDir 'oa-boot\target\oa-desktop.jar'
if (-not (Test-Path $builtJar)) {
    $snapshotJar = Join-Path $backendDir 'oa-boot\target\oa-boot-0.1.0-SNAPSHOT.jar'
    if (Test-Path $snapshotJar) {
        $builtJar = $snapshotJar
    } else {
        throw "未找到构建产物：$builtJar"
    }
}

Write-Host '[3/5] 组装发布目录 release\OA-Desktop ...'
if (Test-Path -LiteralPath $releaseDir) {
    Remove-Item -LiteralPath $releaseDir -Recurse -Force
}
New-Item -ItemType Directory -Force -Path $releaseDir | Out-Null
Copy-Item -LiteralPath $builtJar -Destination (Join-Path $releaseDir 'OA-Desktop.jar') -Force
Copy-Item -Path (Join-Path $templateDir '*') -Destination $releaseDir -Recurse -Force

# 让 Windows PowerShell 5.1 正确读取中文脚本/说明（UTF-8 with BOM）
$launcherPs1 = Join-Path $releaseDir 'launch-oa.ps1'
$ps1Content = [IO.File]::ReadAllText($launcherPs1, $utf8NoBom)
[IO.File]::WriteAllText($launcherPs1, $ps1Content, [System.Text.UTF8Encoding]::new($true))
$readmeTxt = Join-Path $releaseDir '使用说明.txt'
$txtContent = [IO.File]::ReadAllText($readmeTxt, $utf8NoBom)
[IO.File]::WriteAllText($readmeTxt, $txtContent, [System.Text.UTF8Encoding]::new($true))

# 4. 本机预配置（不提交 Git，包含本机 Docker MySQL 的 oa 业务账号密码与随机 JWT 密钥）
$localConfig = Join-Path $releaseDir 'oa-desktop.properties'
$envFile = Join-Path $repoRoot 'deploy\.env'
if (Test-Path -LiteralPath $envFile) {
    Write-Host '[4/5] 生成本机数据库连接配置 release\OA-Desktop\oa-desktop.properties（本机使用，不提交 Git）...'
    $envMap = @{}
    foreach ($line in (Get-Content -LiteralPath $envFile)) {
        if ($line -match '^\s*([A-Za-z0-9_]+)\s*=\s*(.*)\s*$') {
            $envMap[$Matches[1]] = $Matches[2].Trim().Trim('"')
        }
    }
    $dbPort = if ($envMap.ContainsKey('MYSQL_PORT') -and $envMap['MYSQL_PORT']) { $envMap['MYSQL_PORT'] } else { '3307' }
    $dbUser = if ($envMap.ContainsKey('MYSQL_USER') -and $envMap['MYSQL_USER']) { $envMap['MYSQL_USER'] } else { 'oa' }
    $dbPassword = if ($envMap.ContainsKey('MYSQL_PASSWORD')) { $envMap['MYSQL_PASSWORD'] } else { '' }
    $jwtSecret = [Convert]::ToBase64String([System.Security.Cryptography.RandomNumberGenerator]::GetBytes(48))
    $configText = @(
        '# OA 桌面版本机连接配置（自动生成；包含密码，请勿提交 Git 或外发）',
        'db.host=127.0.0.1',
        "db.port=$dbPort",
        'db.name=oa_desktop',
        "db.username=$dbUser",
        "db.password=$dbPassword",
        'server.port=8088',
        'auto.seed=true',
        "jwt.secret=$jwtSecret"
    ) -join "`r`n"
    [IO.File]::WriteAllText($localConfig, $configText + "`r`n", $utf8NoBom)
} else {
    Write-Host '[4/5] 未找到 deploy\.env，跳过本机数据库预配置（首次启动时在窗口填写）'
}

if (-not $NoPortableZip) {
    Write-Host '[5/5] 生成通用版压缩包（不含本机数据库密码）...'
    $stageRoot = Join-Path $env:TEMP ('oa-desktop-zip-' + [guid]::NewGuid().ToString('N'))
    $stageDir = Join-Path $stageRoot 'OA-Desktop'
    New-Item -ItemType Directory -Force -Path $stageDir | Out-Null
    try {
        Copy-Item -Path (Join-Path $releaseDir '*') -Destination $stageDir -Recurse -Force
        Remove-Item -LiteralPath (Join-Path $stageDir 'oa-desktop.properties') -Force -ErrorAction SilentlyContinue
        Copy-Item -LiteralPath (Join-Path $stageDir 'oa-desktop.properties.example') -Destination (Join-Path $stageDir 'oa-desktop.properties') -Force
        $zipPath = Join-Path $releaseRoot 'OA-Desktop-通用版.zip'
        Remove-Item -LiteralPath $zipPath -Force -ErrorAction SilentlyContinue
        Compress-Archive -Path (Join-Path $stageDir '*') -DestinationPath $zipPath -CompressionLevel Optimal
    } finally {
        Remove-Item -LiteralPath $stageRoot -Recurse -Force -ErrorAction SilentlyContinue
    }
} else {
    Write-Host '[5/5] 跳过通用版压缩包'
}

$jarInfo = Get-Item (Join-Path $releaseDir 'OA-Desktop.jar')
Write-Host "DESKTOP_PACKAGE_OK dir=$releaseDir jarBytes=$($jarInfo.Length)"
Write-Host "启动方式：双击 $releaseDir\启动OA系统.bat"
if (Test-Path -LiteralPath $localConfig) {
    Write-Host "本机配置：$localConfig（已忽略提交）"
}
if (-not $NoPortableZip -and (Test-Path (Join-Path $releaseRoot 'OA-Desktop-通用版.zip'))) {
    $zipInfo = Get-Item (Join-Path $releaseRoot 'OA-Desktop-通用版.zip')
    Write-Host "通用版压缩包：$($zipInfo.FullName) ($($zipInfo.Length) bytes)"
}