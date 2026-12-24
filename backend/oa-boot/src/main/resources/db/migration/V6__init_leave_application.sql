-- V6: 请假申请主子表与年假余额（Task5.2）
-- 1) leave_balance：按用户 + 自然年记录年假总额度、已使用天数与审批中冻结天数；
--    可用天数 = total_days - used_days - frozen_days，由 CHECK 约束兜底。
-- 2) biz_leave_apply：请假申请主表（业务单号 apply_no 同时作为工作流 businessKey）；
--    包含 created_by / dept_id 归属列，支持 Task3.4 数据权限注解（本人/本部门/本部门及下级/全公司）。
-- 3) biz_leave_apply_detail：请假申请明细表，按工作日存储 FULL(1.0 天)/AM(0.5 天)/PM(0.5 天)，
--    与主表一对多，使用外键 ON DELETE CASCADE 保持主子表完整性。

CREATE TABLE leave_balance (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    user_id BIGINT UNSIGNED NOT NULL COMMENT '用户ID（逻辑引用 sys_user.id）',
    balance_year SMALLINT UNSIGNED NOT NULL COMMENT '余额年度（自然年）',
    total_days DECIMAL(6,1) NOT NULL DEFAULT 0.0 COMMENT '年度年假总额度（天）',
    used_days DECIMAL(6,1) NOT NULL DEFAULT 0.0 COMMENT '已使用天数（审批通过后结算）',
    frozen_days DECIMAL(6,1) NOT NULL DEFAULT 0.0 COMMENT '审批中冻结天数',
    created_by BIGINT UNSIGNED NULL COMMENT '创建人用户ID（逻辑引用）',
    updated_by BIGINT UNSIGNED NULL COMMENT '最后更新人用户ID（逻辑引用）',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_leave_balance_user_year (user_id, balance_year),
    KEY idx_leave_balance_year (balance_year),
    CONSTRAINT chk_leave_balance_year CHECK (balance_year BETWEEN 2000 AND 2100),
    CONSTRAINT chk_leave_balance_days CHECK (
        total_days >= 0
        AND used_days >= 0
        AND frozen_days >= 0
        AND used_days + frozen_days <= total_days
    )
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='年假余额表';

CREATE TABLE biz_leave_apply (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    apply_no VARCHAR(32) NOT NULL COMMENT '请假单号（业务标识 businessKey）',
    applicant_id BIGINT UNSIGNED NOT NULL COMMENT '申请人用户ID',
    applicant_name VARCHAR(64) NOT NULL COMMENT '申请人姓名（提交时快照）',
    dept_id BIGINT UNSIGNED NOT NULL COMMENT '申请人部门ID（提交时快照，数据权限归属部门列）',
    dept_name VARCHAR(100) NULL COMMENT '申请人部门名称（提交时快照）',
    leave_type VARCHAR(16) NOT NULL COMMENT '请假类型：ANNUAL/COMPENSATORY/SICK/PERSONAL/MARRIAGE/MATERNITY/BEREAVEMENT',
    start_date DATE NOT NULL COMMENT '请假开始日期',
    end_date DATE NOT NULL COMMENT '请假结束日期',
    start_period VARCHAR(8) NOT NULL DEFAULT 'AM' COMMENT '开始时段：AM/PM',
    end_period VARCHAR(8) NOT NULL DEFAULT 'PM' COMMENT '结束时段：AM/PM',
    total_days DECIMAL(6,1) NOT NULL COMMENT '申请总天数（由明细汇总，步长 0.5 天）',
    reason VARCHAR(500) NOT NULL COMMENT '请假事由',
    contact_phone VARCHAR(32) NULL COMMENT '紧急联系电话',
    handover_remark VARCHAR(500) NULL COMMENT '工作交接说明',
    status VARCHAR(16) NOT NULL DEFAULT 'RUNNING' COMMENT '状态：RUNNING/APPROVED/REJECTED/WITHDRAWN/CLOSED',
    process_definition_key VARCHAR(64) NOT NULL COMMENT '流程定义 key',
    process_instance_id VARCHAR(128) NULL COMMENT '流程实例 ID（流程启动成功后写入）',
    request_id VARCHAR(64) NULL COMMENT '提交幂等键（同创建人唯一）',
    actual_end_date DATE NULL COMMENT '销假实际结束日期',
    actual_end_period VARCHAR(8) NULL COMMENT '销假实际结束时时段：AM/PM',
    cancelled_days DECIMAL(6,1) NOT NULL DEFAULT 0.0 COMMENT '销假取消天数（恢复年假余额）',
    cancel_reason VARCHAR(500) NULL COMMENT '销假原因',
    cancelled_at DATETIME NULL COMMENT '销假时间',
    cancelled_by BIGINT UNSIGNED NULL COMMENT '办理销假用户ID（逻辑引用）',
    deleted TINYINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '逻辑删除：0 未删除 / 1 已删除',
    created_by BIGINT UNSIGNED NOT NULL COMMENT '创建人用户ID（数据权限归属人列）',
    updated_by BIGINT UNSIGNED NULL COMMENT '最后更新人用户ID',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间（提交时间）',
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_biz_leave_apply_no (apply_no),
    UNIQUE KEY uk_biz_leave_apply_requester_request (created_by, request_id),
    KEY idx_biz_leave_apply_applicant (applicant_id, created_at),
    KEY idx_biz_leave_apply_dept (dept_id, created_at),
    KEY idx_biz_leave_apply_status (status),
    KEY idx_biz_leave_apply_process (process_instance_id),
    CONSTRAINT chk_biz_leave_apply_type CHECK (
        leave_type IN ('ANNUAL', 'COMPENSATORY', 'SICK', 'PERSONAL', 'MARRIAGE', 'MATERNITY', 'BEREAVEMENT')
    ),
    CONSTRAINT chk_biz_leave_apply_period CHECK (start_period IN ('AM', 'PM') AND end_period IN ('AM', 'PM')),
    CONSTRAINT chk_biz_leave_apply_status CHECK (status IN ('RUNNING', 'APPROVED', 'REJECTED', 'WITHDRAWN', 'CLOSED')),
    CONSTRAINT chk_biz_leave_apply_dates CHECK (start_date <= end_date),
    CONSTRAINT chk_biz_leave_apply_days CHECK (total_days > 0 AND total_days <= 60),
    CONSTRAINT chk_biz_leave_apply_cancelled CHECK (cancelled_days >= 0 AND cancelled_days <= total_days),
    CONSTRAINT chk_biz_leave_apply_actual_period CHECK (actual_end_period IS NULL OR actual_end_period IN ('AM', 'PM')),
    CONSTRAINT chk_biz_leave_apply_deleted CHECK (deleted IN (0, 1))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='请假申请主表';

CREATE TABLE biz_leave_apply_detail (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    apply_id BIGINT UNSIGNED NOT NULL COMMENT '请假申请主表ID',
    leave_date DATE NOT NULL COMMENT '请假日期（工作日）',
    period VARCHAR(8) NOT NULL COMMENT '时段：FULL 全天 / AM 上午 / PM 下午',
    days DECIMAL(4,1) NOT NULL COMMENT '天数：FULL=1.0，AM/PM=0.5',
    remark VARCHAR(200) NULL COMMENT '明细备注',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_biz_leave_apply_detail_slot (apply_id, leave_date, period),
    KEY idx_biz_leave_apply_detail_date (leave_date),
    CONSTRAINT fk_biz_leave_apply_detail_apply FOREIGN KEY (apply_id) REFERENCES biz_leave_apply (id) ON DELETE CASCADE,
    CONSTRAINT chk_biz_leave_apply_detail_period CHECK (period IN ('FULL', 'AM', 'PM')),
    CONSTRAINT chk_biz_leave_apply_detail_days CHECK (
        (period = 'FULL' AND days = 1.0) OR (period IN ('AM', 'PM') AND days = 0.5)
    )
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='请假申请明细表';