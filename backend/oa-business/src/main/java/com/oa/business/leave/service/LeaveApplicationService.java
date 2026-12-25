package com.oa.business.leave.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.oa.business.leave.config.LeaveProperties;
import com.oa.business.leave.dto.LeaveApplicationDetail;
import com.oa.business.leave.dto.LeaveApplicationSummary;
import com.oa.business.leave.dto.LeaveApplyCommand;
import com.oa.business.leave.dto.LeaveBalanceView;
import com.oa.business.leave.dto.LeaveCancelCommand;
import com.oa.business.leave.dto.LeaveDetailItem;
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

import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 请假申请服务（Task5.2）：主子表落库、工作日展开、年假余额冻结、流程启动与销假恢复。
 *
 * <p>余额状态机：提交年假申请时冻结（frozen += days）；审批终态由 Task5.5 审批回调监听器自动结算
 * （通过：frozen -= days, used += days；驳回/撤回：frozen -= days 释放冻结）；销假时从已用恢复
 * （used -= cancelledDays）。回调在流程命令同一事务内执行，详见 {@code docs/CALLBACK.md}。</p>
 */
@Service
public class LeaveApplicationService {

    private static final Pattern REQUEST_ID_PATTERN = Pattern.compile("^[A-Za-z0-9._:-]{1,64}$");
    private static final BigDecimal GM_THRESHOLD_DAYS = new BigDecimal("3.0");
    private static final DateTimeFormatter APPLY_NO_DATE = DateTimeFormatter.BASIC_ISO_DATE;
    private static final BigDecimal ZERO_DAYS = new BigDecimal("0.0");

    private final LeaveApplicationMapper applicationMapper;
    private final LeaveApplyDetailMapper detailMapper;
    private final LeaveBalanceMapper balanceMapper;
    private final WorkflowService workflowService;
    private final LeaveEmployeeDirectory employeeDirectory;
    private final LeaveProperties properties;

    public LeaveApplicationService(
            LeaveApplicationMapper applicationMapper,
            LeaveApplyDetailMapper detailMapper,
            LeaveBalanceMapper balanceMapper,
            WorkflowService workflowService,
            LeaveEmployeeDirectory employeeDirectory,
            LeaveProperties properties) {
        this.applicationMapper = applicationMapper;
        this.detailMapper = detailMapper;
        this.balanceMapper = balanceMapper;
        this.workflowService = workflowService;
        this.employeeDirectory = employeeDirectory;
        this.properties = properties;
    }

    /**
     * 提交请假申请：校验并展开明细，写入主子表，年假冻结额度，启动流程并回写流程实例 ID。
     *
     * <p>整个方法处于同一事务：任一步失败（包括流程启动失败）都会回滚请假单、明细与年假冻结。
     * 携带相同 {@code Idempotency-Key} 的已成功请求返回首次结果且标记 {@code idempotentReplay=true}。</p>
     */
    @Transactional(rollbackFor = Exception.class)
    public LeaveSubmitResult submit(LeaveApplyCommand command, Long operatorId, String requestId) {
        requireOperator(operatorId);
        String normalizedRequestId = normalizeRequestId(requestId);
        if (normalizedRequestId != null) {
            LeaveApplication existing =
                    applicationMapper.selectByRequesterAndRequestId(operatorId, normalizedRequestId);
            if (existing != null) {
                return new LeaveSubmitResult(true, loadDetail(existing));
            }
        }
        if (command == null) {
            throw badRequest("请假申请参数不能为空");
        }
        String leaveType = normalizeLeaveType(command.leaveType());
        String reason = normalizeRequiredText(command.reason(), 500, "请假事由");
        String contactPhone = normalizeOptionalText(command.contactPhone(), 32, "紧急联系电话");
        String handoverRemark = normalizeOptionalText(command.handoverRemark(), 500, "工作交接说明");
        String startPeriod = command.startPeriod() == null || command.startPeriod().isBlank()
                ? LeaveConstants.PERIOD_AM
                : LeaveDateCalculator.normalizePeriod(command.startPeriod(), "开始时段");
        String endPeriod = command.endPeriod() == null || command.endPeriod().isBlank()
                ? LeaveConstants.PERIOD_PM
                : LeaveDateCalculator.normalizePeriod(command.endPeriod(), "结束时段");

        List<LeaveDateCalculator.LeaveSlot> slots = LeaveDateCalculator.expand(
                command.startDate(), command.endDate(), startPeriod, endPeriod,
                properties.maxApplyDays(), properties.maxCalendarSpanDays());
        BigDecimal totalDays = sumDays(slots);

        LeaveEmployeeProfile employee = employeeDirectory.findActiveEmployee(operatorId)
                .orElseThrow(() -> new BusinessException(
                        ResultCode.UNAUTHORIZED, "当前用户不存在、已停用或所属部门不可用"));
        long deptApprover = employeeDirectory.findActiveDepartmentLeader(employee.deptId())
                .orElseThrow(() -> badRequest("所属部门未配置有效负责人，无法发起请假流程"));
        if (deptApprover == operatorId) {
            throw badRequest("申请人不能同时作为部门审批人，请联系管理员配置部门负责人");
        }

        Map<String, Object> variables = new LinkedHashMap<>();
        variables.put("leaveType", leaveType);
        variables.put("days", totalDays);
        variables.put("startDate", command.startDate().toString());
        variables.put("endDate", command.endDate().toString());
        variables.put("startPeriod", startPeriod);
        variables.put("endPeriod", endPeriod);
        variables.put("deptApprover", Long.toString(deptApprover));
        if (totalDays.compareTo(GM_THRESHOLD_DAYS) > 0) {
            long gmApprover = employeeDirectory.findActiveUserByRoleCode(properties.gmRoleCode())
                    .orElseThrow(() -> badRequest(
                            "未找到有效的总经理审批人（角色 " + properties.gmRoleCode()
                                    + "），3 天以上请假无法发起流程"));
            if (gmApprover == operatorId) {
                throw badRequest("申请人不能同时作为总经理审批人");
            }
            variables.put("gmApprover", Long.toString(gmApprover));
        }

        LocalDateTime now = LocalDateTime.now();
        LeaveApplication application = new LeaveApplication();
        application.setApplyNo(generateApplyNo(now));
        application.setApplicantId(operatorId);
        application.setApplicantName(employee.displayName());
        application.setDeptId(employee.deptId());
        application.setDeptName(employee.deptName());
        application.setLeaveType(leaveType);
        application.setStartDate(command.startDate());
        application.setEndDate(command.endDate());
        application.setStartPeriod(startPeriod);
        application.setEndPeriod(endPeriod);
        application.setTotalDays(totalDays);
        application.setReason(reason);
        application.setContactPhone(contactPhone);
        application.setHandoverRemark(handoverRemark);
        application.setStatus(LeaveConstants.STATUS_RUNNING);
        application.setProcessDefinitionKey(properties.processDefinitionKey());
        application.setRequestId(normalizedRequestId);
        application.setCancelledDays(ZERO_DAYS);
        application.setDeleted(0);
        application.setCreatedBy(operatorId);
        application.setUpdatedBy(operatorId);
        application.setCreatedAt(now);
        application.setUpdatedAt(now);

        // 先插入主表：并发同幂等键在唯一键处失败，不会产生余额冻结等副作用。
        try {
            applicationMapper.insert(application);
        } catch (DuplicateKeyException ex) {
            throw new BusinessException(ResultCode.CONFLICT, "请假申请正在提交或幂等键冲突，请稍后重试");
        }
        if (application.getId() == null) {
            throw new IllegalStateException("请假申请主表写入后未返回主键");
        }

        List<LeaveApplyDetail> detailEntities = new ArrayList<>(slots.size());
        for (LeaveDateCalculator.LeaveSlot slot : slots) {
            LeaveApplyDetail detail = new LeaveApplyDetail();
            detail.setApplyId(application.getId());
            detail.setLeaveDate(slot.leaveDate());
            detail.setPeriod(slot.period());
            detail.setDays(slot.days());
            detail.setCreatedAt(now);
            detailMapper.insert(detail);
            detailEntities.add(detail);
        }

        if (LeaveConstants.LEAVE_TYPE_ANNUAL.equals(leaveType)) {
            freezeAnnualDays(operatorId, command.startDate().getYear(), totalDays);
        }

        WorkflowCommandResult started = workflowService.startProcess(
                properties.processDefinitionKey(),
                application.getApplyNo(),
                properties.formKey(),
                properties.businessType(),
                variables,
                normalizedRequestId);
        if (started == null || started.processInstanceId() == null || started.processInstanceId().isBlank()) {
            throw new IllegalStateException("请假流程启动未返回流程实例 ID");
        }
        if (started.processEnded()) {
            throw new BusinessException(ResultCode.CONFLICT, "请假流程未产生审批任务，请检查流程定义配置");
        }
        LeaveApplication processUpdate = new LeaveApplication();
        processUpdate.setId(application.getId());
        processUpdate.setProcessInstanceId(started.processInstanceId());
        applicationMapper.updateById(processUpdate);
        application.setProcessInstanceId(started.processInstanceId());

        return new LeaveSubmitResult(false, toDetail(application, detailEntities));
    }

    /**
     * 分页查询请假申请（数据权限由 {@code @DataPermission} 在 SQL 层自动过滤）。
     */
    @Transactional(readOnly = true)
    public PageResult<LeaveApplicationSummary> page(
            long page,
            long size,
            String status,
            String leaveType,
            String keyword) {
        if (page < 1 || size < 1 || size > 100) {
            throw badRequest("分页参数不合法：page 需大于等于 1，size 需在 1~100 之间");
        }
        String normalizedStatus = normalizeOptionalStatus(status);
        String normalizedType = leaveType == null || leaveType.isBlank()
                ? null : normalizeLeaveType(leaveType);
        String normalizedKeyword = normalizeOptionalText(keyword, 64, "查询关键字");
        Page<LeaveApplication> queryPage = new Page<>(page, size);
        IPage<LeaveApplication> result = applicationMapper.selectScopedPage(
                queryPage, normalizedStatus, normalizedType, normalizedKeyword);
        List<LeaveApplicationSummary> records = result.getRecords().stream()
                .map(this::toSummary)
                .toList();
        return new PageResult<>(result.getTotal(), result.getCurrent(), result.getSize(), records);
    }

    /**
     * 按数据权限查询请假申请详情（包含逐工作日明细）。
     */
    @Transactional(readOnly = true)
    public LeaveApplicationDetail getDetail(Long id, Long operatorId) {
        requireOperator(operatorId);
        if (id == null || id <= 0) {
            throw badRequest("请假申请 ID 必须大于 0");
        }
        LeaveApplication application = applicationMapper.selectScopedById(id);
        if (application == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "请假申请不存在: " + id);
        }
        return loadDetail(application);
    }

    /**
     * 办理销假：仅申请人本人且状态为 APPROVED 的申请可办理。按实际结束边界计算已使用天数，
     * 未使用部分记为取消天数；年假申请从 used_days 原子恢复取消天数，状态置为 CLOSED。
     */
    @Transactional(rollbackFor = Exception.class)
    public LeaveApplicationDetail cancel(Long id, LeaveCancelCommand command, Long operatorId) {
        requireOperator(operatorId);
        if (id == null || id <= 0) {
            throw badRequest("请假申请 ID 必须大于 0");
        }
        LeaveApplication application = applicationMapper.selectScopedById(id);
        if (application == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "请假申请不存在: " + id);
        }
        if (!operatorId.equals(application.getApplicantId())) {
            throw new BusinessException(ResultCode.FORBIDDEN, "仅申请人本人可办理销假");
        }
        assertCancelable(application.getStatus());
        if (command == null || command.actualEndDate() == null) {
            throw badRequest("实际结束日期不能为空");
        }
        LocalDate actualEndDate = command.actualEndDate();
        if (actualEndDate.isBefore(application.getStartDate()) || actualEndDate.isAfter(application.getEndDate())) {
            throw badRequest("实际结束日期必须在请假开始日期与结束日期之间");
        }
        String actualEndPeriod = command.actualEndPeriod() == null || command.actualEndPeriod().isBlank()
                ? LeaveConstants.PERIOD_PM
                : LeaveDateCalculator.normalizePeriod(command.actualEndPeriod(), "实际结束时时段");
        String cancelReason = normalizeOptionalText(command.reason(), 500, "销假原因");

        List<LeaveApplyDetail> details = detailMapper.selectByApplyId(application.getId());
        List<LeaveDateCalculator.LeaveSlot> slots = details.stream()
                .map(item -> new LeaveDateCalculator.LeaveSlot(item.getLeaveDate(), item.getPeriod(), item.getDays()))
                .toList();
        BigDecimal takenDays = LeaveDateCalculator.calculateTakenDays(slots, actualEndDate, actualEndPeriod);
        if (takenDays.signum() <= 0) {
            throw badRequest("实际结束时间不能早于请假开始时间");
        }
        BigDecimal cancelledDays = application.getTotalDays().subtract(takenDays).setScale(1, RoundingMode.UNNECESSARY);
        if (cancelledDays.signum() <= 0) {
            throw badRequest("实际结束时间需早于原请假结束时间，无可销假天数");
        }

        LocalDateTime now = LocalDateTime.now();
        int updated = applicationMapper.closeApproved(
                application.getId(), operatorId, actualEndDate, actualEndPeriod,
                cancelledDays, cancelReason, now);
        if (updated == 0) {
            throw new BusinessException(ResultCode.CONFLICT, "请假申请状态已变更，请刷新后重试");
        }
        if (LeaveConstants.LEAVE_TYPE_ANNUAL.equals(application.getLeaveType())) {
            int restored = balanceMapper.restoreUsedDays(
                    operatorId, application.getStartDate().getYear(), cancelledDays, operatorId);
            if (restored == 0) {
                throw new BusinessException(ResultCode.CONFLICT, "年假余额状态异常，无法恢复销假天数");
            }
        }
        application.setStatus(LeaveConstants.STATUS_CLOSED);
        application.setActualEndDate(actualEndDate);
        application.setActualEndPeriod(actualEndPeriod);
        application.setCancelledDays(cancelledDays);
        application.setCancelReason(cancelReason);
        application.setCancelledAt(now);
        application.setCancelledBy(operatorId);
        application.setUpdatedBy(operatorId);
        application.setUpdatedAt(now);
        return toDetail(application, details);
    }

    /**
     * 查询当前用户的年假余额；尚未发生年假申请时按默认年度额度返回（initialized=false，不落库）。
     */
    @Transactional(readOnly = true)
    public LeaveBalanceView getMyBalance(Long userId, Integer year) {
        requireOperator(userId);
        int targetYear = year == null ? LocalDate.now().getYear() : year;
        if (targetYear < 2000 || targetYear > 2100) {
            throw badRequest("余额年度必须在 2000~2100 之间");
        }
        LeaveBalance balance = balanceMapper.selectByUserAndYear(userId, targetYear);
        if (balance == null) {
            BigDecimal total = scaleDays(properties.annualDefaultDays());
            return new LeaveBalanceView(userId, targetYear, total, ZERO_DAYS, ZERO_DAYS, total, false);
        }
        BigDecimal total = scaleDays(balance.getTotalDays());
        BigDecimal used = scaleDays(balance.getUsedDays());
        BigDecimal frozen = scaleDays(balance.getFrozenDays());
        BigDecimal available = total.subtract(used).subtract(frozen).setScale(1, RoundingMode.UNNECESSARY);
        return new LeaveBalanceView(userId, targetYear, total, used, frozen, available, true);
    }

    private void freezeAnnualDays(Long userId, int year, BigDecimal days) {
        balanceMapper.ensureBalance(userId, year, properties.annualDefaultDays(), userId);
        int affected = balanceMapper.freezeDays(userId, year, days, userId);
        if (affected == 0) {
            LeaveBalance balance = balanceMapper.selectByUserAndYearForUpdate(userId, year);
            BigDecimal available = balance == null
                    ? ZERO_DAYS
                    : scaleDays(balance.getTotalDays())
                            .subtract(scaleDays(balance.getUsedDays()))
                            .subtract(scaleDays(balance.getFrozenDays()))
                            .setScale(1, RoundingMode.UNNECESSARY);
            throw badRequest("年假余额不足：当前可用 " + available.toPlainString()
                    + " 天，本次申请 " + days.toPlainString() + " 天");
        }
    }

    private LeaveApplicationDetail loadDetail(LeaveApplication application) {
        List<LeaveApplyDetail> details = detailMapper.selectByApplyId(application.getId());
        return toDetail(application, details);
    }

    private LeaveApplicationSummary toSummary(LeaveApplication application) {
        return new LeaveApplicationSummary(
                application.getId(),
                application.getApplyNo(),
                application.getApplicantId(),
                application.getApplicantName(),
                application.getDeptId(),
                application.getDeptName(),
                application.getLeaveType(),
                application.getStartDate(),
                application.getEndDate(),
                application.getStartPeriod(),
                application.getEndPeriod(),
                scaleDays(application.getTotalDays()),
                application.getStatus(),
                application.getProcessInstanceId(),
                scaleDays(application.getCancelledDays()),
                toInstant(application.getCreatedAt()),
                toInstant(application.getUpdatedAt()));
    }

    private LeaveApplicationDetail toDetail(LeaveApplication application, List<LeaveApplyDetail> details) {
        List<LeaveDetailItem> items = details.stream()
                .map(item -> new LeaveDetailItem(
                        item.getLeaveDate(),
                        item.getPeriod(),
                        scaleDays(item.getDays()),
                        item.getRemark()))
                .toList();
        return new LeaveApplicationDetail(
                application.getId(),
                application.getApplyNo(),
                application.getApplicantId(),
                application.getApplicantName(),
                application.getDeptId(),
                application.getDeptName(),
                application.getLeaveType(),
                application.getStartDate(),
                application.getEndDate(),
                application.getStartPeriod(),
                application.getEndPeriod(),
                scaleDays(application.getTotalDays()),
                application.getReason(),
                application.getContactPhone(),
                application.getHandoverRemark(),
                application.getStatus(),
                application.getProcessDefinitionKey(),
                application.getProcessInstanceId(),
                application.getActualEndDate(),
                application.getActualEndPeriod(),
                scaleDays(application.getCancelledDays()),
                application.getCancelReason(),
                toInstant(application.getCancelledAt()),
                application.getCancelledBy(),
                application.getCreatedBy(),
                application.getUpdatedBy(),
                toInstant(application.getCreatedAt()),
                toInstant(application.getUpdatedAt()),
                items);
    }

    private static void assertCancelable(String status) {
        if (LeaveConstants.STATUS_CLOSED.equals(status)) {
            throw new BusinessException(ResultCode.CONFLICT, "请假申请已销假，不能重复办理");
        }
        if (LeaveConstants.STATUS_RUNNING.equals(status)) {
            throw new BusinessException(ResultCode.CONFLICT, "请假申请尚未审批通过，不能办理销假");
        }
        if (!LeaveConstants.STATUS_APPROVED.equals(status)) {
            throw new BusinessException(ResultCode.CONFLICT, "当前状态的请假申请不能办理销假");
        }
    }

    private static BigDecimal sumDays(List<LeaveDateCalculator.LeaveSlot> slots) {
        BigDecimal total = ZERO_DAYS;
        for (LeaveDateCalculator.LeaveSlot slot : slots) {
            total = total.add(slot.days());
        }
        return total.setScale(1, RoundingMode.UNNECESSARY);
    }

    private static String generateApplyNo(LocalDateTime now) {
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 8).toUpperCase(Locale.ROOT);
        return "LV-" + APPLY_NO_DATE.format(now.toLocalDate()) + "-" + suffix;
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

    private static String normalizeLeaveType(String leaveType) {
        if (leaveType == null || leaveType.isBlank()) {
            throw badRequest("请假类型不能为空");
        }
        String normalized = leaveType.trim().toUpperCase(Locale.ROOT);
        if (!LeaveConstants.LEAVE_TYPES.contains(normalized)) {
            throw badRequest("请假类型只支持 " + String.join("/", LeaveConstants.LEAVE_TYPE_ORDER));
        }
        return normalized;
    }

    private static String normalizeOptionalStatus(String status) {
        if (status == null || status.isBlank()) {
            return null;
        }
        String normalized = status.trim().toUpperCase(Locale.ROOT);
        if (!LeaveConstants.LEAVE_STATUSES.contains(normalized)) {
            throw badRequest("请假状态只支持 " + String.join("/", LeaveConstants.LEAVE_STATUS_ORDER));
        }
        return normalized;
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

    private static BigDecimal scaleDays(BigDecimal value) {
        return value == null ? ZERO_DAYS : value.setScale(1, RoundingMode.UNNECESSARY);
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