package com.oa.boot.controller;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;

import com.oa.boot.datascope.DataScopeService;
import com.oa.business.attendance.dto.AttendanceImportResult;
import com.oa.business.attendance.dto.AttendanceScope;
import com.oa.business.attendance.service.AttendanceExcelService;
import com.oa.common.api.Result;
import com.oa.common.api.ResultCode;
import com.oa.common.datascope.DataScopeContext;
import com.oa.common.exception.BusinessException;
import com.oa.common.log.OperationLog;
import com.oa.common.log.OperationType;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * 考勤 Excel 导入导出接口（Task7.4，EasyExcel）。
 *
 * <p>权限：模板下载、导入（含预校验）、考勤记录导出复用 {@code business:attendance:manage}；
 * 全员年假统计导出使用 {@code business:attendance:annual:stats}。所有读写均按当前用户数据范围过滤。
 * 导入与导出记录操作日志（模块“考勤管理”）。</p>
 */
@RestController
@RequestMapping("/api/v1/attendance/excel")
@Validated
@Tag(name = "考勤 Excel 导入导出", description = "考勤导入模板下载、Excel 导入（预校验/正式）、考勤记录与年假统计导出")
@SecurityRequirement(name = "bearerAuth")
public class AttendanceExcelController {

    private static final String XLSX_CONTENT_TYPE =
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
    private static final DateTimeFormatter MONTH_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM");

    private final AttendanceExcelService excelService;
    private final DataScopeService dataScopeService;

    public AttendanceExcelController(AttendanceExcelService excelService, DataScopeService dataScopeService) {
        this.excelService = excelService;
        this.dataScopeService = dataScopeService;
    }

    @GetMapping("/template")
    @PreAuthorize("hasAuthority('business:attendance:manage')")
    @Operation(summary = "下载考勤导入模板",
            description = "需要 business:attendance:manage；返回 .xlsx 模板（Sheet1 表头：员工ID、考勤日期、考勤状态、上班时间、下班时间、备注；Sheet2 填写说明）")
    public ResponseEntity<byte[]> template() {
        return excelResponse(excelService.buildTemplate(), "考勤导入模板.xlsx");
    }

    @PostMapping(value = "/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAuthority('business:attendance:manage')")
    @OperationLog(module = "考勤管理", operation = "导入考勤Excel", type = OperationType.IMPORT)
    @Operation(summary = "导入考勤 Excel",
            description = "需要 business:attendance:manage；multipart 字段 file；dryRun=true 仅逐行校验不写入，false 正式导入（已存在记录按用户+日期 upsert）；"
                    + "单次最多 2000 行，文件内重复用户+日期报错，失败行不阻断其他正确行；错误明细最多返回 200 条")
    public Result<AttendanceImportResult> importExcel(
            @AuthenticationPrincipal Jwt jwt,
            @RequestPart("file") MultipartFile file,
            @RequestParam(defaultValue = "false") boolean dryRun) {
        byte[] content;
        try {
            content = file.getBytes();
        } catch (IOException ex) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "读取上传文件失败，请重试");
        }
        return Result.ok(excelService.importExcel(
                content, file.getOriginalFilename(), dryRun, currentUserId(jwt), currentScope()));
    }

    @GetMapping("/records/export")
    @PreAuthorize("hasAuthority('business:attendance:manage')")
    @OperationLog(module = "考勤管理", operation = "导出考勤记录", type = OperationType.EXPORT)
    @Operation(summary = "导出考勤记录 Excel",
            description = "需要 business:attendance:manage；筛选参数与考勤记录分页一致（month、userId、deptId、status、keyword），按当前数据范围过滤，"
                    + "最多导出 5000 行，超出返回 400/40000；返回 .xlsx 文件")
    public ResponseEntity<byte[]> exportRecords(
            @RequestParam(required = false)
            @Parameter(description = "月份（yyyy-MM，缺省当前月）") String month,
            @RequestParam(required = false) @Positive(message = "用户 ID 必须大于 0") Long userId,
            @RequestParam(required = false) @Positive(message = "部门 ID 必须大于 0") Long deptId,
            @RequestParam(required = false) @Size(max = 16, message = "考勤状态长度不能超过 16") String status,
            @RequestParam(required = false) @Size(max = 64, message = "查询关键字长度不能超过 64") String keyword) {
        byte[] content = excelService.exportRecords(month, userId, deptId, status, keyword, currentScope());
        String fileMonth = (month == null || month.isBlank())
                ? YearMonth.now().format(MONTH_FORMAT)
                : month.trim();
        return excelResponse(content, "考勤记录-" + fileMonth + ".xlsx");
    }

    @GetMapping("/annual-leave/export")
    @PreAuthorize("hasAuthority('business:attendance:annual:stats')")
    @OperationLog(module = "考勤管理", operation = "导出年假统计", type = OperationType.EXPORT)
    @Operation(summary = "导出全员年假统计 Excel",
            description = "需要 business:attendance:annual:stats；支持 year、deptId、keyword 筛选，按当前数据范围过滤，最多导出 5000 行；"
                    + "返回 .xlsx（Sheet1 员工年假明细，Sheet2 汇总）")
    public ResponseEntity<byte[]> exportAnnualLeaveStats(
            @RequestParam(required = false) @Min(value = 2000, message = "年份必须在 2000–2100 之间")
            @Max(value = 2100, message = "年份必须在 2000–2100 之间") Integer year,
            @RequestParam(required = false) @Positive(message = "部门 ID 必须大于 0") Long deptId,
            @RequestParam(required = false) @Size(max = 64, message = "查询关键字长度不能超过 64") String keyword) {
        byte[] content = excelService.exportAnnualLeaveStats(year, deptId, keyword, currentScope());
        int safeYear = year == null ? LocalDate.now().getYear() : year;
        return excelResponse(content, "年假统计-" + safeYear + ".xlsx");
    }

    private ResponseEntity<byte[]> excelResponse(byte[] content, String fileName) {
        ContentDisposition disposition = ContentDisposition.attachment()
                .filename(fileName, StandardCharsets.UTF_8)
                .build();
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(XLSX_CONTENT_TYPE))
                .contentLength(content.length)
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .header("X-Content-Type-Options", "nosniff")
                .body(content);
    }

    private AttendanceScope currentScope() {
        DataScopeContext context = dataScopeService.currentScope();
        return new AttendanceScope(context.scope(), context.userId(), context.deptIds());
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