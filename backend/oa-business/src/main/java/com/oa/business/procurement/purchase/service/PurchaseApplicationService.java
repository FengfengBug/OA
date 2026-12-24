package com.oa.business.procurement.purchase.service;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.oa.business.procurement.config.PurchaseProperties;
import com.oa.business.procurement.purchase.dto.PurchaseApplicationDetail;
import com.oa.business.procurement.purchase.dto.PurchaseApplicationSummary;
import com.oa.business.procurement.purchase.dto.PurchaseApplyCommand;
import com.oa.business.procurement.purchase.dto.PurchaseItemCommand;
import com.oa.business.procurement.purchase.dto.PurchaseItemView;
import com.oa.business.procurement.purchase.dto.PurchaseSubmitResult;
import com.oa.business.procurement.purchase.entity.PurchaseApplication;
import com.oa.business.procurement.purchase.entity.PurchaseItem;
import com.oa.business.procurement.purchase.mapper.PurchaseApplicationMapper;
import com.oa.business.procurement.purchase.mapper.PurchaseItemMapper;
import com.oa.business.procurement.spi.ProcurementEmployeeDirectory;
import com.oa.business.procurement.spi.ProcurementEmployeeProfile;
import com.oa.business.procurement.support.ProcurementApprovers;
import com.oa.business.procurement.support.ProcurementSupport;
import com.oa.common.api.PageResult;
import com.oa.common.api.ResultCode;
import com.oa.common.exception.BusinessException;
import com.oa.workflow.dto.WorkflowCommandResult;
import com.oa.workflow.service.WorkflowService;

/**
 * 采购申请业务服务（Task5.4）。
 *
 * <p>主子表写入：主表 {@code biz_purchase_apply}（单号 {@code PO-yyyyMMdd-8位hex}、归档编号
 * {@code ARC-PO-yyyyMMdd-8位hex}）与明细表 {@code biz_purchase_item}（行金额 = 数量 × 单价，服务端计算并汇总）。
 * 提交同一事务内启动 {@code purchaseFlow}：部门负责人审批 → 财务多实例会签（全部同意）→
 * 金额大于阈值时追加总经理审批。支持 {@code Idempotency-Key} 重放、数据权限分页/详情与操作日志。</p>
 */
@Service
public class PurchaseApplicationService {

    private static final int MAX_TITLE_LENGTH = 128;
    private static final int MAX_REMARK_LENGTH = 500;
    private static final int MAX_ITEM_NAME_LENGTH = 128;
    private static final int MAX_SPECIFICATION_LENGTH = 128;
    private static final int MAX_UNIT_LENGTH = 16;
    private static final int MAX_ITEM_REMARK_LENGTH = 200;
    private static final int MAX_KEYWORD_LENGTH = 64;

    private final PurchaseApplicationMapper applicationMapper;
    private final PurchaseItemMapper itemMapper;
    private final ProcurementEmployeeDirectory employeeDirectory;
    private final WorkflowService workflowService;
    private final PurchaseProperties properties;

    public PurchaseApplicationService(
            PurchaseApplicationMapper applicationMapper,
            PurchaseItemMapper itemMapper,
            ProcurementEmployeeDirectory employeeDirectory,
            WorkflowService workflowService,
            PurchaseProperties properties) {
        this.applicationMapper = applicationMapper;
        this.itemMapper = itemMapper;
        this.employeeDirectory = employeeDirectory;
        this.workflowService = workflowService;
        this.properties = properties;
    }

    /**
     * 提交采购申请：校验并汇总明细金额、解析审批人、写入主子表并同事务启动采购流程。
     *
     * <p>携带相同 {@code Idempotency-Key} 的已成功请求返回首次结果且 {@code idempotentReplay=true}，
     * 不重复写入单据或启动流程；失败请求不占用幂等键。</p>
     */
    @Transactional(rollbackFor = Exception.class)
    public PurchaseSubmitResult submit(PurchaseApplyCommand command, Long operatorId, String requestId) {
        ProcurementSupport.requireOperator(operatorId);
        String normalizedRequestId = ProcurementSupport.normalizeRequestId(requestId);
        if (normalizedRequestId != null) {
            PurchaseApplication existing =
                    applicationMapper.selectByRequesterAndRequestId(operatorId, normalizedRequestId);
            if (existing != null) {
                return new PurchaseSubmitResult(true, loadDetail(existing));
            }
        }
        if (command == null) {
            throw ProcurementSupport.badRequest("采购申请参数不能为空");
        }
        String title = ProcurementSupport.normalizeRequiredText(command.title(), MAX_TITLE_LENGTH, "采购标题");
        String remark = ProcurementSupport.normalizeOptionalText(command.remark(), MAX_REMARK_LENGTH, "采购备注");
        List<PurchaseItemCommand> rawItems = command.items();
        if (rawItems == null || rawItems.isEmpty()) {
            throw ProcurementSupport.badRequest("采购明细不能为空");
        }
        if (rawItems.size() > properties.maxItems()) {
            throw ProcurementSupport.badRequest("采购明细不能超过 " + properties.maxItems() + " 条");
        }

        LocalDateTime now = LocalDateTime.now();
        List<PurchaseItem> items = new ArrayList<>(rawItems.size());
        List<BigDecimal> amounts = new ArrayList<>(rawItems.size());
        int sortOrder = 0;
        int lineNo = 1;
        for (PurchaseItemCommand rawItem : rawItems) {
            if (rawItem == null) {
                throw ProcurementSupport.badRequest("采购明细不能为空");
            }
            String prefix = "第 " + lineNo + " 条采购明细";
            String itemName = ProcurementSupport.normalizeRequiredText(
                    rawItem.itemName(), MAX_ITEM_NAME_LENGTH, prefix + "物品名称");
            String specification = ProcurementSupport.normalizeOptionalText(
                    rawItem.specification(), MAX_SPECIFICATION_LENGTH, prefix + "规格型号");
            String unit = ProcurementSupport.normalizeRequiredText(
                    rawItem.unit(), MAX_UNIT_LENGTH, prefix + "计量单位");
            String itemRemark = ProcurementSupport.normalizeOptionalText(
                    rawItem.remark(), MAX_ITEM_REMARK_LENGTH, prefix + "备注");
            BigDecimal amount = PurchaseAmountCalculator.calculateItemAmount(rawItem.quantity(), rawItem.unitPrice());
            PurchaseItem item = new PurchaseItem();
            item.setSortOrder(sortOrder++);
            item.setItemName(itemName);
            item.setSpecification(specification);
            item.setUnit(unit);
            item.setQuantity(PurchaseAmountCalculator.normalizeQuantity(rawItem.quantity()));
            item.setUnitPrice(PurchaseAmountCalculator.normalizeUnitPrice(rawItem.unitPrice()));
            item.setAmount(amount);
            item.setRemark(itemRemark);
            item.setCreatedAt(now);
            items.add(item);
            amounts.add(amount);
            lineNo++;
        }
        BigDecimal totalAmount = PurchaseAmountCalculator.sumAndValidate(amounts);

        ProcurementEmployeeProfile employee = employeeDirectory.findActiveEmployee(operatorId)
                .orElseThrow(() -> new BusinessException(
                        ResultCode.UNAUTHORIZED, "当前用户不存在、已停用或所属部门不可用"));
        long deptApprover = ProcurementApprovers.resolveDepartmentLeader(
                employeeDirectory, employee.deptId(), operatorId, "采购流程");
        List<Long> financeApproverIds = ProcurementApprovers.resolveFinanceCountersign(
                employeeDirectory,
                operatorId,
                properties.financeRoleCode(),
                properties.minCountersignUsers(),
                properties.maxCountersignUsers());
        boolean highAmount = totalAmount.compareTo(properties.highAmountThreshold()) > 0;
        Long gmApprover = highAmount
                ? ProcurementApprovers.resolveGeneralManager(
                        employeeDirectory, operatorId, properties.gmRoleCode(), "采购申请")
                : null;

        List<String> financeApprovers = new ArrayList<>(financeApproverIds.size());
        for (Long approverId : financeApproverIds) {
            financeApprovers.add(Long.toString(approverId));
        }

        Map<String, Object> variables = new LinkedHashMap<>();
        variables.put("amount", totalAmount);
        variables.put("highAmount", highAmount);
        variables.put("title", title);
        variables.put("itemCount", items.size());
        variables.put("deptApprover", Long.toString(deptApprover));
        variables.put("financeApprovers", financeApprovers);
        variables.put("financeApproverCount", financeApprovers.size());
        if (highAmount) {
            variables.put("gmApprover", Long.toString(gmApprover));
        }

        PurchaseApplication application = new PurchaseApplication();
        String applyNo = generateApplyNo(now);
        application.setApplyNo(applyNo);
        application.setArchiveNo(generateArchiveNo(applyNo));
        application.setApplicantId(operatorId);
        application.setApplicantName(employee.displayName());
        application.setDeptId(employee.deptId());
        application.setDeptName(employee.deptName());
        application.setTitle(title);
        application.setRemark(remark);
        application.setTotalAmount(totalAmount);
        application.setStatus(PurchaseConstants.STATUS_RUNNING);
        application.setProcessDefinitionKey(properties.processDefinitionKey());
        application.setRequestId(normalizedRequestId);
        application.setDeleted(0);
        application.setCreatedBy(operatorId);
        application.setUpdatedBy(operatorId);
        application.setCreatedAt(now);
        application.setUpdatedAt(now);

        // 先插入主表：并发同幂等键在唯一键处失败，不会产生明细或流程启动等副作用。
        try {
            applicationMapper.insert(application);
        } catch (DuplicateKeyException ex) {
            throw new BusinessException(ResultCode.CONFLICT, "采购申请正在提交或幂等键冲突，请稍后重试");
        }
        if (application.getId() == null) {
            throw new IllegalStateException("采购申请主表写入后未返回主键");
        }

        for (PurchaseItem item : items) {
            item.setApplyId(application.getId());
            itemMapper.insert(item);
        }

        WorkflowCommandResult started = workflowService.startProcess(
                properties.processDefinitionKey(),
                application.getApplyNo(),
                properties.formKey(),
                properties.businessType(),
                variables,
                normalizedRequestId);
        if (started == null || started.processInstanceId() == null || started.processInstanceId().isBlank()) {
            throw new IllegalStateException("采购流程启动未返回流程实例 ID");
        }
        if (started.processEnded()) {
            throw new BusinessException(ResultCode.CONFLICT, "采购流程未产生审批任务，请检查流程定义配置");
        }
        PurchaseApplication processUpdate = new PurchaseApplication();
        processUpdate.setId(application.getId());
        processUpdate.setProcessInstanceId(started.processInstanceId());
        applicationMapper.updateById(processUpdate);
        application.setProcessInstanceId(started.processInstanceId());

        return new PurchaseSubmitResult(false, toDetail(application, items));
    }

    /**
     * 分页查询采购申请（数据权限由 {@code @DataPermission} 在 SQL 层自动过滤）。
     */
    @Transactional(readOnly = true)
    public PageResult<PurchaseApplicationSummary> page(long page, long size, String status, String keyword) {
        if (page < 1 || size < 1 || size > 100) {
            throw ProcurementSupport.badRequest("分页参数不合法：page 需大于等于 1，size 需在 1~100 之间");
        }
        String normalizedStatus = ProcurementSupport.normalizeOptionalEnum(
                status, PurchaseConstants.STATUSES, String.join("/", PurchaseConstants.STATUS_ORDER), "采购状态");
        String normalizedKeyword = ProcurementSupport.normalizeOptionalText(keyword, MAX_KEYWORD_LENGTH, "查询关键字");
        Page<PurchaseApplication> queryPage = new Page<>(page, size);
        IPage<PurchaseApplication> result = applicationMapper.selectScopedPage(
                queryPage, normalizedStatus, normalizedKeyword);
        List<PurchaseApplicationSummary> records = result.getRecords().stream()
                .map(this::toSummary)
                .toList();
        return new PageResult<>(result.getTotal(), result.getCurrent(), result.getSize(), records);
    }

    /**
     * 按数据权限查询采购申请详情（含采购明细）。
     */
    @Transactional(readOnly = true)
    public PurchaseApplicationDetail getDetail(Long id, Long operatorId) {
        ProcurementSupport.requireOperator(operatorId);
        if (id == null || id <= 0) {
            throw ProcurementSupport.badRequest("采购申请 ID 必须大于 0");
        }
        PurchaseApplication application = applicationMapper.selectScopedById(id);
        if (application == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "采购申请不存在: " + id);
        }
        return loadDetail(application);
    }

    private PurchaseApplicationDetail loadDetail(PurchaseApplication application) {
        return toDetail(application, itemMapper.selectByApplyId(application.getId()));
    }

    private PurchaseApplicationSummary toSummary(PurchaseApplication application) {
        return new PurchaseApplicationSummary(
                application.getId(),
                application.getApplyNo(),
                application.getArchiveNo(),
                application.getApplicantId(),
                application.getApplicantName(),
                application.getDeptId(),
                application.getDeptName(),
                application.getTitle(),
                PurchaseAmountCalculator.scaleAmount(application.getTotalAmount()),
                application.getStatus(),
                application.getProcessInstanceId(),
                ProcurementSupport.toInstant(application.getCreatedAt()),
                ProcurementSupport.toInstant(application.getUpdatedAt()));
    }

    private PurchaseApplicationDetail toDetail(PurchaseApplication application, List<PurchaseItem> items) {
        List<PurchaseItemView> itemViews = items.stream()
                .map(item -> new PurchaseItemView(
                        item.getId(),
                        item.getItemName(),
                        item.getSpecification(),
                        item.getUnit(),
                        PurchaseAmountCalculator.scaleAmount(item.getQuantity()),
                        PurchaseAmountCalculator.scaleAmount(item.getUnitPrice()),
                        PurchaseAmountCalculator.scaleAmount(item.getAmount()),
                        item.getRemark()))
                .toList();
        return new PurchaseApplicationDetail(
                application.getId(),
                application.getApplyNo(),
                application.getArchiveNo(),
                application.getApplicantId(),
                application.getApplicantName(),
                application.getDeptId(),
                application.getDeptName(),
                application.getTitle(),
                application.getRemark(),
                PurchaseAmountCalculator.scaleAmount(application.getTotalAmount()),
                application.getStatus(),
                application.getProcessDefinitionKey(),
                application.getProcessInstanceId(),
                ProcurementSupport.toInstant(application.getArchivedAt()),
                application.getCreatedBy(),
                application.getUpdatedBy(),
                ProcurementSupport.toInstant(application.getCreatedAt()),
                ProcurementSupport.toInstant(application.getUpdatedAt()),
                itemViews);
    }

    private static String generateApplyNo(LocalDateTime now) {
        return "PO-" + now.toLocalDate().toString().replace("-", "") + "-" + ProcurementSupport.newHexSuffix();
    }

    private static String generateArchiveNo(String applyNo) {
        return "ARC-" + applyNo;
    }
}