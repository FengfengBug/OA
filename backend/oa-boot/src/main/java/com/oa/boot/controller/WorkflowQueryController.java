package com.oa.boot.controller;

import com.oa.common.api.PageResult;
import com.oa.common.api.Result;
import com.oa.workflow.dto.BusinessBindingDetail;
import com.oa.workflow.dto.CcProcessItem;
import com.oa.workflow.dto.DoneTaskItem;
import com.oa.workflow.dto.StartedProcessItem;
import com.oa.workflow.dto.TodoTaskItem;
import com.oa.workflow.dto.WorkflowDiagram;
import com.oa.workflow.dto.WorkflowTransitions;
import com.oa.workflow.service.WorkflowDiagramService;
import com.oa.workflow.service.WorkflowQueryService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 工作流查询接口：我的待办、已办、我发起的、抄送我的、业务绑定查询、流程图与流转记录查询。
 *
 * <p>待办/已办/我发起/抄送我的严格限定当前登录用户自身数据（由 JWT 解析用户 ID）；业务绑定查询按 businessKey
 * 返回业务单据最新流程绑定与启动流程变量快照，由按钮权限 {@code workflow:binding:query} 控制。
 * 流程图与流转记录查询按流程实例 ID 返回节点/连线状态与审批时间线，共用按钮权限
 * {@code workflow:instance:diagram}，仅限制接口权限、不限定必须为发起人或参与人。
 * 访问控制由按钮权限完成：{@code workflow:task:todo}、{@code workflow:task:done}、
 * {@code workflow:instance:started}、{@code workflow:instance:cc-list}、{@code workflow:binding:query}、
 * {@code workflow:instance:diagram}。
 * 分页参数统一为 {@code page>=1}、{@code 1<=size<=100}。</p>
 */
@RestController
@RequestMapping("/api/v1/workflow")
@Validated
@Tag(name = "流程查询", description = "我的待办、已办、我发起的、抄送我的分页查询、业务绑定查询、流程图与流转记录查询")
@SecurityRequirement(name = "bearerAuth")
public class WorkflowQueryController {

    private static final int MAX_INSTANCE_ID_LENGTH = 128;

    private final WorkflowQueryService workflowQueryService;
    private final WorkflowDiagramService workflowDiagramService;

    public WorkflowQueryController(
            WorkflowQueryService workflowQueryService,
            WorkflowDiagramService workflowDiagramService) {
        this.workflowQueryService = workflowQueryService;
        this.workflowDiagramService = workflowDiagramService;
    }

    @GetMapping("/tasks/todo")
    @PreAuthorize("hasAuthority('workflow:task:todo')")
    @Operation(summary = "分页查询我的待办",
            description = "需要按钮权限 workflow:task:todo；返回当前用户可办理的活动任务：当前办理人（普通任务、委派处理中的被委派人、"
                    + "加签中的原办理人）以及尚未同意的加签参与人；支持按流程定义 key 精确、业务标识模糊、任务名称模糊过滤，"
                    + "按任务创建时间倒序排列")
    public Result<PageResult<TodoTaskItem>> todo(
            @RequestParam(defaultValue = "1") @Min(value = 1, message = "页码必须大于等于 1") int page,
            @RequestParam(defaultValue = "20") @Min(value = 1, message = "每页条数必须大于等于 1")
            @Max(value = 100, message = "每页条数不能超过 100") int size,
            @RequestParam(required = false) @Size(max = 64, message = "流程 key 长度不能超过 64") String processDefinitionKey,
            @RequestParam(required = false) @Size(max = 128, message = "业务标识长度不能超过 128") String businessKey,
            @RequestParam(required = false) @Size(max = 128, message = "任务名称长度不能超过 128") String taskName) {
        return Result.ok(workflowQueryService.pageTodoTasks(page, size, processDefinitionKey, businessKey, taskName));
    }

    @GetMapping("/tasks/done")
    @PreAuthorize("hasAuthority('workflow:task:done')")
    @Operation(summary = "分页查询我的已办",
            description = "需要按钮权限 workflow:task:done；返回当前用户实际执行的同意（含加签参与人同意、委派处理完成退回）"
                    + "与驳回记录，支持按流程定义 key 精确、业务标识模糊、任务名称模糊、动作 APPROVE/REJECT 过滤，"
                    + "按操作时间倒序排列")
    public Result<PageResult<DoneTaskItem>> done(
            @RequestParam(defaultValue = "1") @Min(value = 1, message = "页码必须大于等于 1") int page,
            @RequestParam(defaultValue = "20") @Min(value = 1, message = "每页条数必须大于等于 1")
            @Max(value = 100, message = "每页条数不能超过 100") int size,
            @RequestParam(required = false) @Size(max = 64, message = "流程 key 长度不能超过 64") String processDefinitionKey,
            @RequestParam(required = false) @Size(max = 128, message = "业务标识长度不能超过 128") String businessKey,
            @RequestParam(required = false) @Size(max = 128, message = "任务名称长度不能超过 128") String taskName,
            @RequestParam(required = false) @Size(max = 16, message = "已办动作长度不能超过 16") String action) {
        return Result.ok(workflowQueryService.pageDoneTasks(
                page, size, processDefinitionKey, businessKey, taskName, action));
    }

    @GetMapping("/instances/started")
    @PreAuthorize("hasAuthority('workflow:instance:started')")
    @Operation(summary = "分页查询我发起的流程",
            description = "需要按钮权限 workflow:instance:started；返回当前用户发起的全部流程实例，支持按流程定义 key 精确、"
                    + "业务标识模糊、是否已结束 finished 过滤，按启动时间倒序排列；运行中实例附带当前活动任务")
    public Result<PageResult<StartedProcessItem>> started(
            @RequestParam(defaultValue = "1") @Min(value = 1, message = "页码必须大于等于 1") int page,
            @RequestParam(defaultValue = "20") @Min(value = 1, message = "每页条数必须大于等于 1")
            @Max(value = 100, message = "每页条数不能超过 100") int size,
            @RequestParam(required = false) @Size(max = 64, message = "流程 key 长度不能超过 64") String processDefinitionKey,
            @RequestParam(required = false) @Size(max = 128, message = "业务标识长度不能超过 128") String businessKey,
            @RequestParam(required = false) Boolean finished) {
        return Result.ok(workflowQueryService.pageStartedProcesses(
                page, size, processDefinitionKey, businessKey, finished));
    }

    @GetMapping("/instances/cc")
    @PreAuthorize("hasAuthority('workflow:instance:cc-list')")
    @Operation(summary = "分页查询抄送我的流程",
            description = "需要按钮权限 workflow:instance:cc-list；返回抄送给当前用户的流程实例，同一流程只保留最近一次抄送，"
                    + "流程结束、撤回或驳回后仍可查询；支持按流程定义 key 精确、业务标识模糊、是否已结束 finished 过滤，"
                    + "按抄送时间倒序排列")
    public Result<PageResult<CcProcessItem>> ccList(
            @RequestParam(defaultValue = "1") @Min(value = 1, message = "页码必须大于等于 1") int page,
            @RequestParam(defaultValue = "20") @Min(value = 1, message = "每页条数必须大于等于 1")
            @Max(value = 100, message = "每页条数不能超过 100") int size,
            @RequestParam(required = false) @Size(max = 64, message = "流程 key 长度不能超过 64") String processDefinitionKey,
            @RequestParam(required = false) @Size(max = 128, message = "业务标识长度不能超过 128") String businessKey,
            @RequestParam(required = false) Boolean finished) {
        return Result.ok(workflowQueryService.pageCcProcesses(
                page, size, processDefinitionKey, businessKey, finished));
    }

    @GetMapping("/business-bindings/{businessKey}")
    @PreAuthorize("hasAuthority('workflow:binding:query')")
    @Operation(summary = "按业务标识查询流程绑定",
            description = "需要按钮权限 workflow:binding:query；返回业务单据最近一次流程绑定（businessKey、业务类型、表单 key、"
                    + "流程定义/实例、发起人、流程状态、起止时间）与启动时流程变量快照；可通过 processInstanceId 精确查询历史某次发起")
    public Result<BusinessBindingDetail> businessBinding(
            @PathVariable @Size(max = 128, message = "业务标识长度不能超过 128") String businessKey,
            @RequestParam(required = false) @Size(max = 128, message = "流程实例 ID 长度不能超过 128")
            String processInstanceId) {
        return Result.ok(workflowQueryService.getBusinessBinding(businessKey, processInstanceId));
    }

    @GetMapping("/instances/{processInstanceId}/diagram")
    @PreAuthorize("hasAuthority('workflow:instance:diagram')")
    @Operation(summary = "查询流程实例流程图数据",
            description = "需要按钮权限 workflow:instance:diagram；返回流程摘要、BPMN 主流程节点状态"
                    + "（NOT_STARTED/ACTIVE/COMPLETED/TERMINATED，含访问次数、办理人、活动任务与耗时）与连线状态"
                    + "（TAKEN/NOT_TAKEN，含条件表达式、默认分支标记与流转次数），供前端 SVG 流程图渲染；"
                    + "仅限制权限，不限定必须为发起人或参与人；流程实例不存在返回 404")
    public Result<WorkflowDiagram> diagram(
            @PathVariable @Size(max = MAX_INSTANCE_ID_LENGTH, message = "流程实例 ID 长度不能超过 128")
            String processInstanceId) {
        return Result.ok(workflowDiagramService.getDiagram(processInstanceId));
    }

    @GetMapping("/instances/{processInstanceId}/transitions")
    @PreAuthorize("hasAuthority('workflow:instance:diagram')")
    @Operation(summary = "查询流程实例流转记录",
            description = "需要按钮权限 workflow:instance:diagram；返回流程摘要与按发生时间升序的审批/流转动作时间线"
                    + "（START/APPROVE/REJECT/WITHDRAW/TRANSFER/ADD_SIGN/DELEGATE/URGE/CC，含节点名称、"
                    + "操作人、目标节点名称、有效意见与发生时间）；仅限制权限，不限定必须为发起人或参与人；"
                    + "流程实例不存在返回 404")
    public Result<WorkflowTransitions> transitions(
            @PathVariable @Size(max = MAX_INSTANCE_ID_LENGTH, message = "流程实例 ID 长度不能超过 128")
            String processInstanceId) {
        return Result.ok(workflowDiagramService.getTransitions(processInstanceId));
    }
}