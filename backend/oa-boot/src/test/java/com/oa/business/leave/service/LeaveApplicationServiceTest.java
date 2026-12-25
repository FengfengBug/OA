package com.oa.business.leave.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.oa.business.leave.config.LeaveProperties;
import com.oa.business.leave.dto.LeaveApplicationDetail;
import com.oa.business.leave.dto.LeaveApplicationSummary;
import com.oa.business.leave.dto.LeaveApplyCommand;
import com.oa.business.leave.dto.LeaveBalanceView;
import com.oa.business.leave.dto.LeaveCancelCommand;
import com.oa.business.leave.dto.LeaveSubmitResult;
import com.oa.business.leave.entity.LeaveApplication;
import com.oa.business.leave.entity.LeaveApplyDetail;
import com.oa.business.leave.entity.LeaveBalance;
import com.oa.business.leave.mapper.LeaveApplicationMapper;
import com.oa.business.leave.mapper.LeaveApplyDetailMapper;
import com.oa.business.leave.mapper.LeaveBalanceMapper;
import com.oa.business.leave.spi.LeaveEmployeeDirectory;
import com.oa.business.leave.spi.LeaveEmployeeProfile;
import com.oa.common.api.PageResult;
import com.oa.common.api.ResultCode;
import com.oa.common.exception.BusinessException;
import com.oa.workflow.dto.WorkflowCommandResult;
import com.oa.workflow.service.WorkflowService;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * 请假申请服务单元测试（Task5.2）。
 */
class LeaveApplicationServiceTest {

    private static final long APPLICANT_ID = 20001L;
    private static final long DEPT_ID = 11001L;
    private static final long DEPT_LEADER_ID = 11003L;
    private static final long GM_ID = 11005L;
    private static final LocalDate MON = LocalDate.of(2026, 12, 28);
    private static final LocalDate TUE = LocalDate.of(2026, 12, 29);
    private static final LocalDate WED = LocalDate.of(2026, 12, 30);

    private LeaveApplicationMapper applicationMapper;
    private LeaveApplyDetailMapper detailMapper;
    private LeaveBalanceMapper balanceMapper;
    private WorkflowService workflowService;
    private LeaveEmployeeDirectory employeeDirectory;
    private LeaveApplicationService service;

    @BeforeEach
    void setUp() {
        applicationMapper = mock(LeaveApplicationMapper.class);
        detailMapper = mock(LeaveApplyDetailMapper.class);
        balanceMapper = mock(LeaveBalanceMapper.class);
        workflowService = mock(WorkflowService.class);
        employeeDirectory = mock(LeaveEmployeeDirectory.class);
        service = new LeaveApplicationService(
                applicationMapper, detailMapper, balanceMapper, workflowService, employeeDirectory,
                new LeaveProperties(null, null, null, null, null, null, null));

        when(applicationMapper.insert(any(LeaveApplication.class))).thenAnswer(invocation -> {
            LeaveApplication application = invocation.getArgument(0);
            application.setId(501L);
            return 1;
        });
        when(detailMapper.insert(any(LeaveApplyDetail.class))).thenReturn(1);
        when(employeeDirectory.findActiveEmployee(APPLICANT_ID))
                .thenReturn(Optional.of(new LeaveEmployeeProfile(APPLICANT_ID, "张三", DEPT_ID, "研发部")));
        when(employeeDirectory.findActiveDepartmentLeader(DEPT_ID)).thenReturn(Optional.of(DEPT_LEADER_ID));
        when(balanceMapper.ensureBalance(anyLong(), anyInt(), any(BigDecimal.class), anyLong())).thenReturn(1);
        when(balanceMapper.freezeDays(anyLong(), anyInt(), any(BigDecimal.class), anyLong())).thenReturn(1);
    }

    @Test
    void submitAnnualLeaveInsertsDetailsFreezesBalanceAndStartsWorkflow() {
        when(workflowService.startProcess(anyString(), anyString(), anyString(), anyString(), any(), anyString()))
                .thenReturn(commandResult("pi-1", false));

        LeaveSubmitResult result = service.submit(
                new LeaveApplyCommand("annual", MON, WED, "AM", "PM", " 家中有事 ", " 13800000000 ", " 已交接 "),
                APPLICANT_ID, "req-1");

        assertThat(result.idempotentReplay()).isFalse();
        LeaveApplicationDetail detail = result.application();
        assertThat(detail.id()).isEqualTo(501L);
        assertThat(detail.applyNo()).matches("^LV-\\d{8}-[0-9A-F]{8}$");
        assertThat(detail.applicantId()).isEqualTo(APPLICANT_ID);
        assertThat(detail.applicantName()).isEqualTo("张三");
        assertThat(detail.deptId()).isEqualTo(DEPT_ID);
        assertThat(detail.deptName()).isEqualTo("研发部");
        assertThat(detail.leaveType()).isEqualTo("ANNUAL");
        assertThat(detail.startDate()).isEqualTo(MON);
        assertThat(detail.endDate()).isEqualTo(WED);
        assertThat(detail.totalDays()).isEqualByComparingTo("3.0");
        assertThat(detail.reason()).isEqualTo("家中有事");
        assertThat(detail.contactPhone()).isEqualTo("13800000000");
        assertThat(detail.handoverRemark()).isEqualTo("已交接");
        assertThat(detail.status()).isEqualTo("RUNNING");
        assertThat(detail.processDefinitionKey()).isEqualTo("leaveFlow");
        assertThat(detail.processInstanceId()).isEqualTo("pi-1");
        assertThat(detail.cancelledDays()).isEqualByComparingTo("0.0");
        assertThat(detail.details()).hasSize(3);
        assertThat(detail.details()).allSatisfy(item -> {
            assertThat(item.period()).isEqualTo("FULL");
            assertThat(item.days()).isEqualByComparingTo("1.0");
        });

        verify(balanceMapper).ensureBalance(APPLICANT_ID, 2026, new BigDecimal("5.0"), APPLICANT_ID);
        verify(balanceMapper).freezeDays(APPLICANT_ID, 2026, new BigDecimal("3.0"), APPLICANT_ID);
        verify(detailMapper, org.mockito.Mockito.times(3)).insert(any(LeaveApplyDetail.class));

        ArgumentCaptor<LeaveApplication> updatedCaptor = ArgumentCaptor.forClass(LeaveApplication.class);
        verify(applicationMapper).updateById(updatedCaptor.capture());
        assertThat(updatedCaptor.getValue().getId()).isEqualTo(501L);
        assertThat(updatedCaptor.getValue().getProcessInstanceId()).isEqualTo("pi-1");

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> variablesCaptor = ArgumentCaptor.forClass(Map.class);
        verify(workflowService).startProcess(
                eq("leaveFlow"), eq(detail.applyNo()), eq("leaveForm"), eq("leave"),
                variablesCaptor.capture(), eq("req-1"));
        Map<String, Object> variables = variablesCaptor.getValue();
        assertThat(variables)
                .containsEntry("leaveType", "ANNUAL")
                .containsEntry("days", new BigDecimal("3.0"))
                .containsEntry("startDate", "2026-12-28")
                .containsEntry("endDate", "2026-12-30")
                .containsEntry("startPeriod", "AM")
                .containsEntry("endPeriod", "PM")
                .containsEntry("deptApprover", Long.toString(DEPT_LEADER_ID))
                .doesNotContainKey("gmApprover");
    }

    @Test
    void submitLongNonAnnualLeaveResolvesGmApproverAndSkipsBalance() {
        when(employeeDirectory.findActiveUserByRoleCode("GM")).thenReturn(Optional.of(GM_ID));
        when(workflowService.startProcess(anyString(), anyString(), anyString(), anyString(), any(), any()))
                .thenReturn(commandResult("pi-long", false));

        // 2026-12-21 周一 ~ 2026-12-25 周五：5 个工作日
        LeaveSubmitResult result = service.submit(
                new LeaveApplyCommand("PERSONAL", LocalDate.of(2026, 12, 21), LocalDate.of(2026, 12, 25),
                        null, null, "个人事务", null, null),
                APPLICANT_ID, null);

        assertThat(result.application().totalDays()).isEqualByComparingTo("5.0");
        assertThat(result.application().startPeriod()).isEqualTo("AM");
        assertThat(result.application().endPeriod()).isEqualTo("PM");
        verifyNoInteractions(balanceMapper);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> variablesCaptor = ArgumentCaptor.forClass(Map.class);
        verify(workflowService).startProcess(eq("leaveFlow"), anyString(), eq("leaveForm"), eq("leave"),
                variablesCaptor.capture(), eq(null));
        assertThat(variablesCaptor.getValue())
                .containsEntry("leaveType", "PERSONAL")
                .containsEntry("gmApprover", Long.toString(GM_ID));
    }

    @Test
    void submitLongLeaveWithoutGmApproverOrSelfApprovalIsRejected() {
        when(employeeDirectory.findActiveUserByRoleCode("GM")).thenReturn(Optional.empty());
        assertBadRequest(() -> service.submit(
                new LeaveApplyCommand("PERSONAL", LocalDate.of(2026, 12, 21), LocalDate.of(2026, 12, 25),
                        "AM", "PM", "个人事务", null, null),
                APPLICANT_ID, null), "未找到有效的总经理审批人（角色 GM）");
        verify(applicationMapper, never()).insert(any(LeaveApplication.class));
        verifyNoInteractions(workflowService);

        when(employeeDirectory.findActiveDepartmentLeader(DEPT_ID)).thenReturn(Optional.of(APPLICANT_ID));
        assertBadRequest(() -> service.submit(
                new LeaveApplyCommand("SICK", MON, MON, "AM", "PM", "看病", null, null),
                APPLICANT_ID, null), "申请人不能同时作为部门审批人");

        when(employeeDirectory.findActiveDepartmentLeader(DEPT_ID)).thenReturn(Optional.of(DEPT_LEADER_ID));
        when(employeeDirectory.findActiveUserByRoleCode("GM")).thenReturn(Optional.of(APPLICANT_ID));
        assertBadRequest(() -> service.submit(
                new LeaveApplyCommand("PERSONAL", LocalDate.of(2026, 12, 21), LocalDate.of(2026, 12, 25),
                        "AM", "PM", "个人事务", null, null),
                APPLICANT_ID, null), "申请人不能同时作为总经理审批人");
    }

    @Test
    void submitReplayReturnsExistingApplicationWithoutSideEffects() {
        LeaveApplication existing = existingApplication(701L, "APPROVED", "ANNUAL", new BigDecimal("2.0"));
        when(applicationMapper.selectByRequesterAndRequestId(APPLICANT_ID, "req-replay")).thenReturn(existing);
        when(detailMapper.selectByApplyId(701L)).thenReturn(List.of(detailRow(701L, MON, "FULL", "1.0")));

        LeaveSubmitResult result = service.submit(
                new LeaveApplyCommand("ANNUAL", MON, MON, "AM", "PM", "重复提交", null, null),
                APPLICANT_ID, " req-replay ");

        assertThat(result.idempotentReplay()).isTrue();
        assertThat(result.application().id()).isEqualTo(701L);
        assertThat(result.application().details()).hasSize(1);
        verify(applicationMapper, never()).insert(any(LeaveApplication.class));
        verifyNoInteractions(balanceMapper, workflowService, employeeDirectory);
    }

    @Test
    void submitInsufficientAnnualBalanceIsRejectedWithoutStartingWorkflow() {
        when(balanceMapper.freezeDays(APPLICANT_ID, 2026, new BigDecimal("3.0"), APPLICANT_ID)).thenReturn(0);
        LeaveBalance balance = new LeaveBalance();
        balance.setTotalDays(new BigDecimal("5.0"));
        balance.setUsedDays(new BigDecimal("3.0"));
        balance.setFrozenDays(new BigDecimal("1.0"));
        when(balanceMapper.selectByUserAndYearForUpdate(APPLICANT_ID, 2026)).thenReturn(balance);

        assertBadRequest(() -> service.submit(
                new LeaveApplyCommand("ANNUAL", MON, WED, "AM", "PM", "休息", null, null),
                APPLICANT_ID, null), "年假余额不足：当前可用 1.0 天，本次申请 3.0 天");
        verifyNoInteractions(workflowService);
        verify(applicationMapper, never()).updateById(any(LeaveApplication.class));
    }

    @Test
    void submitValidatesRequestAndWorkflowFailurePropagates() {
        assertBadRequest(() -> service.submit(
                new LeaveApplyCommand("UNKNOWN", MON, MON, "AM", "PM", "事由", null, null),
                APPLICANT_ID, null), "请假类型只支持 ANNUAL/COMPENSATORY/SICK/PERSONAL/MARRIAGE/MATERNITY/BEREAVEMENT");
        assertBadRequest(() -> service.submit(
                new LeaveApplyCommand("SICK", MON, MON, "AM", "PM", "事由", null, null),
                APPLICANT_ID, "bad key"), "幂等键格式不合法");
        assertBadRequest(() -> service.submit(
                new LeaveApplyCommand("SICK", MON, MON, "AM", "PM", "   ", null, null),
                APPLICANT_ID, null), "请假事由不能为空");

        when(workflowService.startProcess(anyString(), anyString(), anyString(), anyString(), any(), any()))
                .thenThrow(new BusinessException(ResultCode.NOT_FOUND, "流程定义不存在"));
        assertThatThrownBy(() -> service.submit(
                new LeaveApplyCommand("SICK", MON, MON, "AM", "PM", "看病", null, null),
                APPLICANT_ID, null))
                .isInstanceOf(BusinessException.class)
                .hasMessage("流程定义不存在");
        verify(applicationMapper, never()).updateById(any(LeaveApplication.class));
    }

    @Test
    void submitRejectsEndedProcessWithoutTasks() {
        when(workflowService.startProcess(anyString(), anyString(), anyString(), anyString(), any(), any()))
                .thenReturn(commandResult("pi-ended", true));
        assertThatThrownBy(() -> service.submit(
                new LeaveApplyCommand("SICK", MON, MON, "AM", "PM", "看病", null, null),
                APPLICANT_ID, null))
                .isInstanceOf(BusinessException.class)
                .hasMessage("请假流程未产生审批任务，请检查流程定义配置");
        verify(applicationMapper, never()).updateById(any(LeaveApplication.class));
    }

    @Test
    void pageNormalizesFiltersAndMapsSummary() {
        Page<LeaveApplication> page = new Page<>(2, 10);
        page.setTotal(11);
        page.setRecords(List.of(existingApplication(801L, "RUNNING", "ANNUAL", new BigDecimal("1.0"))));
        when(applicationMapper.selectScopedPage(any(Page.class), eq("APPROVED"), eq("ANNUAL"), eq("LV-2026")))
                .thenReturn(page);

        PageResult<LeaveApplicationSummary> result = service.page(2, 10, " approved ", " annual ", " LV-2026 ");

        assertThat(result.total()).isEqualTo(11);
        assertThat(result.page()).isEqualTo(2);
        assertThat(result.size()).isEqualTo(10);
        assertThat(result.records()).hasSize(1);
        LeaveApplicationSummary summary = result.records().get(0);
        assertThat(summary.id()).isEqualTo(801L);
        assertThat(summary.applyNo()).isEqualTo("LV-20261224-ABCDEF12");
        assertThat(summary.totalDays()).isEqualByComparingTo("1.0");
        assertThat(summary.cancelledDays()).isEqualByComparingTo("0.0");

        assertBadRequest(() -> service.page(1, 20, "DELETED", null, null),
                "请假状态只支持 RUNNING/APPROVED/REJECTED/WITHDRAWN/CLOSED");
        assertBadRequest(() -> service.page(1, 20, null, "TRAVEL", null),
                "请假类型只支持 ANNUAL");
        assertBadRequest(() -> service.page(0, 20, null, null, null), "分页参数不合法");
    }

    @Test
    void detailUsesScopedQueryAndReturnsNotFound() {
        when(applicationMapper.selectScopedById(999L)).thenReturn(null);
        assertThatThrownBy(() -> service.getDetail(999L, APPLICANT_ID))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getResultCode()).isEqualTo(ResultCode.NOT_FOUND))
                .hasMessage("请假申请不存在: 999");

        LeaveApplication application = existingApplication(702L, "RUNNING", "SICK", new BigDecimal("1.0"));
        when(applicationMapper.selectScopedById(702L)).thenReturn(application);
        when(detailMapper.selectByApplyId(702L)).thenReturn(List.of(detailRow(702L, MON, "FULL", "1.0")));
        LeaveApplicationDetail detail = service.getDetail(702L, APPLICANT_ID);
        assertThat(detail.id()).isEqualTo(702L);
        assertThat(detail.details()).hasSize(1);
        assertThat(detail.processInstanceId()).isEqualTo("pi-702");
    }

    @Test
    void cancelApprovedAnnualLeaveRestoresBalanceAndClosesApplication() {
        LeaveApplication application = existingApplication(703L, "APPROVED", "ANNUAL", new BigDecimal("3.0"));
        when(applicationMapper.selectScopedById(703L)).thenReturn(application);
        when(detailMapper.selectByApplyId(703L)).thenReturn(List.of(
                detailRow(703L, MON, "FULL", "1.0"),
                detailRow(703L, TUE, "FULL", "1.0"),
                detailRow(703L, WED, "FULL", "1.0")));
        when(applicationMapper.closeApproved(eq(703L), eq(APPLICANT_ID), eq(TUE), eq("AM"),
                eq(new BigDecimal("1.5")), eq("提前返岗"), any(LocalDateTime.class))).thenReturn(1);
        when(balanceMapper.restoreUsedDays(APPLICANT_ID, 2026, new BigDecimal("1.5"), APPLICANT_ID)).thenReturn(1);

        LeaveApplicationDetail detail = service.cancel(703L,
                new LeaveCancelCommand(TUE, "am", " 提前返岗 "), APPLICANT_ID);

        assertThat(detail.status()).isEqualTo("CLOSED");
        assertThat(detail.actualEndDate()).isEqualTo(TUE);
        assertThat(detail.actualEndPeriod()).isEqualTo("AM");
        assertThat(detail.cancelledDays()).isEqualByComparingTo("1.5");
        assertThat(detail.cancelReason()).isEqualTo("提前返岗");
        assertThat(detail.cancelledBy()).isEqualTo(APPLICANT_ID);
        assertThat(detail.cancelledAt()).isNotNull();
        verify(balanceMapper).restoreUsedDays(APPLICANT_ID, 2026, new BigDecimal("1.5"), APPLICANT_ID);
    }

    @Test
    void cancelNonAnnualLeaveDoesNotTouchBalance() {
        LeaveApplication application = existingApplication(704L, "APPROVED", "SICK", new BigDecimal("2.0"));
        when(applicationMapper.selectScopedById(704L)).thenReturn(application);
        when(detailMapper.selectByApplyId(704L)).thenReturn(List.of(
                detailRow(704L, MON, "FULL", "1.0"),
                detailRow(704L, TUE, "FULL", "1.0")));
        when(applicationMapper.closeApproved(eq(704L), eq(APPLICANT_ID), eq(MON), eq("AM"),
                eq(new BigDecimal("1.5")), eq(null), any(LocalDateTime.class))).thenReturn(1);

        LeaveApplicationDetail detail = service.cancel(704L,
                new LeaveCancelCommand(MON, "AM", null), APPLICANT_ID);

        assertThat(detail.status()).isEqualTo("CLOSED");
        assertThat(detail.cancelledDays()).isEqualByComparingTo("1.5");
        verifyNoInteractions(balanceMapper);
    }

    @Test
    void cancelGuardsOwnershipStateAndCancelableBoundary() {
        when(applicationMapper.selectScopedById(1L)).thenReturn(null);
        assertThatThrownBy(() -> service.cancel(1L, new LeaveCancelCommand(WED, "PM", null), APPLICANT_ID))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getResultCode()).isEqualTo(ResultCode.NOT_FOUND));

        when(applicationMapper.selectScopedById(2L)).thenReturn(existingApplication(2L, "APPROVED", "SICK",
                new BigDecimal("1.0")));
        assertForbidden(() -> service.cancel(2L, new LeaveCancelCommand(MON, "PM", null), 99999L),
                "仅申请人本人可办理销假");

        when(applicationMapper.selectScopedById(3L)).thenReturn(existingApplication(3L, "RUNNING", "SICK",
                new BigDecimal("1.0")));
        assertConflict(() -> service.cancel(3L, new LeaveCancelCommand(MON, "PM", null), APPLICANT_ID),
                "请假申请尚未审批通过，不能办理销假");

        when(applicationMapper.selectScopedById(4L)).thenReturn(existingApplication(4L, "CLOSED", "SICK",
                new BigDecimal("1.0")));
        assertConflict(() -> service.cancel(4L, new LeaveCancelCommand(MON, "PM", null), APPLICANT_ID),
                "请假申请已销假，不能重复办理");

        when(applicationMapper.selectScopedById(5L)).thenReturn(existingApplication(5L, "REJECTED", "SICK",
                new BigDecimal("1.0")));
        assertConflict(() -> service.cancel(5L, new LeaveCancelCommand(MON, "PM", null), APPLICANT_ID),
                "当前状态的请假申请不能办理销假");
    }

    @Test
    void cancelRejectsInvalidBoundaryAndBalanceAnomaly() {
        LeaveApplication application = existingApplication(705L, "APPROVED", "ANNUAL", new BigDecimal("1.0"));
        when(applicationMapper.selectScopedById(705L)).thenReturn(application);
        when(detailMapper.selectByApplyId(705L)).thenReturn(List.of(detailRow(705L, MON, "FULL", "1.0")));

        assertBadRequest(() -> service.cancel(705L, new LeaveCancelCommand(MON, "PM", null), APPLICANT_ID),
                "实际结束时间需早于原请假结束时间，无可销假天数");
        assertBadRequest(() -> service.cancel(705L, new LeaveCancelCommand(LocalDate.of(2027, 1, 4), "AM", null),
                APPLICANT_ID), "实际结束日期必须在请假开始日期与结束日期之间");
        verify(applicationMapper, never()).closeApproved(anyLong(), anyLong(), any(), anyString(),
                any(), any(), any());

        // 并发状态变更：closeApproved 原子更新返回 0
        when(applicationMapper.closeApproved(eq(705L), eq(APPLICANT_ID), eq(MON), eq("AM"),
                eq(new BigDecimal("0.5")), eq(null), any(LocalDateTime.class))).thenReturn(0);
        assertConflict(() -> service.cancel(705L, new LeaveCancelCommand(MON, "AM", null), APPLICANT_ID),
                "请假申请状态已变更，请刷新后重试");

        LeaveApplication twoDays = existingApplication(706L, "APPROVED", "ANNUAL", new BigDecimal("2.0"));
        when(applicationMapper.selectScopedById(706L)).thenReturn(twoDays);
        when(detailMapper.selectByApplyId(706L)).thenReturn(List.of(
                detailRow(706L, MON, "FULL", "1.0"),
                detailRow(706L, TUE, "FULL", "1.0")));
        when(applicationMapper.closeApproved(eq(706L), eq(APPLICANT_ID), eq(MON), eq("AM"),
                eq(new BigDecimal("1.5")), eq(null), any(LocalDateTime.class))).thenReturn(1);
        when(balanceMapper.restoreUsedDays(APPLICANT_ID, 2026, new BigDecimal("1.5"), APPLICANT_ID)).thenReturn(0);
        assertConflict(() -> service.cancel(706L, new LeaveCancelCommand(MON, "AM", null), APPLICANT_ID),
                "年假余额状态异常，无法恢复销假天数");
    }

    @Test
    void balanceReturnsDefaultWhenMissingAndComputesAvailableWhenInitialized() {
        LeaveBalanceView defaultView = service.getMyBalance(APPLICANT_ID, 2026);
        assertThat(defaultView.initialized()).isFalse();
        assertThat(defaultView.totalDays()).isEqualByComparingTo("5.0");
        assertThat(defaultView.usedDays()).isEqualByComparingTo("0.0");
        assertThat(defaultView.frozenDays()).isEqualByComparingTo("0.0");
        assertThat(defaultView.availableDays()).isEqualByComparingTo("5.0");

        LeaveBalance balance = new LeaveBalance();
        balance.setTotalDays(new BigDecimal("5.0"));
        balance.setUsedDays(new BigDecimal("1.5"));
        balance.setFrozenDays(new BigDecimal("1.0"));
        when(balanceMapper.selectByUserAndYear(APPLICANT_ID, 2026)).thenReturn(balance);
        LeaveBalanceView view = service.getMyBalance(APPLICANT_ID, 2026);
        assertThat(view.initialized()).isTrue();
        assertThat(view.availableDays()).isEqualByComparingTo("2.5");

        assertBadRequest(() -> service.getMyBalance(APPLICANT_ID, 1999), "余额年度必须在 2000~2100 之间");
    }

    private static LeaveApplication existingApplication(long id, String status, String leaveType, BigDecimal days) {
        LeaveApplication application = new LeaveApplication();
        application.setId(id);
        application.setApplyNo("LV-20261224-ABCDEF12");
        application.setApplicantId(APPLICANT_ID);
        application.setApplicantName("张三");
        application.setDeptId(DEPT_ID);
        application.setDeptName("研发部");
        application.setLeaveType(leaveType);
        application.setStartDate(MON);
        application.setEndDate(WED);
        application.setStartPeriod("AM");
        application.setEndPeriod("PM");
        application.setTotalDays(days);
        application.setReason("原有申请");
        application.setStatus(status);
        application.setProcessDefinitionKey("leaveFlow");
        application.setProcessInstanceId("pi-" + id);
        application.setCancelledDays(new BigDecimal("0.0"));
        application.setDeleted(0);
        application.setCreatedBy(APPLICANT_ID);
        application.setUpdatedBy(APPLICANT_ID);
        application.setCreatedAt(LocalDateTime.of(2026, 12, 24, 10, 0));
        application.setUpdatedAt(LocalDateTime.of(2026, 12, 24, 10, 0));
        return application;
    }

    private static LeaveApplyDetail detailRow(long applyId, LocalDate date, String period, String days) {
        LeaveApplyDetail detail = new LeaveApplyDetail();
        detail.setApplyId(applyId);
        detail.setLeaveDate(date);
        detail.setPeriod(period);
        detail.setDays(new BigDecimal(days));
        return detail;
    }

    private static WorkflowCommandResult commandResult(String processInstanceId, boolean processEnded) {
        return new WorkflowCommandResult(
                "START", processInstanceId, "def-1", "leaveFlow", "LV-20261224-ABCDEF12",
                null, null, null, Long.toString(APPLICANT_ID), null, null, "RUNNING",
                null, List.of("task-1"), List.of(), processEnded, 0, false, Instant.now());
    }

    private static void assertBadRequest(Runnable action, String expectedMessage) {
        assertThatThrownBy(action::run)
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getResultCode()).isEqualTo(ResultCode.BAD_REQUEST))
                .hasMessageContaining(expectedMessage);
    }

    private static void assertForbidden(Runnable action, String expectedMessage) {
        assertThatThrownBy(action::run)
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getResultCode()).isEqualTo(ResultCode.FORBIDDEN))
                .hasMessageContaining(expectedMessage);
    }

    private static void assertConflict(Runnable action, String expectedMessage) {
        assertThatThrownBy(action::run)
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getResultCode()).isEqualTo(ResultCode.CONFLICT))
                .hasMessageContaining(expectedMessage);
    }
}