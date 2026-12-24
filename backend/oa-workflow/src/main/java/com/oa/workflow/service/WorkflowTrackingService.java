package com.oa.workflow.service;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.oa.common.api.PageResult;
import com.oa.workflow.entity.BizApprovalRecord;
import com.oa.workflow.entity.WorkflowBusinessBinding;
import com.oa.workflow.entity.WorkflowProcessVariable;
import com.oa.workflow.mapper.BizApprovalRecordMapper;
import com.oa.workflow.mapper.WorkflowBusinessBindingMapper;
import com.oa.workflow.mapper.WorkflowProcessVariableMapper;

import org.springframework.stereotype.Service;

/**
 * 工作流追踪持久化服务（Task4.5）：业务单据绑定、流程变量快照与业务侧审批记录。
 *
 * <p>设计要点：</p>
 * <ul>
 *   <li>所有写方法均由 {@link WorkflowService} 在同一事务内调用，与 Flowable 命令同提交/同回滚；
 *       幂等重放或自然幂等（如重复抄送）不写新记录。</li>
 *   <li>绑定表每次成功启动写入一条，同一 businessKey 重新发起会新增记录，默认读取最新一条。</li>
 *   <li>流程变量表保存启动时全部变量（标准变量 + 业务变量）快照，数值按十进制文本精确保存。</li>
 *   <li>审批记录覆盖全部命令；已办分页直接对 {@code biz_approval_record} 做 SQL 分页与过滤，
 *       只筛选 {@code action IN ('APPROVE','REJECT')} 且操作人为当前用户的记录。</li>
 * </ul>
 */
@Service
public class WorkflowTrackingService {

    private static final int MAX_VALUE_TEXT_LENGTH = 2000;

    private final WorkflowBusinessBindingMapper bindingMapper;
    private final WorkflowProcessVariableMapper variableMapper;
    private final BizApprovalRecordMapper approvalRecordMapper;

    public WorkflowTrackingService(
            WorkflowBusinessBindingMapper bindingMapper,
            WorkflowProcessVariableMapper variableMapper,
            BizApprovalRecordMapper approvalRecordMapper) {
        this.bindingMapper = bindingMapper;
        this.variableMapper = variableMapper;
        this.approvalRecordMapper = approvalRecordMapper;
    }

    // ---------------------------------------------------------------------
    // 写入（与 Flowable 命令同事务）
    // ---------------------------------------------------------------------

    /**
     * 记录流程启动：写入业务绑定、流程变量快照与 START 审批记录。
     */
    public void recordStart(StartBindingCommand command) {
        WorkflowBusinessBinding binding = new WorkflowBusinessBinding();
        binding.setBusinessKey(command.businessKey());
        binding.setBusinessType(command.businessType());
        binding.setFormKey(command.formKey());
        binding.setProcessDefinitionId(command.processDefinitionId());
        binding.setProcessDefinitionKey(command.processDefinitionKey());
        binding.setProcessInstanceId(command.processInstanceId());
        binding.setProcessStatus(command.processStatus());
        binding.setInitiatorId(command.initiatorId());
        binding.setInitiatorName(command.initiatorName());
        binding.setInitiatorDeptId(command.initiatorDeptId());
        binding.setStartedAt(toLocalDateTime(command.startedAt()));
        binding.setFinishedAt(toLocalDateTime(command.finishedAt()));
        bindingMapper.insert(binding);

        Map<String, Object> variables = command.variables() == null ? Map.of() : command.variables();
        Map<String, Object> sorted = new TreeMap<>(variables);
        for (Map.Entry<String, Object> entry : sorted.entrySet()) {
            EncodedValue encoded = encodeValue(entry.getKey(), entry.getValue());
            WorkflowProcessVariable row = new WorkflowProcessVariable();
            row.setProcessInstanceId(command.processInstanceId());
            row.setBusinessKey(command.businessKey());
            row.setVariableKey(entry.getKey());
            row.setVariableType(encoded.type());
            row.setValueText(encoded.text());
            variableMapper.insert(row);
        }

        ApprovalActionCommand start = new ApprovalActionCommand(
                command.processInstanceId(), command.processDefinitionId(), command.processDefinitionKey(),
                command.businessKey(), null, null, null,
                WorkflowConstants.ACTION_START, command.processStatus(), command.initiatorId(),
                null, null, null, null, command.startedAt());
        recordAction(start);
    }

    /**
     * 追加一条业务侧审批记录。
     */
    public void recordAction(ApprovalActionCommand command) {
        BizApprovalRecord record = new BizApprovalRecord();
        record.setProcessInstanceId(command.processInstanceId());
        record.setProcessDefinitionId(command.processDefinitionId());
        record.setProcessDefinitionKey(command.processDefinitionKey());
        record.setBusinessKey(command.businessKey());
        record.setTaskId(command.taskId());
        record.setTaskName(clip(command.taskName(), 255));
        record.setTaskDefinitionKey(clip(command.taskDefinitionKey(), 128));
        record.setAction(command.action());
        record.setResultStatus(command.resultStatus());
        record.setOperatorId(command.operatorId());
        record.setTargetUserId(command.targetUserId());
        record.setTargetNode(command.targetNode());
        record.setCommentId(command.commentId());
        record.setCommentText(command.commentText());
        record.setOccurredAt(toLocalDateTime(command.occurredAt()));
        approvalRecordMapper.insert(record);
    }

    /**
     * 刷新绑定记录的流程状态；流程结束时同时写入结束时间。找不到绑定时不抛错（幂等兼容旧数据）。
     */
    public void updateProcessStatus(String processInstanceId, String processStatus, Instant finishedAt) {
        if (processInstanceId == null || processStatus == null) {
            return;
        }
        var update = Wrappers.<WorkflowBusinessBinding>lambdaUpdate()
                .eq(WorkflowBusinessBinding::getProcessInstanceId, processInstanceId)
                .set(WorkflowBusinessBinding::getProcessStatus, processStatus);
        if (finishedAt != null) {
            update.set(WorkflowBusinessBinding::getFinishedAt, toLocalDateTime(finishedAt));
        }
        bindingMapper.update(null, update);
    }

    // ---------------------------------------------------------------------
    // 查询
    // ---------------------------------------------------------------------

    /**
     * 按业务标识与表单标识查找最近一次绑定，用于三参启动重载解析流程定义 key。
     */
    public Optional<WorkflowBusinessBinding> findLatestBindingByBusinessAndForm(String businessKey, String formKey) {
        if (businessKey == null || formKey == null) {
            return Optional.empty();
        }
        WorkflowBusinessBinding binding = bindingMapper.selectOne(
                Wrappers.<WorkflowBusinessBinding>lambdaQuery()
                        .eq(WorkflowBusinessBinding::getBusinessKey, businessKey)
                        .eq(WorkflowBusinessBinding::getFormKey, formKey)
                        .orderByDesc(WorkflowBusinessBinding::getId)
                        .last("LIMIT 1"));
        return Optional.ofNullable(binding);
    }

    /**
     * 查询业务绑定：指定 processInstanceId 时精确定位该次流程实例，否则返回该业务标识最新一条绑定。
     */
    public Optional<WorkflowBusinessBinding> findBinding(String businessKey, String processInstanceId) {
        var query = Wrappers.<WorkflowBusinessBinding>lambdaQuery()
                .eq(WorkflowBusinessBinding::getBusinessKey, businessKey);
        if (processInstanceId != null) {
            query.eq(WorkflowBusinessBinding::getProcessInstanceId, processInstanceId);
        }
        query.orderByDesc(WorkflowBusinessBinding::getId).last("LIMIT 1");
        return Optional.ofNullable(bindingMapper.selectOne(query));
    }

    /**
     * 读取某流程实例的流程变量快照，按变量类型还原为 String/Boolean/Long/BigDecimal。
     */
    public Map<String, Object> listVariables(String processInstanceId) {
        if (processInstanceId == null) {
            return new LinkedHashMap<>();
        }
        List<WorkflowProcessVariable> rows = variableMapper.selectList(
                Wrappers.<WorkflowProcessVariable>lambdaQuery()
                        .eq(WorkflowProcessVariable::getProcessInstanceId, processInstanceId)
                        .orderByAsc(WorkflowProcessVariable::getVariableKey)
                        .orderByAsc(WorkflowProcessVariable::getId));
        Map<String, Object> result = new LinkedHashMap<>();
        if (rows == null) {
            return result;
        }
        for (WorkflowProcessVariable row : rows) {
            if (row == null || row.getVariableKey() == null) {
                continue;
            }
            result.put(row.getVariableKey(), decodeValue(row.getVariableType(), row.getValueText()));
        }
        return result;
    }

    /**
     * 读取某流程实例的全部审批记录，按操作时间升序、记录 ID 升序（用于流转记录时间线）。
     */
    public List<BizApprovalRecord> listApprovalRecords(String processInstanceId) {
        if (processInstanceId == null) {
            return List.of();
        }
        List<BizApprovalRecord> rows = approvalRecordMapper.selectList(
                Wrappers.<BizApprovalRecord>lambdaQuery()
                        .eq(BizApprovalRecord::getProcessInstanceId, processInstanceId)
                        .orderByAsc(BizApprovalRecord::getOccurredAt)
                        .orderByAsc(BizApprovalRecord::getId));
        return rows == null ? List.of() : List.copyOf(rows);
    }

    /**
     * 按操作人、动作（APPROVE/REJECT）与流程/任务过滤条件对审批记录做 SQL 分页，按操作时间倒序、记录 ID 倒序。
     */
    public PageResult<BizApprovalRecord> pageDoneRecords(long operatorId, int page, int size,
            String processDefinitionKey, String businessKey, String taskName, List<String> actions) {
        if (actions == null || actions.isEmpty()) {
            return PageResult.of(0L, page, size, List.of());
        }
        Page<BizApprovalRecord> pageRequest = new Page<>(page, size, true);
        var query = Wrappers.<BizApprovalRecord>lambdaQuery()
                .eq(BizApprovalRecord::getOperatorId, operatorId)
                .in(BizApprovalRecord::getAction, actions)
                .eq(processDefinitionKey != null, BizApprovalRecord::getProcessDefinitionKey, processDefinitionKey)
                .like(businessKey != null, BizApprovalRecord::getBusinessKey, businessKey)
                .like(taskName != null, BizApprovalRecord::getTaskName, taskName)
                .orderByDesc(BizApprovalRecord::getOccurredAt)
                .orderByDesc(BizApprovalRecord::getId);
        Page<BizApprovalRecord> result = approvalRecordMapper.selectPage(pageRequest, query);
        if (result == null) {
            return PageResult.of(0L, page, size, List.of());
        }
        List<BizApprovalRecord> records = result.getRecords() == null ? List.of() : result.getRecords();
        return PageResult.of(result.getTotal(), page, size, records);
    }

    // ---------------------------------------------------------------------
    // 变量编码/解码与时间转换
    // ---------------------------------------------------------------------

    private EncodedValue encodeValue(String key, Object value) {
        if (value == null) {
            throw new IllegalArgumentException("流程变量值不能为空: " + key);
        }
        if (value instanceof String text) {
            if (text.length() > MAX_VALUE_TEXT_LENGTH) {
                throw new IllegalArgumentException("流程变量字符串长度超过快照上限: " + key);
            }
            return new EncodedValue(WorkflowProcessVariable.TYPE_STRING, text);
        }
        if (value instanceof Boolean bool) {
            return new EncodedValue(WorkflowProcessVariable.TYPE_BOOLEAN, Boolean.toString(bool));
        }
        if (value instanceof List<?> list) {
            if (list.isEmpty()) {
                throw new IllegalArgumentException("流程变量列表不能为空: " + key);
            }
            List<String> items = new ArrayList<>(list.size());
            for (Object item : list) {
                if (!(item instanceof String text) || text.isBlank()) {
                    throw new IllegalArgumentException("不支持的流程变量列表元素类型: " + key);
                }
                if (text.indexOf(',') >= 0 || text.indexOf('\n') >= 0 || text.indexOf('\r') >= 0) {
                    throw new IllegalArgumentException("流程变量列表元素不能包含逗号或换行: " + key);
                }
                items.add(text);
            }
            String text = String.join(",", items);
            if (text.length() > MAX_VALUE_TEXT_LENGTH) {
                throw new IllegalArgumentException("流程变量列表长度超过快照上限: " + key);
            }
            return new EncodedValue(WorkflowProcessVariable.TYPE_LIST, text);
        }
        if (value instanceof Number number) {
            String text = formatNumber(key, number);
            if (text.length() > MAX_VALUE_TEXT_LENGTH) {
                throw new IllegalArgumentException("流程变量数字长度超过快照上限: " + key);
            }
            return new EncodedValue(WorkflowProcessVariable.TYPE_NUMBER, text);
        }
        throw new IllegalArgumentException("不支持的流程变量类型: " + key + " -> " + value.getClass().getName());
    }

    private String formatNumber(String key, Number number) {
        if (number instanceof Float || number instanceof Double) {
            double raw = number.doubleValue();
            if (!Double.isFinite(raw)) {
                throw new IllegalArgumentException("流程变量必须为有限数字: " + key);
            }
        }
        BigDecimal decimal;
        if (number instanceof BigDecimal bigDecimal) {
            decimal = bigDecimal;
        } else {
            try {
                decimal = new BigDecimal(number.toString());
            } catch (NumberFormatException ex) {
                throw new IllegalArgumentException("流程变量数字格式不合法: " + key, ex);
            }
        }
        if (decimal.compareTo(BigDecimal.ZERO) == 0) {
            return "0";
        }
        return decimal.stripTrailingZeros().toPlainString();
    }

    private Object decodeValue(String type, String text) {
        if (text == null) {
            return null;
        }
        if (WorkflowProcessVariable.TYPE_BOOLEAN.equals(type)) {
            return Boolean.parseBoolean(text);
        }
        if (WorkflowProcessVariable.TYPE_NUMBER.equals(type)) {
            return parseNumber(text);
        }
        if (WorkflowProcessVariable.TYPE_LIST.equals(type)) {
            if (text.isEmpty()) {
                return List.of();
            }
            return List.of(text.split(",", -1));
        }
        return text;
    }

    private Object parseNumber(String text) {
        if (text.matches("-?\\d+")) {
            try {
                return Long.parseLong(text);
            } catch (NumberFormatException ignored) {
                // 超出 long 范围时退化为 BigDecimal 精确保存
            }
        }
        try {
            return new BigDecimal(text);
        } catch (NumberFormatException ex) {
            return text;
        }
    }

    private String clip(String value, int maxLength) {
        if (value == null || value.length() <= maxLength) {
            return value;
        }
        return value.substring(0, maxLength);
    }

    private LocalDateTime toLocalDateTime(Instant instant) {
        return instant == null ? null : LocalDateTime.ofInstant(instant, ZoneId.systemDefault());
    }

    private Instant toInstant(LocalDateTime time) {
        return time == null ? null : time.atZone(ZoneId.systemDefault()).toInstant();
    }

    /**
     * 供查询服务将数据库时间转换为接口时间。
     */
    public Instant toInstantForQuery(LocalDateTime time) {
        return toInstant(time);
    }

    /**
     * 流程启动写入参数。
     */
    public record StartBindingCommand(
            String businessKey,
            String businessType,
            String formKey,
            String processDefinitionId,
            String processDefinitionKey,
            String processInstanceId,
            String processStatus,
            long initiatorId,
            String initiatorName,
            Long initiatorDeptId,
            Map<String, Object> variables,
            Instant startedAt,
            Instant finishedAt) {
    }

    /**
     * 审批记录写入参数。
     */
    public record ApprovalActionCommand(
            String processInstanceId,
            String processDefinitionId,
            String processDefinitionKey,
            String businessKey,
            String taskId,
            String taskName,
            String taskDefinitionKey,
            String action,
            String resultStatus,
            long operatorId,
            Long targetUserId,
            String targetNode,
            String commentId,
            String commentText,
            Instant occurredAt) {
    }

    private record EncodedValue(String type, String text) {
    }
}