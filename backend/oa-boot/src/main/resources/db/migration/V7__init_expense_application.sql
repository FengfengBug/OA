-- V7: 报销申请主子表与发票元数据（Task5.3）
-- 1) biz_expense_apply：报销申请主表（单号 apply_no 同时作为流程 businessKey）；
--    汇总金额 total_amount 由明细子表求和得出，包含 created_by / dept_id 数据权限归属列；
--    status 为审批状态，payment_status 为打款状态（本任务仅初始化为 UNPAID，打款动作留待后续任务）。
-- 2) biz_expense_item：报销明细子表（费用发生日期、类别、说明、金额），与主表一对多，ON DELETE CASCADE。
-- 3) biz_expense_invoice：发票元数据表（指向 MinIO 对象），上传时 apply_id 为空，提交报销时原子绑定到主表；
--    object_key 全局唯一，仅保存对象键与元数据，不保存二进制内容。

CREATE TABLE biz_expense_apply (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    apply_no VARCHAR(32) NOT NULL COMMENT '报销单号（业务标识 businessKey）',
    applicant_id BIGINT UNSIGNED NOT NULL COMMENT '申请人用户ID',
    applicant_name VARCHAR(64) NOT NULL COMMENT '申请人姓名（提交时快照）',
    dept_id BIGINT UNSIGNED NOT NULL COMMENT '申请人部门ID（提交时快照，数据权限归属部门列）',
    dept_name VARCHAR(100) NULL COMMENT '申请人部门名称（提交时快照）',
    title VARCHAR(128) NOT NULL COMMENT '报销标题/事由',
    remark VARCHAR(500) NULL COMMENT '报销备注/补充说明',
    total_amount DECIMAL(12,2) NOT NULL COMMENT '报销总金额（由明细子表汇总，单位：元）',
    status VARCHAR(16) NOT NULL DEFAULT 'RUNNING' COMMENT '审批状态：RUNNING/APPROVED/REJECTED/WITHDRAWN',
    payment_status VARCHAR(16) NOT NULL DEFAULT 'UNPAID' COMMENT '打款状态：UNPAID 未打款 / PAID 已打款',
    process_definition_key VARCHAR(64) NOT NULL COMMENT '流程定义 key',
    process_instance_id VARCHAR(128) NULL COMMENT '流程实例 ID（流程启动成功后写入）',
    request_id VARCHAR(64) NULL COMMENT '提交幂等键（同创建人唯一）',
    paid_at DATETIME NULL COMMENT '打款时间（后续打款任务写入）',
    paid_by BIGINT UNSIGNED NULL COMMENT '打款操作人用户ID（逻辑引用）',
    deleted TINYINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '逻辑删除：0 未删除 / 1 已删除',
    created_by BIGINT UNSIGNED NOT NULL COMMENT '创建人用户ID（数据权限归属人列）',
    updated_by BIGINT UNSIGNED NULL COMMENT '最后更新人用户ID',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间（提交时间）',
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_biz_expense_apply_no (apply_no),
    UNIQUE KEY uk_biz_expense_apply_requester_request (created_by, request_id),
    KEY idx_biz_expense_apply_applicant (applicant_id, created_at),
    KEY idx_biz_expense_apply_dept (dept_id, created_at),
    KEY idx_biz_expense_apply_status (status),
    KEY idx_biz_expense_apply_payment (payment_status),
    KEY idx_biz_expense_apply_process (process_instance_id),
    CONSTRAINT chk_biz_expense_apply_status CHECK (status IN ('RUNNING', 'APPROVED', 'REJECTED', 'WITHDRAWN')),
    CONSTRAINT chk_biz_expense_apply_payment CHECK (payment_status IN ('UNPAID', 'PAID')),
    CONSTRAINT chk_biz_expense_apply_amount CHECK (total_amount > 0 AND total_amount <= 9999999.99),
    CONSTRAINT chk_biz_expense_apply_deleted CHECK (deleted IN (0, 1))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='报销申请主表';

CREATE TABLE biz_expense_item (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    apply_id BIGINT UNSIGNED NOT NULL COMMENT '报销申请主表ID',
    sort_order INT UNSIGNED NOT NULL DEFAULT 0 COMMENT '明细顺序（从 0 开始）',
    expense_date DATE NOT NULL COMMENT '费用发生日期',
    category VARCHAR(16) NOT NULL COMMENT '费用类别：TRAVEL/TRANSPORT/HOTEL/MEAL/OFFICE/COMMUNICATION/OTHER',
    description VARCHAR(200) NOT NULL COMMENT '费用说明',
    amount DECIMAL(12,2) NOT NULL COMMENT '费用金额（元）',
    remark VARCHAR(200) NULL COMMENT '明细备注',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    PRIMARY KEY (id),
    KEY idx_biz_expense_item_apply (apply_id, sort_order, id),
    KEY idx_biz_expense_item_date (expense_date),
    CONSTRAINT fk_biz_expense_item_apply FOREIGN KEY (apply_id) REFERENCES biz_expense_apply (id) ON DELETE CASCADE,
    CONSTRAINT chk_biz_expense_item_category CHECK (
        category IN ('TRAVEL', 'TRANSPORT', 'HOTEL', 'MEAL', 'OFFICE', 'COMMUNICATION', 'OTHER')
    ),
    CONSTRAINT chk_biz_expense_item_amount CHECK (amount > 0 AND amount <= 9999999.99)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='报销申请明细表';

CREATE TABLE biz_expense_invoice (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    apply_id BIGINT UNSIGNED NULL COMMENT '关联报销申请主表ID（上传后未提交时为空）',
    uploaded_by BIGINT UNSIGNED NOT NULL COMMENT '上传人用户ID（逻辑引用）',
    original_name VARCHAR(255) NOT NULL COMMENT '原始文件名（已去除路径）',
    object_key VARCHAR(500) NOT NULL COMMENT 'MinIO 对象键',
    content_type VARCHAR(128) NOT NULL COMMENT '服务端识别的内容类型：application/pdf/image/jpeg/image/png',
    size_bytes BIGINT UNSIGNED NOT NULL COMMENT '文件字节数',
    sha256 CHAR(64) NOT NULL COMMENT '文件 SHA-256（小写十六进制）',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '上传时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_biz_expense_invoice_object_key (object_key),
    KEY idx_biz_expense_invoice_apply (apply_id),
    KEY idx_biz_expense_invoice_uploader (uploaded_by, created_at),
    CONSTRAINT fk_biz_expense_invoice_apply FOREIGN KEY (apply_id) REFERENCES biz_expense_apply (id) ON DELETE CASCADE,
    CONSTRAINT chk_biz_expense_invoice_size CHECK (size_bytes > 0),
    CONSTRAINT chk_biz_expense_invoice_content_type CHECK (
        content_type IN ('application/pdf', 'image/jpeg', 'image/png')
    ),
    CONSTRAINT chk_biz_expense_invoice_sha256 CHECK (CHAR_LENGTH(sha256) = 64)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='报销发票元数据表';