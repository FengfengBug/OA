package com.oa.business.attendance.service;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import com.alibaba.excel.EasyExcel;
import com.alibaba.excel.ExcelWriter;
import com.alibaba.excel.context.AnalysisContext;
import com.alibaba.excel.event.AnalysisEventListener;
import com.alibaba.excel.write.metadata.WriteSheet;
import com.oa.business.attendance.dto.AnnualLeaveStatRow;
import com.oa.business.attendance.dto.AnnualLeaveStatsSummary;
import com.oa.business.attendance.dto.AnnualLeaveStatsView;
import com.oa.business.attendance.dto.AttendanceImportError;
import com.oa.business.attendance.dto.AttendanceImportResult;
import com.oa.business.attendance.dto.AttendanceRecordCommand;
import com.oa.business.attendance.dto.AttendanceRecordView;
import com.oa.business.attendance.dto.AttendanceScope;
import com.oa.common.api.ResultCode;
import com.oa.common.exception.BusinessException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 考勤 Excel 导入导出服务（Task7.4，基于 EasyExcel 4.0.3 动态表头/行读写，不依赖模型类增强）。
 *
 * <p>导入：模板列固定为 员工ID、考勤日期、考勤状态、上班时间、下班时间、备注；逐行解析并复用
 * {@link AttendanceService#validateManualRecord}（dry-run 预校验）与 {@link AttendanceService#saveManualRecord}
 * （正式 upsert），因此数据范围、日期范围、时间先后、状态必填时间等规则与手工补录完全一致；
 * 文件内相同用户+日期重复、单次超过 2000 行、表头不符均明确报错。</p>
 *
 * <p>导出：考勤记录按列表筛选与数据范围导出（上限 5000 行）；全员年假统计按年度统计口径导出（上限 5000 行），
 * 均附带“导出说明/汇总”辅助 Sheet。所有生成内容由服务端构造，不解析客户端传入样式或公式。</p>
 */
@Service
public class AttendanceExcelService {

    public static final int MAX_IMPORT_ROWS = 2000;
    public static final int MAX_ERROR_DETAILS = 200;
    private static final long MAX_IMPORT_FILE_BYTES = 10L * 1024 * 1024;
    private static final int MAX_REMARK_LENGTH = 200;

    private static final List<String> TEMPLATE_HEADERS =
            List.of("员工ID", "考勤日期", "考勤状态", "上班时间", "下班时间", "备注");
    private static final Logger log = LoggerFactory.getLogger(AttendanceExcelService.class);

    private static final DateTimeFormatter[] DATE_FORMATTERS = {
            DateTimeFormatter.ISO_LOCAL_DATE,
            DateTimeFormatter.BASIC_ISO_DATE,
            DateTimeFormatter.ofPattern("uuuu/M/d", Locale.ROOT),
            DateTimeFormatter.ofPattern("uuuu.M.d", Locale.ROOT),
            DateTimeFormatter.ofPattern("uuuu年M月d日", Locale.ROOT)
    };
    private static final DateTimeFormatter[] TIME_FORMATTERS = {
            DateTimeFormatter.ofPattern("H:mm", Locale.ROOT),
            DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT),
            DateTimeFormatter.ofPattern("H:mm:ss", Locale.ROOT),
            DateTimeFormatter.ofPattern("HH:mm:ss", Locale.ROOT)
    };
    private static final DateTimeFormatter TIME_OUTPUT = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT);

    private static final Map<String, String> STATUS_LABELS;
    private static final Map<String, String> STATUS_ALIASES;
    private static final Map<String, String> SOURCE_LABELS = Map.of(
            AttendanceService.SOURCE_CLOCK, "打卡",
            AttendanceService.SOURCE_MANUAL, "手工补录");

    static {
        Map<String, String> labels = new LinkedHashMap<>();
        labels.put(AttendanceService.STATUS_NORMAL, "正常");
        labels.put(AttendanceService.STATUS_LATE, "迟到");
        labels.put(AttendanceService.STATUS_EARLY_LEAVE, "早退");
        labels.put(AttendanceService.STATUS_ABSENT, "旷工");
        labels.put(AttendanceService.STATUS_LEAVE, "请假");
        labels.put(AttendanceService.STATUS_BUSINESS_TRIP, "出差");
        labels.put(AttendanceService.STATUS_FIELD, "外勤");
        labels.put(AttendanceService.STATUS_REST, "休息");
        STATUS_LABELS = Collections.unmodifiableMap(labels);
        Map<String, String> aliases = new LinkedHashMap<>();
        labels.forEach((code, label) -> {
            aliases.put(code, code);
            aliases.put(label, code);
        });
        STATUS_ALIASES = Collections.unmodifiableMap(aliases);
    }

    private final AttendanceService attendanceService;

    public AttendanceExcelService(AttendanceService attendanceService) {
        this.attendanceService = attendanceService;
    }

    /**
     * 生成考勤导入模板：Sheet1 仅含表头，Sheet2 为填写说明。
     */
    public byte[] buildTemplate() {
        List<List<String>> head = TEMPLATE_HEADERS.stream().map(List::of).toList();
        List<List<Object>> instructionRows = new ArrayList<>();
        instructionRows.add(List.of("考勤记录导入填写说明"));
        instructionRows.add(List.of("1. 仅支持 .xlsx / .xls 文件，大小不超过 10 MB，单次最多导入 2000 行；请勿修改 Sheet1 第一行表头与列顺序。"));
        instructionRows.add(List.of("2. 员工ID：必填，必须为系统内启用且处于当前数据范围的正整数员工 ID。"));
        instructionRows.add(List.of("3. 考勤日期：必填，格式 yyyy-MM-dd（如 2026-12-01），不得晚于今天且年份需在 2000–2100 之间。"));
        instructionRows.add(List.of("4. 考勤状态：必填，可填代码或中文：NORMAL 正常、LATE 迟到、EARLY_LEAVE 早退、ABSENT 旷工、LEAVE 请假、BUSINESS_TRIP 出差、FIELD 外勤、REST 休息。"));
        instructionRows.add(List.of("5. 上班时间/下班时间：格式 HH:mm 或 HH:mm:ss，可留空；正常/迟到/早退状态必须填写上班时间；下班时间必须晚于上班时间。"));
        instructionRows.add(List.of("6. 备注：选填，最多 200 个字符。"));
        instructionRows.add(List.of("7. 同一文件中同一员工同一考勤日期只能出现一次；系统中已存在的记录会按导入内容修正（upsert），来源记为 MANUAL。"));
        instructionRows.add(List.of("8. 建议先执行“校验（不写入）”查看逐行错误，全部通过后再正式导入；失败行不会阻断其他正确行导入。"));
        List<SheetData> sheets = List.of(
                new SheetData("导入模板", head, List.of()),
                new SheetData("填写说明", List.of(List.of("说明")), instructionRows));
        return writeWorkbook(sheets);
    }

    /**
     * 导入考勤记录（dryRun=true 仅校验不写入）。
     */
    public AttendanceImportResult importExcel(
            byte[] content, String originalName, boolean dryRun, Long operatorId, AttendanceScope scope) {
        if (content == null || content.length == 0) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "请选择要导入的 Excel 文件");
        }
        String fileName = originalName == null ? "" : originalName.trim().toLowerCase(Locale.ROOT);
        if (!fileName.endsWith(".xlsx") && !fileName.endsWith(".xls")) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "仅支持 .xlsx 或 .xls 格式的 Excel 文件");
        }
        if (content.length > MAX_IMPORT_FILE_BYTES) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "导入文件不能超过 10 MB");
        }
        if (!looksLikeExcel(content, fileName.endsWith(".xlsx"))) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "Excel 文件解析失败，请下载模板后重新填写");
        }
        if (scope == null || !scope.hasVisibleData()) {
            throw new BusinessException(ResultCode.FORBIDDEN, "当前账号无可用数据范围，无法导入考勤记录");
        }

        List<RawRow> dataRows = new ArrayList<>();
        String[] headerError = new String[1];
        boolean[] tooManyRows = new boolean[1];
        AnalysisEventListener<Map<Integer, String>> listener = new AnalysisEventListener<>() {
            @Override
            public void invoke(Map<Integer, String> data, AnalysisContext context) {
                int rowIndex = context.readRowHolder().getRowIndex() == null
                        ? 0 : context.readRowHolder().getRowIndex();
                if (rowIndex == 0) {
                    String error = validateHeader(data);
                    if (error != null) {
                        headerError[0] = error;
                    }
                    return;
                }
                if (headerError[0] != null || tooManyRows[0]) {
                    return;
                }
                if (data == null || data.isEmpty() || isBlankRow(data)) {
                    return;
                }
                if (dataRows.size() >= MAX_IMPORT_ROWS) {
                    tooManyRows[0] = true;
                    return;
                }
                dataRows.add(new RawRow(rowIndex + 1, data));
            }

            @Override
            public void doAfterAllAnalysed(AnalysisContext context) {
                // 所有数据在 invoke 中收集，结束后统一校验/入库
            }
        };
        try {
            EasyExcel.read(new ByteArrayInputStream(content), listener)
                    .headRowNumber(0)
                    .sheet(0)
                    .doRead();
        } catch (BusinessException ex) {
            throw ex;
        } catch (Exception ex) {
            log.warn("解析考勤导入 Excel 失败: fileName={}", originalName, ex);
            throw new BusinessException(ResultCode.BAD_REQUEST, "Excel 文件解析失败，请下载模板后重新填写");
        }
        if (headerError[0] != null) {
            throw new BusinessException(ResultCode.BAD_REQUEST, headerError[0]);
        }
        if (tooManyRows[0]) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "单次最多导入 " + MAX_IMPORT_ROWS + " 行，请拆分文件后重试");
        }
        if (dataRows.isEmpty()) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "Excel 文件中没有可导入的数据");
        }

        Set<String> seenKeys = new HashSet<>();
        List<AttendanceImportError> errors = new ArrayList<>();
        int successCount = 0;
        int failureCount = 0;
        for (RawRow row : dataRows) {
            try {
                AttendanceRecordCommand command = parseCommand(row.cells());
                String key = command.userId() + ":" + command.attendanceDate();
                if (!seenKeys.add(key)) {
                    throw new BusinessException(ResultCode.BAD_REQUEST, "导入文件中存在重复的员工ID与考勤日期");
                }
                if (dryRun) {
                    attendanceService.validateManualRecord(command, operatorId, scope);
                } else {
                    attendanceService.saveManualRecord(command, operatorId, scope);
                }
                successCount++;
            } catch (BusinessException ex) {
                failureCount++;
                if (errors.size() < MAX_ERROR_DETAILS) {
                    errors.add(new AttendanceImportError(row.rowNumber(), ex.getMessage()));
                }
            } catch (RuntimeException ex) {
                log.error("处理考勤导入第 {} 行失败", row.rowNumber(), ex);
                failureCount++;
                if (errors.size() < MAX_ERROR_DETAILS) {
                    errors.add(new AttendanceImportError(row.rowNumber(), "该行导入失败，请检查数据后重试"));
                }
            }
        }
        boolean truncated = failureCount > errors.size();
        return new AttendanceImportResult(dryRun, dataRows.size(), successCount, failureCount, truncated, errors);
    }

    /**
     * 导出考勤记录（按列表筛选与数据范围，上限 5000 行）。
     */
    @Transactional(readOnly = true)
    public byte[] exportRecords(
            String month, Long userId, Long deptId, String status, String keyword, AttendanceScope scope) {
        List<AttendanceRecordView> records = attendanceService.exportRecords(
                month, userId, deptId, status, keyword, scope);
        List<List<String>> head = List.of(
                List.of("序号"), List.of("员工ID"), List.of("员工姓名"), List.of("部门"),
                List.of("考勤日期"), List.of("考勤状态"), List.of("上班时间"), List.of("下班时间"),
                List.of("迟到(分钟)"), List.of("早退(分钟)"), List.of("工作时长(分钟)"),
                List.of("数据来源"), List.of("备注"));
        List<List<Object>> rows = new ArrayList<>(records.size());
        int index = 1;
        for (AttendanceRecordView record : records) {
            List<Object> row = new ArrayList<>();
            row.add(index++);
            row.add(record.userId());
            row.add(nvl(record.userName()));
            row.add(nvl(record.deptName()));
            row.add(record.attendanceDate() == null ? "" : record.attendanceDate().toString());
            row.add(STATUS_LABELS.getOrDefault(record.status(), nvl(record.status())));
            row.add(formatTime(record.checkInTime()));
            row.add(formatTime(record.checkOutTime()));
            row.add(record.lateMinutes());
            row.add(record.earlyLeaveMinutes());
            row.add(record.workMinutes());
            row.add(SOURCE_LABELS.getOrDefault(record.source(), nvl(record.source())));
            row.add(nvl(record.remark()));
            rows.add(row);
        }
        return writeWorkbook(List.of(new SheetData("考勤记录", head, rows)));
    }

    /**
     * 导出全员年假统计（按年度统计口径与数据范围，上限 5000 行）。
     */
    @Transactional(readOnly = true)
    public byte[] exportAnnualLeaveStats(Integer year, Long deptId, String keyword, AttendanceScope scope) {
        AnnualLeaveStatsView view = attendanceService.exportAnnualLeaveStats(year, deptId, keyword, scope);
        List<List<String>> head = List.of(
                List.of("员工ID"), List.of("用户名"), List.of("姓名"), List.of("部门"), List.of("年度"),
                List.of("总额度(天)"), List.of("已休(天)"), List.of("审批中冻结(天)"), List.of("可用(天)"),
                List.of("是否已初始化"), List.of("年假申请数"), List.of("审批中"),
                List.of("已通过"), List.of("已关闭"));
        List<List<Object>> rows = new ArrayList<>(view.records().size());
        for (AnnualLeaveStatRow item : view.records()) {
            List<Object> row = new ArrayList<>();
            row.add(item.userId());
            row.add(nvl(item.username()));
            row.add(nvl(item.realName()));
            row.add(nvl(item.deptName()));
            row.add(item.year());
            row.add(item.totalDays() == null ? "0.0" : item.totalDays().toPlainString());
            row.add(item.usedDays() == null ? "0.0" : item.usedDays().toPlainString());
            row.add(item.frozenDays() == null ? "0.0" : item.frozenDays().toPlainString());
            row.add(item.availableDays() == null ? "0.0" : item.availableDays().toPlainString());
            row.add(item.initialized() ? "是" : "否");
            row.add(item.annualApplicationCount());
            row.add(item.runningCount());
            row.add(item.approvedCount());
            row.add(item.closedCount());
            rows.add(row);
        }
        AnnualLeaveStatsSummary summary = view.summary();
        List<List<Object>> summaryRows = new ArrayList<>();
        summaryRows.add(List.of("统计年度", String.valueOf(view.year())));
        summaryRows.add(List.of("员工数", String.valueOf(summary.employeeCount())));
        summaryRows.add(List.of("已初始化人数", String.valueOf(summary.initializedCount())));
        summaryRows.add(List.of("年假总额度(天)", summary.totalDays().toPlainString()));
        summaryRows.add(List.of("已休(天)", summary.usedDays().toPlainString()));
        summaryRows.add(List.of("审批中冻结(天)", summary.frozenDays().toPlainString()));
        summaryRows.add(List.of("可用(天)", summary.availableDays().toPlainString()));
        summaryRows.add(List.of("使用率(%)", summary.utilizationRate().toPlainString()));
        List<SheetData> sheets = List.of(
                new SheetData("年假统计", head, rows),
                new SheetData("汇总", List.of(List.of("指标"), List.of("数值")), summaryRows));
        return writeWorkbook(sheets);
    }

    // ---------------------------------------------------------------------
    // 解析辅助
    // ---------------------------------------------------------------------

    /**
     * 校验文件魔数：.xlsx 为 ZIP（PK），.xls 为 OLE2 复合文档。
     */
    private static boolean looksLikeExcel(byte[] content, boolean xlsx) {
        if (xlsx) {
            return content.length >= 4 && content[0] == 'P' && content[1] == 'K'
                    && content[2] == 3 && content[3] == 4;
        }
        byte[] ole = {(byte) 0xD0, (byte) 0xCF, 0x11, (byte) 0xE0, (byte) 0xA1, (byte) 0xB1, 0x1A, (byte) 0xE1};
        if (content.length < ole.length) {
            return false;
        }
        for (int i = 0; i < ole.length; i++) {
            if (content[i] != ole[i]) {
                return false;
            }
        }
        return true;
    }

    private String validateHeader(Map<Integer, String> header) {
        if (header == null) {
            return "表头不正确，请使用最新导入模板（列：" + String.join("、", TEMPLATE_HEADERS) + "）";
        }
        for (int i = 0; i < TEMPLATE_HEADERS.size(); i++) {
            String actual = normalizeCell(header.get(i));
            if (!TEMPLATE_HEADERS.get(i).equals(actual)) {
                return "表头不正确，请使用最新导入模板（列：" + String.join("、", TEMPLATE_HEADERS) + "）";
            }
        }
        for (Map.Entry<Integer, String> entry : header.entrySet()) {
            if (entry.getKey() != null && entry.getKey() >= TEMPLATE_HEADERS.size()
                    && !normalizeCell(entry.getValue()).isEmpty()) {
                return "表头列数超过模板要求（仅 " + TEMPLATE_HEADERS.size() + " 列）";
            }
        }
        return null;
    }

    private boolean isBlankRow(Map<Integer, String> data) {
        for (String value : data.values()) {
            if (value != null && !value.isBlank()) {
                return false;
            }
        }
        return true;
    }

    private AttendanceRecordCommand parseCommand(Map<Integer, String> cells) {
        String userIdText = normalizeCell(cells.get(0));
        if (userIdText.isEmpty()) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "员工ID不能为空");
        }
        Long userId;
        try {
            userId = Long.parseLong(userIdText);
        } catch (NumberFormatException ex) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "员工ID必须为正整数");
        }
        if (userId <= 0) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "员工ID必须为正整数");
        }

        String dateText = normalizeCell(cells.get(1));
        if (dateText.isEmpty()) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "考勤日期不能为空");
        }
        LocalDate date;
        try {
            date = parseDate(dateText);
        } catch (RuntimeException ex) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "考勤日期格式无效，应为 yyyy-MM-dd");
        }

        String statusText = normalizeCell(cells.get(2));
        if (statusText.isEmpty()) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "考勤状态不能为空");
        }
        String status = STATUS_ALIASES.get(statusText.toUpperCase(Locale.ROOT));
        if (status == null) {
            status = STATUS_ALIASES.get(statusText);
        }
        if (status == null) {
            throw new BusinessException(ResultCode.BAD_REQUEST,
                    "考勤状态无效，可填 NORMAL/LATE/EARLY_LEAVE/ABSENT/LEAVE/BUSINESS_TRIP/FIELD/REST 或对应中文");
        }

        LocalDateTime checkInTime = parseDateTimeCell(cells.get(3), date, "上班时间");
        LocalDateTime checkOutTime = parseDateTimeCell(cells.get(4), date, "下班时间");
        String remark = normalizeCell(cells.get(5));
        if (remark.length() > MAX_REMARK_LENGTH) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "备注不能超过 200 个字符");
        }
        return new AttendanceRecordCommand(userId, date, status, checkInTime, checkOutTime,
                remark.isEmpty() ? null : remark);
    }

    private LocalDateTime parseDateTimeCell(String raw, LocalDate date, String label) {
        String text = normalizeCell(raw);
        if (text.isEmpty()) {
            return null;
        }
        try {
            return date.atTime(parseTime(text));
        } catch (RuntimeException ex) {
            throw new BusinessException(ResultCode.BAD_REQUEST, label + "格式无效，应为 HH:mm 或 HH:mm:ss");
        }
    }

    private LocalDate parseDate(String raw) {
        String value = raw.trim();
        for (DateTimeFormatter formatter : DATE_FORMATTERS) {
            try {
                return LocalDate.parse(value, formatter);
            } catch (DateTimeParseException ignored) {
                // try next
            }
        }
        if (value.length() >= 10 && value.charAt(4) == '-' && value.charAt(7) == '-') {
            try {
                return LocalDate.parse(value.substring(0, 10), DateTimeFormatter.ISO_LOCAL_DATE);
            } catch (DateTimeParseException ignored) {
                // fall through
            }
        }
        try {
            double serial = new BigDecimal(value).doubleValue();
            if (serial >= 20000 && serial <= 80000) {
                return LocalDate.of(1899, 12, 30).plusDays((long) Math.floor(serial));
            }
        } catch (NumberFormatException ignored) {
            // fall through
        }
        throw new IllegalArgumentException("invalid date");
    }

    private LocalTime parseTime(String raw) {
        String value = raw.trim();
        int lastSpace = value.lastIndexOf(' ');
        if (lastSpace >= 0) {
            value = value.substring(lastSpace + 1);
        }
        int tIndex = value.indexOf('T');
        if (tIndex >= 0 && tIndex < value.length() - 1) {
            value = value.substring(tIndex + 1);
        }
        for (DateTimeFormatter formatter : TIME_FORMATTERS) {
            try {
                return LocalTime.parse(value, formatter);
            } catch (DateTimeParseException ignored) {
                // try next
            }
        }
        try {
            double serial = new BigDecimal(value).doubleValue();
            double fraction = -1;
            if (serial >= 0 && serial < 1) {
                fraction = serial;
            } else if (serial > 20000 && serial < 80000) {
                fraction = serial - Math.floor(serial);
            }
            if (fraction >= 0) {
                long seconds = Math.round(fraction * 86400);
                if (seconds == 86400) {
                    return LocalTime.MIDNIGHT;
                }
                return LocalTime.ofSecondOfDay(seconds);
            }
        } catch (NumberFormatException ignored) {
            // fall through
        }
        throw new IllegalArgumentException("invalid time");
    }

    private String normalizeCell(String raw) {
        if (raw == null) {
            return "";
        }
        return raw.replace("\u00A0", " ").trim();
    }

    // ---------------------------------------------------------------------
    // 写出辅助
    // ---------------------------------------------------------------------

    private byte[] writeWorkbook(List<SheetData> sheets) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ExcelWriter writer = EasyExcel.write(out).build()) {
            for (int i = 0; i < sheets.size(); i++) {
                SheetData sheetData = sheets.get(i);
                WriteSheet sheet = EasyExcel.writerSheet(i, sheetData.name()).head(sheetData.head()).build();
                writer.write(sheetData.rows(), sheet);
            }
        } catch (Exception ex) {
            log.error("生成考勤 Excel 文件失败", ex);
            throw new BusinessException(ResultCode.INTERNAL_ERROR, "生成 Excel 文件失败，请稍后重试");
        }
        return out.toByteArray();
    }

    private static String formatTime(LocalDateTime value) {
        return value == null ? "" : value.toLocalTime().format(TIME_OUTPUT);
    }

    private static String nvl(String value) {
        return value == null ? "" : value;
    }

    private record RawRow(int rowNumber, Map<Integer, String> cells) {
    }

    private record SheetData(String name, List<List<String>> head, List<List<Object>> rows) {
    }
}