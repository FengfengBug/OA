package com.oa.business.expense.service;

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
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.oa.business.expense.config.ExpenseProperties;
import com.oa.business.expense.dto.ExpenseApplicationDetail;
import com.oa.business.expense.dto.ExpenseApplicationSummary;
import com.oa.business.expense.dto.ExpenseApplyCommand;
import com.oa.business.expense.dto.ExpenseItemCommand;
import com.oa.business.expense.dto.ExpenseSubmitResult;
import com.oa.business.expense.entity.ExpenseApplication;
import com.oa.business.expense.entity.ExpenseInvoice;
import com.oa.business.expense.entity.ExpenseItem;
import com.oa.business.expense.mapper.ExpenseApplicationMapper;
import com.oa.business.expense.mapper.ExpenseInvoiceMapper;
import com.oa.business.expense.mapper.ExpenseItemMapper;
import com.oa.business.expense.spi.ExpenseEmployeeDirectory;
import com.oa.business.expense.spi.ExpenseEmployeeProfile;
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
 * 报销申请服务单元测试（Task5.3）。
 */
class ExpenseApplicationServiceTest {

    private static final long APPLICANT_ID = 20001L;
    private static final long DEPT_ID = 21001L;
    private static final long DEPT_LEADER_ID = 21003L;
    private static final long FINANCE_ID = 21004L;
    private static final LocalDate DAY_1 = LocalDate.of(2026, 12, 20);
    private static final LocalDate DAY_2 = LocalDate.of(2026, 12, 21);

    private ExpenseApplicationMapper applicationMapper;
    private ExpenseItemMapper itemMapper;
    private ExpenseInvoiceMapper invoiceMapper;
    private WorkflowService workflowService;
    private ExpenseEmployeeDirectory employeeDirectory;
    private ExpenseApplicationService service;

    @BeforeEach
    void setUp() {
        applicationMapper = mock(ExpenseApplicationMapper.class);
        itemMapper = mock(ExpenseItemMapper.class);
        invoiceMapper = mock(ExpenseInvoiceMapper.class);
        workflowService = mock(WorkflowService.class);
        employeeDirectory = mock(ExpenseEmployeeDirectory.class);
        service = new ExpenseApplicationService(
                applicationMapper, itemMapper, invoiceMapper, workflowService, employeeDirectory,
                new ExpenseProperties(null, null, null, null, null, null, null, null, null));

        when(applicationMapper.insert(any(ExpenseApplication.class))).thenAnswer(invocation -> {
            ExpenseApplication application = invocation.getArgument(0);
            application.setId(501L);
            return 1;
        });
        AtomicLong itemId = new AtomicLong(601L);
        when(itemMapper.insert(any(ExpenseItem.class))).thenAnswer(invocation -> {
            ExpenseItem item = invocation.getArgument(0);
            item.setId(itemId.getAndIncrement());
            return 1;
        });
        when(employeeDirectory.findActiveEmployee(APPLICANT_ID))
                .thenReturn(Optional.of(new ExpenseEmployeeProfile(APPLICANT_ID, "张三", DEPT_ID, "研发部")));
        when(employeeDirectory.findActiveDepartmentLeader(DEPT_ID)).thenReturn(Optional.of(DEPT_LEADER_ID));
        when(invoiceMapper.selectByApplyId(anyLong())).thenReturn(List.of());
    }

    @Test
    void submitSmallExpenseAggregatesItemsBindsInvoicesAndStartsDeptOnlyFlow() {
        when(invoiceMapper.selectById(701L)).thenReturn(unboundInvoice(701L, APPLICANT_ID));
        when(invoiceMapper.selectById(702L)).thenReturn(unboundInvoice(702L, APPLICANT_ID));
        when(invoiceMapper.attachToApply(501L, APPLICANT_ID, List.of(701L, 702L))).thenReturn(2);
        when(invoiceMapper.selectByApplyId(501L)).thenReturn(List.of(
                boundInvoice(701L, 501L, APPLICANT_ID, "差旅发票.pdf"),
                boundInvoice(702L, 501L, APPLICANT_ID, "酒店发票.png")));
        when(workflowService.startProcess(anyString(), anyString(), anyString(), anyString(), any(), eq("req-1")))
                .thenReturn(commandResult("pi-1", false));

        ExpenseSubmitResult result = service.submit(
                new ExpenseApplyCommand(
                        " 上海客户拜访差旅报销 ",
                        " 已附电子发票 ",
                        List.of(
                                new ExpenseItemCommand(DAY_1, " travel ", " 武汉至上海高铁往返 ", new BigDecimal("1200.5"), " 含往返 "),
                                new ExpenseItemCommand(DAY_2, "HOTEL", "两晚住宿", new BigDecimal("800"), null)),
                        List.of(701L, 702L)),
                APPLICANT_ID, "req-1");

        assertThat(result.idempotentReplay()).isFalse();
        ExpenseApplicationDetail detail = result.application();
        assertThat(detail.id()).isEqualTo(501L);
        assertThat(detail.applyNo()).matches("^EX-\\d{8}-[0-9A-F]{8}$");
        assertThat(detail.applicantId()).isEqualTo(APPLICANT_ID);
        assertThat(detail.applicantName()).isEqualTo("张三");
        assertThat(detail.deptId()).isEqualTo(DEPT_ID);
        assertThat(detail.deptName()).isEqualTo("研发部");
        assertThat(detail.title()).isEqualTo("上海客户拜访差旅报销");
        assertThat(detail.remark()).isEqualTo("已附电子发票");
        assertThat(detail.totalAmount()).isEqualTo(new BigDecimal("2000.50"));
        assertThat(detail.status()).isEqualTo("RUNNING");
        assertThat(detail.paymentStatus()).isEqualTo("UNPAID");
        assertThat(detail.processDefinitionKey()).isEqualTo("expenseFlow");
        assertThat(detail.processInstanceId()).isEqualTo("pi-1");
        assertThat(detail.paidAt()).isNull();
        assertThat(detail.paidBy()).isNull();
        assertThat(detail.items()).hasSize(2);
        assertThat(detail.items().get(0).category()).isEqualTo("TRAVEL");
        assertThat(detail.items().get(0).description()).isEqualTo("武汉至上海高铁往返");
        assertThat(detail.items().get(0).amount()).isEqualTo(new BigDecimal("1200.50"));
        assertThat(detail.items().get(0).remark()).isEqualTo("含往返");
        assertThat(detail.items().get(1).category()).isEqualTo("HOTEL");
        assertThat(detail.items().get(1).amount()).isEqualTo(new BigDecimal("800.00"));
        assertThat(detail.invoices()).hasSize(2);
        assertThat(detail.invoices().get(0).applyId()).isEqualTo(501L);

        ArgumentCaptor<ExpenseApplication> appCaptor = ArgumentCaptor.forClass(ExpenseApplication.class);
        verify(applicationMapper).insert(appCaptor.capture());
        ExpenseApplication inserted = appCaptor.getValue();
        assertThat(inserted.getRequestId()).isEqualTo("req-1");
        assertThat(inserted.getTotalAmount()).isEqualTo(new BigDecimal("2000.50"));
        assertThat(inserted.getCreatedBy()).isEqualTo(APPLICANT_ID);

        ArgumentCaptor<ExpenseItem> itemCaptor = ArgumentCaptor.forClass(ExpenseItem.class);
        verify(itemMapper, times(2)).insert(itemCaptor.capture());
        assertThat(itemCaptor.getAllValues())
                .extracting(ExpenseItem::getSortOrder, ExpenseItem::getApplyId)
                .containsExactly(org.assertj.core.groups.Tuple.tuple(0, 501L), org.assertj.core.groups.Tuple.tuple(1, 501L));

        verify(invoiceMapper).attachToApply(501L, APPLICANT_ID, List.of(701L, 702L));
        ArgumentCaptor<ExpenseApplication> updateCaptor = ArgumentCaptor.forClass(ExpenseApplication.class);
        verify(applicationMapper).updateById(updateCaptor.capture());
        assertThat(updateCaptor.getValue().getId()).isEqualTo(501L);
        assertThat(updateCaptor.getValue().getProcessInstanceId()).isEqualTo("pi-1");

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> varsCaptor = ArgumentCaptor.forClass(Map.class);
        verify(workflowService).startProcess(
                eq("expenseFlow"), eq(detail.applyNo()), eq("expenseForm"), eq("expense"),
                varsCaptor.capture(), eq("req-1"));
        assertThat(varsCaptor.getValue())
                .containsEntry("amount", new BigDecimal("2000.50"))
                .containsEntry("needFinance", false)
                .containsEntry("title", "上海客户拜访差旅报销")
                .containsEntry("itemCount", 2)
                .containsEntry("deptApprover", Long.toString(DEPT_LEADER_ID))
                .doesNotContainKey("financeApprover")
                .hasSize(5);
        verify(employeeDirectory, never()).findActiveUserByRoleCode(anyString());
    }

    @Test
    void submitAboveThresholdResolvesFinanceApproverAndSetsNeedFinance() {
        when(employeeDirectory.findActiveUserByRoleCode("FINANCE")).thenReturn(Optional.of(FINANCE_ID));
        when(workflowService.startProcess(anyString(), anyString(), anyString(), anyString(), any(), eq("req-large")))
                .thenReturn(commandResult("pi-large", false));

        ExpenseSubmitResult result = service.submit(
                new ExpenseApplyCommand("大额差旅", null, List.of(
                        new ExpenseItemCommand(DAY_1, "TRAVEL", "机票", new BigDecimal("3000.00"), null),
                        new ExpenseItemCommand(DAY_2, "HOTEL", "住宿", new BigDecimal("2000.01"), null)),
                        null),
                APPLICANT_ID, "req-large");

        assertThat(result.application().totalAmount()).isEqualTo(new BigDecimal("5000.01"));
        assertThat(result.application().invoices()).isEmpty();
        verify(invoiceMapper, never()).attachToApply(anyLong(), anyLong(), any());
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> varsCaptor = ArgumentCaptor.forClass(Map.class);
        verify(workflowService).startProcess(eq("expenseFlow"), anyString(), eq("expenseForm"), eq("expense"),
                varsCaptor.capture(), eq("req-large"));
        assertThat(varsCaptor.getValue())
                .containsEntry("amount", new BigDecimal("5000.01"))
                .containsEntry("needFinance", true)
                .containsEntry("financeApprover", Long.toString(FINANCE_ID))
                .containsEntry("deptApprover", Long.toString(DEPT_LEADER_ID));
    }

    @Test
    void submitExactThresholdSkipsFinanceApprover() {
        when(workflowService.startProcess(anyString(), anyString(), anyString(), anyString(), any(), eq("req-edge")))
                .thenReturn(commandResult("pi-edge", false));

        ExpenseSubmitResult result = service.submit(
                new ExpenseApplyCommand("恰好五千", null, List.of(
                        new ExpenseItemCommand(DAY_1, "TRAVEL", "合计五千", new BigDecimal("5000.00"), null)),
                        List.of()),
                APPLICANT_ID, "req-edge");

        assertThat(result.application().totalAmount()).isEqualTo(new BigDecimal("5000.00"));
        verify(employeeDirectory, never()).findActiveUserByRoleCode(anyString());
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> varsCaptor = ArgumentCaptor.forClass(Map.class);
        verify(workflowService).startProcess(eq("expenseFlow"), anyString(), eq("expenseForm"), eq("expense"),
                varsCaptor.capture(), eq("req-edge"));
        assertThat(varsCaptor.getValue()).containsEntry("needFinance", false).doesNotContainKey("financeApprover");
    }

    @Test
    void submitWithExistingRequestIdReplaysFirstResultWithoutSideEffects() {
        ExpenseApplication existing = existingApplication(501L, "req-1");
        when(applicationMapper.selectByRequesterAndRequestId(APPLICANT_ID, "req-1")).thenReturn(existing);
        ExpenseItem item = new ExpenseItem();
        item.setId(601L);
        item.setApplyId(501L);
        item.setSortOrder(0);
        item.setExpenseDate(DAY_1);
        item.setCategory("TRAVEL");
        item.setDescription("高铁票");
        item.setAmount(new BigDecimal("1200.50"));
        when(itemMapper.selectByApplyId(501L)).thenReturn(List.of(item));
        when(invoiceMapper.selectByApplyId(501L)).thenReturn(List.of(boundInvoice(701L, 501L, APPLICANT_ID, "a.pdf")));

        ExpenseSubmitResult replay = service.submit(
                new ExpenseApplyCommand("被忽略的标题", null, List.of(
                        new ExpenseItemCommand(DAY_1, "OTHER", "ignored", new BigDecimal("1.00"), null)), null),
                APPLICANT_ID, " req-1 ");

        assertThat(replay.idempotentReplay()).isTrue();
        assertThat(replay.application().id()).isEqualTo(501L);
        assertThat(replay.application().applyNo()).isEqualTo("EX-20261224-ABCDEF12");
        assertThat(replay.application().totalAmount()).isEqualTo(new BigDecimal("2000.50"));
        assertThat(replay.application().items()).hasSize(1);
        assertThat(replay.application().invoices()).hasSize(1);
        verifyNoInteractions(workflowService, employeeDirectory);
        verify(applicationMapper, never()).insert(any(ExpenseApplication.class));
        verify(itemMapper, never()).insert(any(ExpenseItem.class));
        verify(invoiceMapper, never()).attachToApply(anyLong(), anyLong(), any());
    }

    @Test
    void submitRejectsInvalidTitlesItemsDatesCategoriesAndAmounts() {
        assertCode(() -> service.submit(null, APPLICANT_ID, null), ResultCode.BAD_REQUEST, "报销申请参数不能为空");
        assertBadRequest(() -> service.submit(command(" ", null, List.of(validItem()), null), APPLICANT_ID, null),
                "报销标题不能为空");
        assertBadRequest(() -> service.submit(command("x".repeat(129), null, List.of(validItem()), null),
                APPLICANT_ID, null), "报销标题长度不能超过 128");
        assertBadRequest(() -> service.submit(command("标题", "r".repeat(501), List.of(validItem()), null),
                APPLICANT_ID, null), "报销备注长度不能超过 500");
        assertBadRequest(() -> service.submit(command("标题", null, null, null), APPLICANT_ID, null),
                "报销明细不能为空");
        assertBadRequest(() -> service.submit(command("标题", null, List.of(), null), APPLICANT_ID, null),
                "报销明细不能为空");
        List<ExpenseItemCommand> tooMany = new ArrayList<>();
        for (int i = 0; i < 51; i++) {
            tooMany.add(validItem());
        }
        assertBadRequest(() -> service.submit(command("标题", null, tooMany, null), APPLICANT_ID, null),
                "报销明细不能超过 50 条");
        List<ExpenseItemCommand> withNull = new ArrayList<>();
        withNull.add(validItem());
        withNull.add(null);
        assertBadRequest(() -> service.submit(command("标题", null, withNull, null), APPLICANT_ID, null),
                "报销明细不能为空");

        assertBadRequest(() -> submitItem(new ExpenseItemCommand(null, "TRAVEL", "说明", new BigDecimal("1.00"), null)),
                "费用发生日期不能为空");
        assertBadRequest(() -> submitItem(new ExpenseItemCommand(LocalDate.of(1999, 12, 31), "TRAVEL", "说明",
                new BigDecimal("1.00"), null)), "费用发生日期年份必须在 2000~2100 之间");
        assertBadRequest(() -> submitItem(new ExpenseItemCommand(LocalDate.of(2101, 1, 1), "TRAVEL", "说明",
                new BigDecimal("1.00"), null)), "费用发生日期年份必须在 2000~2100 之间");
        assertBadRequest(() -> submitItem(new ExpenseItemCommand(LocalDate.now().plusDays(1), "TRAVEL", "说明",
                new BigDecimal("1.00"), null)), "费用发生日期不能晚于今天");
        assertBadRequest(() -> submitItem(new ExpenseItemCommand(DAY_1, " ", "说明", new BigDecimal("1.00"), null)),
                "费用类别不能为空");
        assertBadRequest(() -> submitItem(new ExpenseItemCommand(DAY_1, "FOOD", "说明", new BigDecimal("1.00"), null)),
                "费用类别只支持 TRAVEL/TRANSPORT/HOTEL/MEAL/OFFICE/COMMUNICATION/OTHER");
        assertBadRequest(() -> submitItem(new ExpenseItemCommand(DAY_1, "TRAVEL", " ", new BigDecimal("1.00"), null)),
                "费用说明不能为空");
        assertBadRequest(() -> submitItem(new ExpenseItemCommand(DAY_1, "TRAVEL", "x".repeat(201),
                new BigDecimal("1.00"), null)), "费用说明长度不能超过 200");
        assertBadRequest(() -> submitItem(new ExpenseItemCommand(DAY_1, "TRAVEL", "说明", null, null)),
                "费用金额不能为空");
        assertBadRequest(() -> submitItem(new ExpenseItemCommand(DAY_1, "TRAVEL", "说明", BigDecimal.ZERO, null)),
                "费用金额必须大于 0");
        assertBadRequest(() -> submitItem(new ExpenseItemCommand(DAY_1, "TRAVEL", "说明", new BigDecimal("1.001"), null)),
                "费用金额最多保留两位小数");
        assertBadRequest(() -> submitItem(new ExpenseItemCommand(DAY_1, "TRAVEL", "说明",
                new BigDecimal("1000000.01"), null)), "单条费用金额不能超过 1000000.00 元");
        assertBadRequest(() -> submitItem(new ExpenseItemCommand(DAY_1, "TRAVEL", "说明", new BigDecimal("1.00"),
                "r".repeat(201))), "明细备注长度不能超过 200");

        List<ExpenseItemCommand> overTotal = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            overTotal.add(new ExpenseItemCommand(DAY_1, "TRAVEL", "大额", new BigDecimal("1000000.00"), null));
        }
        assertBadRequest(() -> service.submit(command("标题", null, overTotal, null), APPLICANT_ID, null),
                "报销总金额不能超过 9999999.99 元");

        verifyNoInteractions(applicationMapper, itemMapper, invoiceMapper, workflowService, employeeDirectory);
    }

    @Test
    void submitRejectsInvalidOrUnavailableInvoices() {
        when(workflowService.startProcess(anyString(), anyString(), anyString(), anyString(), any(), any()))
                .thenReturn(commandResult("pi-should-not-start", false));

        assertBadRequest(() -> service.submit(command("标题", null, List.of(validItem()), List.of(701L, 701L)),
                APPLICANT_ID, null), "发票 ID 不能重复: 701");
        List<Long> tooMany = new ArrayList<>();
        for (long i = 1; i <= 21; i++) {
            tooMany.add(i);
        }
        assertBadRequest(() -> service.submit(command("标题", null, List.of(validItem()), tooMany),
                APPLICANT_ID, null), "发票数量不能超过 20 张");
        assertBadRequest(() -> service.submit(command("标题", null, List.of(validItem()), List.of(0L)),
                APPLICANT_ID, null), "发票 ID 必须大于 0");

        when(invoiceMapper.selectById(701L)).thenReturn(null);
        assertBadRequest(() -> service.submit(command("标题", null, List.of(validItem()), List.of(701L)),
                APPLICANT_ID, null), "发票不存在或无权使用: 701");

        when(invoiceMapper.selectById(702L)).thenReturn(unboundInvoice(702L, 99999L));
        assertBadRequest(() -> service.submit(command("标题", null, List.of(validItem()), List.of(702L)),
                APPLICANT_ID, null), "发票不存在或无权使用: 702");

        when(invoiceMapper.selectById(703L)).thenReturn(boundInvoice(703L, 88L, APPLICANT_ID, "b.pdf"));
        assertCode(() -> service.submit(command("标题", null, List.of(validItem()), List.of(703L)),
                APPLICANT_ID, null), ResultCode.CONFLICT, "发票已关联其他报销申请: 703");

        when(invoiceMapper.selectById(704L)).thenReturn(unboundInvoice(704L, APPLICANT_ID));
        when(invoiceMapper.selectById(705L)).thenReturn(unboundInvoice(705L, APPLICANT_ID));
        when(invoiceMapper.attachToApply(501L, APPLICANT_ID, List.of(704L, 705L))).thenReturn(1);
        assertCode(() -> service.submit(command("标题", null, List.of(validItem()), List.of(704L, 705L)),
                APPLICANT_ID, null), ResultCode.CONFLICT, "发票已被其他报销申请使用或状态已变更，请刷新后重试");
        verify(workflowService, never()).startProcess(anyString(), anyString(), anyString(), anyString(), any(), any());
    }

    @Test
    void submitRejectsMissingOrConflictingApprovers() {
        when(employeeDirectory.findActiveDepartmentLeader(DEPT_ID)).thenReturn(Optional.empty());
        assertBadRequest(() -> service.submit(command("标题", null, List.of(validItem()), null), APPLICANT_ID, null),
                "所属部门未配置有效负责人，无法发起报销流程");

        when(employeeDirectory.findActiveDepartmentLeader(DEPT_ID)).thenReturn(Optional.of(APPLICANT_ID));
        assertBadRequest(() -> service.submit(command("标题", null, List.of(validItem()), null), APPLICANT_ID, null),
                "申请人不能同时作为部门审批人，请联系管理员配置部门负责人");

        when(employeeDirectory.findActiveDepartmentLeader(DEPT_ID)).thenReturn(Optional.of(DEPT_LEADER_ID));
        when(employeeDirectory.findActiveUserByRoleCode("FINANCE")).thenReturn(Optional.empty());
        assertBadRequest(() -> service.submit(command("大额", null, List.of(
                        new ExpenseItemCommand(DAY_1, "TRAVEL", "机票", new BigDecimal("5001.00"), null)), null),
                APPLICANT_ID, null), "未找到有效的财务审批人（角色 FINANCE），5000.00 元以上报销无法发起流程");

        when(employeeDirectory.findActiveUserByRoleCode("FINANCE")).thenReturn(Optional.of(APPLICANT_ID));
        assertBadRequest(() -> service.submit(command("大额", null, List.of(
                        new ExpenseItemCommand(DAY_1, "TRAVEL", "机票", new BigDecimal("5001.00"), null)), null),
                APPLICANT_ID, null), "申请人不能同时作为财务审批人");

        verifyNoInteractions(applicationMapper, itemMapper, invoiceMapper, workflowService);
    }

    @Test
    void submitMapsDuplicateInsertToConflict() {
        when(applicationMapper.insert(any(ExpenseApplication.class))).thenThrow(new DuplicateKeyException("dup"));

        assertCode(() -> service.submit(command("标题", null, List.of(validItem()), null), APPLICANT_ID, "req-dup"),
                ResultCode.CONFLICT, "报销申请正在提交或幂等键冲突，请稍后重试");
        verify(itemMapper, never()).insert(any(ExpenseItem.class));
        verifyNoInteractions(workflowService);
    }

    @Test
    void submitRejectsEndedProcessAndPropagatesWorkflowFailureWithoutUpdatingInstance() {
        when(workflowService.startProcess(anyString(), anyString(), anyString(), anyString(), any(), eq("req-ended")))
                .thenReturn(commandResult("pi-ended", true));
        assertCode(() -> service.submit(command("标题", null, List.of(validItem()), null), APPLICANT_ID, "req-ended"),
                ResultCode.CONFLICT, "报销流程未产生审批任务，请检查流程定义配置");
        verify(applicationMapper, never()).updateById(any(ExpenseApplication.class));

        when(workflowService.startProcess(anyString(), anyString(), anyString(), anyString(), any(), eq("req-fail")))
                .thenThrow(new BusinessException(ResultCode.NOT_FOUND, "流程定义不存在: expenseFlow"));
        assertCode(() -> service.submit(command("标题", null, List.of(validItem()), null), APPLICANT_ID, "req-fail"),
                ResultCode.NOT_FOUND, "流程定义不存在: expenseFlow");
        verify(applicationMapper, never()).updateById(any(ExpenseApplication.class));
    }

    @Test
    void pageNormalizesFiltersAndRejectsInvalidArguments() {
        ExpenseApplication application = existingApplication(501L, null);
        application.setTitle("差旅报销");
        Page<ExpenseApplication> resultPage = new Page<>(1, 20, 1);
        resultPage.setRecords(List.of(application));
        when(applicationMapper.selectScopedPage(any(Page.class), eq("RUNNING"), eq("UNPAID"), eq("张三")))
                .thenReturn(resultPage);

        PageResult<ExpenseApplicationSummary> result = service.page(1, 20, " running ", " unpaid ", " 张三 ");

        assertThat(result.total()).isEqualTo(1);
        assertThat(result.page()).isEqualTo(1);
        assertThat(result.size()).isEqualTo(20);
        assertThat(result.records()).hasSize(1);
        assertThat(result.records().get(0).id()).isEqualTo(501L);
        assertThat(result.records().get(0).totalAmount()).isEqualTo(new BigDecimal("2000.50"));
        assertThat(result.records().get(0).status()).isEqualTo("RUNNING");
        assertThat(result.records().get(0).paymentStatus()).isEqualTo("UNPAID");
        assertThat(result.records().get(0).processInstanceId()).isEqualTo("pi-1");

        assertBadRequest(() -> service.page(0, 20, null, null, null),
                "分页参数不合法：page 需大于等于 1，size 需在 1~100 之间");
        assertBadRequest(() -> service.page(1, 101, null, null, null),
                "分页参数不合法：page 需大于等于 1，size 需在 1~100 之间");
        assertBadRequest(() -> service.page(1, 20, "DONE", null, null),
                "报销状态只支持 RUNNING/APPROVED/REJECTED/WITHDRAWN");
        assertBadRequest(() -> service.page(1, 20, null, "NOPE", null),
                "打款状态只支持 UNPAID/PAID");
        assertBadRequest(() -> service.page(1, 20, null, null, "k".repeat(65)), "查询关键字长度不能超过 64");
    }

    @Test
    void detailReturnsNotFoundForMissingOrOutOfScopeApplication() {
        when(applicationMapper.selectScopedById(999L)).thenReturn(null);
        assertCode(() -> service.getDetail(999L, APPLICANT_ID), ResultCode.NOT_FOUND, "报销申请不存在: 999");
        assertBadRequest(() -> service.getDetail(0L, APPLICANT_ID), "报销申请 ID 必须大于 0");
        assertCode(() -> service.getDetail(501L, null), ResultCode.UNAUTHORIZED, "未登录或登录已过期");

        when(applicationMapper.selectScopedById(501L)).thenReturn(existingApplication(501L, null));
        ExpenseApplicationDetail detail = service.getDetail(501L, APPLICANT_ID);
        assertThat(detail.id()).isEqualTo(501L);
        assertThat(detail.totalAmount()).isEqualTo(new BigDecimal("2000.50"));
        assertThat(detail.createdAt()).isNotNull();
    }

    // ---------------------------------------------------------------------
    // 测试辅助
    // ---------------------------------------------------------------------

    private void submitItem(ExpenseItemCommand item) {
        service.submit(command("标题", null, List.of(item), null), APPLICANT_ID, null);
    }

    private static ExpenseApplyCommand command(
            String title, String remark, List<ExpenseItemCommand> items, List<Long> invoiceIds) {
        return new ExpenseApplyCommand(title, remark, items, invoiceIds);
    }

    private static ExpenseItemCommand validItem() {
        return new ExpenseItemCommand(DAY_1, "TRAVEL", "高铁票", new BigDecimal("1200.50"), null);
    }

    private static ExpenseApplication existingApplication(long id, String requestId) {
        ExpenseApplication application = new ExpenseApplication();
        application.setId(id);
        application.setApplyNo("EX-20261224-ABCDEF12");
        application.setApplicantId(APPLICANT_ID);
        application.setApplicantName("张三");
        application.setDeptId(DEPT_ID);
        application.setDeptName("研发部");
        application.setTitle("上海客户拜访差旅报销");
        application.setRemark("已附电子发票");
        application.setTotalAmount(new BigDecimal("2000.50"));
        application.setStatus("RUNNING");
        application.setPaymentStatus("UNPAID");
        application.setProcessDefinitionKey("expenseFlow");
        application.setProcessInstanceId("pi-1");
        application.setRequestId(requestId);
        application.setDeleted(0);
        application.setCreatedBy(APPLICANT_ID);
        application.setUpdatedBy(APPLICANT_ID);
        application.setCreatedAt(LocalDateTime.of(2026, 12, 24, 9, 30));
        application.setUpdatedAt(LocalDateTime.of(2026, 12, 24, 9, 30));
        return application;
    }

    private static ExpenseInvoice unboundInvoice(long id, long uploaderId) {
        return boundInvoice(id, null, uploaderId, "发票.pdf");
    }

    private static ExpenseInvoice boundInvoice(long id, Long applyId, long uploaderId, String originalName) {
        ExpenseInvoice invoice = new ExpenseInvoice();
        invoice.setId(id);
        invoice.setApplyId(applyId);
        invoice.setUploadedBy(uploaderId);
        invoice.setOriginalName(originalName);
        invoice.setObjectKey("expense-invoices/2026/12/" + id + ".pdf");
        invoice.setContentType("application/pdf");
        invoice.setSizeBytes(1024L);
        invoice.setSha256("a".repeat(64));
        invoice.setCreatedAt(LocalDateTime.of(2026, 12, 24, 9, 0));
        return invoice;
    }

    private static WorkflowCommandResult commandResult(String processInstanceId, boolean ended) {
        return new WorkflowCommandResult(
                "START", processInstanceId, null, "expenseFlow", null, null, null, null,
                Long.toString(APPLICANT_ID), null, null, ended ? "ENDED" : "RUNNING", null,
                List.of(), List.of(), ended, 0, false, Instant.parse("2026-12-24T02:00:00Z"));
    }

    private static void assertBadRequest(ThrowingCall call, String expectedMessage) {
        assertCode(call, ResultCode.BAD_REQUEST, expectedMessage);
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