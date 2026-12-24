package com.oa.business.callback;

import java.time.LocalDateTime;

import com.oa.business.leave.config.LeaveProperties;
import com.oa.business.leave.entity.LeaveApplication;
import com.oa.business.leave.mapper.LeaveApplicationMapper;
import com.oa.business.leave.mapper.LeaveBalanceMapper;
import com.oa.business.leave.service.LeaveConstants;
import com.oa.common.api.ResultCode;
import com.oa.common.exception.BusinessException;
import com.oa.workflow.event.WorkflowProcessEndedEvent;

import org.springframework.stereotype.Component;

/**
 * 请假审批回调处理器（Task5.5）。
 *
 * <p>流程终态更新业务单据状态；年假类型同步结算余额：</p>
 * <ul>
 *   <li>全部审批通过（COMPLETED → APPROVED）：冻结天数转已使用天数（frozen_days -= days, used_days += days）；</li>
 *   <li>驳回终止/发起人撤回（REJECTED/WITHDRAWN）：释放冻结天数（frozen_days -= days），可用额度恢复；</li>
 *   <li>非年假类型（病假/事假等）只更新状态，不触碰余额；</li>
 *   <li>找不到申请或申请已非 RUNNING 时幂等忽略；余额不足以结算/释放时抛出 409 冲突，回滚整个审批命令。</li>
 * </ul>
 */
@Component
public class LeaveProcessCallbackHandler extends AbstractBusinessProcessCallbackHandler {

    private final LeaveApplicationMapper applicationMapper;
    private final LeaveBalanceMapper balanceMapper;

    public LeaveProcessCallbackHandler(
            LeaveApplicationMapper applicationMapper,
            LeaveBalanceMapper balanceMapper,
            LeaveProperties properties) {
        super(properties.businessType(), properties.formKey(), properties.processDefinitionKey());
        this.applicationMapper = applicationMapper;
        this.balanceMapper = balanceMapper;
    }

    @Override
    public void handle(WorkflowProcessEndedEvent event) {
        String targetStatus = ProcessCallbackSupport.resolveTargetStatus(event.finalStatus());
        if (!ProcessCallbackSupport.isSupportedTargetStatus(targetStatus)) {
            return;
        }
        LeaveApplication application = applicationMapper.selectByApplyNoAndProcessInstanceId(
                event.businessKey(), event.processInstanceId());
        if (application == null || !LeaveConstants.STATUS_RUNNING.equals(application.getStatus())) {
            return;
        }
        Long operatorId = ProcessCallbackSupport.resolveOperator(event.operatorId(), application.getApplicantId());
        LocalDateTime now = ProcessCallbackSupport.resolveNow(event.occurredAt());
        int updated = applicationMapper.finishRunning(
                application.getId(), event.processInstanceId(), targetStatus, operatorId, now);
        if (updated == 0) {
            return;
        }
        if (!LeaveConstants.LEAVE_TYPE_ANNUAL.equals(application.getLeaveType())) {
            return;
        }
        int year = application.getStartDate().getYear();
        int balanceUpdated = LeaveConstants.STATUS_APPROVED.equals(targetStatus)
                ? balanceMapper.settleFrozenDays(
                        application.getApplicantId(), year, application.getTotalDays(), operatorId)
                : balanceMapper.releaseFrozenDays(
                        application.getApplicantId(), year, application.getTotalDays(), operatorId);
        if (balanceUpdated == 0) {
            String message = LeaveConstants.STATUS_APPROVED.equals(targetStatus)
                    ? "年假余额状态异常，无法结算审批通过的冻结天数"
                    : "年假余额状态异常，无法释放驳回或撤回的冻结天数";
            throw new BusinessException(ResultCode.CONFLICT, message);
        }
    }
}