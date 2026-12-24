package com.oa.business.expense.service;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.oa.business.expense.config.ExpenseProperties;
import com.oa.business.expense.dto.ExpenseApplicationDetail;
import com.oa.business.expense.dto.ExpenseApplicationSummary;
import com.oa.business.expense.dto.ExpenseApplyCommand;
import com.oa.business.expense.dto.ExpenseInvoiceView;
import com.oa.business.expense.dto.ExpenseItemCommand;
import com.oa.business.expense.dto.ExpenseItemView;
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

import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 报销申请服务（Task5.3）：明细子表、金额汇总、发票绑定、流程启动与幂等重放。
 *
 * <p>提交流程：校验标题/明细/金额（按明细求和，不信任客户端传入总金额）与发票归属 → 写入主表 →
 * 写入明细子表 → 原子绑定本人在上传阶段产生的待绑定发票 → 同一事务调用 {@link WorkflowService#startProcess}
 * 启动报销流程（默认 {@code expenseFlow}：部门负责人审批，金额 &gt; 5000 元再进入财务会签）。
 * 任一步失败均回滚主表、明细与发票绑定；发票文件本体保留在 MinIO 中，可继续用原发票 ID 重试提交。</p>
 *
 * <p>审批结果回调（自动将 {@code RUNNING} 更新为 {@code APPROVED/REJECTED/WITHDRAWN} 及打款状态）
 * 属于 Task5.5/后续任务，本任务不实现。</p>
 */
@Service
public class ExpenseApplicationService {

    private static final Pattern REQUEST_ID_PATTERN = Pattern.compile("^[A-Za-z0-9._:-]{1,64}$");
    private static final DateTimeFormatter APPLY_NO_DATE = DateTimeFormatter.BASIC_ISO_DATE;
    private static final int MAX_TITLE_LENGTH = 128;
    private static final int MAX_REMARK_LENGTH = 500;
    private static final int MAX_DESCRIPTION_LENGTH = 200;
    private static final int MAX_ITEM_REMARK_LENGTH = 200;
    private static final int MAX_KEYWORD_LENGTH = 64;
    private static final int MIN_EXPENSE_YEAR = 2000;
    private static final int MAX_EXPENSE_YEAR = 2100;

    private final ExpenseApplicationMapper applicationMapper;
    private final ExpenseItemMapper itemMapper;
    private final ExpenseInvoiceMapper invoiceMapper;
    private final WorkflowService workflowService;
    private final ExpenseEmployeeDirectory employeeDirectory;
    private final ExpenseProperties properties;

    public ExpenseApplicationService(
            ExpenseApplicationMapper applicationMapper,
            ExpenseItemMapper itemMapper,
            ExpenseInvoiceMapper invoiceMapper,
            WorkflowService workflowService,
            ExpenseEmployeeDirectory employeeDirectory,
            ExpenseProperties properties) {
        this.applicationMapper = applicationMapper;
        this.itemMapper = itemMapper;
        this.invoiceMapper = invoiceMapper;
        this.workflowService = workflowService;
        this.employeeDirectory = employeeDirectory;
        this.properties = properties;
    }

    /**
     * 提交报销申请：主子表落库、金额汇总、发票绑定并在同一事务内启动报销流程。
     *
     * <p>携带相同 {@code Idempotency-Key} 的已成功请求返回首次结果且 {@code idempotentReplay=true}，
     * 不重复写入单据、不重复绑定发票、不重复启动流程；失败请求不占用幂等键。</p>
     */
    @Transactional(rollbackFor = Exception.class)
    public ExpenseSubmitResult submit(ExpenseApplyCommand command, Long operatorId, String requestId) {
        requireOperator(operatorId);
        String normalizedRequestId = normalizeRequestId(requestId);
        if (normalizedRequestId != null) {
            ExpenseApplication existing =
                    applicationMapper.selectByRequesterAndRequestId(operatorId, normalizedRequestId);
            if (existing != null) {
                return new ExpenseSubmitResult(true, loadDetail(existing));
            }
        }
        if (command == null) {
            throw badRequest("报销申请参数不能为空");
        }
        String title = normalizeRequiredText(command.title(), MAX_TITLE_LENGTH, "报销标题");
        String remark = normalizeOptionalText(command.remark(), MAX_REMARK_LENGTH, "报销备注");
        List<ExpenseItemCommand> rawItems = command.items();
        if (rawItems == null || rawItems.isEmpty()) {
            throw badRequest("报销明细不能为空");
        }
        if (rawItems.size() > properties.maxItems()) {
            throw badRequest("报销明细不能超过 " + properties.maxItems() + " 条");
        }

        LocalDateTime now = LocalDateTime.now();
        LocalDate today = now.toLocalDate();
        List<ExpenseItem> items = new ArrayList<>(rawItems.size());
        List<BigDecimal> amounts = new ArrayList<>(rawItems.size());
        int sortOrder = 0;
        for (ExpenseItemCommand rawItem : rawItems) {
            if (rawItem == null) {
                throw badRequest("报销明细不能为空");
            }
            if (rawItem.expenseDate() == null) {
                throw badRequest("费用发生日期不能为空");
            }
            int year = rawItem.expenseDate().getYear();
            if (year < MIN_EXPENSE_YEAR || year > MAX_EXPENSE_YEAR) {
                throw badRequest("费用发生日期年份必须在 2000~2100 之间");
            }
            if (rawItem.expenseDate().isAfter(today)) {
                throw badRequest("费用发生日期不能晚于今天");
            }
            String category = normalizeCategory(rawItem.category());
            String description = normalizeRequiredText(
                    rawItem.description(), MAX_DESCRIPTION_LENGTH, "费用说明");
            BigDecimal amount = ExpenseAmountCalculator.normalizeItemAmount(rawItem.amount());
            String itemRemark = normalizeOptionalText(rawItem.remark(), MAX_ITEM_REMARK_LENGTH, "明细备注");
            ExpenseItem item = new ExpenseItem();
            item.setSortOrder(sortOrder++);
            item.setExpenseDate(rawItem.expenseDate());
            item.setCategory(category);
            item.setDescription(description);
            item.setAmount(amount);
            item.setRemark(itemRemark);
            item.setCreatedAt(now);
            items.add(item);
            amounts.add(amount);
        }
        BigDecimal totalAmount = ExpenseAmountCalculator.sumAndValidate(amounts);
        List<Long> invoiceIds = normalizeInvoiceIds(command.invoiceIds());

        ExpenseEmployeeProfile employee = employeeDirectory.findActiveEmployee(operatorId)
                .orElseThrow(() -> new BusinessException(
                        ResultCode.UNAUTHORIZED, "当前用户不存在、已停用或所属部门不可用"));
        long deptApprover = employeeDirectory.findActiveDepartmentLeader(employee.deptId())
                .orElseThrow(() -> badRequest("所属部门未配置有效负责人，无法发起报销流程"));
        if (deptApprover == operatorId) {
            throw badRequest("申请人不能同时作为部门审批人，请联系管理员配置部门负责人");
        }

        boolean needFinance = totalAmount.compareTo(properties.financeThresholdAmount()) > 0;
        Long financeApprover = null;
        if (needFinance) {
            financeApprover = employeeDirectory.findActiveUserByRoleCode(properties.financeRoleCode())
                    .orElseThrow(() -> badRequest(
                            "未找到有效的财务审批人（角色 " + properties.financeRoleCode() + "），"
                                    + properties.financeThresholdAmount().toPlainString()
                                    + " 元以上报销无法发起流程"));
            if (financeApprover.equals(operatorId)) {
                throw badRequest("申请人不能同时作为财务审批人");
            }
        }

        validateInvoicesForAttach(invoiceIds, operatorId);

        Map<String, Object> variables = new LinkedHashMap<>();
        variables.put("amount", totalAmount);
        variables.put("needFinance", needFinance);
        variables.put("title", title);
        variables.put("itemCount", items.size());
        variables.put("deptApprover", Long.toString(deptApprover));
        if (needFinance) {
            variables.put("financeApprover", Long.toString(financeApprover));
        }

        ExpenseApplication application = new ExpenseApplication();
        application.setApplyNo(generateApplyNo(now));
        application.setApplicantId(operatorId);
        application.setApplicantName(employee.displayName());
        application.setDeptId(employee.deptId());
        application.setDeptName(employee.deptName());
        application.setTitle(title);
        application.setRemark(remark);
        application.setTotalAmount(totalAmount);
        application.setStatus(ExpenseConstants.STATUS_RUNNING);
        application.setPaymentStatus(ExpenseConstants.PAYMENT_UNPAID);
        application.setProcessDefinitionKey(properties.processDefinitionKey());
        application.setRequestId(normalizedRequestId);
        application.setDeleted(0);
        application.setCreatedBy(operatorId);
        application.setUpdatedBy(operatorId);
        application.setCreatedAt(now);
        application.setUpdatedAt(now);

        // 先插入主表：并发同幂等键在唯一键处失败，不会产生明细/发票绑定/流程启动等副作用。
        try {
            applicationMapper.insert(application);
        } catch (DuplicateKeyException ex) {
            throw new BusinessException(ResultCode.CONFLICT, "报销申请正在提交或幂等键冲突，请稍后重试");
        }
        if (application.getId() == null) {
            throw new IllegalStateException("报销申请主表写入后未返回主键");
        }

        for (ExpenseItem item : items) {
            item.setApplyId(application.getId());
            itemMapper.insert(item);
        }

        if (!invoiceIds.isEmpty()) {
            int attached = invoiceMapper.attachToApply(application.getId(), operatorId, invoiceIds);
            if (attached != invoiceIds.size()) {
                throw new BusinessException(
                        ResultCode.CONFLICT, "发票已被其他报销申请使用或状态已变更，请刷新后重试");
            }
        }

        WorkflowCommandResult started = workflowService.startProcess(
                properties.processDefinitionKey(),
                application.getApplyNo(),
                properties.formKey(),
                properties.businessType(),
                variables,
                normalizedRequestId);
        if (started == null || started.processInstanceId() == null || started.processInstanceId().isBlank()) {
            throw new IllegalStateException("报销流程启动未返回流程实例 ID");
        }
        if (started.processEnded()) {
            throw new BusinessException(ResultCode.CONFLICT, "报销流程未产生审批任务，请检查流程定义配置");
        }
        ExpenseApplication processUpdate = new ExpenseApplication();
        processUpdate.setId(application.getId());
        processUpdate.setProcessInstanceId(started.processInstanceId());
        applicationMapper.updateById(processUpdate);
        application.setProcessInstanceId(started.processInstanceId());

        List<ExpenseInvoice> invoices = invoiceIds.isEmpty()
                ? List.of()
                : invoiceMapper.selectByApplyId(application.getId());
        return new ExpenseSubmitResult(false, toDetail(application, items, invoices));
    }

    /**
     * 分页查询报销申请（数据权限由 {@code @DataPermission} 在 SQL 层自动过滤）。
     */
    @Transactional(readOnly = true)
    public PageResult<ExpenseApplicationSummary> page(
            long page,
            long size,
            String status,
            String paymentStatus,
            String keyword) {
        if (page < 1 || size < 1 || size > 100) {
            throw badRequest("分页参数不合法：page 需大于等于 1，size 需在 1~100 之间");
        }
        String normalizedStatus = normalizeOptionalStatus(status);
        String normalizedPayment = normalizeOptionalPaymentStatus(paymentStatus);
        String normalizedKeyword = normalizeOptionalText(keyword, MAX_KEYWORD_LENGTH, "查询关键字");
        Page<ExpenseApplication> queryPage = new Page<>(page, size);
        IPage<ExpenseApplication> result = applicationMapper.selectScopedPage(
                queryPage, normalizedStatus, normalizedPayment, normalizedKeyword);
        List<ExpenseApplicationSummary> records = result.getRecords().stream()
                .map(this::toSummary)
                .toList();
        return new PageResult<>(result.getTotal(), result.getCurrent(), result.getSize(), records);
    }

    /**
     * 按数据权限查询报销申请详情（含费用明细与发票元数据）。
     */
    @Transactional(readOnly = true)
    public ExpenseApplicationDetail getDetail(Long id, Long operatorId) {
        requireOperator(operatorId);
        if (id == null || id <= 0) {
            throw badRequest("报销申请 ID 必须大于 0");
        }
        ExpenseApplication application = applicationMapper.selectScopedById(id);
        if (application == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "报销申请不存在: " + id);
        }
        return loadDetail(application);
    }

    private void validateInvoicesForAttach(List<Long> invoiceIds, Long operatorId) {
        for (Long invoiceId : invoiceIds) {
            ExpenseInvoice invoice = invoiceMapper.selectById(invoiceId);
            if (invoice == null || !operatorId.equals(invoice.getUploadedBy())) {
                throw badRequest("发票不存在或无权使用: " + invoiceId);
            }
            if (invoice.getApplyId() != null) {
                throw new BusinessException(ResultCode.CONFLICT, "发票已关联其他报销申请: " + invoiceId);
            }
        }
    }

    private ExpenseApplicationDetail loadDetail(ExpenseApplication application) {
        List<ExpenseItem> items = itemMapper.selectByApplyId(application.getId());
        List<ExpenseInvoice> invoices = invoiceMapper.selectByApplyId(application.getId());
        return toDetail(application, items, invoices);
    }

    private ExpenseApplicationSummary toSummary(ExpenseApplication application) {
        return new ExpenseApplicationSummary(
                application.getId(),
                application.getApplyNo(),
                application.getApplicantId(),
                application.getApplicantName(),
                application.getDeptId(),
                application.getDeptName(),
                application.getTitle(),
                ExpenseAmountCalculator.scaleAmount(application.getTotalAmount()),
                application.getStatus(),
                application.getPaymentStatus(),
                application.getProcessInstanceId(),
                toInstant(application.getCreatedAt()),
                toInstant(application.getUpdatedAt()));
    }

    private ExpenseApplicationDetail toDetail(
            ExpenseApplication application,
            List<ExpenseItem> items,
            List<ExpenseInvoice> invoices) {
        List<ExpenseItemView> itemViews = items.stream()
                .map(item -> new ExpenseItemView(
                        item.getId(),
                        item.getExpenseDate(),
                        item.getCategory(),
                        item.getDescription(),
                        ExpenseAmountCalculator.scaleAmount(item.getAmount()),
                        item.getRemark()))
                .toList();
        List<ExpenseInvoiceView> invoiceViews = invoices.stream()
                .map(invoice -> new ExpenseInvoiceView(
                        invoice.getId(),
                        invoice.getApplyId(),
                        invoice.getOriginalName(),
                        invoice.getContentType(),
                        invoice.getSizeBytes() == null ? 0L : invoice.getSizeBytes(),
                        invoice.getSha256(),
                        toInstant(invoice.getCreatedAt())))
                .toList();
        return new ExpenseApplicationDetail(
                application.getId(),
                application.getApplyNo(),
                application.getApplicantId(),
                application.getApplicantName(),
                application.getDeptId(),
                application.getDeptName(),
                application.getTitle(),
                application.getRemark(),
                ExpenseAmountCalculator.scaleAmount(application.getTotalAmount()),
                application.getStatus(),
                application.getPaymentStatus(),
                application.getProcessDefinitionKey(),
                application.getProcessInstanceId(),
                toInstant(application.getPaidAt()),
                application.getPaidBy(),
                application.getCreatedBy(),
                application.getUpdatedBy(),
                toInstant(application.getCreatedAt()),
                toInstant(application.getUpdatedAt()),
                itemViews,
                invoiceViews);
    }

    private List<Long> normalizeInvoiceIds(List<Long> invoiceIds) {
        if (invoiceIds == null || invoiceIds.isEmpty()) {
            return List.of();
        }
        if (invoiceIds.size() > properties.maxInvoices()) {
            throw badRequest("发票数量不能超过 " + properties.maxInvoices() + " 张");
        }
        List<Long> result = new ArrayList<>(invoiceIds.size());
        Set<Long> seen = new HashSet<>();
        for (Long invoiceId : invoiceIds) {
            if (invoiceId == null || invoiceId <= 0) {
                throw badRequest("发票 ID 必须大于 0");
            }
            if (!seen.add(invoiceId)) {
                throw badRequest("发票 ID 不能重复: " + invoiceId);
            }
            result.add(invoiceId);
        }
        return result;
    }

    private static String normalizeCategory(String category) {
        if (category == null || category.isBlank()) {
            throw badRequest("费用类别不能为空");
        }
        String normalized = category.trim().toUpperCase(Locale.ROOT);
        if (!ExpenseConstants.CATEGORIES.contains(normalized)) {
            throw badRequest("费用类别只支持 " + String.join("/", ExpenseConstants.CATEGORY_ORDER));
        }
        return normalized;
    }

    private static String normalizeOptionalStatus(String status) {
        if (status == null || status.isBlank()) {
            return null;
        }
        String normalized = status.trim().toUpperCase(Locale.ROOT);
        if (!ExpenseConstants.STATUSES.contains(normalized)) {
            throw badRequest("报销状态只支持 " + String.join("/", ExpenseConstants.STATUS_ORDER));
        }
        return normalized;
    }

    private static String normalizeOptionalPaymentStatus(String paymentStatus) {
        if (paymentStatus == null || paymentStatus.isBlank()) {
            return null;
        }
        String normalized = paymentStatus.trim().toUpperCase(Locale.ROOT);
        if (!ExpenseConstants.PAYMENT_STATUSES.contains(normalized)) {
            throw badRequest("打款状态只支持 " + String.join("/", ExpenseConstants.PAYMENT_STATUS_ORDER));
        }
        return normalized;
    }

    private static String generateApplyNo(LocalDateTime now) {
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 8).toUpperCase(Locale.ROOT);
        return "EX-" + APPLY_NO_DATE.format(now.toLocalDate()) + "-" + suffix;
    }

    private static String normalizeRequestId(String requestId) {
        if (requestId == null || requestId.isBlank()) {
            return null;
        }
        String trimmed = requestId.trim();
        if (!REQUEST_ID_PATTERN.matcher(trimmed).matches()) {
            throw badRequest("幂等键格式不合法：仅支持 1~64 位字母、数字、点、下划线、冒号或短横线");
        }
        return trimmed;
    }

    private static String normalizeRequiredText(String value, int maxLength, String label) {
        if (value == null || value.isBlank()) {
            throw badRequest(label + "不能为空");
        }
        String trimmed = value.trim();
        if (trimmed.length() > maxLength) {
            throw badRequest(label + "长度不能超过 " + maxLength);
        }
        return trimmed;
    }

    private static String normalizeOptionalText(String value, int maxLength, String label) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.length() > maxLength) {
            throw badRequest(label + "长度不能超过 " + maxLength);
        }
        return trimmed;
    }

    private static void requireOperator(Long operatorId) {
        if (operatorId == null || operatorId <= 0) {
            throw new BusinessException(ResultCode.UNAUTHORIZED, "未登录或登录已过期");
        }
    }

    private static Instant toInstant(LocalDateTime value) {
        return value == null ? null : value.atZone(ZoneId.systemDefault()).toInstant();
    }

    private static BusinessException badRequest(String message) {
        return new BusinessException(ResultCode.BAD_REQUEST, message);
    }
}