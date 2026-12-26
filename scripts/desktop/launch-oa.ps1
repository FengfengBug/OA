# OA 协同办公系统桌面启动脚本（Windows PowerShell 5.1+）
# 职责：定位 Java 25 运行环境；在需要时尝试拉起本机 Docker MySQL 容器；启动 OA 桌面启动器窗口。
$ErrorActionPreference = 'Stop'

$appDir = Split-Path -Parent $MyInvocation.MyCommand.Path
$jar = Join-Path $appDir 'OA-Desktop.jar'

function Show-OaMessage {
    param([string]$Text, [string]$Title = 'OA 协同办公系统')
    try {
        Add-Type -AssemblyName System.Windows.Forms
        [System.Windows.Forms.MessageBox]::Show($Text, $Title,
            [System.Windows.Forms.MessageBoxButtons]::OK,
            [System.Windows.Forms.MessageBoxIcon]::Error) | Out-Null
    } catch {
        Write-Host $Text
    }
}

function Get-JavaMajor {
    param([string]$Exe)
    try {
        # 通过 cmd.exe 合并 stdout/stderr，避免 Windows PowerShell 5.1 把 java -version 的 stderr 当作终止错误
        $output = & cmd.exe /d /c "`"$Exe`" -version 2>&1" | Out-String
        if ($output -match 'version\s+"?(\d+)') {
            return [int]$Matches[1]
        }
    } catch {
        # 忽略并继续尝试其它候选
    }
    return 0
}

function Test-PortOpen {
    param([string]$HostName, [int]$Port)
    $client = New-Object System.Net.Sockets.TcpClient
    try {
        $async = $client.BeginConnect($HostName, $Port, $null, $null)
        if (-not $async.AsyncWaitHandle.WaitOne(500, $false)) {
            return $false
        }
        $client.EndConnect($async)
        return $true
    } catch {
        return $false
    } finally {
        try { $client.Close() } catch { }
    }
}

if (-not (Test-Path -LiteralPath $jar)) {
    Show-OaMessage ("未找到程序文件：`n" + $jar + "`n`n请确认 OA-Desktop.jar 与启动脚本位于同一文件夹。")
    exit 1
}

# 1. 定位 Java 25 或更高版本的运行环境（项目使用 Java 25 编译，Java 21 无法启动）
$candidates = New-Object System.Collections.Generic.List[string]
if ($env:JAVA_HOME) {
    $candidates.Add((Join-Path $env:JAVA_HOME 'bin\java.exe'))
}
$candidates.Add((Join-Path $appDir 'runtime\bin\java.exe'))
$candidates.Add('D:\Tools\Java\jdk-25.0.5.1+2\bin\java.exe')
$searchRoots = @(
    'D:\Tools\Java',
    'C:\Program Files\Java',
    'C:\Program Files\Eclipse Adoptium',
    'C:\Program Files\Microsoft',
    'C:\Program Files\Zulu'
)
foreach ($root in $searchRoots) {
    if (Test-Path -LiteralPath $root) {
        Get-ChildItem -LiteralPath $root -Directory -ErrorAction SilentlyContinue |
            Where-Object { $_.Name -match 'jdk-?(25|26|27|28|29|30)' } |
            Sort-Object Name -Descending |
            ForEach-Object { $candidates.Add((Join-Path $_.FullName 'bin\java.exe')) }
    }
}
$pathJava = Get-Command java.exe -ErrorAction SilentlyContinue
if ($pathJava) {
    $candidates.Add($pathJava.Source)
}

$selectedJava = $null
foreach ($candidate in $candidates) {
    if ($candidate -and (Test-Path -LiteralPath $candidate)) {
        $major = Get-JavaMajor $candidate
        if ($major -ge 25) {
            $selectedJava = $candidate
            break
        }
    }
}

if (-not $selectedJava) {
    Show-OaMessage ("未找到 Java 25 或更高版本的运行环境。`n`n本程序使用 Java 25 编译，系统默认的 Java 21 无法启动。`n请安装 Eclipse Temurin JDK 25，或将 JAVA_HOME 设置为 JDK 25 所在目录后重试。")
    exit 1
}

# 2. 读取连接配置；如果指向本机 Docker MySQL（127.0.0.1:3307），尝试自动拉起 oa-mysql 容器
$dbHost = '127.0.0.1'
$dbPort = 3307
$configFiles = @(
    (Join-Path $appDir 'oa-desktop.properties'),
    (Join-Path $env:APPDATA 'OA-Desktop\oa-desktop.properties')
)
foreach ($configFile in $configFiles) {
    if (Test-Path -LiteralPath $configFile) {
        foreach ($line in (Get-Content -LiteralPath $configFile -ErrorAction SilentlyContinue)) {
            $trimmed = $line.Trim()
            if ($trimmed -match '^db\.host\s*=\s*(.+)$') {
                $dbHost = $Matches[1].Trim()
            } elseif ($trimmed -match '^db\.port\s*=\s*(\d+)') {
                $dbPort = [int]$Matches[1]
            }
        }
    }
}

if (($dbHost -eq '127.0.0.1' -or $dbHost -eq 'localhost') -and -not (Test-PortOpen '127.0.0.1' $dbPort)) {
    $docker = 'D:\Tools\Docker\resources\bin\docker.exe'
    if ((Test-Path -LiteralPath $docker) -and ($dbPort -eq 3307)) {
        $engineReady = $false
        try {
            & $docker info 2>$null | Out-Null
            if ($LASTEXITCODE -eq 0) { $engineReady = $true }
        } catch { }

        if (-not $engineReady) {
            $dockerDesktop = 'D:\Tools\Docker\Docker Desktop.exe'
            if (Test-Path -LiteralPath $dockerDesktop) {
                try { Start-Process -FilePath $dockerDesktop | Out-Null } catch { }
                for ($i = 0; $i -lt 60; $i++) {
                    Start-Sleep -Seconds 2
                    try {
                        & $docker info 2>$null | Out-Null
                        if ($LASTEXITCODE -eq 0) { $engineReady = $true; break }
                    } catch { }
                }
            }
        }

        if ($engineReady) {
            try { & $docker start oa-mysql 2>$null | Out-Null } catch { }
            for ($i = 0; $i -lt 45; $i++) {
                if (Test-PortOpen '127.0.0.1' $dbPort) { break }
                Start-Sleep -Seconds 1
            }
        }
    }
}

# 3. 启动桌面启动器（GUI）
$javaw = Join-Path (Split-Path -Parent $selectedJava) 'javaw.exe'
if (-not (Test-Path -LiteralPath $javaw)) {
    $javaw = $selectedJava
}

try {
    $appDirArg = '-Doa.desktop.app-dir="' + $appDir + '"'
    Start-Process -FilePath $javaw -ArgumentList @($appDirArg, '-jar', ('"' + $jar + '"'), '--desktop') -WorkingDirectory $appDir | Out-Null
} catch {
    Show-OaMessage ("启动 OA 桌面程序失败：`n" + $_.Exception.Message)
    exit 1
}
exit 0