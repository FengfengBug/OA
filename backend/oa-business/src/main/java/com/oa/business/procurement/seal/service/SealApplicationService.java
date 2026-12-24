package com.oa.business.procurement.seal.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.oa.business.procurement.config.SealProperties;
import com.oa.business.procurement.seal.dto.SealApplicationDetail;
import com.oa.business.procurement.seal.dto.SealApplicationSummary;
import com.oa.business.procurement.seal.dto.SealApplyCommand;
import com.oa.business.procurement.seal.dto.SealSubmitResult;
import com.oa.business.procurement.seal.entity.SealApplication;
import com.oa.business.procurement.seal.mapper.SealApplicationMapper;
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
 * 用印申请业务服务（Task5.4）。
 *
 * <p>写入主表 {@code biz_seal_apply}（单号 {@code SL-yyyyMMdd-8位hex}、归档编号
 * {@code ARC-SL-yyyyMMdd-8位hex}），同事务启动 {@code sealFlow}：部门负责人审批 →
 * 财务多实例会签（全部同意）→ 合同金额大于阈值时追加总经理审批。支持 {@code Idempotency-Key} 重放、
 * 数据权限分页/详情与操作日志。</p>
 */
@Service
public class SealApplicationService {

    private static final int MAX_TITLE_LENGTH = 128;
    private static final int MAX_DOCUMENT_NAME_LENGTH = 128;
    private static final int MAX_COUNTERPARTY_LENGTH = 128;
    private static final int MAX_REMARK_LENGTH = 500;
    private static final int MAX_KEYWORD_LENGTH = 64;
    private static final int MIN_YEAR = 2000;
    private static final int MAX_YEAR = 2100;

    private final SealApplicationMapper applicationMapper;
    private final ProcurementEmployeeDirectory employeeDirectory;
    private final WorkflowService workflowService;
    private final SealProperties properties;

    public SealApplicationService(
            SealApplicationMapper applicationMapper,
            ProcurementEmployeeDirectory employeeDirectory,
            WorkflowService workflowService,
            SealProperties properties) {
        this.applicationMapper = applicationMapper;
        this.employeeDirectory = employeeDirectory;
        this.workflowService = workflowService;
        this.properties = properties;
    }

    /**
     * 提交用印申请：校验字段与金额、解析审批人、写入主表并同事务启动用印流程。
     */
    @Transactional(rollbackFor = Exception.class)
    public SealSubmitResult submit(SealApplyCommand command, Long operatorId, String requestId) {
        ProcurementSupport.requireOperator(operatorId);
        String normalizedRequestId = ProcurementSupport.normalizeRequestId(requestId);
        if (normalizedRequestId != null) {
            SealApplication existing =
                    applicationMapper.selectByRequesterAndRequestId(operatorId, normalizedRequestId);
            if (existing != null) {
                return new SealSubmitResult(true, toDetail(existing));
            }
        }
        if (command == null) {
            throw ProcurementSupport.badRequest("用印申请参数不能为空");
        }
        String title = ProcurementSupport.normalizeRequiredText(command.title(), MAX_TITLE_LENGTH, "用印标题");
        String sealType = normalizeSealType(command.sealType());
        String documentName = ProcurementSupport.normalizeRequiredText(
                command.documentName(), MAX_DOCUMENT_NAME_LENGTH, "用印文件名称");
        Integer copies = normalizeCopies(command.copies());
        LocalDateTime now = LocalDateTime.now();
        LocalDate today = now.toLocalDate();
        LocalDate useDate = normalizeUseDate(command.useDate(), today);
        BigDecimal contractAmount = SealAmountCalculator.normalizeContractAmount(command.contractAmount());
        String counterparty = ProcurementSupport.normalizeOptionalText(
                command.counterparty(), MAX_COUNTERPARTY_LENGTH, "合同相对方");
        String remark = ProcurementSupport.normalizeOptionalText(command.remark(), MAX_REMARK_LENGTH, "用印备注");

        ProcurementEmployeeProfile employee = employeeDirectory.findActiveEmployee(operatorId)
                .orElseThrow(() -> new BusinessException(
                        ResultCode.UNAUTHORIZED, "当前用户不存在、已停用或所属部门不可用"));
        long deptApprover = ProcurementApprovers.resolveDepartmentLeader(
                employeeDirectory, employee.deptId(), operatorId, "用印流程");
        List<Long> financeApproverIds = ProcurementApprovers.resolveFinanceCountersign(
                employeeDirectory,
                operatorId,
                properties.financeRoleCode(),
                properties.minCountersignUsers(),
                properties.maxCountersignUsers());
        boolean highAmount = contractAmount.compareTo(properties.highAmountThreshold()) > 0;
        Long gmApprover = highAmount
                ? ProcurementApprovers.resolveGeneralManager(
                        employeeDirectory, operatorId, properties.gmRoleCode(), "用印申请")
                : null;

        List<String> financeApprovers = new ArrayList<>(financeApproverIds.size());
        for (Long approverId : financeApproverIds) {
            financeApprovers.add(Long.toString(approverId));
        }
        Map<String, Object> variables = new LinkedHashMap<>();
        variables.put("amount", contractAmount);
        variables.put("highAmount", highAmount);
        variables.put("title", title);
        variables.put("sealType", sealType);
        variables.put("documentName", documentName);
        variables.put("copies", copies);
        variables.put("deptApprover", Long.toString(deptApprover));
        variables.put("financeApprovers", financeApprovers);
        variables.put("financeApproverCount", financeApprovers.size());
        if (highAmount) {
            variables.put("gmApprover", Long.toString(gmApprover));
        }

        SealApplication application = new SealApplication();
        String applyNo = generateApplyNo(now);
        application.setApplyNo(applyNo);
        application.setArchiveNo(generateArchiveNo(applyNo));
        application.setApplicantId(operatorId);
        application.setApplicantName(employee.displayName());
        application.setDeptId(employee.deptId());
        application.setDeptName(employee.deptName());
        application.setTitle(title);
        application.setSealType(sealType);
        application.setDocumentName(documentName);
        application.setCopies(copies);
        application.setUseDate(useDate);
        application.setContractAmount(contractAmount);
        application.setCounterparty(counterparty);
        application.setRemark(remark);
        application.setStatus(SealConstants.STATUS_RUNNING);
        application.setProcessDefinitionKey(properties.processDefinitionKey());
        application.setRequestId(normalizedRequestId);
        application.setDeleted(0);
        application.setCreatedBy(operatorId);
        application.setUpdatedBy(operatorId);
        application.setCreatedAt(now);
        application.setUpdatedAt(now);

        try {
            applicationMapper.insert(application);
        } catch (DuplicateKeyException ex) {
            throw new BusinessException(ResultCode.CONFLICT, "用印申请正在提交或幂等键冲突，请稍后重试");
        }
        if (application.getId() == null) {
            throw new IllegalStateException("用印申请主表写入后未返回主键");
        }

        WorkflowCommandResult started = workflowService.startProcess(
                properties.processDefinitionKey(),
                application.getApplyNo(),
                properties.formKey(),
                properties.businessType(),
                variables,
                normalizedRequestId);
        if (started == null || started.processInstanceId() == null || started.processInstanceId().isBlank()) {
            throw new IllegalStateException("用印流程启动未返回流程实例 ID");
        }
        if (started.processEnded()) {
            throw new BusinessException(ResultCode.CONFLICT, "用印流程未产生审批任务，请检查流程定义配置");
        }
        SealApplication processUpdate = new SealApplication();
        processUpdate.setId(application.getId());
        processUpdate.setProcessInstanceId(started.processInstanceId());
        applicationMapper.updateById(processUpdate);
        application.setProcessInstanceId(started.processInstanceId());

        return new SealSubmitResult(false, toDetail(application));
    }

    /**
     * 分页查询用印申请（数据权限由 {@code @DataPermission} 在 SQL 层自动过滤）。
     */
    @Transactional(readOnly = true)
    public PageResult<SealApplicationSummary> page(
            long page, long size, String status, String sealType, String keyword) {
        if (page < 1 || size < 1 || size > 100) {
            throw ProcurementSupport.badRequest("分页参数不合法：page 需大于等于 1，size 需在 1~100 之间");
        }
        String normalizedStatus = ProcurementSupport.normalizeOptionalEnum(
                status, SealConstants.STATUSES, String.join("/", SealConstants.STATUS_ORDER), "用印状态");
        String normalizedSealType = ProcurementSupport.normalizeOptionalEnum(
                sealType, SealConstants.SEAL_TYPES, String.join("/", SealConstants.SEAL_TYPE_ORDER), "用印类型");
        String normalizedKeyword = ProcurementSupport.normalizeOptionalText(keyword, MAX_KEYWORD_LENGTH, "查询关键字");
        Page<SealApplication> queryPage = new Page<>(page, size);
        IPage<SealApplication> result = applicationMapper.selectScopedPage(
                queryPage, normalizedStatus, normalizedSealType, normalizedKeyword);
        List<SealApplicationSummary> records = result.getRecords().stream()
                .map(this::toSummary)
                .toList();
        return new PageResult<>(result.getTotal(), result.getCurrent(), result.getSize(), records);
    }

    /**
     * 按数据权限查询用印申请详情。
     */
    @Transactional(readOnly = true)
    public SealApplicationDetail getDetail(Long id, Long operatorId) {
        ProcurementSupport.requireOperator(operatorId);
        if (id == null || id <= 0) {
            throw ProcurementSupport.badRequest("用印申请 ID 必须大于 0");
        }
        SealApplication application = applicationMapper.selectScopedById(id);
        if (application == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "用印申请不存在: " + id);
        }
        return toDetail(application);
    }

    private static String normalizeSealType(String sealType) {
        if (sealType == null || sealType.isBlank()) {
            throw ProcurementSupport.badRequest("用印类型不能为空");
        }
        return ProcurementSupport.normalizeOptionalEnum(
                sealType, SealConstants.SEAL_TYPES,
                String.join("/", SealConstants.SEAL_TYPE_ORDER), "用印类型");
    }

    private Integer normalizeCopies(Integer copies) {
        if (copies == null) {
            throw ProcurementSupport.badRequest("用印份数不能为空");
        }
        if (copies < 1 || copies > properties.maxCopies()) {
            throw ProcurementSupport.badRequest("用印份数必须在 1~" + properties.maxCopies() + " 之间");
        }
        return copies;
    }

    private static LocalDate normalizeUseDate(LocalDate useDate, LocalDate today) {
        if (useDate == null) {
            throw ProcurementSupport.badRequest("用印日期不能为空");
        }
        int year = useDate.getYear();
        if (year < MIN_YEAR || year > MAX_YEAR) {
            throw ProcurementSupport.badRequest("用印日期年份必须在 2000~2100 之间");
        }
        if (useDate.isBefore(today)) {
            throw ProcurementSupport.badRequest("用印日期不能早于今天");
        }
        return useDate;
    }

    private SealApplicationSummary toSummary(SealApplication application) {
        return new SealApplicationSummary(
                application.getId(),
                application.getApplyNo(),
                application.getArchiveNo(),
                application.getApplicantId(),
                application.getApplicantName(),
                application.getDeptId(),
                application.getDeptName(),
                application.getTitle(),
                application.getSealType(),
                application.getDocumentName(),
                application.getCopies(),
                SealAmountCalculator.scaleAmount(application.getContractAmount()),
                application.getStatus(),
                application.getProcessInstanceId(),
                ProcurementSupport.toInstant(application.getCreatedAt()),
                ProcurementSupport.toInstant(application.getUpdatedAt()));
    }

    private SealApplicationDetail toDetail(SealApplication application) {
        return new SealApplicationDetail(
                application.getId(),
                application.getApplyNo(),
                application.getArchiveNo(),
                application.getApplicantId(),
                application.getApplicantName(),
                application.getDeptId(),
                application.getDeptName(),
                application.getTitle(),
                application.getSealType(),
                application.getDocumentName(),
                application.getCopies(),
                application.getUseDate(),
                SealAmountCalculator.scaleAmount(application.getContractAmount()),
                application.getCounterparty(),
                application.getRemark(),
                application.getStatus(),
                application.getProcessDefinitionKey(),
                application.getProcessInstanceId(),
                ProcurementSupport.toInstant(application.getArchivedAt()),
                application.getCreatedBy(),
                application.getUpdatedBy(),
                ProcurementSupport.toInstant(application.getCreatedAt()),
                ProcurementSupport.toInstant(application.getUpdatedAt()));
    }

    private static String generateApplyNo(LocalDateTime now) {
        return "SL-" + now.toLocalDate().toString().replace("-", "") + "-" + ProcurementSupport.newHexSuffix();
    }

    private static String generateArchiveNo(String applyNo) {
        return "ARC-" + applyNo;
    }
}