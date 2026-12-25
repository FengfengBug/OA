package com.oa.boot.controller;

import java.time.LocalDate;
import java.util.List;

import com.oa.boot.dto.meeting.SaveMeetingRoomRequest;
import com.oa.collaboration.meeting.dto.MeetingRoomAvailability;
import com.oa.collaboration.meeting.dto.MeetingRoomCommand;
import com.oa.collaboration.meeting.dto.MeetingRoomView;
import com.oa.collaboration.meeting.service.MeetingRoomService;
import com.oa.common.api.Result;
import com.oa.common.api.ResultCode;
import com.oa.common.exception.BusinessException;
import com.oa.common.log.OperationLog;
import com.oa.common.log.OperationType;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 会议室资料与可用时段接口（Task7.2）。
 *
 * <p>读接口需要 {@code collaboration:meeting:room:list}（详情/可用时段也允许 {@code room:manage}）；
 * 创建/更新需要 {@code collaboration:meeting:room:manage}，并记录操作日志（模块“会议室管理”）。</p>
 */
@RestController
@RequestMapping("/api/v1/meeting-rooms")
@Validated
@Tag(name = "会议室管理", description = "会议室资料、启停维护与指定日期占用时段查询")
@SecurityRequirement(name = "bearerAuth")
public class MeetingRoomController {

    private final MeetingRoomService roomService;

    public MeetingRoomController(MeetingRoomService roomService) {
        this.roomService = roomService;
    }

    @GetMapping
    @PreAuthorize("hasAnyAuthority('collaboration:meeting:room:list', 'collaboration:meeting:room:manage')")
    @Operation(summary = "查询可用会议室", description = "返回 ENABLED 状态会议室，按排序值、ID 升序；支持名称/位置/设备关键字筛选")
    public Result<List<MeetingRoomView>> listEnabled(
            @RequestParam(required = false) @Size(max = 64, message = "查询关键字长度不能超过 64") String keyword) {
        return Result.ok(roomService.listEnabledRooms(keyword));
    }

    @GetMapping("/manage")
    @PreAuthorize("hasAuthority('collaboration:meeting:room:manage')")
    @Operation(summary = "管理端查询全部会议室", description = "返回 ENABLED 与 DISABLED 全部会议室，支持名称/位置/设备关键字筛选")
    public Result<List<MeetingRoomView>> listManage(
            @RequestParam(required = false) @Size(max = 64, message = "查询关键字长度不能超过 64") String keyword) {
        return Result.ok(roomService.listAllRooms(keyword));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('collaboration:meeting:room:list', 'collaboration:meeting:room:manage')")
    @Operation(summary = "查询会议室详情", description = "需要 room:list 或 room:manage；不存在返回 404/40400")
    public Result<MeetingRoomView> detail(
            @PathVariable @Positive(message = "会议室 ID 必须大于 0") Long id) {
        return Result.ok(roomService.getRoom(id));
    }

    @GetMapping("/{id}/availability")
    @PreAuthorize("hasAnyAuthority('collaboration:meeting:room:list', 'collaboration:meeting:room:manage')")
    @Operation(summary = "查询会议室指定日期占用时段",
            description = "返回会议室信息与指定自然日内 BOOKED 状态预约的占用时段（半开区间 [startTime, endTime)），已取消预约不占用")
    public Result<MeetingRoomAvailability> availability(
            @PathVariable @Positive(message = "会议室 ID 必须大于 0") Long id,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return Result.ok(roomService.availability(id, date));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('collaboration:meeting:room:manage')")
    @OperationLog(module = "会议室管理", operation = "新建会议室", type = OperationType.CREATE)
    @Operation(summary = "新建会议室", description = "需要按钮权限 collaboration:meeting:room:manage；名称唯一，状态缺省 ENABLED")
    public Result<MeetingRoomView> create(@AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody SaveMeetingRoomRequest request) {
        return Result.ok(roomService.createRoom(toCommand(request), currentUserId(jwt)));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('collaboration:meeting:room:manage')")
    @OperationLog(module = "会议室管理", operation = "更新会议室", type = OperationType.UPDATE)
    @Operation(summary = "更新会议室", description = "需要按钮权限 collaboration:meeting:room:manage；可修改资料、排序值与启停状态，名称不可与其他会议室重复")
    public Result<MeetingRoomView> update(@AuthenticationPrincipal Jwt jwt,
            @PathVariable @Positive(message = "会议室 ID 必须大于 0") Long id,
            @Valid @RequestBody SaveMeetingRoomRequest request) {
        return Result.ok(roomService.updateRoom(id, toCommand(request), currentUserId(jwt)));
    }

    private MeetingRoomCommand toCommand(SaveMeetingRoomRequest request) {
        return new MeetingRoomCommand(
                request.name(), request.location(), request.capacity(), request.equipment(),
                request.description(), request.status(), request.sortOrder());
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