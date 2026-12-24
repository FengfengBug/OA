-- V8: 采购/用印申请与流程变量 LIST 类型支持（Task5.4）
-- 1) wf_process_variable.variable_type 新增 LIST：用于多实例会签审批人列表等字符串列表变量，
--    value_text 以英文逗号分隔保存（列表元素不允许包含逗号/换行），读取时还原为字符串列表。
-- 2) biz_purchase_apply / biz_purchase_item：采购申请主表与明细子表（数量 × 单价汇总金额）。
-- 3) biz_seal_apply：用印申请表（用印类型、文件、份数、用印日期、合同金额、归档编号）。

ALTER TABLE wf_process_variable
    DROP CHECK chk_wf_process_variable_type,
    ADD CONSTRAINT chk_wf_process_variable_type CHECK (variable_type IN ('STRING', 'BOOLEAN', 'NUMBER', 'LIST'));

CREATE TABLE biz_purchase_apply (
    id                      BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    apply_no                VARCHAR(32)     NOT NULL COMMENT '采购申请单号（业务标识 businessKey）',
    archive_no              VARCHAR(40)     NOT NULL COMMENT '归档编号（提交时预留，全局唯一）',
    applicant_id            BIGINT UNSIGNED NOT NULL COMMENT '申请人用户ID',
    applicant_name          VARCHAR(64)     NOT NULL COMMENT '申请人姓名（提交时快照）',
    dept_id                 BIGINT UNSIGNED NOT NULL COMMENT '申请人部门ID（提交时快照，数据权限归属部门列）',
    dept_name               VARCHAR(100)    NULL COMMENT '申请人部门名称（提交时快照）',
    title                   VARCHAR(128)    NOT NULL COMMENT '采购标题/事由',
    remark                  VARCHAR(500)    NULL COMMENT '采购备注/补充说明',
    total_amount            DECIMAL(12, 2)  NOT NULL COMMENT '采购总金额（明细数量×单价汇总，单位：元）',
    status                  VARCHAR(16)     NOT NULL DEFAULT 'RUNNING' COMMENT '审批状态：RUNNING/APPROVED/REJECTED/WITHDRAWN',
    process_definition_key  VARCHAR(64)     NOT NULL COMMENT '流程定义 key',
    process_instance_id     VARCHAR(128)    NULL COMMENT '流程实例 ID（流程启动成功后写入）',
    request_id              VARCHAR(64)     NULL COMMENT '提交幂等键（同创建人唯一）',
    archived_at             DATETIME        NULL COMMENT '归档时间（审批回调归档时写入，本任务为空）',
    deleted                 TINYINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '逻辑删除：0 未删除 / 1 已删除',
    created_by              BIGINT UNSIGNED NOT NULL COMMENT '创建人用户ID（数据权限归属人列）',
    updated_by              BIGINT UNSIGNED NULL COMMENT '最后更新人用户ID',
    created_at              DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间（提交时间）',
    updated_at              DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_biz_purchase_apply_no (apply_no),
    UNIQUE KEY uk_biz_purchase_apply_archive_no (archive_no),
    UNIQUE KEY uk_biz_purchase_apply_requester_request (created_by, request_id),
    KEY idx_biz_purchase_apply_applicant (applicant_id, created_at),
    KEY idx_biz_purchase_apply_dept (dept_id, created_at),
    KEY idx_biz_purchase_apply_status (status),
    KEY idx_biz_purchase_apply_process (process_instance_id),
    CONSTRAINT chk_biz_purchase_apply_status CHECK (status IN ('RUNNING', 'APPROVED', 'REJECTED', 'WITHDRAWN')),
    CONSTRAINT chk_biz_purchase_apply_amount CHECK (total_amount > 0 AND total_amount <= 9999999.99),
    CONSTRAINT chk_biz_purchase_apply_deleted CHECK (deleted IN (0, 1))
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '采购申请主表';

CREATE TABLE biz_purchase_item (
    id             BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    apply_id       BIGINT UNSIGNED NOT NULL COMMENT '采购申请主表ID',
    sort_order     INT UNSIGNED    NOT NULL DEFAULT 0 COMMENT '明细顺序（从 0 开始）',
    item_name      VARCHAR(128)    NOT NULL COMMENT '物品名称',
    specification  VARCHAR(128)    NULL COMMENT '规格型号（可选）',
    unit           VARCHAR(16)     NOT NULL COMMENT '计量单位（如 台/套/箱）',
    quantity       DECIMAL(10, 2)  NOT NULL COMMENT '数量（>0，两位小数）',
    unit_price     DECIMAL(12, 2)  NOT NULL COMMENT '单价（元，>0，两位小数）',
    amount         DECIMAL(12, 2)  NOT NULL COMMENT '行金额 = 数量 × 单价（两位小数）',
    remark         VARCHAR(200)    NULL COMMENT '明细备注',
    created_at     DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    PRIMARY KEY (id),
    KEY idx_biz_purchase_item_apply (apply_id, sort_order, id),
    CONSTRAINT fk_biz_purchase_item_apply FOREIGN KEY (apply_id) REFERENCES biz_purchase_apply (id) ON DELETE CASCADE,
    CONSTRAINT chk_biz_purchase_item_quantity CHECK (quantity > 0 AND quantity <= 99999.99),
    CONSTRAINT chk_biz_purchase_item_unit_price CHECK (unit_price > 0 AND unit_price <= 999999.99),
    CONSTRAINT chk_biz_purchase_item_amount CHECK (amount > 0 AND amount <= 1000000.00)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '采购申请明细表';

CREATE TABLE biz_seal_apply (
    id                      BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    apply_no                VARCHAR(32)     NOT NULL COMMENT '用印申请单号（业务标识 businessKey）',
    archive_no              VARCHAR(40)     NOT NULL COMMENT '归档编号（提交时预留，全局唯一）',
    applicant_id            BIGINT UNSIGNED NOT NULL COMMENT '申请人用户ID',
    applicant_name          VARCHAR(64)     NOT NULL COMMENT '申请人姓名（提交时快照）',
    dept_id                 BIGINT UNSIGNED NOT NULL COMMENT '申请人部门ID（提交时快照，数据权限归属部门列）',
    dept_name               VARCHAR(100)    NULL COMMENT '申请人部门名称（提交时快照）',
    title                   VARCHAR(128)    NOT NULL COMMENT '用印标题/事由',
    seal_type               VARCHAR(16)     NOT NULL COMMENT '印章类型：OFFICIAL/CONTRACT/FINANCE/LEGAL/HR/OTHER',
    document_name           VARCHAR(128)    NOT NULL COMMENT '用印文件名称',
    copies                  INT UNSIGNED    NOT NULL COMMENT '用印份数（1~100）',
    use_date                DATE            NOT NULL COMMENT '用印日期（不得早于提交当天）',
    contract_amount         DECIMAL(12, 2)  NOT NULL DEFAULT 0.00 COMMENT '涉及合同/文件金额（元，非合同类可为 0.00）',
    counterparty            VARCHAR(128)    NULL COMMENT '合同相对方/文件接收方（可选）',
    remark                  VARCHAR(500)    NULL COMMENT '用印备注/补充说明',
    status                  VARCHAR(16)     NOT NULL DEFAULT 'RUNNING' COMMENT '审批状态：RUNNING/APPROVED/REJECTED/WITHDRAWN',
    process_definition_key  VARCHAR(64)     NOT NULL COMMENT '流程定义 key',
    process_instance_id     VARCHAR(128)    NULL COMMENT '流程实例 ID（流程启动成功后写入）',
    request_id              VARCHAR(64)     NULL COMMENT '提交幂等键（同创建人唯一）',
    archived_at             DATETIME        NULL COMMENT '归档时间（审批回调归档时写入，本任务为空）',
    deleted                 TINYINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '逻辑删除：0 未删除 / 1 已删除',
    created_by              BIGINT UNSIGNED NOT NULL COMMENT '创建人用户ID（数据权限归属人列）',
    updated_by              BIGINT UNSIGNED NULL COMMENT '最后更新人用户ID',
    created_at              DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间（提交时间）',
    updated_at              DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_biz_seal_apply_no (apply_no),
    UNIQUE KEY uk_biz_seal_apply_archive_no (archive_no),
    UNIQUE KEY uk_biz_seal_apply_requester_request (created_by, request_id),
    KEY idx_biz_seal_apply_applicant (applicant_id, created_at),
    KEY idx_biz_seal_apply_dept (dept_id, created_at),
    KEY idx_biz_seal_apply_status (status),
    KEY idx_biz_seal_apply_process (process_instance_id),
    CONSTRAINT chk_biz_seal_apply_type CHECK (seal_type IN ('OFFICIAL', 'CONTRACT', 'FINANCE', 'LEGAL', 'HR', 'OTHER')),
    CONSTRAINT chk_biz_seal_apply_copies CHECK (copies >= 1 AND copies <= 100),
    CONSTRAINT chk_biz_seal_apply_amount CHECK (contract_amount >= 0 AND contract_amount <= 9999999.99),
    CONSTRAINT chk_biz_seal_apply_status CHECK (status IN ('RUNNING', 'APPROVED', 'REJECTED', 'WITHDRAWN')),
    CONSTRAINT chk_biz_seal_apply_deleted CHECK (deleted IN (0, 1))
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '用印申请主表';