package com.oa.business.procurement.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.oa.business.procurement.config.SealProperties;
import com.oa.business.procurement.seal.dto.SealApplicationDetail;
import com.oa.business.procurement.seal.dto.SealApplicationSummary;
import com.oa.business.procurement.seal.dto.SealApplyCommand;
import com.oa.business.procurement.seal.dto.SealSubmitResult;
import com.oa.business.procurement.seal.entity.SealApplication;
import com.oa.business.procurement.seal.mapper.SealApplicationMapper;
import com.oa.business.procurement.seal.service.SealApplicationService;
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
 * 用印申请服务单元测试（Task5.4）。
 */
class SealApplicationServiceTest {

    private static final long APPLICANT_ID = 32001L;
    private static final long DEPT_ID = 33001L;
    private static final long DEPT_LEADER_ID = 33003L;
    private static final long FINANCE_1 = 33004L;
    private static final long FINANCE_2 = 33006L;
    private static final long GM_ID = 33007L;
    private static final LocalDate USE_DATE = LocalDate.now().plusDays(1);

    private SealApplicationMapper applicationMapper;
    private ProcurementEmployeeDirectory employeeDirectory;
    private WorkflowService workflowService;
    private SealApplicationService service;

    @BeforeEach
    void setUp() {
        applicationMapper = mock(SealApplicationMapper.class);
        employeeDirectory = mock(ProcurementEmployeeDirectory.class);
        workflowService = mock(WorkflowService.class);
        service = new SealApplicationService(
                applicationMapper, employeeDirectory, workflowService,
                new SealProperties(null, null, null, null, null, null, null, null, null));

        when(applicationMapper.insert(any(SealApplication.class))).thenAnswer(invocation -> {
            SealApplication application = invocation.getArgument(0);
            application.setId(1001L);
            return 1;
        });
        when(employeeDirectory.findActiveEmployee(APPLICANT_ID))
                .thenReturn(Optional.of(new ProcurementEmployeeProfile(APPLICANT_ID, "李四", DEPT_ID, "市场部")));
        when(employeeDirectory.findActiveDepartmentLeader(DEPT_ID)).thenReturn(Optional.of(DEPT_LEADER_ID));
        when(employeeDirectory.findActiveUserIdsByRoleCode("FINANCE")).thenReturn(List.of(FINANCE_1, FINANCE_2));
        when(employeeDirectory.findFirstActiveUserByRoleCode("GM")).thenReturn(Optional.of(GM_ID));
    }

    @Test
    void submitLowAmountSealStartsCountersignFlowWithoutGm() {
        when(workflowService.startProcess(anyString(), anyString(), anyString(), anyString(), any(), eq("req-s-1")))
                .thenReturn(commandResult("pi-s-1", false));

        SealSubmitResult result = service.submit(new SealApplyCommand(
                " 合同签署用印 ",
                " contract ",
                " 年度技术服务合同.pdf ",
                2,
                USE_DATE,
                new BigDecimal("10000.5"),
                " 上海某科技公司 ",
                " 一式两份 "), APPLICANT_ID, "req-s-1");

        assertThat(result.idempotentReplay()).isFalse();
        SealApplicationDetail detail = result.application();
        assertThat(detail.id()).isEqualTo(1001L);
        assertThat(detail.applyNo()).matches("^SL-\\d{8}-[0-9A-F]{8}$");
        assertThat(detail.archiveNo()).isEqualTo("ARC-" + detail.applyNo());
        assertThat(detail.archiveNo()).matches("^ARC-SL-\\d{8}-[0-9A-F]{8}$");
        assertThat(detail.applicantId()).isEqualTo(APPLICANT_ID);
        assertThat(detail.applicantName()).isEqualTo("李四");
        assertThat(detail.deptId()).isEqualTo(DEPT_ID);
        assertThat(detail.deptName()).isEqualTo("市场部");
        assertThat(detail.title()).isEqualTo("合同签署用印");
        assertThat(detail.sealType()).isEqualTo("CONTRACT");
        assertThat(detail.documentName()).isEqualTo("年度技术服务合同.pdf");
        assertThat(detail.copies()).isEqualTo(2);
        assertThat(detail.useDate()).isEqualTo(USE_DATE);
        assertThat(detail.contractAmount()).isEqualTo(new BigDecimal("10000.50"));
        assertThat(detail.counterparty()).isEqualTo("上海某科技公司");
        assertThat(detail.remark()).isEqualTo("一式两份");
        assertThat(detail.status()).isEqualTo("RUNNING");
        assertThat(detail.processDefinitionKey()).isEqualTo("sealFlow");
        assertThat(detail.processInstanceId()).isEqualTo("pi-s-1");
        assertThat(detail.archivedAt()).isNull();

        ArgumentCaptor<SealApplication> appCaptor = ArgumentCaptor.forClass(SealApplication.class);
        verify(applicationMapper).insert(appCaptor.capture());
        SealApplication inserted = appCaptor.getValue();
        assertThat(inserted.getRequestId()).isEqualTo("req-s-1");
        assertThat(inserted.getCreatedBy()).isEqualTo(APPLICANT_ID);
        assertThat(inserted.getContractAmount()).isEqualTo(new BigDecimal("10000.50"));

        ArgumentCaptor<SealApplication> updateCaptor = ArgumentCaptor.forClass(SealApplication.class);
        verify(applicationMapper).updateById(updateCaptor.capture());
        assertThat(updateCaptor.getValue().getId()).isEqualTo(1001L);
        assertThat(updateCaptor.getValue().getProcessInstanceId()).isEqualTo("pi-s-1");

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> varsCaptor = ArgumentCaptor.forClass(Map.class);
        verify(workflowService).startProcess(
                eq("sealFlow"), eq(detail.applyNo()), eq("sealForm"), eq("seal"),
                varsCaptor.capture(), eq("req-s-1"));
        assertThat(varsCaptor.getValue())
                .containsEntry("amount", new BigDecimal("10000.50"))
                .containsEntry("highAmount", false)
                .containsEntry("title", "合同签署用印")
                .containsEntry("sealType", "CONTRACT")
                .containsEntry("documentName", "年度技术服务合同.pdf")
                .containsEntry("copies", 2)
                .containsEntry("deptApprover", Long.toString(DEPT_LEADER_ID))
                .containsEntry("financeApprovers", List.of(Long.toString(FINANCE_1), Long.toString(FINANCE_2)))
                .containsEntry("financeApproverCount", 2)
                .doesNotContainKey("gmApprover")
                .hasSize(9);
        verify(employeeDirectory, never()).findFirstActiveUserByRoleCode(anyString());
    }

    @Test
    void submitNullContractAmountDefaultsToZeroAndSkipsGm() {
        when(workflowService.startProcess(anyString(), anyString(), anyString(), anyString(), any(), eq("req-s-2")))
                .thenReturn(commandResult("pi-s-2", false));

        SealSubmitResult result = service.submit(new SealApplyCommand(
                "人事证明用印", "hr", "在职证明.docx", 1, USE_DATE, null, null, null),
                APPLICANT_ID, "req-s-2");

        assertThat(result.application().contractAmount()).isEqualTo(new BigDecimal("0.00"));
        assertThat(result.application().counterparty()).isNull();
        assertThat(result.application().remark()).isNull();
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> varsCaptor = ArgumentCaptor.forClass(Map.class);
        verify(workflowService).startProcess(eq("sealFlow"), anyString(), eq("sealForm"), eq("seal"),
                varsCaptor.capture(), eq("req-s-2"));
        assertThat(varsCaptor.getValue())
                .containsEntry("amount", new BigDecimal("0.00"))
                .containsEntry("highAmount", false)
                .containsEntry("sealType", "HR")
                .doesNotContainKey("gmApprover");
        verify(employeeDirectory, never()).findFirstActiveUserByRoleCode(anyString());
    }

    @Test
    void submitHighAmountSealAddsGmAndExactThresholdDoesNot() {
        when(workflowService.startProcess(anyString(), anyString(), anyString(), anyString(), any(), eq("req-s-3")))
                .thenReturn(commandResult("pi-s-3", false));
        service.submit(new SealApplyCommand(
                "大额合同用印", "CONTRACT", "采购框架协议.pdf", 3, USE_DATE,
                new BigDecimal("50000.01"), "供应商A", null), APPLICANT_ID, "req-s-3");

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> highCaptor = ArgumentCaptor.forClass(Map.class);
        verify(workflowService).startProcess(eq("sealFlow"), anyString(), eq("sealForm"), eq("seal"),
                highCaptor.capture(), eq("req-s-3"));
        assertThat(highCaptor.getValue())
                .containsEntry("amount", new BigDecimal("50000.01"))
                .containsEntry("highAmount", true)
                .containsEntry("gmApprover", Long.toString(GM_ID));
        verify(employeeDirectory).findFirstActiveUserByRoleCode("GM");

        when(workflowService.startProcess(anyString(), anyString(), anyString(), anyString(), any(), eq("req-s-4")))
                .thenReturn(commandResult("pi-s-4", false));
        SealSubmitResult edge = service.submit(new SealApplyCommand(
                "恰好五万用印", "CONTRACT", "边界合同.pdf", 1, USE_DATE,
                new BigDecimal("50000.00"), null, null), APPLICANT_ID, "req-s-4");
        assertThat(edge.application().contractAmount()).isEqualTo(new BigDecimal("50000.00"));
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> edgeCaptor = ArgumentCaptor.forClass(Map.class);
        verify(workflowService).startProcess(eq("sealFlow"), anyString(), eq("sealForm"), eq("seal"),
                edgeCaptor.capture(), eq("req-s-4"));
        assertThat(edgeCaptor.getValue()).containsEntry("highAmount", false).doesNotContainKey("gmApprover");
    }

    @Test
    void submitRejectsInsufficientFinanceApproversAndInvalidApprovers() {
        when(employeeDirectory.findActiveUserIdsByRoleCode("FINANCE")).thenReturn(List.of(FINANCE_1));
        assertCode(() -> service.submit(simpleCommand("会签不足"), APPLICANT_ID, "req-s-5"),
                ResultCode.BAD_REQUEST,
                "未找到足够的财务会签审批人（角色 FINANCE，至少需要 2 名有效用户且不含申请人）");

        when(employeeDirectory.findActiveUserIdsByRoleCode("FINANCE")).thenReturn(List.of(FINANCE_1, FINANCE_2));
        when(employeeDirectory.findActiveDepartmentLeader(DEPT_ID)).thenReturn(Optional.empty());
        assertCode(() -> service.submit(simpleCommand("无负责人"), APPLICANT_ID, "req-s-6"),
                ResultCode.BAD_REQUEST, "所属部门未配置有效负责人，无法发起用印流程");

        when(employeeDirectory.findActiveDepartmentLeader(DEPT_ID)).thenReturn(Optional.of(APPLICANT_ID));
        assertCode(() -> service.submit(simpleCommand("本人负责人"), APPLICANT_ID, "req-s-7"),
                ResultCode.BAD_REQUEST, "申请人不能同时作为部门审批人，请联系管理员配置部门负责人");

        when(employeeDirectory.findActiveDepartmentLeader(DEPT_ID)).thenReturn(Optional.of(DEPT_LEADER_ID));
        when(employeeDirectory.findFirstActiveUserByRoleCode("GM")).thenReturn(Optional.empty());
        SealApplyCommand high = new SealApplyCommand(
                "无总经理", "CONTRACT", "合同.pdf", 1, USE_DATE, new BigDecimal("60000.00"), null, null);
        assertCode(() -> service.submit(high, APPLICANT_ID, "req-s-8"),
                ResultCode.BAD_REQUEST, "未找到有效的总经理审批人（角色 GM），大额用印申请无法发起流程");

        when(employeeDirectory.findFirstActiveUserByRoleCode("GM")).thenReturn(Optional.of(APPLICANT_ID));
        assertCode(() -> service.submit(high, APPLICANT_ID, "req-s-9"),
                ResultCode.BAD_REQUEST, "申请人不能同时作为总经理审批人");
        verify(applicationMapper, never()).insert(any(SealApplication.class));
        verifyNoInteractions(workflowService);
    }

    @Test
    void submitReplaysExistingRequestWithoutSideEffects() {
        SealApplication existing = new SealApplication();
        existing.setId(1001L);
        existing.setApplyNo("SL-20261224-ABCDEF01");
        existing.setArchiveNo("ARC-SL-20261224-ABCDEF01");
        existing.setApplicantId(APPLICANT_ID);
        existing.setApplicantName("李四");
        existing.setDeptId(DEPT_ID);
        existing.setDeptName("市场部");
        existing.setTitle("已提交用印");
        existing.setSealType("OFFICIAL");
        existing.setDocumentName("证明.pdf");
        existing.setCopies(1);
        existing.setUseDate(USE_DATE);
        existing.setContractAmount(new BigDecimal("0.00"));
        existing.setStatus("RUNNING");
        existing.setProcessDefinitionKey("sealFlow");
        existing.setProcessInstanceId("pi-old");
        existing.setCreatedBy(APPLICANT_ID);
        existing.setCreatedAt(LocalDateTime.of(2026, 12, 24, 9, 0));
        existing.setUpdatedAt(LocalDateTime.of(2026, 12, 24, 9, 0));
        when(applicationMapper.selectByRequesterAndRequestId(APPLICANT_ID, "req-existing")).thenReturn(existing);

        SealSubmitResult result = service.submit(simpleCommand("不会落库"), APPLICANT_ID, "req-existing");

        assertThat(result.idempotentReplay()).isTrue();
        assertThat(result.application().id()).isEqualTo(1001L);
        assertThat(result.application().applyNo()).isEqualTo("SL-20261224-ABCDEF01");
        verify(applicationMapper, never()).insert(any(SealApplication.class));
        verifyNoInteractions(workflowService);
    }

    @Test
    void submitValidatesFieldsAndDatesBeforeWriting() {
        assertCode(() -> service.submit(null, APPLICANT_ID, "req-v-0"),
                ResultCode.BAD_REQUEST, "用印申请参数不能为空");
        assertCode(() -> service.submit(new SealApplyCommand(" ", "OFFICIAL", "a.pdf", 1, USE_DATE,
                null, null, null), APPLICANT_ID, "req-v-1"), ResultCode.BAD_REQUEST, "用印标题不能为空");
        assertCode(() -> service.submit(new SealApplyCommand("标题", " ", "a.pdf", 1, USE_DATE,
                null, null, null), APPLICANT_ID, "req-v-2"), ResultCode.BAD_REQUEST, "用印类型不能为空");
        assertCode(() -> service.submit(new SealApplyCommand("标题", "STAMP", "a.pdf", 1, USE_DATE,
                null, null, null), APPLICANT_ID, "req-v-3"), ResultCode.BAD_REQUEST,
                "用印类型只支持 OFFICIAL/CONTRACT/FINANCE/LEGAL/HR/OTHER");
        assertCode(() -> service.submit(new SealApplyCommand("标题", "OFFICIAL", " ", 1, USE_DATE,
                null, null, null), APPLICANT_ID, "req-v-4"), ResultCode.BAD_REQUEST, "用印文件名称不能为空");
        assertCode(() -> service.submit(new SealApplyCommand("标题", "OFFICIAL", "a.pdf", null, USE_DATE,
                null, null, null), APPLICANT_ID, "req-v-5"), ResultCode.BAD_REQUEST, "用印份数不能为空");
        assertCode(() -> service.submit(new SealApplyCommand("标题", "OFFICIAL", "a.pdf", 0, USE_DATE,
                null, null, null), APPLICANT_ID, "req-v-6"), ResultCode.BAD_REQUEST, "用印份数必须在 1~100 之间");
        assertCode(() -> service.submit(new SealApplyCommand("标题", "OFFICIAL", "a.pdf", 101, USE_DATE,
                null, null, null), APPLICANT_ID, "req-v-7"), ResultCode.BAD_REQUEST, "用印份数必须在 1~100 之间");
        assertCode(() -> service.submit(new SealApplyCommand("标题", "OFFICIAL", "a.pdf", 1, null,
                null, null, null), APPLICANT_ID, "req-v-8"), ResultCode.BAD_REQUEST, "用印日期不能为空");
        assertCode(() -> service.submit(new SealApplyCommand("标题", "OFFICIAL", "a.pdf", 1, LocalDate.of(1999, 12, 31),
                null, null, null), APPLICANT_ID, "req-v-9"), ResultCode.BAD_REQUEST,
                "用印日期年份必须在 2000~2100 之间");
        assertCode(() -> service.submit(new SealApplyCommand("标题", "OFFICIAL", "a.pdf", 1, LocalDate.now().minusDays(1),
                null, null, null), APPLICANT_ID, "req-v-10"), ResultCode.BAD_REQUEST, "用印日期不能早于今天");
        assertCode(() -> service.submit(new SealApplyCommand("标题", "CONTRACT", "a.pdf", 1, USE_DATE,
                new BigDecimal("100.005"), null, null), APPLICANT_ID, "req-v-11"),
                ResultCode.BAD_REQUEST, "合同金额最多保留两位小数");
        assertCode(() -> service.submit(new SealApplyCommand("标题", "CONTRACT", "a.pdf", 1, USE_DATE,
                new BigDecimal("-0.01"), null, null), APPLICANT_ID, "req-v-12"),
                ResultCode.BAD_REQUEST, "合同金额不能小于 0");
        assertCode(() -> service.submit(new SealApplyCommand("标题", "CONTRACT", "a.pdf", 1, USE_DATE,
                new BigDecimal("10000000.00"), null, null), APPLICANT_ID, "req-v-13"),
                ResultCode.BAD_REQUEST, "合同金额不能超过 9999999.99 元");
        assertCode(() -> service.submit(new SealApplyCommand("标题", "OFFICIAL", "a.pdf", 1, USE_DATE,
                null, "x".repeat(129), null), APPLICANT_ID, "req-v-14"),
                ResultCode.BAD_REQUEST, "合同相对方长度不能超过 128");
        assertCode(() -> service.submit(simpleCommand("非法键"), APPLICANT_ID, "bad key!"),
                ResultCode.BAD_REQUEST, "幂等键格式不合法：仅支持 1~64 位字母、数字、点、下划线、冒号或短横线");
        verify(applicationMapper, never()).insert(any(SealApplication.class));
        verifyNoInteractions(workflowService);
    }

    @Test
    void submitMapsDuplicateKeyProcessEndedAndAuthFailures() {
        assertCode(() -> service.submit(simpleCommand("未登录"), null, null),
                ResultCode.UNAUTHORIZED, "未登录或登录已过期");
        assertCode(() -> service.submit(simpleCommand("停用用户"), 32999L, null),
                ResultCode.UNAUTHORIZED, "当前用户不存在、已停用或所属部门不可用");

        when(applicationMapper.insert(any(SealApplication.class))).thenThrow(new DuplicateKeyException("dup"));
        assertCode(() -> service.submit(simpleCommand("并发"), APPLICANT_ID, "req-c-1"),
                ResultCode.CONFLICT, "用印申请正在提交或幂等键冲突，请稍后重试");
        verifyNoInteractions(workflowService);

        when(applicationMapper.insert(any(SealApplication.class))).thenAnswer(invocation -> {
            SealApplication application = invocation.getArgument(0);
            application.setId(1002L);
            return 1;
        });
        when(workflowService.startProcess(anyString(), anyString(), anyString(), anyString(), any(), eq("req-c-2")))
                .thenReturn(commandResult("pi-ended", true));
        assertCode(() -> service.submit(simpleCommand("流程立即结束"), APPLICANT_ID, "req-c-2"),
                ResultCode.CONFLICT, "用印流程未产生审批任务，请检查流程定义配置");
        verify(applicationMapper, never()).updateById(any(SealApplication.class));
    }

    @Test
    void pageValidatesParametersAndMapsSummaries() {
        SealApplication row = new SealApplication();
        row.setId(1001L);
        row.setApplyNo("SL-20261224-ABCDEF01");
        row.setArchiveNo("ARC-SL-20261224-ABCDEF01");
        row.setApplicantId(APPLICANT_ID);
        row.setApplicantName("李四");
        row.setDeptId(DEPT_ID);
        row.setDeptName("市场部");
        row.setTitle("合同用印");
        row.setSealType("CONTRACT");
        row.setDocumentName("合同.pdf");
        row.setCopies(2);
        row.setContractAmount(new BigDecimal("10000.00"));
        row.setStatus("RUNNING");
        row.setProcessInstanceId("pi-1");
        row.setCreatedAt(LocalDateTime.of(2026, 12, 24, 9, 0));
        row.setUpdatedAt(LocalDateTime.of(2026, 12, 24, 9, 5));
        Page<SealApplication> resultPage = new Page<>(1, 10);
        resultPage.setTotal(1);
        resultPage.setRecords(List.of(row));
        when(applicationMapper.selectScopedPage(any(Page.class), eq("RUNNING"), eq("CONTRACT"), eq("合同")))
                .thenReturn(resultPage);

        PageResult<SealApplicationSummary> page = service.page(1, 10, " running ", " contract ", " 合同 ");

        assertThat(page.total()).isEqualTo(1);
        assertThat(page.page()).isEqualTo(1);
        assertThat(page.size()).isEqualTo(10);
        SealApplicationSummary summary = page.records().get(0);
        assertThat(summary.applyNo()).isEqualTo("SL-20261224-ABCDEF01");
        assertThat(summary.archiveNo()).isEqualTo("ARC-SL-20261224-ABCDEF01");
        assertThat(summary.sealType()).isEqualTo("CONTRACT");
        assertThat(summary.copies()).isEqualTo(2);
        assertThat(summary.contractAmount()).isEqualTo(new BigDecimal("10000.00"));
        assertThat(summary.createdAt()).isEqualTo(LocalDateTime.of(2026, 12, 24, 9, 0)
                .atZone(ZoneId.systemDefault()).toInstant());

        assertCode(() -> service.page(0, 10, null, null, null), ResultCode.BAD_REQUEST,
                "分页参数不合法：page 需大于等于 1，size 需在 1~100 之间");
        assertCode(() -> service.page(1, 101, null, null, null), ResultCode.BAD_REQUEST,
                "分页参数不合法：page 需大于等于 1，size 需在 1~100 之间");
        assertCode(() -> service.page(1, 10, "DONE", null, null), ResultCode.BAD_REQUEST,
                "用印状态只支持 RUNNING/APPROVED/REJECTED/WITHDRAWN");
        assertCode(() -> service.page(1, 10, null, "STAMP", null), ResultCode.BAD_REQUEST,
                "用印类型只支持 OFFICIAL/CONTRACT/FINANCE/LEGAL/HR/OTHER");
        assertCode(() -> service.page(1, 10, null, null, "x".repeat(65)), ResultCode.BAD_REQUEST,
                "查询关键字长度不能超过 64");
    }

    @Test
    void detailAppliesScopeAndMapsFields() {
        assertCode(() -> service.getDetail(1L, null), ResultCode.UNAUTHORIZED, "未登录或登录已过期");
        assertCode(() -> service.getDetail(0L, APPLICANT_ID), ResultCode.BAD_REQUEST, "用印申请 ID 必须大于 0");
        when(applicationMapper.selectScopedById(99L)).thenReturn(null);
        assertCode(() -> service.getDetail(99L, APPLICANT_ID), ResultCode.NOT_FOUND, "用印申请不存在: 99");

        SealApplication row = new SealApplication();
        row.setId(1001L);
        row.setApplyNo("SL-20261224-ABCDEF01");
        row.setArchiveNo("ARC-SL-20261224-ABCDEF01");
        row.setApplicantId(APPLICANT_ID);
        row.setApplicantName("李四");
        row.setDeptId(DEPT_ID);
        row.setDeptName("市场部");
        row.setTitle("合同用印");
        row.setSealType("CONTRACT");
        row.setDocumentName("合同.pdf");
        row.setCopies(2);
        row.setUseDate(USE_DATE);
        row.setContractAmount(new BigDecimal("10000.00"));
        row.setStatus("RUNNING");
        row.setProcessDefinitionKey("sealFlow");
        row.setCreatedBy(APPLICANT_ID);
        row.setCreatedAt(LocalDateTime.of(2026, 12, 24, 9, 0));
        row.setUpdatedAt(LocalDateTime.of(2026, 12, 24, 9, 5));
        when(applicationMapper.selectScopedById(1001L)).thenReturn(row);

        SealApplicationDetail detail = service.getDetail(1001L, APPLICANT_ID);

        assertThat(detail.id()).isEqualTo(1001L);
        assertThat(detail.sealType()).isEqualTo("CONTRACT");
        assertThat(detail.useDate()).isEqualTo(USE_DATE);
        assertThat(detail.contractAmount()).isEqualTo(new BigDecimal("10000.00"));
        verify(applicationMapper).selectScopedById(1001L);
    }

    private static SealApplyCommand simpleCommand(String title) {
        return new SealApplyCommand(title, "OFFICIAL", "证明.pdf", 1, USE_DATE, null, null, null);
    }

    private static WorkflowCommandResult commandResult(String processInstanceId, boolean ended) {
        return new WorkflowCommandResult(
                "START", processInstanceId, null, "sealFlow", null, null, null, null,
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