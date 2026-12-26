[CmdletBinding()]
param(
    [string]$BaseUrl = 'http://localhost:8088',
    [string]$Docker
)

$ErrorActionPreference = 'Stop'
$script:BaseUrl = $BaseUrl.TrimEnd('/')
$script:DemoPassword = 'OaDemo@2026'
$script:Passed = 0
$script:Failures = [System.Collections.Generic.List[string]]::new()
$script:Sessions = @{}

$repoRoot = Split-Path -Parent $PSScriptRoot
$deployDir = Join-Path $repoRoot 'deploy'
$today = Get-Date
$utf8NoBom = [System.Text.UTF8Encoding]::new($false)
$OutputEncoding = $utf8NoBom

function Resolve-DockerCli {
    param([string]$ExplicitPath)
    if ($ExplicitPath) {
        if (Test-Path -LiteralPath $ExplicitPath) { return $ExplicitPath }
        throw "指定的 Docker CLI 不存在：$ExplicitPath"
    }
    $cmd = Get-Command docker -ErrorAction SilentlyContinue
    if ($cmd) { return $cmd.Source }
    foreach ($candidate in @('D:\Tools\Docker\resources\bin\docker.exe', 'C:\Program Files\Docker\Docker\resources\bin\docker.exe')) {
        if (Test-Path -LiteralPath $candidate) { return $candidate }
    }
    throw '未找到 docker 命令，请通过 -Docker 指定 docker.exe 路径。'
}

$dockerCli = Resolve-DockerCli -ExplicitPath $Docker

function Invoke-OaSqlScalar {
    param([string]$Sql)
    Push-Location $deployDir
    try {
        $result = @($Sql | & $dockerCli compose exec -T mysql sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql -uroot --default-character-set=utf8mb4 "$MYSQL_DATABASE" -N' 2>$null)
        if ($LASTEXITCODE -ne 0) { throw "MySQL 查询失败：$Sql" }
        return (($result | Select-Object -First 1) + '').Trim()
    } finally {
        Pop-Location
    }
}

function Invoke-OaRequest {
    param(
        [Parameter(Mandatory = $true)][string]$Method,
        [Parameter(Mandatory = $true)][string]$Path,
        [string]$Token,
        [object]$Body
    )
    $headers = @{ Accept = 'application/json' }
    if ($Token) { $headers.Authorization = "Bearer $Token" }
    $params = @{ Method = $Method; Uri = "$($script:BaseUrl)$Path"; Headers = $headers; TimeoutSec = 30 }
    if ($null -ne $Body) {
        $params.ContentType = 'application/json; charset=utf-8'
        $params.Body = $utf8NoBom.GetBytes(($Body | ConvertTo-Json -Depth 12 -Compress))
    }
    try {
        $resp = Invoke-RestMethod @params
    } catch {
        $detail = $_.ErrorDetails.Message
        if (-not $detail) { $detail = $_.Exception.Message }
        throw "HTTP $Method $Path 失败：$detail"
    }
    if ($null -eq $resp) { return $null }
    if ($resp.PSObject.Properties.Name -contains 'code' -and $resp.code -ne 0) {
        throw "API $Method $Path 返回业务错误：code=$($resp.code) message=$($resp.message)"
    }
    return $resp.data
}

function Get-OaSession {
    param([string]$Username)
    if ($script:Sessions.ContainsKey($Username)) { return $script:Sessions[$Username] }
    $login = Invoke-OaRequest -Method Post -Path '/api/v1/auth/login' -Body @{ username = $Username; password = $script:DemoPassword }
    $me = Invoke-OaRequest -Method Get -Path '/api/v1/auth/me' -Token $login.accessToken
    $session = [pscustomobject]@{
        Username    = $Username
        Token       = $login.accessToken
        UserId      = [long]$me.user.id
        RealName    = $me.user.realName
        Roles       = @($me.user.roles)
        Permissions = @($me.permissions)
    }
    $script:Sessions[$Username] = $session
    return $session
}

function Check {
    param([string]$Name, [bool]$Condition, [string]$Detail = '')
    if ($Condition) {
        $script:Passed++
        Write-Host "  [PASS] $Name$(if ($Detail) { " — $Detail" })"
    } else {
        $script:Failures.Add("$Name$(if ($Detail) { " — $Detail" })")
        Write-Host "  [FAIL] $Name$(if ($Detail) { " — $Detail" })"
    }
}

function Get-MenuStats {
    param($Nodes)
    $count = 0
    $paths = [System.Collections.Generic.List[string]]::new()
    function Walk-Menu {
        param($Items)
        foreach ($item in @($Items)) {
            $script:menuCounter++
            if ($item.path) { $script:menuPaths.Add([string]$item.path) }
            if ($item.children) { Walk-Menu -Items $item.children }
        }
    }
    $script:menuCounter = 0
    $script:menuPaths = [System.Collections.Generic.List[string]]::new()
    Walk-Menu -Items $Nodes
    return [pscustomobject]@{ Count = $script:menuCounter; Paths = @($script:menuPaths) }
}

function Count-NodeTree {
    param($Nodes)
    $total = 0
    foreach ($node in @($Nodes)) {
        $total++
        if ($node.PSObject.Properties.Name -contains 'children' -and $node.children) {
            $total += Count-NodeTree -Nodes $node.children
        }
    }
    return $total
}

Write-Host "== OA 演示数据验收：$($script:BaseUrl) =="

# --- 1. 登录与 RBAC ---
Write-Host '[1] 演示账号登录与角色权限'
$demoUsers = @(
    @{ Username = 'admin'; UserId = 201; Role = 'ADMIN' },
    @{ Username = 'manager_dev'; UserId = 202; Role = 'DEPT_MANAGER' },
    @{ Username = 'dev1'; UserId = 203; Role = 'EMPLOYEE' },
    @{ Username = 'manager_mkt'; UserId = 204; Role = 'DEPT_MANAGER' },
    @{ Username = 'finance1'; UserId = 205; Role = 'FINANCE' },
    @{ Username = 'gm'; UserId = 206; Role = 'GM' },
    @{ Username = 'hr_manager'; UserId = 207; Role = 'DEPT_MANAGER' },
    @{ Username = 'finance2'; UserId = 208; Role = 'FINANCE' },
    @{ Username = 'mkt1'; UserId = 209; Role = 'EMPLOYEE' },
    @{ Username = 'dev2'; UserId = 210; Role = 'EMPLOYEE' },
    @{ Username = 'hr1'; UserId = 211; Role = 'EMPLOYEE' }
)
$loginOk = 0
foreach ($u in $demoUsers) {
    $s = Get-OaSession -Username $u.Username
    if ($s.UserId -eq $u.UserId -and $s.Roles -contains $u.Role) { $loginOk++ }
}
Check '11 个演示账号均可登录且用户 ID/角色正确' ($loginOk -eq 11) "ok=$loginOk/11"

$admin = Get-OaSession -Username 'admin'
$dev1 = Get-OaSession -Username 'dev1'
$dev2 = Get-OaSession -Username 'dev2'
$managerDev = Get-OaSession -Username 'manager_dev'
$managerMkt = Get-OaSession -Username 'manager_mkt'
$finance1 = Get-OaSession -Username 'finance1'
$finance2 = Get-OaSession -Username 'finance2'
$gm = Get-OaSession -Username 'gm'
$hr = Get-OaSession -Username 'hr_manager'
$mkt1 = Get-OaSession -Username 'mkt1'

Check '管理员拥有 system:menu:list / workflow:definition:deploy / system:user:delete' (
    $admin.Permissions -contains 'system:menu:list' -and $admin.Permissions -contains 'workflow:definition:deploy' -and $admin.Permissions -contains 'system:user:delete'
) "perms=$($admin.Permissions.Count)"
Check '员工无审批动作权与系统管理权限' (
    -not ($dev1.Permissions -contains 'workflow:task:approve') -and -not ($dev1.Permissions -contains 'system:menu:list') -and $dev1.Permissions -contains 'business:leave:create' -and $dev1.Permissions -contains 'collaboration:file:upload'
) "perms=$($dev1.Permissions.Count)"
Check '部门主管/财务/总经理具备审批动作权' (
    $managerDev.Permissions -contains 'workflow:task:approve' -and $finance1.Permissions -contains 'workflow:task:approve' -and $gm.Permissions -contains 'workflow:task:approve'
)
Check '人事行政主管具备公告/会议室/考勤/文件管理权限' (
    $hr.Permissions -contains 'collaboration:announcement:publish' -and $hr.Permissions -contains 'collaboration:meeting:room:manage' -and $hr.Permissions -contains 'business:attendance:manage' -and $hr.Permissions -contains 'collaboration:file:manage'
)

$adminMenus = Invoke-OaRequest -Method Get -Path '/api/v1/auth/menus' -Token $admin.Token
$devMenus = Invoke-OaRequest -Method Get -Path '/api/v1/auth/menus' -Token $dev1.Token
$adminMenuStats = Get-MenuStats -Nodes $adminMenus
$devMenuStats = Get-MenuStats -Nodes $devMenus
Check '管理员菜单树 6 个根节点且含 /system/access' (
    @($adminMenus).Count -eq 6 -and ($adminMenuStats.Paths -contains '/system/access') -and ($adminMenuStats.Paths -contains '/dashboard') -and ($adminMenuStats.Paths -contains '/approvals') -and ($adminMenuStats.Paths -contains '/applications') -and ($adminMenuStats.Paths -contains '/forms') -and ($adminMenuStats.Paths -contains '/announcements') -and ($adminMenuStats.Paths -contains '/meetings') -and ($adminMenuStats.Paths -contains '/attendance') -and ($adminMenuStats.Paths -contains '/files')
) "roots=$(@($adminMenus).Count) pages=$($adminMenuStats.Paths.Count)"
Check '员工菜单树 5 个根节点、9 个页面且不含 /system/access' (
    @($devMenus).Count -eq 5 -and $devMenuStats.Paths.Count -eq 9 -and -not ($devMenuStats.Paths -contains '/system/access')
) "roots=$(@($devMenus).Count) pages=$($devMenuStats.Paths.Count)"

$systemMenus = Invoke-OaRequest -Method Get -Path '/api/v1/system/menus' -Token $admin.Token
Check '管理员读取系统菜单共 70 个节点（含按钮）' ((Count-NodeTree -Nodes $systemMenus) -eq 70) "nodes=$(Count-NodeTree -Nodes $systemMenus)"
$forbiddenStatus = 0
try {
    Invoke-OaRequest -Method Get -Path '/api/v1/system/menus' -Token $dev1.Token | Out-Null
} catch {
    if ("$($_.Exception.Message)" -match '403') { $forbiddenStatus = 403 }
}
Check '普通员工访问 /system/menus 返回 403' ($forbiddenStatus -eq 403)

# --- 2. 数据库静态种子 ---
Write-Host '[2] 数据库基础数据计数'
$dbChecks = @(
    @{ Name = 'sys_dept'; Sql = 'SELECT COUNT(*) FROM sys_dept;'; Expect = '6' },
    @{ Name = 'sys_user'; Sql = 'SELECT COUNT(*) FROM sys_user;'; Expect = '11' },
    @{ Name = 'sys_role'; Sql = 'SELECT COUNT(*) FROM sys_role;'; Expect = '5' },
    @{ Name = 'sys_menu'; Sql = 'SELECT COUNT(*) FROM sys_menu;'; Expect = '70' },
    @{ Name = 'sys_user_role'; Sql = 'SELECT COUNT(*) FROM sys_user_role;'; Expect = '11' },
    @{ Name = 'sys_role_menu'; Sql = 'SELECT COUNT(*) FROM sys_role_menu;'; Expect = '263' }
)
foreach ($item in $dbChecks) {
    $actual = Invoke-OaSqlScalar -Sql $item.Sql
    Check "$($item.Name) = $($item.Expect)" ($actual -eq $item.Expect) "actual=$actual"
}

# --- 3. 流程定义与动态表单 ---
Write-Host '[3] 流程定义与动态表单'
$defs = Invoke-OaRequest -Method Get -Path '/api/v1/workflow/definitions?page=1&size=20' -Token $admin.Token
$defKeys = @($defs.records | ForEach-Object { $_.key } | Sort-Object)
Check '已部署 4 个流程定义 leaveFlow/expenseFlow/purchaseFlow/sealFlow' (
    $defs.total -eq 4 -and (($defKeys -join ',') -eq 'expenseFlow,leaveFlow,purchaseFlow,sealFlow')
) "keys=$($defKeys -join ',')"

$forms = Invoke-OaRequest -Method Get -Path '/api/v1/forms/definitions?page=1&size=20' -Token $admin.Token
$formKeys = @($forms.records | ForEach-Object { $_.formKey } | Sort-Object)
Check '4 个动态表单定义均为 PUBLISHED' (
    $forms.total -eq 4 -and @($forms.records | Where-Object { $_.status -eq 'PUBLISHED' }).Count -eq 4 -and (($formKeys -join ',') -eq 'expense_form,leave_form,purchase_form,seal_form')
) "keys=$($formKeys -join ',')"
$publishedLeaveForm = Invoke-OaRequest -Method Get -Path '/api/v1/forms/definitions/published/leave_form' -Token $dev1.Token
Check '员工可读取已发布表单 leave_form' ($publishedLeaveForm.formKey -eq 'leave_form' -and $publishedLeaveForm.status -eq 'PUBLISHED') "version=$($publishedLeaveForm.version)"

# --- 4. 业务单据与审批状态 ---
Write-Host '[4] 业务单据、数据范围与待办分布'
$leaveAll = Invoke-OaRequest -Method Get -Path '/api/v1/leave/applications?page=1&size=50' -Token $admin.Token
$expenseAll = Invoke-OaRequest -Method Get -Path '/api/v1/expenses/applications?page=1&size=50' -Token $admin.Token
$purchaseAll = Invoke-OaRequest -Method Get -Path '/api/v1/purchases/applications?page=1&size=50' -Token $admin.Token
$sealAll = Invoke-OaRequest -Method Get -Path '/api/v1/seals/applications?page=1&size=50' -Token $admin.Token
Check '管理员可见 15 张业务单据（请假4/报销5/采购3/用印3）' (
    $leaveAll.total -eq 4 -and $expenseAll.total -eq 5 -and $purchaseAll.total -eq 3 -and $sealAll.total -eq 3
) "total=$($leaveAll.total + $expenseAll.total + $purchaseAll.total + $sealAll.total)"
$allRecords = @($leaveAll.records) + @($expenseAll.records) + @($purchaseAll.records) + @($sealAll.records)
$statusCounts = @{}
foreach ($r in $allRecords) { $statusCounts[$r.status] = 1 + [int]($statusCounts[$r.status]) }
Check '单据状态分布 APPROVED=5 / RUNNING=8 / REJECTED=2' (
    [int]$statusCounts['APPROVED'] -eq 5 -and [int]$statusCounts['RUNNING'] -eq 8 -and [int]$statusCounts['REJECTED'] -eq 2
) "APPROVED=$($statusCounts['APPROVED']) RUNNING=$($statusCounts['RUNNING']) REJECTED=$($statusCounts['REJECTED'])"
$approvedPurchase = @($purchaseAll.records | Where-Object { $_.status -eq 'APPROVED' }) | Select-Object -First 1
$approvedSeal = @($sealAll.records | Where-Object { $_.status -eq 'APPROVED' }) | Select-Object -First 1
$purchaseArchived = Invoke-OaSqlScalar -Sql "SELECT COUNT(*) FROM biz_purchase_apply WHERE status = 'APPROVED' AND archive_no IS NOT NULL AND archived_at IS NOT NULL;"
$sealArchived = Invoke-OaSqlScalar -Sql "SELECT COUNT(*) FROM biz_seal_apply WHERE status = 'APPROVED' AND archive_no IS NOT NULL AND archived_at IS NOT NULL;"
Check '审批通过的采购/用印已落库归档编号与归档时间' (
    $approvedPurchase -and $approvedPurchase.archiveNo -and $approvedSeal -and $approvedSeal.archiveNo -and $purchaseArchived -eq '1' -and $sealArchived -eq '1'
) "purchaseArchive=$($approvedPurchase.archiveNo) sealArchive=$($approvedSeal.archiveNo) archivedRows=$purchaseArchived/$sealArchived"

$devLeave = Invoke-OaRequest -Method Get -Path '/api/v1/leave/applications?page=1&size=50' -Token $dev1.Token
$devExpense = Invoke-OaRequest -Method Get -Path '/api/v1/expenses/applications?page=1&size=50' -Token $dev1.Token
$devPurchase = Invoke-OaRequest -Method Get -Path '/api/v1/purchases/applications?page=1&size=50' -Token $dev1.Token
$devSeal = Invoke-OaRequest -Method Get -Path '/api/v1/seals/applications?page=1&size=50' -Token $dev1.Token
Check '普通员工仅可见本人单据（请假2/报销3/采购2/用印2）' (
    $devLeave.total -eq 2 -and $devExpense.total -eq 3 -and $devPurchase.total -eq 2 -and $devSeal.total -eq 2
) "counts=$($devLeave.total)/$($devExpense.total)/$($devPurchase.total)/$($devSeal.total)"

$dev1Annual = Invoke-OaRequest -Method Get -Path '/api/v1/attendance/annual-leave/me?year=2026' -Token $dev1.Token
$dev2Annual = Invoke-OaRequest -Method Get -Path '/api/v1/attendance/annual-leave/me?year=2026' -Token $dev2.Token
Check '年假余额联动：沈知行已休2/可用3，陆星野冻结4/可用1' (
    [double]$dev1Annual.usedDays -eq 2 -and [double]$dev1Annual.availableDays -eq 3 -and [double]$dev1Annual.frozenDays -eq 0 -and [double]$dev2Annual.frozenDays -eq 4 -and [double]$dev2Annual.availableDays -eq 1
) "dev1 used=$($dev1Annual.usedDays) avail=$($dev1Annual.availableDays); dev2 frozen=$($dev2Annual.frozenDays) avail=$($dev2Annual.availableDays)"

$todoExpect = @(
    @{ Username = 'manager_dev'; Expect = 3 },
    @{ Username = 'manager_mkt'; Expect = 1 },
    @{ Username = 'finance1'; Expect = 1 },
    @{ Username = 'finance2'; Expect = 1 },
    @{ Username = 'gm'; Expect = 2 },
    @{ Username = 'dev1'; Expect = 0 }
)
$todoOk = $true
$todoDetail = @()
foreach ($item in $todoExpect) {
    $s = Get-OaSession -Username $item.Username
    $todo = Invoke-OaRequest -Method Get -Path '/api/v1/workflow/tasks/todo?page=1&size=100' -Token $s.Token
    $todoDetail += "$($item.Username)=$($todo.total)"
    if ([int]$todo.total -ne $item.Expect) { $todoOk = $false }
}
Check '待办分布 manager_dev=3 / manager_mkt=1 / finance1=1 / finance2=1 / gm=2 / dev1=0' $todoOk ($todoDetail -join ', ')

# 流程图轨迹
$dev1ApprovedLeave = @($devLeave.records | Where-Object { $_.status -eq 'APPROVED' }) | Select-Object -First 1
$diagram = Invoke-OaRequest -Method Get -Path "/api/v1/workflow/instances/$($dev1ApprovedLeave.processInstanceId)/diagram" -Token $dev1.Token
Check '请假已通过实例流程图可查询（节点/连线非空）' (@($diagram.nodes).Count -ge 4 -and @($diagram.edges).Count -ge 3) "nodes=$(@($diagram.nodes).Count) edges=$(@($diagram.edges).Count)"

# --- 5. 数据看板 ---
Write-Host '[5] 数据看板聚合指标'
$metrics = Invoke-OaRequest -Method Get -Path '/api/v1/dashboard/approval-metrics' -Token $admin.Token
$metricKeys = @($metrics.byProcess | ForEach-Object { $_.processDefinitionKey } | Sort-Object)
Check '看板审批指标：15 实例 / 8 处理中 / 5 通过 / 2 驳回 / 通过率 71.43%' (
    $metrics.summary.totalInstances -eq 15 -and $metrics.summary.runningInstances -eq 8 -and $metrics.summary.approvedInstances -eq 5 -and $metrics.summary.rejectedInstances -eq 2 -and [math]::Abs([double]$metrics.summary.approvalPassRate - 71.43) -lt 0.01
) "passRate=$($metrics.summary.approvalPassRate) avgSeconds=$($metrics.summary.avgApprovalDurationSeconds)"
Check '看板按流程拆分覆盖 4 个流程且有审批耗时' ($metricKeys.Count -eq 4 -and $metrics.summary.avgApprovalDurationSeconds -gt 0) "byProcess=$($metricKeys -join ',') avgSeconds=$($metrics.summary.avgApprovalDurationSeconds)"

$ranking = Invoke-OaRequest -Method Get -Path '/api/v1/dashboard/expense-ranking?limit=10' -Token $admin.Token
Check '看板部门报销排行：2 个部门、总额 13481.50、已通过 5722.50' (
    $ranking.totalDepartments -eq 2 -and [double]$ranking.grandTotalAmount -eq 13481.5 -and [double]$ranking.grandApprovedAmount -eq 5722.5 -and @($ranking.records).Count -eq 2
) "grandTotal=$($ranking.grandTotalAmount) approved=$($ranking.grandApprovedAmount)"

$attendanceDash = Invoke-OaRequest -Method Get -Path '/api/v1/dashboard/attendance-monthly' -Token $admin.Token
$summary = $attendanceDash.summary
Check '看板月度考勤：11 名员工、记录日≥55、含正常/迟到/早退/请假/出差且出勤率>80%' (
    $summary.employeeCount -eq 11 -and $summary.recordDays -ge 55 -and $summary.normalDays -gt 0 -and $summary.lateDays -gt 0 -and $summary.earlyLeaveDays -gt 0 -and $summary.leaveDays -gt 0 -and $summary.businessTripDays -gt 0 -and [double]$summary.attendanceRate -gt 80
) "recordDays=$($summary.recordDays)/$($summary.totalExpectedDays) normal=$($summary.normalDays) late=$($summary.lateDays) early=$($summary.earlyLeaveDays) leave=$($summary.leaveDays) trip=$($summary.businessTripDays) rate=$($summary.attendanceRate)%"

# --- 6. 协同模块 ---
Write-Host '[6] 公告 / 会议室 / 考勤 / 文件中心'
$overview = Invoke-OaRequest -Method Get -Path '/api/v1/announcements/overview' -Token $dev1.Token
Check '员工公告概览：已发布3、已读2、未读1' (
    $overview.publishedCount -eq 3 -and $overview.readCount -eq 2 -and $overview.unreadCount -eq 1
) "published=$($overview.publishedCount) read=$($overview.readCount) unread=$($overview.unreadCount)"
$annManage = Invoke-OaRequest -Method Get -Path '/api/v1/announcements/manage?page=1&size=20' -Token $hr.Token
$annStatus = @($annManage.records | Group-Object status | ForEach-Object { "$($_.Name)=$($_.Count)" }) -join ','
Check '公告管理列表：4 篇（PUBLISHED=3 / DRAFT=1）' (
    $annManage.total -eq 4 -and @($annManage.records | Where-Object { $_.status -eq 'PUBLISHED' }).Count -eq 3 -and @($annManage.records | Where-Object { $_.status -eq 'DRAFT' }).Count -eq 1
) $annStatus

$rooms = Invoke-OaRequest -Method Get -Path '/api/v1/meeting-rooms/manage' -Token $hr.Token
Check '会议室 3 间（云杉/青禾/星海）' (
    @($rooms).Count -eq 3 -and (@($rooms | ForEach-Object { $_.name }) -join ',') -match '云杉会议室' -and (@($rooms | ForEach-Object { $_.name }) -join ',') -match '青禾洽谈室' -and (@($rooms | ForEach-Object { $_.name }) -join ',') -match '星海多功能厅'
) "names=$((@($rooms | ForEach-Object { $_.name })) -join '、')"
$bookingsAll = Invoke-OaRequest -Method Get -Path '/api/v1/meeting-bookings?page=1&size=20&scope=ALL' -Token $hr.Token
Check '会议预约管理视图：4 条（BOOKED=3 / CANCELLED=1）' (
    $bookingsAll.total -eq 4 -and @($bookingsAll.records | Where-Object { $_.status -eq 'BOOKED' }).Count -eq 3 -and @($bookingsAll.records | Where-Object { $_.status -eq 'CANCELLED' }).Count -eq 1
) "total=$($bookingsAll.total)"
$devBookings = Invoke-OaRequest -Method Get -Path '/api/v1/meeting-bookings?page=1&size=20' -Token $dev1.Token
Check '员工“我的预约”仅本人 1 条' ($devBookings.total -eq 1) "total=$($devBookings.total)"

$myAttendance = Invoke-OaRequest -Method Get -Path "/api/v1/attendance/records/me?month=$($today.ToString('yyyy-MM'))" -Token $dev1.Token
$devAnnualResponse = Invoke-OaRequest -Method Get -Path '/api/v1/attendance/annual-leave/stats?year=2026&page=1&size=20' -Token $admin.Token
Check '考勤：沈知行本月有补录记录，全员年假统计 11 名员工' (
    @($myAttendance.records).Count -ge 1 -and $devAnnualResponse.summary.employeeCount -eq 11 -and @($devAnnualResponse.records).Count -eq 11
) "dev1Records=$(@($myAttendance.records).Count) annualEmployees=$($devAnnualResponse.summary.employeeCount)"

$files = Invoke-OaRequest -Method Get -Path '/api/v1/files?page=1&size=20' -Token $admin.Token
Check '文件中心：管理员可见 4 个演示文件' ($files.total -eq 4) "total=$($files.total)"
$downloadOk = 0
foreach ($file in $files.records) {
    $resp = Invoke-WebRequest -Uri "$($script:BaseUrl)/api/v1/files/$($file.id)/download" -Headers @{ Authorization = "Bearer $($admin.Token)" } -UseBasicParsing -TimeoutSec 15
    if ($resp.StatusCode -eq 200 -and $resp.RawContentLength -gt 0 -and $resp.RawContentLength -ge [long]$file.sizeBytes) { $downloadOk++ }
}
Check '4 个文件均可下载且字节数匹配元数据' ($downloadOk -eq 4) "downloadOk=$downloadOk/4"
$devFiles = Invoke-OaRequest -Method Get -Path '/api/v1/files?page=1&size=20' -Token $dev1.Token
$hrFiles = Invoke-OaRequest -Method Get -Path '/api/v1/files?page=1&size=20' -Token $hr.Token
Check '文件中心数据范围：员工可见1个本人文件，人事主管可见本部门2个文件' ($devFiles.total -eq 1 -and $hrFiles.total -eq 2) "dev1=$($devFiles.total) hr_manager=$($hrFiles.total)"

# --- 7. 审计日志 ---
Write-Host '[7] 登录与操作日志'
$loginLogs = Invoke-OaSqlScalar -Sql 'SELECT COUNT(*) FROM sys_login_log;'
$operLogs = Invoke-OaSqlScalar -Sql 'SELECT COUNT(*) FROM sys_oper_log;'
Check '登录日志与操作日志已产生记录' ([int]$loginLogs -ge 11 -and [int]$operLogs -ge 30) "loginLogs=$loginLogs operLogs=$operLogs"

Write-Host ''
if ($script:Failures.Count -gt 0) {
    Write-Host "DEMO_VERIFY_FAILED failed=$($script:Failures.Count) passed=$($script:Passed)"
    foreach ($f in $script:Failures) { Write-Host "  - $f" }
    exit 1
}
Write-Host "DEMO_VERIFY_OK checks=$($script:Passed)"