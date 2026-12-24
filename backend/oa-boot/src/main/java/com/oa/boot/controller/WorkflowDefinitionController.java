package com.oa.boot.controller;

import java.util.List;

import com.oa.boot.dto.workflow.DeployProcessRequest;
import com.oa.common.api.PageResult;
import com.oa.common.api.Result;
import com.oa.common.log.OperationLog;
import com.oa.common.log.OperationType;
import com.oa.workflow.dto.ProcessDefinitionDeployResponse;
import com.oa.workflow.dto.ProcessDefinitionItem;
import com.oa.workflow.service.ProcessDefinitionService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 流程定义管理接口：部署、分页列表、版本查询、挂起与启用。
 *
 * <p>统一走 OA Controller + Spring Security 按钮权限，不暴露 Flowable REST 接口。
 * 权限标识：查询 {@code workflow:definition:list}、部署 {@code workflow:definition:deploy}、
 * 挂起/启用 {@code workflow:definition:update}。写操作记录操作日志，部署请求不保存 BPMN 请求体。</p>
 */
@RestController
@RequestMapping("/api/v1/workflow/definitions")
@Validated
@Tag(name = "流程定义", description = "Flowable 流程定义部署、版本、启用/挂起与分页查询")
@SecurityRequirement(name = "bearerAuth")
public class WorkflowDefinitionController {

    private final ProcessDefinitionService processDefinitionService;

    public WorkflowDefinitionController(ProcessDefinitionService processDefinitionService) {
        this.processDefinitionService = processDefinitionService;
    }

    @PostMapping("/deploy")
    @PreAuthorize("hasAuthority('workflow:definition:deploy')")
    @OperationLog(module = "流程定义", operation = "部署流程定义", type = OperationType.CREATE, saveParams = false)
    @Operation(summary = "部署流程定义",
            description = "需要按钮权限 workflow:definition:deploy；提交 BPMN 2.0 XML 文本，同一流程 key 每次成功部署"
                    + "自动递增版本号；XML 不合法或未包含流程定义时返回 400 且不遗留部署")
    public Result<ProcessDefinitionDeployResponse> deploy(@Valid @RequestBody DeployProcessRequest request) {
        return Result.ok(processDefinitionService.deploy(request.name(), request.bpmnXml()));
    }

    @GetMapping
    @PreAuthorize("hasAuthority('workflow:definition:list')")
    @Operation(summary = "分页查询流程定义",
            description = "需要按钮权限 workflow:definition:list；支持按流程 key 精确、名称模糊、状态"
                    + "（ACTIVE/SUSPENDED）过滤，按流程 key 升序、版本号倒序排列")
    public Result<PageResult<ProcessDefinitionItem>> pageDefinitions(
            @RequestParam(defaultValue = "1") @Min(value = 1, message = "页码必须大于等于 1") int page,
            @RequestParam(defaultValue = "20") @Min(value = 1, message = "每页条数必须大于等于 1")
            @Max(value = 100, message = "每页条数不能超过 100") int size,
            @RequestParam(required = false) @Size(max = 64, message = "流程 key 长度不能超过 64") String key,
            @RequestParam(required = false) @Size(max = 128, message = "流程名称长度不能超过 128") String name,
            @RequestParam(required = false) @Size(max = 16, message = "状态长度不能超过 16") String status) {
        return Result.ok(processDefinitionService.pageDefinitions(page, size, key, name, status));
    }

    @GetMapping("/{key}/versions")
    @PreAuthorize("hasAuthority('workflow:definition:list')")
    @Operation(summary = "查询流程定义版本列表",
            description = "需要按钮权限 workflow:definition:list；返回指定流程 key 的全部版本，按版本号倒序；"
                    + "流程 key 不存在时返回 404")
    public Result<List<ProcessDefinitionItem>> listVersions(
            @PathVariable @Size(max = 64, message = "流程 key 长度不能超过 64") String key) {
        return Result.ok(processDefinitionService.listVersions(key));
    }

    @PostMapping("/{definitionId}/suspend")
    @PreAuthorize("hasAuthority('workflow:definition:update')")
    @OperationLog(module = "流程定义", operation = "挂起流程定义", type = OperationType.UPDATE)
    @Operation(summary = "挂起流程定义",
            description = "需要按钮权限 workflow:definition:update；仅挂起指定流程定义版本，已有流程实例继续运行，"
                    + "挂起后不允许新启动流程实例；已挂起时幂等返回")
    public Result<ProcessDefinitionItem> suspend(
            @PathVariable @Size(max = 128, message = "流程定义 ID 长度不能超过 128") String definitionId) {
        return Result.ok(processDefinitionService.suspendDefinition(definitionId));
    }

    @PostMapping("/{definitionId}/activate")
    @PreAuthorize("hasAuthority('workflow:definition:update')")
    @OperationLog(module = "流程定义", operation = "启用流程定义", type = OperationType.UPDATE)
    @Operation(summary = "启用流程定义",
            description = "需要按钮权限 workflow:definition:update；仅启用指定流程定义版本；已启用时幂等返回")
    public Result<ProcessDefinitionItem> activate(
            @PathVariable @Size(max = 128, message = "流程定义 ID 长度不能超过 128") String definitionId) {
        return Result.ok(processDefinitionService.activateDefinition(definitionId));
    }
}