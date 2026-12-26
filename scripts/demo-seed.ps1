[CmdletBinding()]
param(
    [string]$BaseUrl = 'http://localhost:8088',
    [string]$Docker,
    [int]$FrontendPort = 8088,
    [int]$BackendPort = 8080,
    [switch]$Reset
)

$ErrorActionPreference = 'Stop'

$script:BaseUrl = $BaseUrl.TrimEnd('/')
$script:DemoPassword = 'OaDemo@2026'
$script:Sessions = @{}
$script:DockerCli = $null

$repoRoot = Split-Path -Parent $PSScriptRoot
$deployDir = Join-Path $repoRoot 'deploy'
$seedSqlPath = Join-Path $deployDir 'demo-seed.sql'
$processDir = Join-Path $repoRoot 'backend\oa-boot\src\main\resources\processes'
$assetsDir = Join-Path $PSScriptRoot 'demo-assets'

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
    throw '未找到 docker 命令，请确认 Docker Desktop 已启动，或通过 -Docker 指定 docker.exe 路径。'
}

function Wait-OaHealth {
    param([int]$Attempts = 20)
    for ($i = 0; $i -lt $Attempts; $i++) {
        try {
            $resp = Invoke-WebRequest -Uri "$($script:BaseUrl)/api/v1/health" -UseBasicParsing -TimeoutSec 3
            if ($resp.StatusCode -eq 200 -and $resp.Content -match '"status"\s*:\s*"UP"') { return }
        } catch {
            # 服务可能仍在启动，继续重试
        }
        Start-Sleep -Seconds 1
    }
    throw "无法连接 OA 服务：$($script:BaseUrl)/api/v1/health。请先执行 cd deploy; docker compose up -d --wait，或带 -Reset 重新初始化。"
}

function Invoke-OaSqlScalar {
    param([string]$Sql)
    Push-Location $deployDir
    try {
        $result = @($Sql | & $script:DockerCli compose exec -T mysql sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql -uroot --default-character-set=utf8mb4 "$MYSQL_DATABASE" -N' 2>$null)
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
        [object]$Body,
        [hashtable]$Headers
    )
    $requestHeaders = @{ Accept = 'application/json' }
    if ($Token) { $requestHeaders.Authorization = "Bearer $Token" }
    if ($Headers) { foreach ($key in $Headers.Keys) { $requestHeaders[$key] = $Headers[$key] } }

    $params = @{
        Method     = $Method
        Uri        = "$($script:BaseUrl)$Path"
        Headers    = $requestHeaders
        TimeoutSec = 30
    }
    if ($null -ne $Body) {
        $json = if ($Body -is [string]) { $Body } else { $Body | ConvertTo-Json -Depth 30 -Compress }
        $params.ContentType = 'application/json; charset=utf-8'
        $params.Body = $utf8NoBom.GetBytes($json)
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
    param([Parameter(Mandatory = $true)][string]$Username)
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

function Upload-OaFile {
    param(
        [Parameter(Mandatory = $true)]$Session,
        [Parameter(Mandatory = $true)][string]$FilePath,
        [Parameter(Mandatory = $true)][string]$Category,
        [string]$Remark
    )
    $uri = "$($script:BaseUrl)/api/v1/files?category=$([uri]::EscapeDataString($Category))&remark=$([uri]::EscapeDataString($Remark))"
    try {
        $resp = Invoke-RestMethod -Method Post -Uri $uri -Headers @{ Authorization = "Bearer $($Session.Token)" } -Form @{ file = Get-Item -LiteralPath $FilePath } -TimeoutSec 30
    } catch {
        $detail = $_.ErrorDetails.Message
        if (-not $detail) { $detail = $_.Exception.Message }
        throw "上传文件 $FilePath 失败：$detail"
    }
    if ($resp.code -ne 0) { throw "上传文件 $FilePath 返回业务错误：$($resp.message)" }
    return $resp.data
}

function Get-OaTodoTask {
    param(
        [Parameter(Mandatory = $true)][string]$Token,
        [Parameter(Mandatory = $true)][string]$BusinessKey,
        [Parameter(Mandatory = $true)][string]$NodeKey
    )
    $path = "/api/v1/workflow/tasks/todo?page=1&size=100&businessKey=$([uri]::EscapeDataString($BusinessKey))"
    $page = Invoke-OaRequest -Method Get -Path $path -Token $Token
    $records = @($page.records)
    $match = $records | Where-Object { $_.taskDefinitionKey -eq $NodeKey } | Select-Object -First 1
    if (-not $match) {
        $nodes = (@($records | ForEach-Object { $_.taskDefinitionKey }) -join ', ')
        throw "未找到业务 $BusinessKey 在节点 $NodeKey 的待办任务（当前待办节点：$nodes）"
    }
    return $match
}

function Submit-OaApplication {
    param(
        [Parameter(Mandatory = $true)][string]$Path,
        [Parameter(Mandatory = $true)]$Session,
        [Parameter(Mandatory = $true)][string]$IdempotencyKey,
        [Parameter(Mandatory = $true)][hashtable]$Payload,
        [Parameter(Mandatory = $true)][string]$Label
    )
    $res = Invoke-OaRequest -Method Post -Path $Path -Token $Session.Token -Body $Payload -Headers @{ 'Idempotency-Key' = $IdempotencyKey }
    $app = $res.application
    if (-not $app -or -not $app.applyNo) { throw "提交 $Label 未返回申请编号" }
    Write-Host "  [submit] $Label applyNo=$($app.applyNo) status=$($app.status)"
    return $app
}

function Approve-OaTask {
    param(
        [Parameter(Mandatory = $true)][string]$Approver,
        [Parameter(Mandatory = $true)][string]$BusinessKey,
        [Parameter(Mandatory = $true)][string]$NodeKey,
        [Parameter(Mandatory = $true)][string]$Comment
    )
    Start-Sleep -Milliseconds 1050
    $session = Get-OaSession -Username $Approver
    $task = Get-OaTodoTask -Token $session.Token -BusinessKey $BusinessKey -NodeKey $NodeKey
    Invoke-OaRequest -Method Post -Path "/api/v1/workflow/tasks/$($task.taskId)/approve" -Token $session.Token -Headers @{ 'Idempotency-Key' = "demo-approve-$($task.taskId)" } -Body @{ comment = $Comment } | Out-Null
    Write-Host "  [approve] $BusinessKey @$NodeKey by $Approver"
}

function Reject-OaTask {
    param(
        [Parameter(Mandatory = $true)][string]$Approver,
        [Parameter(Mandatory = $true)][string]$BusinessKey,
        [Parameter(Mandatory = $true)][string]$NodeKey,
        [Parameter(Mandatory = $true)][string]$Comment
    )
    Start-Sleep -Milliseconds 1050
    $session = Get-OaSession -Username $Approver
    $task = Get-OaTodoTask -Token $session.Token -BusinessKey $BusinessKey -NodeKey $NodeKey
    Invoke-OaRequest -Method Post -Path "/api/v1/workflow/tasks/$($task.taskId)/reject" -Token $session.Token -Headers @{ 'Idempotency-Key' = "demo-reject-$($task.taskId)" } -Body @{ comment = $Comment } | Out-Null
    Write-Host "  [reject]  $BusinessKey @$NodeKey by $Approver"
}

function Get-NextMonday {
    param([datetime]$Today)
    $delta = (1 - [int]$Today.DayOfWeek + 7) % 7
    if ($delta -eq 0) { $delta = 7 }
    return $Today.Date.AddDays($delta)
}

function Get-PreviousWorkdays {
    param([datetime]$Today, [int]$Count)
    $days = [System.Collections.Generic.List[datetime]]::new()
    $cursor = $Today.Date.AddDays(-1)
    while ($days.Count -lt $Count) {
        if ($cursor.DayOfWeek -ne [DayOfWeek]::Saturday -and $cursor.DayOfWeek -ne [DayOfWeek]::Sunday) {
            $days.Add($cursor)
        }
        $cursor = $cursor.AddDays(-1)
    }
    return $days.ToArray()
}

# ---------------------------------------------------------------------------
# 0) 环境准备与空库校验
# ---------------------------------------------------------------------------
$script:DockerCli = Resolve-DockerCli -ExplicitPath $Docker

if ($Reset) {
    Write-Host '[seed] -Reset 指定，先调用 demo-reset.ps1 重建干净数据卷...'
    $resetParams = @{ FrontendPort = $FrontendPort; BackendPort = $BackendPort }
    if ($Docker) { $resetParams.Docker = $Docker }
    & (Join-Path $PSScriptRoot 'demo-reset.ps1') @resetParams
}

Wait-OaHealth -Attempts 20

$existingUsers = Invoke-OaSqlScalar -Sql 'SELECT COUNT(*) FROM sys_user;'
if ($existingUsers -ne '0') {
    throw "检测到 sys_user 已有 $existingUsers 条记录。为避免污染现有环境已停止；如需重新生成演示数据，请执行：pwsh -NoProfile -File scripts\demo-seed.ps1 -Reset"
}

Write-Host '[seed] 1/8 加载基础 RBAC 种子（部门/用户/角色/菜单与按钮权限）...'
$seedSql = Get-Content -Raw -Encoding UTF8 -LiteralPath $seedSqlPath
Push-Location $deployDir
try {
    $seedSql | & $script:DockerCli compose exec -T mysql sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql -uroot --default-character-set=utf8mb4 "$MYSQL_DATABASE"' 2>$null
    if ($LASTEXITCODE -ne 0) { throw '执行 deploy/demo-seed.sql 失败。' }
} finally {
    Pop-Location
}
$userCount = Invoke-OaSqlScalar -Sql 'SELECT COUNT(*) FROM sys_user;'
if ($userCount -ne '11') { throw "基础种子校验失败：期望 11 个演示用户，实际 $userCount。" }

$admin = Get-OaSession -Username 'admin'
$hr = Get-OaSession -Username 'hr_manager'
$dev1 = Get-OaSession -Username 'dev1'
$dev2 = Get-OaSession -Username 'dev2'
$managerDev = Get-OaSession -Username 'manager_dev'
$managerMkt = Get-OaSession -Username 'manager_mkt'
$finance1 = Get-OaSession -Username 'finance1'
$finance2 = Get-OaSession -Username 'finance2'
$gm = Get-OaSession -Username 'gm'
$mkt1 = Get-OaSession -Username 'mkt1'
Write-Host "  base seed OK: users=$userCount, login sessions=$($script:Sessions.Count)"

# ---------------------------------------------------------------------------
# 1) 部署 4 个 Flowable 流程定义
# ---------------------------------------------------------------------------
Write-Host '[seed] 2/8 部署流程定义（leaveFlow / expenseFlow / purchaseFlow / sealFlow）...'
$processDefs = @(
    @{ Key = 'leaveFlow';    File = 'leaveFlow.bpmn20.xml';    Name = '请假审批流程（演示）' },
    @{ Key = 'expenseFlow';  File = 'expenseFlow.bpmn20.xml';  Name = '费用报销审批流程（演示）' },
    @{ Key = 'purchaseFlow'; File = 'purchaseFlow.bpmn20.xml'; Name = '采购申请审批流程（演示）' },
    @{ Key = 'sealFlow';     File = 'sealFlow.bpmn20.xml';     Name = '用印申请审批流程（演示）' }
)
foreach ($def in $processDefs) {
    $bpmnPath = Join-Path $processDir $def.File
    $xml = Get-Content -Raw -Encoding UTF8 -LiteralPath $bpmnPath
    Invoke-OaRequest -Method Post -Path '/api/v1/workflow/definitions/deploy' -Token $admin.Token -Body @{ name = $def.Name; bpmnXml = $xml } | Out-Null
    Write-Host "  deployed $($def.Key)"
}

# ---------------------------------------------------------------------------
# 2) 动态表单定义（各 1 个已发布版本）
# ---------------------------------------------------------------------------
Write-Host '[seed] 3/8 创建并发布 4 个动态表单定义...'
$formDefs = @(
    @{
        Key = 'leave_form'; Name = '请假申请'; Description = '员工请假申请演示表单，支持请假类型与交接说明条件显示'
        Schema = @{
            schemaVersion = 1; title = '请假申请'; description = '请填写请假时间与事由'; columns = 2; submitLabel = '提交请假申请'
            fields = @(
                @{ key = 'leaveType'; label = '请假类型'; type = 'select'; required = $true; options = @(
                    @{ label = '年假'; value = 'ANNUAL' }, @{ label = '调休'; value = 'COMPENSATORY' }, @{ label = '病假'; value = 'SICK' },
                    @{ label = '事假'; value = 'PERSONAL' }, @{ label = '婚假'; value = 'MARRIAGE' }, @{ label = '产假'; value = 'MATERNITY' }, @{ label = '丧假'; value = 'BEREAVEMENT' }) },
                @{ key = 'startDate'; label = '开始日期'; type = 'date'; required = $true },
                @{ key = 'startPeriod'; label = '开始时段'; type = 'select'; required = $true; options = @(@{ label = '上午'; value = 'AM' }, @{ label = '下午'; value = 'PM' }) },
                @{ key = 'endDate'; label = '结束日期'; type = 'date'; required = $true },
                @{ key = 'endPeriod'; label = '结束时段'; type = 'select'; required = $true; options = @(@{ label = '上午'; value = 'AM' }, @{ label = '下午'; value = 'PM' }) },
                @{ key = 'reason'; label = '请假事由'; type = 'textarea'; required = $true; span = 2; placeholder = '请简要说明请假原因' },
                @{ key = 'contactPhone'; label = '紧急联系电话'; type = 'text'; placeholder = '例如 13800000000' },
                @{ key = 'handoverRemark'; label = '工作交接说明'; type = 'textarea'; span = 2; visibleWhen = @{ field = 'leaveType'; operator = 'eq'; value = 'ANNUAL' }; placeholder = '休年假期间的工作交接安排' }
            )
        }
    },
    @{
        Key = 'expense_form'; Name = '费用报销申请'; Description = '差旅/办公费用报销演示表单'
        Schema = @{
            schemaVersion = 1; title = '费用报销申请'; description = '请填写费用发生信息与金额'; columns = 2; submitLabel = '提交报销申请'
            fields = @(
                @{ key = 'title'; label = '报销标题'; type = 'text'; required = $true; span = 2; placeholder = '例如：杭州客户拜访差旅报销' },
                @{ key = 'expenseDate'; label = '费用发生日期'; type = 'date'; required = $true },
                @{ key = 'category'; label = '费用类别'; type = 'select'; required = $true; options = @(
                    @{ label = '城市间交通费'; value = 'TRANSPORT' }, @{ label = '市内交通费'; value = 'TRAVEL' }, @{ label = '住宿费'; value = 'HOTEL' },
                    @{ label = '餐饮费'; value = 'MEAL' }, @{ label = '办公费'; value = 'OFFICE' }, @{ label = '通讯费'; value = 'COMMUNICATION' }, @{ label = '其他'; value = 'OTHER' }) },
                @{ key = 'amount'; label = '金额（元）'; type = 'number'; required = $true; placeholder = '0.00' },
                @{ key = 'description'; label = '费用说明'; type = 'textarea'; required = $true; span = 2; placeholder = '请说明费用用途与明细' },
                @{ key = 'remark'; label = '补充备注'; type = 'textarea'; span = 2; placeholder = '可填写发票号或同行人员' }
            )
        }
    },
    @{
        Key = 'purchase_form'; Name = '采购申请'; Description = '办公/研发物资采购演示表单'
        Schema = @{
            schemaVersion = 1; title = '采购申请'; description = '填写采购物品与预算信息'; columns = 2; submitLabel = '提交采购申请'
            fields = @(
                @{ key = 'title'; label = '采购标题'; type = 'text'; required = $true; span = 2; placeholder = '例如：研发部显示器采购' },
                @{ key = 'itemName'; label = '物品名称'; type = 'text'; required = $true; placeholder = '例如：27 英寸显示器' },
                @{ key = 'specification'; label = '规格型号'; type = 'text'; placeholder = '例如：4K / Type-C' },
                @{ key = 'quantity'; label = '数量'; type = 'number'; required = $true; placeholder = '1' },
                @{ key = 'unitPrice'; label = '预算单价（元）'; type = 'number'; required = $true; placeholder = '0.00' },
                @{ key = 'purchaseType'; label = '采购类别'; type = 'radio'; required = $true; options = @(@{ label = '办公用品'; value = 'OFFICE' }, @{ label = '研发设备'; value = 'DEVICE' }, @{ label = '服务采购'; value = 'SERVICE' }) },
                @{ key = 'justification'; label = '采购说明'; type = 'textarea'; required = $true; span = 2; placeholder = '请说明采购必要性与使用场景' }
            )
        }
    },
    @{
        Key = 'seal_form'; Name = '用印申请'; Description = '合同/文件用印演示表单，按合同类显示相对方与金额字段'
        Schema = @{
            schemaVersion = 1; title = '用印申请'; description = '请填写用印文件与份数'; columns = 2; submitLabel = '提交用印申请'
            fields = @(
                @{ key = 'title'; label = '用印事由'; type = 'text'; required = $true; span = 2; placeholder = '例如：年度服务合同用印' },
                @{ key = 'sealType'; label = '印章类型'; type = 'select'; required = $true; options = @(
                    @{ label = '公章'; value = 'OFFICIAL' }, @{ label = '合同章'; value = 'CONTRACT' }, @{ label = '财务章'; value = 'FINANCE' },
                    @{ label = '法人章'; value = 'LEGAL' }, @{ label = '人事章'; value = 'HR' }, @{ label = '其他'; value = 'OTHER' }) },
                @{ key = 'documentName'; label = '用印文件名称'; type = 'text'; required = $true; placeholder = '例如：年度服务合同.pdf' },
                @{ key = 'copies'; label = '用印份数'; type = 'number'; required = $true; placeholder = '1' },
                @{ key = 'useDate'; label = '用印日期'; type = 'date'; required = $true },
                @{ key = 'contractAmount'; label = '涉及金额（元）'; type = 'number'; placeholder = '0.00' },
                @{ key = 'counterparty'; label = '合同相对方'; type = 'text'; placeholder = '填写合同对方单位名称'; visibleWhen = @{ field = 'sealType'; operator = 'eq'; value = 'CONTRACT' } },
                @{ key = 'remark'; label = '用印备注'; type = 'textarea'; span = 2; placeholder = '可填写寄送方式或份数要求' }
            )
        }
    }
)
foreach ($form in $formDefs) {
    $created = Invoke-OaRequest -Method Post -Path '/api/v1/forms/definitions' -Token $admin.Token -Body @{
        formKey     = $form.Key
        formName    = $form.Name
        description = $form.Description
        schema      = $form.Schema
    }
    Invoke-OaRequest -Method Post -Path "/api/v1/forms/definitions/$($created.id)/publish" -Token $admin.Token | Out-Null
    Write-Host "  form $($form.Key) v$($created.version) published"
}

# ---------------------------------------------------------------------------
# 3) 公告（3 篇已发布 + 1 篇草稿）与已读记录
# ---------------------------------------------------------------------------
Write-Host '[seed] 4/8 创建公告、会议室与预约演示数据...'
$announcementDrafts = @(
    @{
        Title = '关于启用新版协同办公系统（OA）的通知'; Category = 'NOTICE'; Priority = 'IMPORTANT'; Pinned = $true
        Summary = '新版 OA 协同办公系统正式上线，覆盖审批、考勤、会议与文件中心。'
        Content = "各部门、各位同事：`n`n为进一步提升协同效率，公司新版 OA 协同办公系统即日起正式上线运行。现将有关事项通知如下：`n`n一、系统覆盖请假、费用报销、采购、用印四类线上审批流程，原线下纸质审批自本周起停止受理（特殊紧急事项除外）。`n二、请假、报销等申请提交后，可在「审批中心」实时查看办理进度；审批人可通过待办列表或移动端页面完成审批。`n三、各部门负责人请于本周五前登录系统熟悉审批操作，并督促本部门员工完成首次登录。`n四、使用过程中如遇账号或流程问题，请联系人力资源与行政部或系统管理员。`n`n特此通知。`n`n星云科技有限公司 人力资源与行政部"
    },
    @{
        Title = '2027 年元旦放假及值班安排'; Category = 'NOTICE'; Priority = 'NORMAL'; Pinned = $false
        Summary = '元旦放假时间为 2027 年 1 月 1 日至 1 月 3 日，共 3 天，请提前安排值班与工作交接。'
        Content = "各位同事：`n`n根据国家法定节假日安排，结合公司实际情况，现将 2027 年元旦放假安排通知如下：`n`n一、放假时间：2027 年 1 月 1 日（周五）至 1 月 3 日（周日），共 3 天；1 月 4 日（周一）正常上班。`n二、各部门请于 12 月 30 日前完成节前安全检查，关闭电源、门窗并妥善保管重要文件与设备。`n三、假期需处理紧急客户事项的部门，请提前安排值班人员，并在部门群内公布值班表。`n四、假期出行请注意人身与财产安全，保持通讯畅通。`n`n祝大家元旦快乐！`n`n星云科技有限公司 人力资源与行政部"
    },
    @{
        Title = '《员工考勤与年假管理办法》修订说明'; Category = 'POLICY'; Priority = 'NORMAL'; Pinned = $false
        Summary = '修订打卡补录时限、3 天以上请假审批层级与年假冻结释放规则，自 2027 年 1 月 1 日起施行。'
        Content = "各部门：`n`n为规范考勤与年假管理，公司对《员工考勤与年假管理办法》进行了修订，主要变化如下：`n`n一、漏打卡补录时限由 5 个工作日调整为 3 个工作日，逾期需由部门负责人书面说明。`n二、请假 3 个工作日（含）以内由部门负责人审批，超过 3 个工作日须经总经理审批。`n三、年假申请提交后系统自动冻结对应天数，审批通过后结算，驳回或撤回自动释放，余额不足将无法提交。`n四、新办法自 2027 年 1 月 1 日起施行，完整文本已上传至文件中心，请各部门组织学习。`n`n人力资源与行政部"
    },
    @{
        Title = '年度总结大会暨优秀员工评选活动预告'; Category = 'ACTIVITY'; Priority = 'NORMAL'; Pinned = $false
        Summary = '拟于 2027 年 1 月中旬举行年度总结大会并开展优秀员工评选，方案完善中。'
        Content = "各位同事：`n`n公司拟于 2027 年 1 月中旬举行年度总结大会暨优秀员工评选活动。目前活动方案与评选细则正在完善中，正式安排将在确认后另行发布，请各部门提前梳理年度工作亮点。`n`n（草稿，待完善后发布）`n`n人力资源与行政部"
    }
)
$announcementIds = @()
for ($i = 0; $i -lt $announcementDrafts.Count; $i++) {
    $d = $announcementDrafts[$i]
    $created = Invoke-OaRequest -Method Post -Path '/api/v1/announcements' -Token $hr.Token -Body @{
        title = $d.Title; category = $d.Category; priority = $d.Priority; pinned = $d.Pinned; summary = $d.Summary; content = $d.Content
    }
    $announcementIds += [long]$created.id
    if ($i -lt 3) {
        Invoke-OaRequest -Method Post -Path "/api/v1/announcements/$($created.id)/publish" -Token $hr.Token | Out-Null
    }
    Write-Host "  announcement #$($created.id) $($d.Title) ($(if ($i -lt 3) { 'PUBLISHED' } else { 'DRAFT' }))"
}
# 已读记录：让公告统计有部分已读样本
$readPlan = @(
    @{ Session = $dev1; Indexes = @(0, 1) },
    @{ Session = $managerDev; Indexes = @(0, 2) },
    @{ Session = $finance1; Indexes = @(0, 1) },
    @{ Session = $gm; Indexes = @(0) }
)
foreach ($plan in $readPlan) {
    foreach ($idx in $plan.Indexes) {
        Invoke-OaRequest -Method Post -Path "/api/v1/announcements/$($announcementIds[$idx])/read" -Token $plan.Session.Token | Out-Null
    }
}

# 会议室（3 个）
$roomReqList = @(
    @{ name = '云杉会议室'; location = '3F 东区 305'; capacity = 12; equipment = '4K 电视、视频会议、白板'; description = '适合部门例会与远程评审'; status = 'ENABLED'; sortOrder = 1 },
    @{ name = '青禾洽谈室'; location = '2F 西区 208'; capacity = 6; equipment = '电视、白板'; description = '适合小组讨论与客户洽谈'; status = 'ENABLED'; sortOrder = 2 },
    @{ name = '星海多功能厅'; location = '5F 501'; capacity = 60; equipment = '投影、音响、无线话筒、视频会议'; description = '适合全员大会、培训与分享会'; status = 'ENABLED'; sortOrder = 3 }
)
$rooms = @{}
foreach ($roomReq in $roomReqList) {
    $room = Invoke-OaRequest -Method Post -Path '/api/v1/meeting-rooms' -Token $hr.Token -Body $roomReq
    $rooms[$roomReq.name] = $room
    Write-Host "  meeting room #$($room.id) $($room.name) capacity=$($room.capacity)"
}

$today = Get-Date
$nextMon = Get-NextMonday -Today $today
$nextTue = $nextMon.AddDays(1)
function Format-LocalDateTime([datetime]$Date, [string]$Time) { return "$($Date.ToString('yyyy-MM-dd'))T$Time" }

# 会议预约（3 个有效 + 1 个已取消）
$booking1 = Invoke-OaRequest -Method Post -Path '/api/v1/meeting-bookings' -Token $dev1.Token -Body @{
    roomId = $rooms['云杉会议室'].id; title = '产品研发周会'; purpose = '同步本周迭代进展与风险，确认下周排期';
    attendeeCount = 8; startTime = Format-LocalDateTime $nextMon '09:30:00'; endTime = Format-LocalDateTime $nextMon '10:30:00'
}
$booking2 = Invoke-OaRequest -Method Post -Path '/api/v1/meeting-bookings' -Token $managerMkt.Token -Body @{
    roomId = $rooms['青禾洽谈室'].id; title = '市场活动方案评审'; purpose = '评审冬季品牌活动方案与预算';
    attendeeCount = 5; startTime = Format-LocalDateTime $nextMon '14:00:00'; endTime = Format-LocalDateTime $nextMon '15:00:00'
}
$booking3 = Invoke-OaRequest -Method Post -Path '/api/v1/meeting-bookings' -Token $dev2.Token -Body @{
    roomId = $rooms['云杉会议室'].id; title = '前端架构升级评审'; purpose = '评审组件库升级与构建性能优化方案';
    attendeeCount = 10; startTime = Format-LocalDateTime $nextTue '10:00:00'; endTime = Format-LocalDateTime $nextTue '11:30:00'
}
$booking4 = Invoke-OaRequest -Method Post -Path '/api/v1/meeting-bookings' -Token $mkt1.Token -Body @{
    roomId = $rooms['青禾洽谈室'].id; title = '品牌联名沟通会'; purpose = '与合作方沟通联名活动排期';
    attendeeCount = 4; startTime = Format-LocalDateTime $nextTue '15:00:00'; endTime = Format-LocalDateTime $nextTue '16:00:00'
}
Invoke-OaRequest -Method Post -Path "/api/v1/meeting-bookings/$($booking4.id)/cancel" -Token $mkt1.Token -Body @{ reason = '客户日程调整，改为下周沟通' } | Out-Null
Write-Host '  meeting bookings: 3 active + 1 canceled'

# ---------------------------------------------------------------------------
# 4) 文件中心（4 个演示文件）
# ---------------------------------------------------------------------------
Write-Host '[seed] 5/8 上传文件中心演示文件...'
$filePlan = @(
    @{ Session = $hr; Name = 'oa-demo-guide.md'; Category = 'GENERAL'; Remark = 'OA 演示环境操作指南' },
    @{ Session = $hr; Name = 'attendance-leave-policy.md'; Category = 'ATTENDANCE'; Remark = '员工考勤与年假管理办法（2026 修订版）' },
    @{ Session = $finance1; Name = 'travel-expense-categories.csv'; Category = 'OTHER'; Remark = '差旅报销费用科目对照表' },
    @{ Session = $dev1; Name = 'weekly-report-template.md'; Category = 'OTHER'; Remark = '产品研发部周报模板' }
)
foreach ($item in $filePlan) {
    $uploaded = Upload-OaFile -Session $item.Session -FilePath (Join-Path $assetsDir $item.Name) -Category $item.Category -Remark $item.Remark
    Write-Host "  file #$($uploaded.id) $($item.Name) uploaded by $($item.Session.Username)"
}

# ---------------------------------------------------------------------------
# 5) 考勤记录（过去 5 个工作日 × 10 名员工 = 50 条，管理员补录）
# ---------------------------------------------------------------------------
Write-Host '[seed] 6/8 补录本月截至昨日的工作日考勤记录（11 名员工）...'
$pastDays = @(Get-PreviousWorkdays -Today $today -Count 5)
$monthStart = $today.Date.AddDays(1 - $today.Day)
$attendanceDays = [System.Collections.Generic.List[datetime]]::new()
for ($cursor = $monthStart; $cursor -lt $today.Date; $cursor = $cursor.AddDays(1)) {
    if ($cursor.DayOfWeek -ne [DayOfWeek]::Saturday -and $cursor.DayOfWeek -ne [DayOfWeek]::Sunday) {
        $attendanceDays.Add($cursor)
    }
}
if ($attendanceDays.Count -eq 0) {
    foreach ($fallbackDay in @($pastDays | Sort-Object)) { $attendanceDays.Add($fallbackDay) }
}
$employeeIds = 201..211
$attendanceCount = 0
$attendanceIndex = 0
foreach ($day in $attendanceDays) {
    $dateStr = $day.ToString('yyyy-MM-dd')
    foreach ($uid in $employeeIds) {
        $attendanceIndex++
        $status = 'NORMAL'
        $checkIn = $null
        $checkOut = $null
        $remark = $null

        if ($attendanceIndex % 41 -eq 0) {
            $status = 'LATE'; $checkIn = '09:17:00'; $checkOut = '18:06:00'; $remark = '早高峰交通延误'
        } elseif ($attendanceIndex % 59 -eq 0) {
            $status = 'EARLY_LEAVE'; $checkIn = '08:55:00'; $checkOut = '17:15:00'; $remark = '临时外出提前离岗'
        } elseif ($attendanceIndex % 83 -eq 0) {
            $status = 'BUSINESS_TRIP'; $remark = '客户现场支持'
        } elseif ($attendanceIndex % 97 -eq 0) {
            $status = 'LEAVE'; $remark = '事假（已审批）'
        } else {
            $inMinute = 52 + ($attendanceIndex % 7)
            $outMinute = 4 + ($attendanceIndex % 6)
            $checkIn = ('08:{0:00}:00' -f $inMinute)
            $checkOut = ('18:{0:00}:00' -f $outMinute)
        }

        $payload = @{ userId = [long]$uid; attendanceDate = $dateStr; status = $status }
        if ($checkIn) { $payload.checkInTime = "${dateStr}T$checkIn" }
        if ($checkOut) { $payload.checkOutTime = "${dateStr}T$checkOut" }
        if ($remark) { $payload.remark = $remark }
        Invoke-OaRequest -Method Post -Path '/api/v1/attendance/records' -Token $admin.Token -Body $payload | Out-Null
        $attendanceCount++
    }
}
Write-Host "  attendance records created: $attendanceCount"

# ---------------------------------------------------------------------------
# 6) 业务单据与真实审批流转
# ---------------------------------------------------------------------------
Write-Host '[seed] 7/8 发起业务申请并走真实审批流（请假/报销/采购/用印）...'
$pastDate0 = $pastDays[0].ToString('yyyy-MM-dd')
$pastDate1 = $pastDays[1].ToString('yyyy-MM-dd')
$pastDate2 = $pastDays[2].ToString('yyyy-MM-dd')
$pastDate3 = $pastDays[3].ToString('yyyy-MM-dd')
$monStr = $nextMon.ToString('yyyy-MM-dd')
$mon1Str = $nextMon.AddDays(1).ToString('yyyy-MM-dd')
$mon2Str = $nextMon.AddDays(2).ToString('yyyy-MM-dd')
$mon3Str = $nextMon.AddDays(3).ToString('yyyy-MM-dd')
$tueStr = $nextTue.ToString('yyyy-MM-dd')
$monPlus2Str = $nextMon.AddDays(2).ToString('yyyy-MM-dd')
$tuePlus1Str = $nextTue.AddDays(1).ToString('yyyy-MM-dd')

# --- 请假申请（4 单） ---
# L1: dev1 年假 2 天，部门主管通过 → APPROVED
$l1 = Submit-OaApplication -Path '/api/v1/leave/applications' -Session $dev1 -IdempotencyKey 'demo-seed-leave-01' -Label 'leave-01 年假2天' -Payload @{
    leaveType = 'ANNUAL'; startDate = $monStr; endDate = $mon1Str; startPeriod = 'AM'; endPeriod = 'PM'
    reason = '陪家人体检并处理个人事务'; contactPhone = '13800000203'; handoverRemark = '周会材料与接口联调已交接给陆星野'
}
Approve-OaTask -Approver 'manager_dev' -BusinessKey $l1.applyNo -NodeKey 'deptApprove' -Comment '同意，注意保持电话畅通'

# L2: dev1 病假 1 天，停在部门主管待办 → 运行中
$l2 = Submit-OaApplication -Path '/api/v1/leave/applications' -Session $dev1 -IdempotencyKey 'demo-seed-leave-02' -Label 'leave-02 病假1天(待部门审批)' -Payload @{
    leaveType = 'SICK'; startDate = $mon2Str; endDate = $mon2Str; startPeriod = 'AM'; endPeriod = 'PM'
    reason = '感冒发热，医院就诊休息'; contactPhone = '13800000203'; handoverRemark = '日常工单由陆星野协助跟进'
}

# L3: dev2 年假 4 天，部门主管通过 → 停在总经理待办 → 运行中
$l3 = Submit-OaApplication -Path '/api/v1/leave/applications' -Session $dev2 -IdempotencyKey 'demo-seed-leave-03' -Label 'leave-03 年假4天(待总经理审批)' -Payload @{
    leaveType = 'ANNUAL'; startDate = $monStr; endDate = $mon3Str; startPeriod = 'AM'; endPeriod = 'PM'
    reason = '年末返乡探亲'; contactPhone = '13800000210'; handoverRemark = '前端迭代任务已与沈知行对齐'
}
Approve-OaTask -Approver 'manager_dev' -BusinessKey $l3.applyNo -NodeKey 'deptApprove' -Comment '同意，工作已安排交接'

# L4: mkt1 事假 1 天，部门主管驳回 → REJECTED
$l4 = Submit-OaApplication -Path '/api/v1/leave/applications' -Session $mkt1 -IdempotencyKey 'demo-seed-leave-04' -Label 'leave-04 事假1天(驳回)' -Payload @{
    leaveType = 'PERSONAL'; startDate = $tueStr; endDate = $tueStr; startPeriod = 'AM'; endPeriod = 'PM'
    reason = '办理个人证件'; contactPhone = '13800000209'; handoverRemark = '当日下午市场活动评审材料已准备完成'
}
Reject-OaTask -Approver 'manager_mkt' -BusinessKey $l4.applyNo -NodeKey 'deptApprove' -Comment '当日下午有客户方案评审，请调整时间后重新提交'

# --- 费用报销申请（5 单） ---
# E1: dev1 小额 296.50，部门主管通过即结束 → APPROVED
$e1 = Submit-OaApplication -Path '/api/v1/expenses/applications' -Session $dev1 -IdempotencyKey 'demo-seed-expense-01' -Label 'expense-01 小额报销296.50' -Payload @{
    title = '武汉客户现场支持交通与餐费报销'; remark = '客户现场支持期间垫付费用'
    items = @(
        @{ expenseDate = $pastDate0; category = 'TRANSPORT'; description = '武汉站至客户现场往返打车'; amount = 186.50; remark = '含往返两程' },
        @{ expenseDate = $pastDate0; category = 'MEAL'; description = '客户现场工作餐'; amount = 68.00; remark = '单人简餐' },
        @{ expenseDate = $pastDate1; category = 'OFFICE'; description = '现场打印资料'; amount = 42.00; remark = '客户会议材料' }
    )
}
Approve-OaTask -Approver 'manager_dev' -BusinessKey $e1.applyNo -NodeKey 'deptApprove' -Comment '费用属实，同意报销'

# E2: dev1 大额 5426.00，部门主管 + 财务审核 → APPROVED
$e2 = Submit-OaApplication -Path '/api/v1/expenses/applications' -Session $dev1 -IdempotencyKey 'demo-seed-expense-02' -Label 'expense-02 大额报销5426.00' -Payload @{
    title = '杭州行业峰会差旅费报销'; remark = '参加行业峰会并拜访重点客户'
    items = @(
        @{ expenseDate = $pastDate1; category = 'TRANSPORT'; description = '武汉至杭州高铁往返'; amount = 986.00; remark = '二等座往返' },
        @{ expenseDate = $pastDate1; category = 'HOTEL'; description = '会议酒店住宿两晚'; amount = 1560.00; remark = '协议价含早餐' },
        @{ expenseDate = $pastDate2; category = 'TRAVEL'; description = '市内交通及会务费'; amount = 2880.00; remark = '含峰会注册费与市内交通' }
    )
}
Approve-OaTask -Approver 'manager_dev' -BusinessKey $e2.applyNo -NodeKey 'deptApprove' -Comment '同意，按差旅标准报销'
Approve-OaTask -Approver 'finance1' -BusinessKey $e2.applyNo -NodeKey 'financeApprove' -Comment '票据齐全，金额核对无误，同意报销'

# E3: dev2 1019.00，停在部门主管待办 → 运行中
$e3 = Submit-OaApplication -Path '/api/v1/expenses/applications' -Session $dev2 -IdempotencyKey 'demo-seed-expense-03' -Label 'expense-03 研发配件1019.00(待部门审批)' -Payload @{
    title = '研发设备配件采购垫付报销'; remark = '测试工位设备配件'
    items = @(
        @{ expenseDate = $pastDate2; category = 'OFFICE'; description = '机械键盘与 Type-C 扩展坞'; amount = 899.00; remark = '测试工位使用' },
        @{ expenseDate = $pastDate2; category = 'COMMUNICATION'; description = '测试设备流量费'; amount = 120.00; remark = '移动端联调测试' }
    )
}

# E4: mkt1 260.00，部门主管驳回 → REJECTED
$e4 = Submit-OaApplication -Path '/api/v1/expenses/applications' -Session $mkt1 -IdempotencyKey 'demo-seed-expense-04' -Label 'expense-04 活动快递费260.00(驳回)' -Payload @{
    title = '市场活动物料加急快递费'; remark = '冬季品牌活动物料寄送'
    items = @(
        @{ expenseDate = $pastDate0; category = 'TRANSPORT'; description = '活动物料跨城加急快递'; amount = 260.00; remark = '跨城次日达' }
    )
}
Reject-OaTask -Approver 'manager_mkt' -BusinessKey $e4.applyNo -NodeKey 'deptApprove' -Comment '请补充快递单号与活动归属后再提交'

# E5: dev1 6480.00，部门主管通过 → 停在财务审核待办 → 运行中
$e5 = Submit-OaApplication -Path '/api/v1/expenses/applications' -Session $dev1 -IdempotencyKey 'demo-seed-expense-05' -Label 'expense-05 上海差旅6480.00(待财务审核)' -Payload @{
    title = '上海客户拜访差旅费报销'; remark = '为期三天的客户方案交流'
    items = @(
        @{ expenseDate = $pastDate0; category = 'TRANSPORT'; description = '武汉至上海高铁往返'; amount = 1280.00; remark = '二等座往返' },
        @{ expenseDate = $pastDate0; category = 'HOTEL'; description = '客户附近酒店住宿三晚'; amount = 3200.00; remark = '含早餐' },
        @{ expenseDate = $pastDate1; category = 'MEAL'; description = '出差期间工作餐'; amount = 400.00; remark = '三天工作餐' },
        @{ expenseDate = $pastDate1; category = 'TRAVEL'; description = '市内交通及机场快线'; amount = 600.00; remark = '拜访客户往返' },
        @{ expenseDate = $pastDate2; category = 'OFFICE'; description = '方案打印装订'; amount = 1000.00; remark = '客户交流材料 10 套' }
    )
}
Approve-OaTask -Approver 'manager_dev' -BusinessKey $e5.applyNo -NodeKey 'deptApprove' -Comment '同意，请财务复核票据'

# --- 采购申请（3 单） ---
# P1: dev1 3200.00，部门主管 + 财务双人会签 → APPROVED + 归档
$p1 = Submit-OaApplication -Path '/api/v1/purchases/applications' -Session $dev1 -IdempotencyKey 'demo-seed-purchase-01' -Label 'purchase-01 显示器3200.00' -Payload @{
    title = '研发部显示器采购'; remark = '用于新入职前端工程师工位配置'
    items = @(
        @{ itemName = '27 英寸 4K 显示器'; specification = '27寸/4K/Type-C 65W'; unit = '台'; quantity = 2; unitPrice = 1600.00; remark = '研发工位配置' }
    )
}
Approve-OaTask -Approver 'manager_dev' -BusinessKey $p1.applyNo -NodeKey 'deptApprove' -Comment '预算内，同意采购'
Approve-OaTask -Approver 'finance1' -BusinessKey $p1.applyNo -NodeKey 'financeCountersign' -Comment '预算科目核对无误，同意'
Approve-OaTask -Approver 'finance2' -BusinessKey $p1.applyNo -NodeKey 'financeCountersign' -Comment '复核通过，同意'

# P2: dev1 52800.00，部门主管 + 财务双人会签 → 停在总经理待办 → 运行中
$p2 = Submit-OaApplication -Path '/api/v1/purchases/applications' -Session $dev1 -IdempotencyKey 'demo-seed-purchase-02' -Label 'purchase-02 笔记本52800.00(待总经理审批)' -Payload @{
    title = '后端开发笔记本电脑采购'; remark = '替换超过保修期的开发设备'
    items = @(
        @{ itemName = '高性能开发笔记本'; specification = '32G/1TB/独显'; unit = '台'; quantity = 6; unitPrice = 8800.00; remark = '后端与测试团队各 3 台' }
    )
}
Approve-OaTask -Approver 'manager_dev' -BusinessKey $p2.applyNo -NodeKey 'deptApprove' -Comment '设备已到更换周期，同意采购'
Approve-OaTask -Approver 'finance1' -BusinessKey $p2.applyNo -NodeKey 'financeCountersign' -Comment '年度预算内，同意'
Approve-OaTask -Approver 'finance2' -BusinessKey $p2.applyNo -NodeKey 'financeCountersign' -Comment '复核通过，提请总经理审批'

# P3: dev2 4900.00，停在部门主管待办 → 运行中
$p3 = Submit-OaApplication -Path '/api/v1/purchases/applications' -Session $dev2 -IdempotencyKey 'demo-seed-purchase-03' -Label 'purchase-03 人体工学椅4900.00(待部门审批)' -Payload @{
    title = '人体工学椅采购'; remark = '改善研发人员久坐工位条件'
    items = @(
        @{ itemName = '人体工学办公椅'; specification = '网布/可调腰托/带头枕'; unit = '把'; quantity = 5; unitPrice = 980.00; remark = '研发部工位' }
    )
}

# --- 用印申请（3 单） ---
# S1: dev1 30000.00，部门主管 + 财务双人会签 → APPROVED + 归档
$s1 = Submit-OaApplication -Path '/api/v1/seals/applications' -Session $dev1 -IdempotencyKey 'demo-seed-seal-01' -Label 'seal-01 云服务合同30000.00' -Payload @{
    title = '年度云服务采购合同用印'; sealType = 'CONTRACT'; documentName = '年度云服务采购合同.pdf'; copies = 2; useDate = $monStr
    contractAmount = 30000.00; counterparty = '武汉星云科技有限公司'; remark = '合同一式两份，双方各执一份'
}
Approve-OaTask -Approver 'manager_dev' -BusinessKey $s1.applyNo -NodeKey 'deptApprove' -Comment '合同条款已审核，同意用印'
Approve-OaTask -Approver 'finance1' -BusinessKey $s1.applyNo -NodeKey 'financeCountersign' -Comment '付款节点与金额核对无误，同意'
Approve-OaTask -Approver 'finance2' -BusinessKey $s1.applyNo -NodeKey 'financeCountersign' -Comment '复核通过，同意用印'

# S2: dev1 88000.00，部门主管通过、财务 1 通过 → 停在财务 2 会签待办 → 运行中
$s2 = Submit-OaApplication -Path '/api/v1/seals/applications' -Session $dev1 -IdempotencyKey 'demo-seed-seal-02' -Label 'seal-02 智慧园区协议88000.00(待财务会签)' -Payload @{
    title = '智慧园区建设合作协议用印'; sealType = 'OFFICIAL'; documentName = '智慧园区建设合作协议.pdf'; copies = 4; useDate = $tueStr
    contractAmount = 88000.00; counterparty = '湖北智联科技有限公司'; remark = '金额超过五万元，后续需总经理审批'
}
Approve-OaTask -Approver 'manager_dev' -BusinessKey $s2.applyNo -NodeKey 'deptApprove' -Comment '合作方案已评审，同意用印'
Approve-OaTask -Approver 'finance1' -BusinessKey $s2.applyNo -NodeKey 'financeCountersign' -Comment '首期付款条款核对无误，同意'

# S3: mkt1 20000.00，停在市场部主管待办 → 运行中
$s3 = Submit-OaApplication -Path '/api/v1/seals/applications' -Session $mkt1 -IdempotencyKey 'demo-seed-seal-03' -Label 'seal-03 活动执行合同20000.00(待部门审批)' -Payload @{
    title = '冬季品牌活动执行合同用印'; sealType = 'CONTRACT'; documentName = '冬季品牌活动执行合同.pdf'; copies = 2; useDate = $tuePlus1Str
    contractAmount = 20000.00; counterparty = '荆门市星辰文化传媒有限公司'; remark = '活动执行周期为 12 月至次年 1 月'
}

# ---------------------------------------------------------------------------
# 7) 汇总待办并输出结果
# ---------------------------------------------------------------------------
Write-Host '[seed] 8/8 汇总演示数据与待办分布...'
$todoSummary = @()
foreach ($username in @('manager_dev', 'manager_mkt', 'finance1', 'finance2', 'gm', 'dev1', 'dev2')) {
    $session = Get-OaSession -Username $username
    $page = Invoke-OaRequest -Method Get -Path '/api/v1/workflow/tasks/todo?page=1&size=100' -Token $session.Token
    $todoSummary += "$username=$($page.total)"
}
$summaryLine = "DEMO_SEED_OK depts=6 users=11 roles=5 menus=70 workflowDefs=4 forms=4 announcements=4 rooms=3 bookings=4 attendance=$attendanceCount files=4 leave=4 expense=5 purchase=3 seal=3 todos: $($todoSummary -join ', ')"
Write-Host $summaryLine
Write-Host "演示入口：$BaseUrl  统一密码：$($script:DemoPassword)"