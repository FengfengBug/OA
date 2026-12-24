package com.oa.boot.controller;

import com.oa.boot.dto.workflow.AddSignRequest;
import com.oa.boot.dto.workflow.ApproveTaskRequest;
import com.oa.boot.dto.workflow.DelegateTaskRequest;
import com.oa.boot.dto.workflow.RejectTaskRequest;
import com.oa.boot.dto.workflow.SendCcRequest;
import com.oa.boot.dto.workflow.StartProcessRequest;
import com.oa.boot.dto.workflow.TransferTaskRequest;
import com.oa.boot.dto.workflow.UrgeTaskRequest;
import com.oa.boot.dto.workflow.WithdrawProcessRequest;
import com.oa.common.api.Result;
import com.oa.common.log.OperationLog;
import com.oa.common.log.OperationType;
import com.oa.workflow.dto.WorkflowCcResult;
import com.oa.workflow.dto.WorkflowCommandResult;
import com.oa.workflow.service.WorkflowService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 工作流运行期执行接口：启动、撤回、抄送、同意、驳回、转办、加签、委派、催办。
 *
 * <p>统一走 OA Controller + Spring Security 按钮权限 + 操作日志，不暴露 Flowable REST 接口。
 * 所有写命令支持可选请求头 {@code Idempotency-Key}（1~64 位字母、数字、点、下划线、冒号、短横线）；
 * 同一操作人重复提交相同请求（相同幂等键或自然幂等键在有效期内）时返回首次执行结果并标记
 * {@code idempotentReplay=true}。任务归属、发起人校验、并发互斥锁与幂等存储由
 * {@link WorkflowService} 统一完成。</p>
 */
@RestController
@RequestMapping("/api/v1/workflow")
@Validated
@Tag(name = "流程执行", description = "流程实例启动/撤回与审批任务同意/驳回/转办/加签/委派/催办")
@SecurityRequirement(name = "bearerAuth")
public class WorkflowExecutionController {

    private static final String IDEMPOTENCY_HEADER = "Idempotency-Key";

    private final WorkflowService workflowService;

    public WorkflowExecutionController(WorkflowService workflowService) {
        this.workflowService = workflowService;
    }

    @PostMapping("/instances")
    @PreAuthorize("hasAuthority('workflow:instance:start')")
    @OperationLog(module = "流程执行", operation = "启动流程", type = OperationType.CREATE)
    @Operation(summary = "启动流程实例",
            description = "需要按钮权限 workflow:instance:start；提交流程定义 key、业务标识 businessKey、可选表单标识、业务类型与业务变量；"
                    + "自动写入发起人、部门、角色、businessKey、formKey 等标准流程变量，并落库业务绑定与流程变量快照；"
                    + "同一业务标识存在运行中实例时返回 409")
    public Result<WorkflowCommandResult> start(
            @Valid @RequestBody StartProcessRequest request,
            @Parameter(description = "可选幂等键；同一操作人相同幂等键在有效期内重放首次结果")
            @RequestHeader(value = IDEMPOTENCY_HEADER, required = false) String idempotencyKey) {
        return Result.ok(workflowService.startProcess(
                request.processDefinitionKey(), request.businessKey(), request.formKey(),
                request.businessType(), request.variables(), idempotencyKey));
    }

    @PostMapping("/instances/{processInstanceId}/withdraw")
    @PreAuthorize("hasAuthority('workflow:instance:withdraw')")
    @OperationLog(module = "流程执行", operation = "撤回流程", type = OperationType.UPDATE)
    @Operation(summary = "撤回流程实例",
            description = "需要按钮权限 workflow:instance:withdraw；仅流程发起人可撤回运行中的流程实例，"
                    + "撤回会删除运行实例并保留历史记录与撤回评论；重复撤回返回幂等重放结果")
    public Result<WorkflowCommandResult> withdraw(
            @PathVariable @Size(max = 128, message = "流程实例 ID 长度不能超过 128") String processInstanceId,
            @Parameter(description = "可选幂等键")
            @RequestHeader(value = IDEMPOTENCY_HEADER, required = false) String idempotencyKey,
            @Valid @RequestBody(required = false) WithdrawProcessRequest request) {
        String reason = request == null ? null : request.reason();
        return Result.ok(workflowService.withdraw(processInstanceId, reason, idempotencyKey));
    }

    @PostMapping("/instances/{processInstanceId}/cc")
    @PreAuthorize("hasAuthority('workflow:instance:cc')")
    @OperationLog(module = "流程执行", operation = "抄送流程", type = OperationType.UPDATE)
    @Operation(summary = "抄送流程实例",
            description = "需要按钮权限 workflow:instance:cc；将运行中的流程实例抄送 1~20 名启用用户，不能抄送给自己；"
                    + "同一流程对同一接收人只写入一次抄送记录，重复抄送返回幂等结果；流程结束、撤回或驳回后不可再抄送")
    public Result<WorkflowCcResult> cc(
            @PathVariable @Size(max = 128, message = "流程实例 ID 长度不能超过 128") String processInstanceId,
            @Parameter(description = "可选幂等键")
            @RequestHeader(value = IDEMPOTENCY_HEADER, required = false) String idempotencyKey,
            @Valid @RequestBody SendCcRequest request) {
        return Result.ok(workflowService.cc(
                processInstanceId, request.users(), request.comment(), idempotencyKey));
    }

    @PostMapping("/tasks/{taskId}/approve")
    @PreAuthorize("hasAuthority('workflow:task:approve')")
    @OperationLog(module = "流程执行", operation = "同意审批任务", type = OperationType.UPDATE)
    @Operation(summary = "同意审批任务",
            description = "需要按钮权限 workflow:task:approve；普通任务由当前办理人同意并推进流程；"
                    + "加签任务仅全部参与人同意后才推进；委派任务由被委派人同意后退回原办理人确认")
    public Result<WorkflowCommandResult> approve(
            @PathVariable @Size(max = 128, message = "任务 ID 长度不能超过 128") String taskId,
            @Parameter(description = "可选幂等键")
            @RequestHeader(value = IDEMPOTENCY_HEADER, required = false) String idempotencyKey,
            @Valid @RequestBody(required = false) ApproveTaskRequest request) {
        String comment = request == null ? null : request.comment();
        return Result.ok(workflowService.approve(taskId, comment, idempotencyKey));
    }

    @PostMapping("/tasks/{taskId}/reject")
    @PreAuthorize("hasAuthority('workflow:task:reject')")
    @OperationLog(module = "流程执行", operation = "驳回审批任务", type = OperationType.UPDATE)
    @Operation(summary = "驳回审批任务",
            description = "需要按钮权限 workflow:task:reject；指定 targetNode（当前流程定义中的用户任务节点 ID）时"
                    + "驳回到该节点重新办理；不指定 targetNode 时终止流程实例并保留驳回评论")
    public Result<WorkflowCommandResult> reject(
            @PathVariable @Size(max = 128, message = "任务 ID 长度不能超过 128") String taskId,
            @Parameter(description = "可选幂等键")
            @RequestHeader(value = IDEMPOTENCY_HEADER, required = false) String idempotencyKey,
            @Valid @RequestBody(required = false) RejectTaskRequest request) {
        String targetNode = request == null ? null : request.targetNode();
        String comment = request == null ? null : request.comment();
        return Result.ok(workflowService.reject(taskId, targetNode, comment, idempotencyKey));
    }

    @PostMapping("/tasks/{taskId}/transfer")
    @PreAuthorize("hasAuthority('workflow:task:transfer')")
    @OperationLog(module = "流程执行", operation = "转办审批任务", type = OperationType.UPDATE)
    @Operation(summary = "转办审批任务",
            description = "需要按钮权限 workflow:task:transfer；仅当前办理人可转办，任务办理人永久变更为目标启用用户；"
                    + "委派处理中或存在待处理加签的任务不能转办")
    public Result<WorkflowCommandResult> transfer(
            @PathVariable @Size(max = 128, message = "任务 ID 长度不能超过 128") String taskId,
            @Parameter(description = "可选幂等键")
            @RequestHeader(value = IDEMPOTENCY_HEADER, required = false) String idempotencyKey,
            @Valid @RequestBody TransferTaskRequest request) {
        return Result.ok(workflowService.transfer(
                taskId, request.targetUser(), request.comment(), idempotencyKey));
    }

    @PostMapping("/tasks/{taskId}/add-sign")
    @PreAuthorize("hasAuthority('workflow:task:add-sign')")
    @OperationLog(module = "流程执行", operation = "加签审批任务", type = OperationType.UPDATE)
    @Operation(summary = "加签审批任务",
            description = "需要按钮权限 workflow:task:add-sign；仅当前办理人可加签 1~20 名启用用户；"
                    + "加签后原办理人与全部加签人共同同意后任务才推进，任一参与人可查看待同意列表并驳回")
    public Result<WorkflowCommandResult> addSign(
            @PathVariable @Size(max = 128, message = "任务 ID 长度不能超过 128") String taskId,
            @Parameter(description = "可选幂等键")
            @RequestHeader(value = IDEMPOTENCY_HEADER, required = false) String idempotencyKey,
            @Valid @RequestBody AddSignRequest request) {
        return Result.ok(workflowService.addSign(
                taskId, request.users(), request.comment(), idempotencyKey));
    }

    @PostMapping("/tasks/{taskId}/delegate")
    @PreAuthorize("hasAuthority('workflow:task:delegate')")
    @OperationLog(module = "流程执行", operation = "委派审批任务", type = OperationType.UPDATE)
    @Operation(summary = "委派审批任务",
            description = "需要按钮权限 workflow:task:delegate；仅当前办理人可委派给启用用户；"
                    + "被委派人同意后退回原办理人确认，被委派人也可直接驳回；委派处理中的任务不能再转办/加签/委派")
    public Result<WorkflowCommandResult> delegate(
            @PathVariable @Size(max = 128, message = "任务 ID 长度不能超过 128") String taskId,
            @Parameter(description = "可选幂等键")
            @RequestHeader(value = IDEMPOTENCY_HEADER, required = false) String idempotencyKey,
            @Valid @RequestBody DelegateTaskRequest request) {
        return Result.ok(workflowService.delegate(
                taskId, request.targetUser(), request.comment(), idempotencyKey));
    }

    @PostMapping("/tasks/{taskId}/urge")
    @PreAuthorize("hasAuthority('workflow:task:urge')")
    @OperationLog(module = "流程执行", operation = "催办审批任务", type = OperationType.OTHER)
    @Operation(summary = "催办审批任务",
            description = "需要按钮权限 workflow:task:urge；流程发起人、当前办理人或加签人可催办活动任务；"
                    + "催办写入 Flowable 评论并累加任务催办次数，同一操作人 60 秒内重复催办幂等重放")
    public Result<WorkflowCommandResult> urge(
            @PathVariable @Size(max = 128, message = "任务 ID 长度不能超过 128") String taskId,
            @Parameter(description = "可选幂等键")
            @RequestHeader(value = IDEMPOTENCY_HEADER, required = false) String idempotencyKey,
            @Valid @RequestBody(required = false) UrgeTaskRequest request) {
        String message = request == null ? null : request.message();
        return Result.ok(workflowService.urge(taskId, message, idempotencyKey));
    }
}