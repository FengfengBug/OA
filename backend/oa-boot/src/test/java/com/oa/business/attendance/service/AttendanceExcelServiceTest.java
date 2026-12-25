package com.oa.business.attendance.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.alibaba.excel.EasyExcel;
import com.oa.business.attendance.dto.AnnualLeaveStatRow;
import com.oa.business.attendance.dto.AnnualLeaveStatsSummary;
import com.oa.business.attendance.dto.AnnualLeaveStatsView;
import com.oa.business.attendance.dto.AttendanceImportResult;
import com.oa.business.attendance.dto.AttendanceRecordCommand;
import com.oa.business.attendance.dto.AttendanceRecordView;
import com.oa.business.attendance.dto.AttendanceScope;
import com.oa.common.api.ResultCode;
import com.oa.common.datascope.DataScopeType;
import com.oa.common.exception.BusinessException;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * 考勤 Excel 导入导出单元测试（Task7.4，使用真实 EasyExcel 读写内存工作簿）。
 */
class AttendanceExcelServiceTest {

    private static final long OPERATOR_ID = 1L;
    private static final AttendanceScope ALL_SCOPE = new AttendanceScope(DataScopeType.ALL, OPERATOR_ID, List.of());
    private static final List<String> TEMPLATE_HEADERS =
            List.of("员工ID", "考勤日期", "考勤状态", "上班时间", "下班时间", "备注");

    private AttendanceService attendanceService;
    private AttendanceExcelService excelService;

    @BeforeEach
    void setUp() {
        attendanceService = mock(AttendanceService.class);
        excelService = new AttendanceExcelService(attendanceService);
    }

    @Test
    void templateContainsHeadersAndInstructions() {
        byte[] template = excelService.buildTemplate();

        assertThat(template).isNotEmpty();
        assertThat(template[0]).isEqualTo((byte) 'P');
        assertThat(template[1]).isEqualTo((byte) 'K');
        List<Map<Integer, String>> headerRows = readRows(template, 0, 0);
        assertThat(headerRows).hasSize(1);
        for (int i = 0; i < TEMPLATE_HEADERS.size(); i++) {
            assertThat(cell(headerRows.get(0), i)).isEqualTo(TEMPLATE_HEADERS.get(i));
        }
        List<Map<Integer, String>> instructions = readRows(template, 1, 0);
        assertThat(instructions.size()).isGreaterThanOrEqualTo(9);
        assertThat(instructions.stream().map(row -> cell(row, 0)).toList())
                .anyMatch(line -> line.contains("填写说明"))
                .anyMatch(line -> line.contains("单次最多导入 2000 行"))
                .anyMatch(line -> line.contains("校验（不写入）"));
    }

    @Test
    void dryRunValidatesRowsAndReportsPerRowErrors() {
        // 前两行通过，后续调用的合法行抛出业务异常
        doNothing()
                .doNothing()
                .doThrow(new BusinessException(ResultCode.BAD_REQUEST, "考勤日期不能晚于今天"))
                .when(attendanceService).validateManualRecord(any(), eq(OPERATOR_ID), eq(ALL_SCOPE));

        List<List<String>> data = List.of(
                List.of("1001", "2026-12-01", "NORMAL", "09:00", "18:00", "正常上班"),
                List.of("1001", "2026-12-02", "迟到", "9:20", "18:05", "堵车"),
                List.of("abc", "2026-12-03", "NORMAL", "09:00", "18:00", ""),
                List.of("1001", "2026-12-04", "FOO", "09:00", "18:00", ""),
                List.of("", "2026-12-05", "NORMAL", "09:00", "18:00", ""),
                List.of("1001", "2026-12-06", "NORMAL", "09:00", "18:00", ""),
                List.of("1001", "2026-12-01", "正常", "09:00", "18:00", "重复行"));
        byte[] workbook = writeImportWorkbook(data);

        AttendanceImportResult result = excelService.importExcel(
                workbook, "考勤导入.xlsx", true, OPERATOR_ID, ALL_SCOPE);

        assertThat(result.dryRun()).isTrue();
        assertThat(result.totalRows()).isEqualTo(7);
        assertThat(result.successCount()).isEqualTo(2);
        assertThat(result.failureCount()).isEqualTo(5);
        assertThat(result.errorsTruncated()).isFalse();
        assertThat(result.errors()).extracting(error -> error.rowNumber()).containsExactly(4, 5, 6, 7, 8);
        assertThat(result.errors().get(0).message()).contains("员工ID必须为正整数");
        assertThat(result.errors().get(1).message()).contains("考勤状态无效");
        assertThat(result.errors().get(2).message()).isEqualTo("员工ID不能为空");
        assertThat(result.errors().get(3).message()).isEqualTo("考勤日期不能晚于今天");
        assertThat(result.errors().get(4).message()).contains("重复的员工ID与考勤日期");

        ArgumentCaptor<AttendanceRecordCommand> captor = ArgumentCaptor.forClass(AttendanceRecordCommand.class);
        verify(attendanceService, times(3)).validateManualRecord(captor.capture(), eq(OPERATOR_ID), eq(ALL_SCOPE));
        verify(attendanceService, never()).saveManualRecord(any(), any(), any());
        AttendanceRecordCommand first = captor.getAllValues().get(0);
        assertThat(first.userId()).isEqualTo(1001L);
        assertThat(first.attendanceDate()).isEqualTo(LocalDate.of(2026, 12, 1));
        assertThat(first.status()).isEqualTo("NORMAL");
        assertThat(first.checkInTime()).isEqualTo(LocalDateTime.of(2026, 12, 1, 9, 0));
        assertThat(first.checkOutTime()).isEqualTo(LocalDateTime.of(2026, 12, 1, 18, 0));
        assertThat(first.remark()).isEqualTo("正常上班");
        AttendanceRecordCommand second = captor.getAllValues().get(1);
        assertThat(second.status()).isEqualTo("LATE");
        assertThat(second.checkInTime()).isEqualTo(LocalDateTime.of(2026, 12, 2, 9, 20));
        assertThat(second.checkOutTime()).isEqualTo(LocalDateTime.of(2026, 12, 2, 18, 5));
        assertThat(second.remark()).isEqualTo("堵车");
    }

    @Test
    void formalImportSavesValidRowsAndKeepsGoingAfterFailure() {
        when(attendanceService.saveManualRecord(any(), eq(OPERATOR_ID), eq(ALL_SCOPE)))
                .thenReturn(null)
                .thenThrow(new BusinessException(ResultCode.NOT_FOUND, "员工不存在或已停用"));
        byte[] workbook = writeImportWorkbook(List.of(
                List.of("1001", "2026-12-01", "NORMAL", "09:00", "18:00", ""),
                List.of("9999", "2026-12-02", "NORMAL", "09:00", "18:00", "")));

        AttendanceImportResult result = excelService.importExcel(
                workbook, "考勤导入.xlsx", false, OPERATOR_ID, ALL_SCOPE);

        assertThat(result.dryRun()).isFalse();
        assertThat(result.totalRows()).isEqualTo(2);
        assertThat(result.successCount()).isEqualTo(1);
        assertThat(result.failureCount()).isEqualTo(1);
        assertThat(result.errors()).hasSize(1);
        assertThat(result.errors().get(0).rowNumber()).isEqualTo(3);
        assertThat(result.errors().get(0).message()).isEqualTo("员工不存在或已停用");
        verify(attendanceService, times(2)).saveManualRecord(any(), eq(OPERATOR_ID), eq(ALL_SCOPE));
        verify(attendanceService, never()).validateManualRecord(any(), any(), any());
    }

    @Test
    void importSupportsChineseStatusExcelSerialDateAndFractionTime() {
        long serial = LocalDate.of(2026, 12, 1).toEpochDay() - LocalDate.of(1899, 12, 30).toEpochDay();
        byte[] workbook = writeImportWorkbook(List.of(
                List.of("1001", String.valueOf(serial), "迟到", "0.375", "0.75", "  Excel 序列值  "),
                List.of("1001", "2026/12/02", "早退", "9:00", "17:30", ""),
                List.of("1001", "2026.12.03", "请假", "", "", "年假")));

        AttendanceImportResult result = excelService.importExcel(
                workbook, "导入.XLSX", true, OPERATOR_ID, ALL_SCOPE);

        assertThat(result.successCount()).isEqualTo(3);
        assertThat(result.failureCount()).isZero();
        List<AttendanceRecordCommand> commands = captureCommands(3);
        AttendanceRecordCommand serialRow = commands.get(0);
        assertThat(serialRow.attendanceDate()).isEqualTo(LocalDate.of(2026, 12, 1));
        assertThat(serialRow.status()).isEqualTo("LATE");
        assertThat(serialRow.checkInTime()).isEqualTo(LocalDateTime.of(2026, 12, 1, 9, 0));
        assertThat(serialRow.checkOutTime()).isEqualTo(LocalDateTime.of(2026, 12, 1, 18, 0));
        assertThat(serialRow.remark()).isEqualTo("Excel 序列值");
        AttendanceRecordCommand slashRow = commands.get(1);
        assertThat(slashRow.attendanceDate()).isEqualTo(LocalDate.of(2026, 12, 2));
        assertThat(slashRow.status()).isEqualTo("EARLY_LEAVE");
        assertThat(slashRow.checkInTime().toLocalTime()).isEqualTo(LocalTime.of(9, 0));
        assertThat(slashRow.checkOutTime().toLocalTime()).isEqualTo(LocalTime.of(17, 30));
        AttendanceRecordCommand leaveRow = commands.get(2);
        assertThat(leaveRow.status()).isEqualTo("LEAVE");
        assertThat(leaveRow.checkInTime()).isNull();
        assertThat(leaveRow.checkOutTime()).isNull();
        assertThat(leaveRow.remark()).isEqualTo("年假");
    }

    @Test
    void importRejectsInvalidWorkbookFilesAndScope() {
        byte[] validWorkbook = writeImportWorkbook(List.of(
                List.of("1001", "2026-12-01", "NORMAL", "09:00", "18:00", "")));

        assertBadRequest(() -> excelService.importExcel(validWorkbook, "考勤.csv", true, OPERATOR_ID, ALL_SCOPE),
                "仅支持 .xlsx 或 .xls");
        assertBadRequest(() -> excelService.importExcel(new byte[0], "考勤.xlsx", true, OPERATOR_ID, ALL_SCOPE),
                "请选择要导入的 Excel 文件");
        assertBadRequest(() -> excelService.importExcel(
                new byte[10 * 1024 * 1024 + 1], "考勤.xlsx", true, OPERATOR_ID, ALL_SCOPE), "不能超过 10 MB");
        assertBadRequest(() -> excelService.importExcel(
                "not-an-excel".getBytes(StandardCharsets.UTF_8), "考勤.xlsx", true, OPERATOR_ID, ALL_SCOPE),
                "Excel 文件解析失败");
        assertBadRequest(() -> excelService.importExcel(
                writeRawWorkbook(List.of("员工ID", "日期"), List.of(List.of("1001", "2026-12-01"))),
                "考勤.xlsx", true, OPERATOR_ID, ALL_SCOPE), "表头不正确");
        assertBadRequest(() -> excelService.importExcel(
                writeRawWorkbook(TEMPLATE_HEADERS, List.of()), "考勤.xlsx", true, OPERATOR_ID, ALL_SCOPE),
                "没有可导入的数据");

        BusinessException forbidden = catchBusiness(() -> excelService.importExcel(
                validWorkbook, "考勤.xlsx", true, OPERATOR_ID,
                new AttendanceScope(DataScopeType.NONE, OPERATOR_ID, List.of())));
        assertThat(forbidden.getResultCode()).isEqualTo(ResultCode.FORBIDDEN);

        List<List<String>> tooMany = new ArrayList<>();
        for (int i = 0; i < AttendanceExcelService.MAX_IMPORT_ROWS + 1; i++) {
            tooMany.add(List.of("1001", "2026-12-01", "NORMAL", "09:00", "18:00", ""));
        }
        assertBadRequest(() -> excelService.importExcel(
                writeImportWorkbook(tooMany), "考勤.xlsx", true, OPERATOR_ID, ALL_SCOPE), "单次最多导入 2000 行");
        verify(attendanceService, never()).validateManualRecord(any(), any(), any());
    }

    @Test
    void importTruncatesErrorDetailsAtLimit() {
        doThrow(new BusinessException(ResultCode.NOT_FOUND, "员工不存在或已停用"))
                .when(attendanceService).validateManualRecord(any(), eq(OPERATOR_ID), eq(ALL_SCOPE));
        List<List<String>> data = new ArrayList<>();
        for (int i = 0; i < 205; i++) {
            data.add(List.of("9999", "2026-12-01", "NORMAL", "09:00", "18:00", ""));
        }
        // 为避免文件内重复报错，每行使用不同日期
        data.clear();
        LocalDate start = LocalDate.of(2025, 1, 1);
        for (int i = 0; i < 205; i++) {
            data.add(List.of("9999", start.plusDays(i).toString(), "NORMAL", "09:00", "18:00", ""));
        }

        AttendanceImportResult result = excelService.importExcel(
                writeImportWorkbook(data), "考勤.xlsx", true, OPERATOR_ID, ALL_SCOPE);

        assertThat(result.totalRows()).isEqualTo(205);
        assertThat(result.failureCount()).isEqualTo(205);
        assertThat(result.successCount()).isZero();
        assertThat(result.errorsTruncated()).isTrue();
        assertThat(result.errors()).hasSize(AttendanceExcelService.MAX_ERROR_DETAILS);
        assertThat(result.errors().get(0).rowNumber()).isEqualTo(2);
        assertThat(result.errors().get(199).rowNumber()).isEqualTo(201);
    }

    @Test
    void exportRecordsWritesHeaderAndRows() {
        AttendanceRecordView first = new AttendanceRecordView(
                11L, 1001L, "谢雨峰", 20L, "研发部", LocalDate.of(2026, 12, 3),
                LocalDateTime.of(2026, 12, 3, 9, 20), LocalDateTime.of(2026, 12, 3, 18, 5),
                "LATE", "MANUAL", 20, 0, 525, "交通拥堵", null, null);
        AttendanceRecordView second = new AttendanceRecordView(
                12L, 1002L, "方展志", 20L, "研发部", LocalDate.of(2026, 12, 4),
                LocalDateTime.of(2026, 12, 4, 9, 0), null,
                "NORMAL", "CLOCK", 0, 0, 0, null, null, null);
        when(attendanceService.exportRecords("2026-12", null, null, "LATE", "谢", ALL_SCOPE))
                .thenReturn(List.of(first, second));

        byte[] bytes = excelService.exportRecords("2026-12", null, null, "LATE", "谢", ALL_SCOPE);

        List<Map<Integer, String>> rows = readRows(bytes, 0, 1);
        assertThat(rows).hasSize(2);
        Map<Integer, String> row1 = rows.get(0);
        assertThat(cell(row1, 0)).isEqualTo("1");
        assertThat(cell(row1, 1)).isEqualTo("1001");
        assertThat(cell(row1, 2)).isEqualTo("谢雨峰");
        assertThat(cell(row1, 3)).isEqualTo("研发部");
        assertThat(cell(row1, 4)).isEqualTo("2026-12-03");
        assertThat(cell(row1, 5)).isEqualTo("迟到");
        assertThat(cell(row1, 6)).isEqualTo("09:20");
        assertThat(cell(row1, 7)).isEqualTo("18:05");
        assertThat(cell(row1, 8)).isEqualTo("20");
        assertThat(cell(row1, 9)).isEqualTo("0");
        assertThat(cell(row1, 10)).isEqualTo("525");
        assertThat(cell(row1, 11)).isEqualTo("手工补录");
        assertThat(cell(row1, 12)).isEqualTo("交通拥堵");
        assertThat(cell(rows.get(1), 5)).isEqualTo("正常");
        assertThat(cell(rows.get(1), 7)).isEmpty();
        assertThat(cell(rows.get(1), 11)).isEqualTo("打卡");

        List<Map<Integer, String>> allRows = readRows(bytes, 0, 0);
        assertThat(cell(allRows.get(0), 0)).isEqualTo("序号");
        assertThat(cell(allRows.get(0), 5)).isEqualTo("考勤状态");
        verify(attendanceService).exportRecords("2026-12", null, null, "LATE", "谢", ALL_SCOPE);
    }

    @Test
    void exportRecordsWithNoRowsStillContainsHeader() {
        when(attendanceService.exportRecords(isNull(), isNull(), isNull(), isNull(), isNull(), eq(ALL_SCOPE)))
                .thenReturn(List.of());

        byte[] bytes = excelService.exportRecords(null, null, null, null, null, ALL_SCOPE);

        List<Map<Integer, String>> allRows = readRows(bytes, 0, 0);
        assertThat(allRows).hasSize(1);
        assertThat(cell(allRows.get(0), 0)).isEqualTo("序号");
        assertThat(cell(allRows.get(0), 12)).isEqualTo("备注");
    }

    @Test
    void exportAnnualLeaveStatsWritesDetailAndSummarySheets() {
        AnnualLeaveStatsSummary summary = new AnnualLeaveStatsSummary(
                4, 2, new BigDecimal("35.0"), new BigDecimal("6.5"),
                new BigDecimal("1.0"), new BigDecimal("27.5"), new BigDecimal("18.57"));
        AnnualLeaveStatRow row = new AnnualLeaveStatRow(
                1001L, "it_att_a", "考勤员工甲", 20L, "考勤研发部", 2026,
                new BigDecimal("10.0"), new BigDecimal("3.5"), new BigDecimal("1.0"),
                new BigDecimal("5.5"), true, 4, 1, 1, 1);
        AnnualLeaveStatsView view = new AnnualLeaveStatsView(2026, summary, 1, 1, 1, List.of(row));
        when(attendanceService.exportAnnualLeaveStats(2026, null, "甲", ALL_SCOPE)).thenReturn(view);

        byte[] bytes = excelService.exportAnnualLeaveStats(2026, null, "甲", ALL_SCOPE);

        List<Map<Integer, String>> detail = readRows(bytes, 0, 1);
        assertThat(detail).hasSize(1);
        Map<Integer, String> first = detail.get(0);
        assertThat(cell(first, 0)).isEqualTo("1001");
        assertThat(cell(first, 2)).isEqualTo("考勤员工甲");
        assertThat(cell(first, 4)).isEqualTo("2026");
        assertThat(cell(first, 5)).isEqualTo("10.0");
        assertThat(cell(first, 6)).isEqualTo("3.5");
        assertThat(cell(first, 7)).isEqualTo("1.0");
        assertThat(cell(first, 8)).isEqualTo("5.5");
        assertThat(cell(first, 9)).isEqualTo("是");
        assertThat(cell(first, 10)).isEqualTo("4");
        List<Map<Integer, String>> summaryRows = readRows(bytes, 1, 1);
        assertThat(summaryRows.stream().map(r -> cell(r, 0)).toList())
                .contains("统计年度", "员工数", "使用率(%)");
        assertThat(summaryRows.stream().filter(r -> cell(r, 0).equals("使用率(%)")).findFirst()
                .map(r -> cell(r, 1)).orElse("")).isEqualTo("18.57");
    }

    @Test
    void exportPropagatesRowLimitError() {
        when(attendanceService.exportRecords(any(), any(), any(), any(), any(), eq(ALL_SCOPE)))
                .thenThrow(new BusinessException(ResultCode.BAD_REQUEST, "导出数据超过 5000 行，请缩小筛选范围后重试"));

        assertBadRequest(() -> excelService.exportRecords("2026-12", null, null, null, null, ALL_SCOPE),
                "超过 5000 行");
    }

    // ---------------------------------------------------------------------

    private List<AttendanceRecordCommand> captureCommands(int expectedCalls) {
        ArgumentCaptor<AttendanceRecordCommand> captor = ArgumentCaptor.forClass(AttendanceRecordCommand.class);
        verify(attendanceService, times(expectedCalls))
                .validateManualRecord(captor.capture(), eq(OPERATOR_ID), eq(ALL_SCOPE));
        return captor.getAllValues();
    }

    private static byte[] writeImportWorkbook(List<List<String>> dataRows) {
        return writeRawWorkbook(TEMPLATE_HEADERS, dataRows);
    }

    private static byte[] writeRawWorkbook(List<String> headers, List<List<String>> dataRows) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        EasyExcel.write(out)
                .head(headers.stream().map(List::of).toList())
                .sheet("导入模板")
                .doWrite(new ArrayList<>(dataRows));
        return out.toByteArray();
    }

    private static List<Map<Integer, String>> readRows(byte[] bytes, int sheetIndex, int headRowNumber) {
        return EasyExcel.read(new ByteArrayInputStream(bytes))
                .sheet(sheetIndex)
                .headRowNumber(headRowNumber)
                .doReadSync();
    }

    private static String cell(Map<Integer, String> row, int index) {
        String value = row.get(index);
        return value == null ? "" : value;
    }

    private static BusinessException catchBusiness(org.assertj.core.api.ThrowableAssert.ThrowingCallable action) {
        Throwable thrown = catchThrowable(action);
        assertThat(thrown).isInstanceOf(BusinessException.class);
        return (BusinessException) thrown;
    }

    private static void assertBadRequest(org.assertj.core.api.ThrowableAssert.ThrowingCallable action, String messagePart) {
        BusinessException ex = catchBusiness(action);
        assertThat(ex.getResultCode()).isEqualTo(ResultCode.BAD_REQUEST);
        assertThat(ex.getMessage()).contains(messagePart);
    }
}