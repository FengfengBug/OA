package com.oa.boot.controller;

import com.oa.boot.dto.form.CreateFormDefinitionRequest;
import com.oa.business.form.dto.FormDefinitionDetail;
import com.oa.business.form.dto.FormDefinitionSummary;
import com.oa.business.form.service.FormDefinitionService;
import com.oa.common.api.PageResult;
import com.oa.common.api.Result;
import com.oa.common.api.ResultCode;
import com.oa.common.exception.BusinessException;
import com.oa.common.log.OperationLog;
import com.oa.common.log.OperationType;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 动态表单定义接口（Task5.1）：创建草稿版本、分页列表、详情、发布、按 formKey 读取已发布版本。
 *
 * <p>统一走 OA Controller + Spring Security 按钮权限，不暴露任意脚本/表达式执行能力。
 * 权限标识：查询 {@code business:form:list}、创建草稿 {@code business:form:create}、
 * 发布 {@code business:form:publish}。写操作记录操作日志，读操作不写日志。</p>
 */
@RestController
@RequestMapping("/api/v1/forms/definitions")
@Validated
@Tag(name = "动态表单定义", description = "表单定义 JSON 版本管理：创建草稿、列表/详情、发布与读取已发布版本")
@SecurityRequirement(name = "bearerAuth")
public class FormDefinitionController {

    private final FormDefinitionService formDefinitionService;

    public FormDefinitionController(FormDefinitionService formDefinitionService) {
        this.formDefinitionService = formDefinitionService;
    }

    @PostMapping
    @PreAuthorize("hasAuthority('business:form:create')")
    @OperationLog(module = "动态表单", operation = "创建表单定义草稿", type = OperationType.CREATE)
    @Operation(summary = "创建表单定义草稿版本",
            description = "需要按钮权限 business:form:create；提交 formKey、formName、description 与 schema JSON，"
                    + "服务端严格校验 schema 并规范化后保存为 DRAFT 版本，同一 formKey 每次创建版本号自动 +1；"
                    + "schema 不合法或超过 64KB 返回 400")
    public Result<FormDefinitionDetail> create(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody CreateFormDefinitionRequest request) {
        return Result.ok(formDefinitionService.createDraft(
                request.formKey(), request.formName(), request.description(), request.schema(), currentUserId(jwt)));
    }

    @GetMapping
    @PreAuthorize("hasAuthority('business:form:list')")
    @Operation(summary = "分页查询表单定义",
            description = "需要按钮权限 business:form:list；支持 formKey 精确、formName 模糊、status"
                    + "（DRAFT/PUBLISHED/ARCHIVED）过滤，按 formKey 升序、version 倒序排列；返回摘要不含完整 schema")
    public Result<PageResult<FormDefinitionSummary>> page(
            @RequestParam(defaultValue = "1") @Min(value = 1, message = "页码必须大于等于 1") int page,
            @RequestParam(defaultValue = "20") @Min(value = 1, message = "每页条数必须大于等于 1")
            @Max(value = 100, message = "每页条数不能超过 100") int size,
            @RequestParam(required = false) @Size(max = 64, message = "表单标识长度不能超过 64") String formKey,
            @RequestParam(required = false) @Size(max = 128, message = "表单名称长度不能超过 128") String formName,
            @RequestParam(required = false) @Size(max = 16, message = "状态长度不能超过 16") String status) {
        return Result.ok(formDefinitionService.pageDefinitions(page, size, formKey, formName, status));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('business:form:list')")
    @Operation(summary = "查询表单定义详情",
            description = "需要按钮权限 business:form:list；返回指定版本元数据与完整规范化 schema JSON；不存在返回 404")
    public Result<FormDefinitionDetail> detail(
            @PathVariable @Positive(message = "表单定义 ID 必须大于 0") Long id) {
        return Result.ok(formDefinitionService.getDefinition(id));
    }

    @GetMapping("/published/{formKey}")
    @PreAuthorize("hasAuthority('business:form:list')")
    @Operation(summary = "按表单标识查询当前已发布版本",
            description = "需要按钮权限 business:form:list；返回指定 formKey 当前 PUBLISHED 的版本与完整 schema，"
                    + "供前端动态表单渲染器加载；尚未发布或 formKey 不存在返回 404")
    public Result<FormDefinitionDetail> published(
            @PathVariable @Size(max = 64, message = "表单标识长度不能超过 64") String formKey) {
        return Result.ok(formDefinitionService.getPublishedByKey(formKey));
    }

    @PostMapping("/{id}/publish")
    @PreAuthorize("hasAuthority('business:form:publish')")
    @OperationLog(module = "动态表单", operation = "发布表单定义", type = OperationType.UPDATE)
    @Operation(summary = "发布表单定义版本",
            description = "需要按钮权限 business:form:publish；将指定版本置为 PUBLISHED，并把同 formKey 原先已发布版本"
                    + "归档为 ARCHIVED；重复发布已发布版本幂等；已归档版本可重新发布用于回滚；不存在返回 404")
    public Result<FormDefinitionDetail> publish(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable @Positive(message = "表单定义 ID 必须大于 0") Long id) {
        return Result.ok(formDefinitionService.publish(id, currentUserId(jwt)));
    }

    private Long currentUserId(Jwt jwt) {
        if (jwt == null || jwt.getSubject() == null || jwt.getSubject().isBlank()) {
            throw new BusinessException(ResultCode.UNAUTHORIZED, "未登录或登录已过期");
        }
        try {
            long userId = Long.parseLong(jwt.getSubject());
            if (userId <= 0) {
                throw new NumberFormatException("non-positive");
            }
            return userId;
        } catch (NumberFormatException ex) {
            throw new BusinessException(ResultCode.UNAUTHORIZED, "登录用户信息无效");
        }
    }
}