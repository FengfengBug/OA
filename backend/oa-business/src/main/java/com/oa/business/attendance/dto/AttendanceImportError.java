package com.oa.business.attendance.dto;

/**
 * Excel 导入的单行错误（Task7.4）。
 *
 * @param rowNumber Excel 实际行号（从 1 开始，表头为第 1 行）
 * @param message   错误原因
 */
public record AttendanceImportError(int rowNumber, String message) {
}