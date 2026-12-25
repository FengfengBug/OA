package com.oa.business.attendance.dto;

import java.util.List;

/**
 * Excel 导入结果（Task7.4）。
 *
 * @param dryRun          是否为预校验（不写入数据库）
 * @param totalRows       解析到的数据行数（不含表头与空行）
 * @param successCount    校验/导入成功行数
 * @param failureCount    失败行数
 * @param errorsTruncated 错误明细是否被截断（最多返回 {@code 200} 条）
 * @param errors          错误明细（按行号升序）
 */
public record AttendanceImportResult(
        boolean dryRun,
        int totalRows,
        int successCount,
        int failureCount,
        boolean errorsTruncated,
        List<AttendanceImportError> errors) {

    public AttendanceImportResult {
        errors = errors == null ? List.of() : List.copyOf(errors);
    }
}