package com.oa.boot.controller;

import com.oa.boot.dto.announcement.SaveAnnouncementRequest;
import com.oa.boot.dto.announcement.WithdrawAnnouncementRequest;
import com.oa.boot.service.RbacQueryService;
import com.oa.collaboration.notice.dto.AnnouncementCommand;
import com.oa.collaboration.notice.dto.AnnouncementDetail;
import com.oa.collaboration.notice.dto.AnnouncementManageSummary;
import com.oa.collaboration.notice.dto.AnnouncementOverview;
import com.oa.collaboration.notice.dto.AnnouncementReadAllResult;
import com.oa.collaboration.notice.dto.AnnouncementReadResult;
import com.oa.collaboration.notice.dto.AnnouncementRecipient;
import com.oa.collaboration.notice.dto.AnnouncementStats;
import com.oa.collaboration.notice.dto.AnnouncementSummary;
import com.oa.collaboration.notice.service.AnnouncementService;
import com.oa.common.api.PageResult;
import com.oa.common.api.Result;
import com.oa.common.api.ResultCode;
import com.oa.common.exception.BusinessException;
import com.oa.common.log.OperationLog;
import com.oa.common.log.OperationType;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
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
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 公告通知接口（Task7.1）：公告草稿/发布/下架/删除、阅读列表与详情、已读标记/一键已读、管理列表与已读/未读统计。
 *
 * <p>权限标识：阅读与标记已读 {@code collaboration:announcement:list}；管理列表
 * {@code collaboration:announcement:manage}；新建/编辑/发布(含下架)/删除分别使用
 * {@code create/update/publish/delete}；统计与接收人明细使用 {@code stats}。
 * 写操作记录操作日志（模块“公告管理”），读操作不写日志；草稿对无管理权限用户返回 404。</p>
 */
@RestController
@RequestMapping("/api/v1/announcements")
@Validated
@Tag(name = "公告通知", description = "公告草稿、发布/下架、已读标记与已读/未读统计")
@SecurityRequirement(name = "bearerAuth")
public class AnnouncementController {

    private static final String PERMISSION_LIST = "collaboration:announcement:list";
    private static final String PERMISSION_MANAGE = "collaboration:announcement:manage";

    private final AnnouncementService announcementService;
    private final RbacQueryService rbacQueryService;

    public AnnouncementController(AnnouncementService announcementService, RbacQueryService rbacQueryService) {
        this.announcementService = announcementService;
        this.rbacQueryService = rbacQueryService;
    }

    // ---------------------------------------------------------------------
    // 阅读端
    // ---------------------------------------------------------------------

    @GetMapping
    @PreAuthorize("hasAuthority('collaboration:announcement:list')")
    @Operation(summary = "分页查询已发布公告",
            description = "需要按钮权限 collaboration:announcement:list；仅返回已发布公告，置顶优先、发布时间倒序；"
                    + "支持 category、priority、readStatus（ALL/READ/UNREAD）与 keyword（编号/标题/摘要/正文）筛选；"
                    + "每条返回当前用户已读状态")
    public Result<PageResult<AnnouncementSummary>> page(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(defaultValue = "1") @Min(value = 1, message = "页码必须大于等于 1") int page,
            @RequestParam(defaultValue = "10") @Min(value = 1, message = "每页条数必须大于等于 1")
            @Max(value = 100, message = "每页条数不能超过 100") int size,
            @RequestParam(required = false) @Size(max = 16, message = "公告分类长度不能超过 16") String category,
            @RequestParam(required = false) @Size(max = 16, message = "公告优先级长度不能超过 16") String priority,
            @RequestParam(required = false) @Size(max = 16, message = "已读筛选长度不能超过 16") String readStatus,
            @RequestParam(required = false) @Size(max = 64, message = "查询关键字长度不能超过 64") String keyword) {
        return Result.ok(announcementService.pagePublished(
                page, size, category, priority, readStatus, keyword, currentUserId(jwt)));
    }

    @GetMapping("/overview")
    @PreAuthorize("hasAuthority('collaboration:announcement:list')")
    @Operation(summary = "当前用户公告概览",
            description = "需要按钮权限 collaboration:announcement:list；返回已发布公告总数、当前用户已读数/未读数与未读紧急公告数")
    public Result<AnnouncementOverview> overview(@AuthenticationPrincipal Jwt jwt) {
        return Result.ok(announcementService.overview(currentUserId(jwt)));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('collaboration:announcement:list', 'collaboration:announcement:manage')")
    @Operation(summary = "查询公告详情",
            description = "需要 collaboration:announcement:list 或 manage；已发布公告对登录读者可见，草稿/已下架公告仅 manage 权限可见，"
                    + "否则返回 404；返回正文与当前用户已读状态")
    public Result<AnnouncementDetail> detail(@AuthenticationPrincipal Jwt jwt,
            @PathVariable @Positive(message = "公告 ID 必须大于 0") Long id) {
        Long userId = currentUserId(jwt);
        boolean canManage = rbacQueryService.hasPermission(PERMISSION_MANAGE);
        return Result.ok(announcementService.detail(id, userId, canManage));
    }

    @PostMapping("/{id}/read")
    @PreAuthorize("hasAuthority('collaboration:announcement:list')")
    @Operation(summary = "标记公告已读",
            description = "需要按钮权限 collaboration:announcement:list；仅已发布公告可标记；幂等：已读时返回首次已读时间且 alreadyRead=true")
    public Result<AnnouncementReadResult> markRead(@AuthenticationPrincipal Jwt jwt,
            @PathVariable @Positive(message = "公告 ID 必须大于 0") Long id) {
        return Result.ok(announcementService.markRead(id, currentUserId(jwt)));
    }

    @PostMapping("/read-all")
    @PreAuthorize("hasAuthority('collaboration:announcement:list')")
    @Operation(summary = "全部标为已读",
            description = "需要按钮权限 collaboration:announcement:list；为当前用户补齐全部已发布公告的已读回执，返回本次新标记数量与操作后未读数（0）")
    public Result<AnnouncementReadAllResult> markAllRead(@AuthenticationPrincipal Jwt jwt) {
        return Result.ok(announcementService.markAllRead(currentUserId(jwt)));
    }

    // ---------------------------------------------------------------------
    // 管理端
    // ---------------------------------------------------------------------

    @PostMapping
    @PreAuthorize("hasAuthority('collaboration:announcement:create')")
    @OperationLog(module = "公告管理", operation = "新建公告草稿", type = OperationType.CREATE)
    @Operation(summary = "新建公告草稿",
            description = "需要按钮权限 collaboration:announcement:create；创建 DRAFT 状态草稿并生成公告编号 AN-yyyyMMdd-8位十六进制；"
                    + "记录发布人快照；草稿对普通读者不可见")
    public Result<AnnouncementDetail> create(@AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody SaveAnnouncementRequest request) {
        return Result.ok(announcementService.create(toCommand(request), currentUserId(jwt)));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('collaboration:announcement:update')")
    @OperationLog(module = "公告管理", operation = "编辑公告草稿", type = OperationType.UPDATE)
    @Operation(summary = "编辑公告草稿",
            description = "需要按钮权限 collaboration:announcement:update；仅 DRAFT 状态可编辑，非草稿或不存在/已删除返回 409/404")
    public Result<AnnouncementDetail> update(@AuthenticationPrincipal Jwt jwt,
            @PathVariable @Positive(message = "公告 ID 必须大于 0") Long id,
            @Valid @RequestBody SaveAnnouncementRequest request) {
        return Result.ok(announcementService.update(id, toCommand(request), currentUserId(jwt)));
    }

    @PostMapping("/{id}/publish")
    @PreAuthorize("hasAuthority('collaboration:announcement:publish')")
    @OperationLog(module = "公告管理", operation = "发布公告", type = OperationType.UPDATE)
    @Operation(summary = "发布公告",
            description = "需要按钮权限 collaboration:announcement:publish；仅 DRAFT 可发布；写入发布时间并自动记录发布操作人已读回执；"
                    + "事务提交后向所有启用用户推送 SSE 实时公告通知（排除操作人）")
    public Result<AnnouncementDetail> publish(@AuthenticationPrincipal Jwt jwt,
            @PathVariable @Positive(message = "公告 ID 必须大于 0") Long id) {
        return Result.ok(announcementService.publish(id, currentUserId(jwt)));
    }

    @PostMapping("/{id}/withdraw")
    @PreAuthorize("hasAuthority('collaboration:announcement:publish')")
    @OperationLog(module = "公告管理", operation = "下架公告", type = OperationType.UPDATE)
    @Operation(summary = "下架公告",
            description = "需要按钮权限 collaboration:announcement:publish；仅 PUBLISHED 可下架，记录下架时间/操作人/原因（可选）；"
                    + "下架后普通阅读列表不再展示，已读统计仍保留")
    public Result<AnnouncementDetail> withdraw(@AuthenticationPrincipal Jwt jwt,
            @PathVariable @Positive(message = "公告 ID 必须大于 0") Long id,
            @Valid @RequestBody(required = false) WithdrawAnnouncementRequest request) {
        String reason = request == null ? null : request.reason();
        return Result.ok(announcementService.withdraw(id, reason, currentUserId(jwt)));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('collaboration:announcement:delete')")
    @OperationLog(module = "公告管理", operation = "删除公告草稿", type = OperationType.DELETE)
    @Operation(summary = "删除公告草稿",
            description = "需要按钮权限 collaboration:announcement:delete；仅 DRAFT 状态可逻辑删除，已发布/已下架返回 409")
    public Result<Void> delete(@AuthenticationPrincipal Jwt jwt,
            @PathVariable @Positive(message = "公告 ID 必须大于 0") Long id) {
        announcementService.delete(id, currentUserId(jwt));
        return Result.ok(null, "公告草稿已删除");
    }

    @GetMapping("/manage")
    @PreAuthorize("hasAuthority('collaboration:announcement:manage')")
    @Operation(summary = "管理端分页查询公告",
            description = "需要按钮权限 collaboration:announcement:manage；返回全部未删除公告（草稿/已发布/已下架），"
                    + "支持 status、category、priority、keyword（编号/标题/摘要/发布人）筛选；每条附带接收人总数、已读数、未读数与已读率")
    public Result<PageResult<AnnouncementManageSummary>> managePage(
            @RequestParam(defaultValue = "1") @Min(value = 1, message = "页码必须大于等于 1") int page,
            @RequestParam(defaultValue = "10") @Min(value = 1, message = "每页条数必须大于等于 1")
            @Max(value = 100, message = "每页条数不能超过 100") int size,
            @RequestParam(required = false) @Size(max = 16, message = "公告状态长度不能超过 16") String status,
            @RequestParam(required = false) @Size(max = 16, message = "公告分类长度不能超过 16") String category,
            @RequestParam(required = false) @Size(max = 16, message = "公告优先级长度不能超过 16") String priority,
            @RequestParam(required = false) @Size(max = 64, message = "查询关键字长度不能超过 64") String keyword) {
        return Result.ok(announcementService.managePage(page, size, status, category, priority, keyword));
    }

    @GetMapping("/{id}/stats")
    @PreAuthorize("hasAuthority('collaboration:announcement:stats')")
    @Operation(summary = "查询公告已读/未读统计",
            description = "需要按钮权限 collaboration:announcement:stats；草稿返回 409，已发布/已下架可查；"
                    + "接收人 = 当前启用且未删除用户，返回总数/已读数/未读数/已读百分比（两位小数）")
    public Result<AnnouncementStats> stats(@PathVariable @Positive(message = "公告 ID 必须大于 0") Long id) {
        return Result.ok(announcementService.stats(id));
    }

    @GetMapping("/{id}/readers")
    @PreAuthorize("hasAuthority('collaboration:announcement:stats')")
    @Operation(summary = "分页查询公告接收人已读状态",
            description = "需要按钮权限 collaboration:announcement:stats；按 readStatus（ALL/READ/UNREAD）与 keyword（用户名/姓名/部门名）"
                    + "筛选启用且未删除用户，未读优先、已读按时间倒序返回")
    public Result<PageResult<AnnouncementRecipient>> readers(
            @PathVariable @Positive(message = "公告 ID 必须大于 0") Long id,
            @RequestParam(defaultValue = "1") @Min(value = 1, message = "页码必须大于等于 1") int page,
            @RequestParam(defaultValue = "20") @Min(value = 1, message = "每页条数必须大于等于 1")
            @Max(value = 100, message = "每页条数不能超过 100") int size,
            @RequestParam(required = false) @Size(max = 16, message = "已读筛选长度不能超过 16") String readStatus,
            @RequestParam(required = false) @Size(max = 64, message = "查询关键字长度不能超过 64") String keyword) {
        return Result.ok(announcementService.recipients(id, page, size, readStatus, keyword));
    }

    private AnnouncementCommand toCommand(SaveAnnouncementRequest request) {
        return new AnnouncementCommand(
                request.title(), request.category(), request.priority(),
                request.pinned(), request.summary(), request.content());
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