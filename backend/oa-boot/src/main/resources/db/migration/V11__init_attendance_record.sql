-- V11: 考勤日记录表（Task7.3）
-- 每个用户每个自然日最多一条考勤记录；支持员工打卡（CLOCK）与管理员补录/修正（MANUAL）。
-- 迟到/早退/工作时长由服务层依据 oa.attendance 工作时间配置计算后落库，供月度汇总直接聚合。

CREATE TABLE attendance_record (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    user_id BIGINT UNSIGNED NOT NULL COMMENT '用户ID（逻辑引用 sys_user.id）',
    user_name VARCHAR(64) NOT NULL COMMENT '用户显示名（保存时快照）',
    dept_id BIGINT UNSIGNED NOT NULL COMMENT '所属部门ID（保存时快照，数据权限归属部门列）',
    dept_name VARCHAR(100) NULL COMMENT '所属部门名称（保存时快照）',
    attendance_date DATE NOT NULL COMMENT '考勤日期',
    check_in_time DATETIME NULL COMMENT '上班打卡时间',
    check_out_time DATETIME NULL COMMENT '下班打卡时间',
    status VARCHAR(16) NOT NULL COMMENT '考勤状态：NORMAL/LATE/EARLY_LEAVE/ABSENT/LEAVE/BUSINESS_TRIP/FIELD/REST',
    source VARCHAR(16) NOT NULL DEFAULT 'MANUAL' COMMENT '数据来源：CLOCK 员工打卡 / MANUAL 管理员补录或修正',
    late_minutes INT UNSIGNED NOT NULL DEFAULT 0 COMMENT '迟到分钟数',
    early_leave_minutes INT UNSIGNED NOT NULL DEFAULT 0 COMMENT '早退分钟数',
    work_minutes INT UNSIGNED NOT NULL DEFAULT 0 COMMENT '工作时长（分钟）',
    remark VARCHAR(200) NULL COMMENT '备注',
    created_by BIGINT UNSIGNED NOT NULL COMMENT '创建人用户ID',
    updated_by BIGINT UNSIGNED NULL COMMENT '最后更新人用户ID',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_attendance_record_user_date (user_id, attendance_date),
    KEY idx_attendance_record_date_status (attendance_date, status),
    KEY idx_attendance_record_dept_date (dept_id, attendance_date),
    CONSTRAINT chk_attendance_record_status CHECK (
        status IN ('NORMAL', 'LATE', 'EARLY_LEAVE', 'ABSENT', 'LEAVE', 'BUSINESS_TRIP', 'FIELD', 'REST')
    ),
    CONSTRAINT chk_attendance_record_source CHECK (source IN ('CLOCK', 'MANUAL')),
    CONSTRAINT chk_attendance_record_date CHECK (attendance_date BETWEEN '2000-01-01' AND '2100-12-31'),
    CONSTRAINT chk_attendance_record_time_order CHECK (
        check_out_time IS NULL OR check_in_time IS NULL OR check_out_time >= check_in_time
    ),
    CONSTRAINT chk_attendance_record_late CHECK (late_minutes <= 1440),
    CONSTRAINT chk_attendance_record_early CHECK (early_leave_minutes <= 1440),
    CONSTRAINT chk_attendance_record_work CHECK (work_minutes <= 1440)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='考勤日记录表';