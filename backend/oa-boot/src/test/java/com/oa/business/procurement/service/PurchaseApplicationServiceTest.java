package com.oa.business.procurement.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.oa.business.procurement.config.PurchaseProperties;
import com.oa.business.procurement.purchase.dto.PurchaseApplicationDetail;
import com.oa.business.procurement.purchase.dto.PurchaseApplicationSummary;
import com.oa.business.procurement.purchase.dto.PurchaseApplyCommand;
import com.oa.business.procurement.purchase.dto.PurchaseItemCommand;
import com.oa.business.procurement.purchase.dto.PurchaseSubmitResult;
import com.oa.business.procurement.purchase.entity.PurchaseApplication;
import com.oa.business.procurement.purchase.entity.PurchaseItem;
import com.oa.business.procurement.purchase.mapper.PurchaseApplicationMapper;
import com.oa.business.procurement.purchase.mapper.PurchaseItemMapper;
import com.oa.business.procurement.purchase.service.PurchaseApplicationService;
import com.oa.business.procurement.spi.ProcurementEmployeeDirectory;
import com.oa.business.procurement.spi.ProcurementEmployeeProfile;
import com.oa.common.api.PageResult;
import com.oa.common.api.ResultCode;
import com.oa.common.exception.BusinessException;
import com.oa.workflow.dto.WorkflowCommandResult;
import com.oa.workflow.service.WorkflowService;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DuplicateKeyException;

/**
 * 采购申请服务单元测试（Task5.4）。
 */
class PurchaseApplicationServiceTest {

    private static final long APPLICANT_ID = 30001L;
    private static final long DEPT_ID = 31001L;
    private static final long DEPT_LEADER_ID = 31003L;
    private static final long FINANCE_1 = 31004L;
    private static final long FINANCE_2 = 31006L;
    private static final long GM_ID = 31007L;

    private PurchaseApplicationMapper applicationMapper;
    private PurchaseItemMapper itemMapper;
    private ProcurementEmployeeDirectory employeeDirectory;
    private WorkflowService workflowService;
    private PurchaseApplicationService service;

    @BeforeEach
    void setUp() {
        applicationMapper = mock(PurchaseApplicationMapper.class);
        itemMapper = mock(PurchaseItemMapper.class);
        employeeDirectory = mock(ProcurementEmployeeDirectory.class);
        workflowService = mock(WorkflowService.class);
        service = new PurchaseApplicationService(
                applicationMapper, itemMapper, employeeDirectory, workflowService,
                new PurchaseProperties(null, null, null, null, null, null, null, null, null));

        when(applicationMapper.insert(any(PurchaseApplication.class))).thenAnswer(invocation -> {
            PurchaseApplication application = invocation.getArgument(0);
            application.setId(801L);
            return 1;
        });
        AtomicLong itemId = new AtomicLong(901L);
        when(itemMapper.insert(any(PurchaseItem.class))).thenAnswer(invocation -> {
            PurchaseItem item = invocation.getArgument(0);
            item.setId(itemId.getAndIncrement());
            return 1;
        });
        when(employeeDirectory.findActiveEmployee(APPLICANT_ID))
                .thenReturn(Optional.of(new ProcurementEmployeeProfile(APPLICANT_ID, "张三", DEPT_ID, "研发部")));
        when(employeeDirectory.findActiveDepartmentLeader(DEPT_ID)).thenReturn(Optional.of(DEPT_LEADER_ID));
        when(employeeDirectory.findActiveUserIdsByRoleCode("FINANCE")).thenReturn(List.of(FINANCE_1, FINANCE_2));
        when(employeeDirectory.findFirstActiveUserByRoleCode("GM")).thenReturn(Optional.of(GM_ID));
    }

    @Test
    void submitLowAmountAggregatesItemsAndStartsCountersignFlowWithoutGm() {
        when(workflowService.startProcess(anyString(), anyString(), anyString(), anyString(), any(), eq("req-p-1")))
                .thenReturn(commandResult("pi-p-1", false));

        PurchaseSubmitResult result = service.submit(new PurchaseApplyCommand(
                " 研发部新员工笔记本采购 ",
                " 季度预算内 ",
                List.of(
                        new PurchaseItemCommand(" 笔记本电脑 ", " 32G/1TB ", " 台 ",
                                new BigDecimal("2"), new BigDecimal("6800"), " 新员工配置 "),
                        new PurchaseItemCommand("扩展坞", null, "个",
                                new BigDecimal("3"), new BigDecimal("1000.50"), null))),
                APPLICANT_ID, "req-p-1");

        assertThat(result.idempotentReplay()).isFalse();
        PurchaseApplicationDetail detail = result.application();
        assertThat(detail.id()).isEqualTo(801L);
        assertThat(detail.applyNo()).matches("^PO-\\d{8}-[0-9A-F]{8}$");
        assertThat(detail.archiveNo()).isEqualTo("ARC-" + detail.applyNo());
        assertThat(detail.archiveNo()).matches("^ARC-PO-\\d{8}-[0-9A-F]{8}$");
        assertThat(detail.applicantId()).isEqualTo(APPLICANT_ID);
        assertThat(detail.applicantName()).isEqualTo("张三");
        assertThat(detail.deptId()).isEqualTo(DEPT_ID);
        assertThat(detail.deptName()).isEqualTo("研发部");
        assertThat(detail.title()).isEqualTo("研发部新员工笔记本采购");
        assertThat(detail.remark()).isEqualTo("季度预算内");
        assertThat(detail.totalAmount()).isEqualTo(new BigDecimal("16601.50"));
        assertThat(detail.status()).isEqualTo("RUNNING");
        assertThat(detail.processDefinitionKey()).isEqualTo("purchaseFlow");
        assertThat(detail.processInstanceId()).isEqualTo("pi-p-1");
        assertThat(detail.archivedAt()).isNull();
        assertThat(detail.items()).hasSize(2);
        assertThat(detail.items().get(0).itemName()).isEqualTo("笔记本电脑");
        assertThat(detail.items().get(0).specification()).isEqualTo("32G/1TB");
        assertThat(detail.items().get(0).unit()).isEqualTo("台");
        assertThat(detail.items().get(0).quantity()).isEqualTo(new BigDecimal("2.00"));
        assertThat(detail.items().get(0).unitPrice()).isEqualTo(new BigDecimal("6800.00"));
        assertThat(detail.items().get(0).amount()).isEqualTo(new BigDecimal("13600.00"));
        assertThat(detail.items().get(0).remark()).isEqualTo("新员工配置");
        assertThat(detail.items().get(1).specification()).isNull();
        assertThat(detail.items().get(1).amount()).isEqualTo(new BigDecimal("3001.50"));

        ArgumentCaptor<PurchaseApplication> appCaptor = ArgumentCaptor.forClass(PurchaseApplication.class);
        verify(applicationMapper).insert(appCaptor.capture());
        PurchaseApplication inserted = appCaptor.getValue();
        assertThat(inserted.getRequestId()).isEqualTo("req-p-1");
        assertThat(inserted.getTotalAmount()).isEqualTo(new BigDecimal("16601.50"));
        assertThat(inserted.getCreatedBy()).isEqualTo(APPLICANT_ID);
        assertThat(inserted.getArchiveNo()).isEqualTo(detail.archiveNo());

        ArgumentCaptor<PurchaseItem> itemCaptor = ArgumentCaptor.forClass(PurchaseItem.class);
        verify(itemMapper, times(2)).insert(itemCaptor.capture());
        assertThat(itemCaptor.getAllValues())
                .extracting(PurchaseItem::getSortOrder, PurchaseItem::getApplyId)
                .containsExactly(org.assertj.core.groups.Tuple.tuple(0, 801L), org.assertj.core.groups.Tuple.tuple(1, 801L));

        ArgumentCaptor<PurchaseApplication> updateCaptor = ArgumentCaptor.forClass(PurchaseApplication.class);
        verify(applicationMapper).updateById(updateCaptor.capture());
        assertThat(updateCaptor.getValue().getId()).isEqualTo(801L);
        assertThat(updateCaptor.getValue().getProcessInstanceId()).isEqualTo("pi-p-1");

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> varsCaptor = ArgumentCaptor.forClass(Map.class);
        verify(workflowService).startProcess(
                eq("purchaseFlow"), eq(detail.applyNo()), eq("purchaseForm"), eq("purchase"),
                varsCaptor.capture(), eq("req-p-1"));
        assertThat(varsCaptor.getValue())
                .containsEntry("amount", new BigDecimal("16601.50"))
                .containsEntry("highAmount", false)
                .containsEntry("title", "研发部新员工笔记本采购")
                .containsEntry("itemCount", 2)
                .containsEntry("deptApprover", Long.toString(DEPT_LEADER_ID))
                .containsEntry("financeApprovers", List.of(Long.toString(FINANCE_1), Long.toString(FINANCE_2)))
                .containsEntry("financeApproverCount", 2)
                .doesNotContainKey("gmApprover")
                .hasSize(7);
        verify(employeeDirectory, never()).findFirstActiveUserByRoleCode(anyString());
    }

    @Test
    void submitAboveThresholdAddsGmApproverAndHighAmountFlag() {
        when(workflowService.startProcess(anyString(), anyString(), anyString(), anyString(), any(), eq("req-p-2")))
                .thenReturn(commandResult("pi-p-2", false));

        PurchaseSubmitResult result = service.submit(new PurchaseApplyCommand(
                "大额采购", null, List.of(new PurchaseItemCommand(
                        "服务器", "双路", "台", new BigDecimal("1"), new BigDecimal("50000.01"), null))),
                APPLICANT_ID, "req-p-2");

        assertThat(result.application().totalAmount()).isEqualTo(new BigDecimal("50000.01"));
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> varsCaptor = ArgumentCaptor.forClass(Map.class);
        verify(workflowService).startProcess(eq("purchaseFlow"), anyString(), eq("purchaseForm"), eq("purchase"),
                varsCaptor.capture(), eq("req-p-2"));
        assertThat(varsCaptor.getValue())
                .containsEntry("amount", new BigDecimal("50000.01"))
                .containsEntry("highAmount", true)
                .containsEntry("gmApprover", Long.toString(GM_ID));
        verify(employeeDirectory).findFirstActiveUserByRoleCode("GM");
    }

    @Test
    void submitExactThresholdDoesNotRequireGm() {
        when(workflowService.startProcess(anyString(), anyString(), anyString(), anyString(), any(), eq("req-p-3")))
                .thenReturn(commandResult("pi-p-3", false));

        PurchaseSubmitResult result = service.submit(new PurchaseApplyCommand(
                "恰好五万", null, List.of(new PurchaseItemCommand(
                        "服务器", null, "台", new BigDecimal("1"), new BigDecimal("50000.00"), null))),
                APPLICANT_ID, "req-p-3");

        assertThat(result.application().totalAmount()).isEqualTo(new BigDecimal("50000.00"));
        verify(employeeDirectory, never()).findFirstActiveUserByRoleCode(anyString());
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> varsCaptor = ArgumentCaptor.forClass(Map.class);
        verify(workflowService).startProcess(eq("purchaseFlow"), anyString(), eq("purchaseForm"), eq("purchase"),
                varsCaptor.capture(), eq("req-p-3"));
        assertThat(varsCaptor.getValue()).containsEntry("highAmount", false).doesNotContainKey("gmApprover");
    }

    @Test
    void submitDedupesAndExcludesApplicantFromFinanceCountersignAndHonorsMax() {
        when(employeeDirectory.findActiveUserIdsByRoleCode("FINANCE"))
                .thenReturn(List.of(FINANCE_1, APPLICANT_ID, FINANCE_2, FINANCE_1, 31008L));
        PurchaseApplicationService limited = new PurchaseApplicationService(
                applicationMapper, itemMapper, employeeDirectory, workflowService,
                new PurchaseProperties(null, null, null, null, null, null, 2, 2, null));
        when(workflowService.startProcess(anyString(), anyString(), anyString(), anyString(), any(), eq("req-p-4")))
                .thenReturn(commandResult("pi-p-4", false));

        limited.submit(new PurchaseApplyCommand(
                "会签人数上限", null, List.of(new PurchaseItemCommand(
                        "显示器", null, "台", new BigDecimal("1"), new BigDecimal("100.00"), null))),
                APPLICANT_ID, "req-p-4");

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> varsCaptor = ArgumentCaptor.forClass(Map.class);
        verify(workflowService).startProcess(eq("purchaseFlow"), anyString(), eq("purchaseForm"), eq("purchase"),
                varsCaptor.capture(), eq("req-p-4"));
        assertThat(varsCaptor.getValue())
                .containsEntry("financeApprovers", List.of(Long.toString(FINANCE_1), Long.toString(FINANCE_2)))
                .containsEntry("financeApproverCount", 2);
    }

    @Test
    void submitRejectsInsufficientFinanceCountersignWithoutSideEffects() {
        when(employeeDirectory.findActiveUserIdsByRoleCode("FINANCE")).thenReturn(List.of(FINANCE_1, APPLICANT_ID));

        assertCode(() -> service.submit(simpleCommand("金额"), APPLICANT_ID, "req-p-5"),
                ResultCode.BAD_REQUEST,
                "未找到足够的财务会签审批人（角色 FINANCE，至少需要 2 名有效用户且不含申请人）");
        verify(applicationMapper, never()).insert(any(PurchaseApplication.class));
        verifyNoInteractions(workflowService);
    }

    @Test
    void submitRejectsMissingOrConflictingApprovers() {
        when(employeeDirectory.findActiveDepartmentLeader(DEPT_ID)).thenReturn(Optional.empty());
        assertCode(() -> service.submit(simpleCommand("无部门负责人"), APPLICANT_ID, "req-a-1"),
                ResultCode.BAD_REQUEST, "所属部门未配置有效负责人，无法发起采购流程");

        when(employeeDirectory.findActiveDepartmentLeader(DEPT_ID)).thenReturn(Optional.of(APPLICANT_ID));
        assertCode(() -> service.submit(simpleCommand("本人为部门负责人"), APPLICANT_ID, "req-a-2"),
                ResultCode.BAD_REQUEST, "申请人不能同时作为部门审批人，请联系管理员配置部门负责人");

        when(employeeDirectory.findActiveDepartmentLeader(DEPT_ID)).thenReturn(Optional.of(DEPT_LEADER_ID));
        when(employeeDirectory.findFirstActiveUserByRoleCode("GM")).thenReturn(Optional.empty());
        PurchaseApplyCommand high = new PurchaseApplyCommand("无总经理", null, List.of(new PurchaseItemCommand(
                "设备", null, "台", new BigDecimal("1"), new BigDecimal("50000.01"), null)));
        assertCode(() -> service.submit(high, APPLICANT_ID, "req-a-3"),
                ResultCode.BAD_REQUEST, "未找到有效的总经理审批人（角色 GM），大额采购申请无法发起流程");

        when(employeeDirectory.findFirstActiveUserByRoleCode("GM")).thenReturn(Optional.of(APPLICANT_ID));
        assertCode(() -> service.submit(high, APPLICANT_ID, "req-a-4"),
                ResultCode.BAD_REQUEST, "申请人不能同时作为总经理审批人");
        verify(applicationMapper, never()).insert(any(PurchaseApplication.class));
    }

    @Test
    void submitReplaysExistingRequestWithoutSideEffects() {
        PurchaseApplication existing = new PurchaseApplication();
        existing.setId(801L);
        existing.setApplyNo("PO-20261224-ABCDEF01");
        existing.setArchiveNo("ARC-PO-20261224-ABCDEF01");
        existing.setApplicantId(APPLICANT_ID);
        existing.setApplicantName("张三");
        existing.setDeptId(DEPT_ID);
        existing.setDeptName("研发部");
        existing.setTitle("已提交采购");
        existing.setTotalAmount(new BigDecimal("100.00"));
        existing.setStatus("RUNNING");
        existing.setProcessDefinitionKey("purchaseFlow");
        existing.setProcessInstanceId("pi-old");
        existing.setCreatedBy(APPLICANT_ID);
        existing.setCreatedAt(LocalDateTime.of(2026, 12, 24, 9, 0));
        existing.setUpdatedAt(LocalDateTime.of(2026, 12, 24, 9, 0));
        when(applicationMapper.selectByRequesterAndRequestId(APPLICANT_ID, "req-existing")).thenReturn(existing);
        when(itemMapper.selectByApplyId(801L)).thenReturn(List.of());

        PurchaseSubmitResult result = service.submit(simpleCommand("不会落库"), APPLICANT_ID, "req-existing");

        assertThat(result.idempotentReplay()).isTrue();
        assertThat(result.application().id()).isEqualTo(801L);
        assertThat(result.application().applyNo()).isEqualTo("PO-20261224-ABCDEF01");
        verify(applicationMapper, never()).insert(any(PurchaseApplication.class));
        verify(itemMapper, never()).insert(any(PurchaseItem.class));
        verifyNoInteractions(workflowService);
    }

    @Test
    void submitValidatesCommandItemsAndAmountsBeforeWriting() {
        assertCode(() -> service.submit(null, APPLICANT_ID, "req-v-0"),
                ResultCode.BAD_REQUEST, "采购申请参数不能为空");
        assertCode(() -> service.submit(new PurchaseApplyCommand("标题", null, List.of()), APPLICANT_ID, "req-v-1"),
                ResultCode.BAD_REQUEST, "采购明细不能为空");

        List<PurchaseItemCommand> tooMany = new ArrayList<>();
        for (int i = 0; i < 51; i++) {
            tooMany.add(new PurchaseItemCommand("物品", null, "个", BigDecimal.ONE, BigDecimal.ONE, null));
        }
        assertCode(() -> service.submit(new PurchaseApplyCommand("标题", null, tooMany), APPLICANT_ID, "req-v-2"),
                ResultCode.BAD_REQUEST, "采购明细不能超过 50 条");

        assertCode(() -> service.submit(new PurchaseApplyCommand(" ", null, List.of(
                new PurchaseItemCommand("物品", null, "个", BigDecimal.ONE, BigDecimal.ONE, null))),
                APPLICANT_ID, "req-v-3"), ResultCode.BAD_REQUEST, "采购标题不能为空");

        assertCode(() -> service.submit(new PurchaseApplyCommand("标题", null, List.of(
                new PurchaseItemCommand(" ", null, "个", BigDecimal.ONE, BigDecimal.ONE, null))),
                APPLICANT_ID, "req-v-4"), ResultCode.BAD_REQUEST, "第 1 条采购明细物品名称不能为空");

        assertCode(() -> service.submit(new PurchaseApplyCommand("标题", null, List.of(
                new PurchaseItemCommand("物品", null, " ", BigDecimal.ONE, BigDecimal.ONE, null))),
                APPLICANT_ID, "req-v-5"), ResultCode.BAD_REQUEST, "第 1 条采购明细计量单位不能为空");

        assertCode(() -> service.submit(new PurchaseApplyCommand("标题", null, List.of(
                new PurchaseItemCommand("物品", null, "个", new BigDecimal("1.005"), BigDecimal.ONE, null))),
                APPLICANT_ID, "req-v-6"), ResultCode.BAD_REQUEST, "采购数量最多保留两位小数");

        assertCode(() -> service.submit(new PurchaseApplyCommand("标题", null, List.of(
                new PurchaseItemCommand("物品", null, "个", new BigDecimal("1.5"), new BigDecimal("10.01"), null))),
                APPLICANT_ID, "req-v-7"), ResultCode.BAD_REQUEST, "采购明细金额最多保留两位小数（数量×单价）");

        List<PurchaseItemCommand> overflow = new ArrayList<>();
        for (int i = 0; i < 11; i++) {
            overflow.add(new PurchaseItemCommand("贵重设备", null, "台",
                    BigDecimal.ONE, new BigDecimal("999999.99"), null));
        }
        assertCode(() -> service.submit(new PurchaseApplyCommand("超总上限", null, overflow), APPLICANT_ID, "req-v-8"),
                ResultCode.BAD_REQUEST, "采购总金额不能超过 9999999.99 元");

        assertCode(() -> service.submit(simpleCommand("非法幂等键"), APPLICANT_ID, "bad key!"),
                ResultCode.BAD_REQUEST, "幂等键格式不合法：仅支持 1~64 位字母、数字、点、下划线、冒号或短横线");
        verify(applicationMapper, never()).insert(any(PurchaseApplication.class));
        verifyNoInteractions(workflowService);
    }

    @Test
    void submitMapsDuplicateKeyAndEndedProcessToConflict() {
        when(applicationMapper.insert(any(PurchaseApplication.class))).thenThrow(new DuplicateKeyException("dup"));
        assertCode(() -> service.submit(simpleCommand("并发"), APPLICANT_ID, "req-c-1"),
                ResultCode.CONFLICT, "采购申请正在提交或幂等键冲突，请稍后重试");
        verifyNoInteractions(workflowService);

        when(applicationMapper.insert(any(PurchaseApplication.class))).thenAnswer(invocation -> {
            PurchaseApplication application = invocation.getArgument(0);
            application.setId(802L);
            return 1;
        });
        when(workflowService.startProcess(anyString(), anyString(), anyString(), anyString(), any(), eq("req-c-2")))
                .thenReturn(commandResult("pi-ended", true));
        assertCode(() -> service.submit(simpleCommand("流程立即结束"), APPLICANT_ID, "req-c-2"),
                ResultCode.CONFLICT, "采购流程未产生审批任务，请检查流程定义配置");
        verify(applicationMapper, never()).updateById(any(PurchaseApplication.class));
    }

    @Test
    void submitRequiresOperatorIdentity() {
        assertCode(() -> service.submit(simpleCommand("未登录"), null, null),
                ResultCode.UNAUTHORIZED, "未登录或登录已过期");
        assertCode(() -> service.submit(simpleCommand("停用用户"), 30999L, null),
                ResultCode.UNAUTHORIZED, "当前用户不存在、已停用或所属部门不可用");
    }

    @Test
    void pageValidatesParametersAndMapsSummaries() {
        PurchaseApplication row = new PurchaseApplication();
        row.setId(801L);
        row.setApplyNo("PO-20261224-ABCDEF01");
        row.setArchiveNo("ARC-PO-20261224-ABCDEF01");
        row.setApplicantId(APPLICANT_ID);
        row.setApplicantName("张三");
        row.setDeptId(DEPT_ID);
        row.setDeptName("研发部");
        row.setTitle("采购标题");
        row.setTotalAmount(new BigDecimal("100.00"));
        row.setStatus("RUNNING");
        row.setProcessInstanceId("pi-1");
        row.setCreatedAt(LocalDateTime.of(2026, 12, 24, 9, 0));
        row.setUpdatedAt(LocalDateTime.of(2026, 12, 24, 9, 5));
        Page<PurchaseApplication> resultPage = new Page<>(2, 10);
        resultPage.setTotal(21);
        resultPage.setRecords(List.of(row));
        when(applicationMapper.selectScopedPage(any(Page.class), eq("RUNNING"), eq("笔记本"))).thenReturn(resultPage);

        PageResult<PurchaseApplicationSummary> page = service.page(2, 10, " running ", " 笔记本 ");

        assertThat(page.total()).isEqualTo(21);
        assertThat(page.page()).isEqualTo(2);
        assertThat(page.size()).isEqualTo(10);
        assertThat(page.records()).hasSize(1);
        PurchaseApplicationSummary summary = page.records().get(0);
        assertThat(summary.applyNo()).isEqualTo("PO-20261224-ABCDEF01");
        assertThat(summary.archiveNo()).isEqualTo("ARC-PO-20261224-ABCDEF01");
        assertThat(summary.totalAmount()).isEqualTo(new BigDecimal("100.00"));
        assertThat(summary.createdAt()).isEqualTo(LocalDateTime.of(2026, 12, 24, 9, 0)
                .atZone(java.time.ZoneId.systemDefault()).toInstant());

        assertCode(() -> service.page(0, 10, null, null), ResultCode.BAD_REQUEST,
                "分页参数不合法：page 需大于等于 1，size 需在 1~100 之间");
        assertCode(() -> service.page(1, 101, null, null), ResultCode.BAD_REQUEST,
                "分页参数不合法：page 需大于等于 1，size 需在 1~100 之间");
        assertCode(() -> service.page(1, 10, "DONE", null), ResultCode.BAD_REQUEST,
                "采购状态只支持 RUNNING/APPROVED/REJECTED/WITHDRAWN");
        assertCode(() -> service.page(1, 10, null, "x".repeat(65)), ResultCode.BAD_REQUEST,
                "查询关键字长度不能超过 64");
    }

    @Test
    void detailAppliesScopeAndReturnsItems() {
        assertCode(() -> service.getDetail(1L, null), ResultCode.UNAUTHORIZED, "未登录或登录已过期");
        assertCode(() -> service.getDetail(0L, APPLICANT_ID), ResultCode.BAD_REQUEST, "采购申请 ID 必须大于 0");
        when(applicationMapper.selectScopedById(99L)).thenReturn(null);
        assertCode(() -> service.getDetail(99L, APPLICANT_ID), ResultCode.NOT_FOUND, "采购申请不存在: 99");

        PurchaseApplication row = new PurchaseApplication();
        row.setId(801L);
        row.setApplyNo("PO-20261224-ABCDEF01");
        row.setArchiveNo("ARC-PO-20261224-ABCDEF01");
        row.setApplicantId(APPLICANT_ID);
        row.setApplicantName("张三");
        row.setDeptId(DEPT_ID);
        row.setDeptName("研发部");
        row.setTitle("采购标题");
        row.setTotalAmount(new BigDecimal("100.00"));
        row.setStatus("RUNNING");
        row.setProcessDefinitionKey("purchaseFlow");
        row.setCreatedBy(APPLICANT_ID);
        row.setCreatedAt(LocalDateTime.of(2026, 12, 24, 9, 0));
        row.setUpdatedAt(LocalDateTime.of(2026, 12, 24, 9, 5));
        PurchaseItem item = new PurchaseItem();
        item.setId(901L);
        item.setItemName("键盘");
        item.setSpecification("机械");
        item.setUnit("个");
        item.setQuantity(new BigDecimal("2.00"));
        item.setUnitPrice(new BigDecimal("50.00"));
        item.setAmount(new BigDecimal("100.00"));
        when(applicationMapper.selectScopedById(801L)).thenReturn(row);
        when(itemMapper.selectByApplyId(801L)).thenReturn(List.of(item));

        PurchaseApplicationDetail detail = service.getDetail(801L, APPLICANT_ID);

        assertThat(detail.id()).isEqualTo(801L);
        assertThat(detail.items()).hasSize(1);
        assertThat(detail.items().get(0).itemName()).isEqualTo("键盘");
        assertThat(detail.items().get(0).amount()).isEqualTo(new BigDecimal("100.00"));
        verify(applicationMapper).selectScopedById(801L);
    }

    private static PurchaseApplyCommand simpleCommand(String title) {
        return new PurchaseApplyCommand(title, null, List.of(new PurchaseItemCommand(
                "办公椅", null, "把", BigDecimal.ONE, new BigDecimal("100.00"), null)));
    }

    private static WorkflowCommandResult commandResult(String processInstanceId, boolean ended) {
        return new WorkflowCommandResult(
                "START", processInstanceId, null, "purchaseFlow", null, null, null, null,
                Long.toString(APPLICANT_ID), null, null, ended ? "ENDED" : "RUNNING", null,
                List.of(), List.of(), ended, 0, false, Instant.parse("2026-12-24T02:00:00Z"));
    }

    private static void assertCode(ThrowingCall call, ResultCode expectedCode, String expectedMessage) {
        assertThatThrownBy(call::run)
                .isInstanceOf(BusinessException.class)
                .hasMessage(expectedMessage)
                .extracting(ex -> ((BusinessException) ex).getResultCode())
                .isEqualTo(expectedCode);
    }

    @FunctionalInterface
    private interface ThrowingCall {
        void run();
    }
}