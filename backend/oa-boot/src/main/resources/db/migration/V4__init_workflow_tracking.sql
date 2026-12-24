-- V4: 工作流业务绑定、流程变量快照与业务侧审批记录（Task4.5）
-- 详细设计见 docs/ER.md 与 docs/FLOWABLE.md §12。
-- 约定：
--   - 三张表属于 oa-workflow 模块；业务标识、用户、部门、流程实例均为逻辑引用，不建外键，
--     避免业务单据删除或 Flowable 历史清理后阻断工作流追踪数据。
--   - wf_business_binding：每次成功启动流程写入一条绑定记录，记录 businessKey、业务类型、表单 key、
--     流程定义/实例、发起人、流程状态与起止时间；同一 businessKey 可因重新发起而存在多条绑定，
--     默认取最新一条（id 最大），历史实例可通过 process_instance_id 精确查询。
--   - wf_process_variable：启动流程时全部流程变量（标准变量 + 业务变量）的业务侧快照，
--     每个实例每个变量一行，支持按业务标识/变量名查询；variable_type 取 STRING/BOOLEAN/NUMBER，
--     数值以十进制文本精确保存（避免浮点误差）。
--   - biz_approval_record：所有运行期命令（START/APPROVE/REJECT/WITHDRAW/TRANSFER/ADD_SIGN/DELEGATE/URGE/CC）
--     的追加式审批记录，与 Flowable 命令处于同一事务；加签与抄送按目标用户逐人记录。
--     “我的已办”只查询 action IN ('APPROVE','REJECT') 且 operator_id = 当前用户，按 occurred_at、id 倒序分页。

CREATE TABLE wf_business_binding (
    id                      BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    business_key            VARCHAR(128)    NOT NULL COMMENT '业务标识（业务单据编号/业务主键）',
    business_type           VARCHAR(64)     NOT NULL COMMENT '业务类型（未显式传入时回退 form_key 或流程定义 key）',
    form_key                VARCHAR(128)    DEFAULT NULL COMMENT '表单标识',
    process_definition_id   VARCHAR(128)    NOT NULL COMMENT '流程定义ID（Flowable ACT_RE_PROCDEF.ID_）',
    process_definition_key  VARCHAR(64)     NOT NULL COMMENT '流程定义key',
    process_instance_id     VARCHAR(128)    NOT NULL COMMENT '流程实例ID（Flowable ACT_RU_EXECUTION.PROC_INST_ID_）',
    process_status          VARCHAR(16)     NOT NULL DEFAULT 'RUNNING' COMMENT '流程状态：RUNNING/COMPLETED/WITHDRAWN/REJECTED',
    initiator_id            BIGINT UNSIGNED NOT NULL COMMENT '发起人用户ID（逻辑引用 sys_user.id）',
    initiator_name          VARCHAR(64)     DEFAULT NULL COMMENT '发起人展示名快照',
    initiator_dept_id       BIGINT UNSIGNED DEFAULT NULL COMMENT '发起人部门ID快照',
    started_at              DATETIME        NOT NULL COMMENT '流程启动时间',
    finished_at             DATETIME        DEFAULT NULL COMMENT '流程结束时间（运行中为空）',
    created_at              DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_at              DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_wf_business_binding_process_instance (process_instance_id),
    KEY idx_wf_business_binding_business_key (business_key, id),
    KEY idx_wf_business_binding_business_form (business_key, form_key, id),
    KEY idx_wf_business_binding_status (process_status),
    KEY idx_wf_business_binding_initiator (initiator_id),
    CONSTRAINT chk_wf_business_binding_status CHECK (process_status IN (
        'RUNNING', 'COMPLETED', 'WITHDRAWN', 'REJECTED'
    ))
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '工作流业务单据绑定表';

CREATE TABLE wf_process_variable (
    id                   BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    process_instance_id  VARCHAR(128)    NOT NULL COMMENT '流程实例ID（逻辑引用 wf_business_binding.process_instance_id）',
    business_key         VARCHAR(128)    NOT NULL COMMENT '业务标识（冗余，便于按业务单据查询变量）',
    variable_key         VARCHAR(64)     NOT NULL COMMENT '变量名',
    variable_type        VARCHAR(16)     NOT NULL COMMENT '变量类型：STRING/BOOLEAN/NUMBER',
    value_text           VARCHAR(2000)   NOT NULL COMMENT '变量值文本（数值为十进制规范文本，布尔为 true/false）',
    created_at           DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_wf_process_variable_instance_key (process_instance_id, variable_key),
    KEY idx_wf_process_variable_business_key (business_key, variable_key),
    CONSTRAINT chk_wf_process_variable_type CHECK (variable_type IN ('STRING', 'BOOLEAN', 'NUMBER'))
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '工作流流程变量快照表';

CREATE TABLE biz_approval_record (
    id                      BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键ID（审批记录ID）',
    process_instance_id     VARCHAR(128)    NOT NULL COMMENT '流程实例ID',
    process_definition_id   VARCHAR(128)    DEFAULT NULL COMMENT '流程定义ID',
    process_definition_key  VARCHAR(64)     DEFAULT NULL COMMENT '流程定义key',
    business_key            VARCHAR(128)    DEFAULT NULL COMMENT '业务标识快照',
    task_id                 VARCHAR(128)    DEFAULT NULL COMMENT '任务ID（发起/撤回/抄送等无任务时为空）',
    task_name               VARCHAR(255)    DEFAULT NULL COMMENT '任务名称快照',
    task_definition_key     VARCHAR(128)    DEFAULT NULL COMMENT '任务节点key快照',
    action                  VARCHAR(16)     NOT NULL COMMENT '动作：START/APPROVE/REJECT/WITHDRAW/TRANSFER/ADD_SIGN/DELEGATE/URGE/CC',
    result_status           VARCHAR(32)     DEFAULT NULL COMMENT '执行结果状态（如 APPROVED/COMPLETED/SIGN_PENDING/REJECTED/DELEGATED 等）',
    operator_id             BIGINT UNSIGNED NOT NULL COMMENT '操作人用户ID（逻辑引用 sys_user.id）',
    target_user_id          BIGINT UNSIGNED DEFAULT NULL COMMENT '目标用户ID（转办/委派目标、加签参与人、抄送接收人）',
    target_node             VARCHAR(128)    DEFAULT NULL COMMENT '驳回目标节点key（仅回退到指定节点时有值）',
    comment_id              VARCHAR(128)    DEFAULT NULL COMMENT 'Flowable 评论ID（approve/reject 等写评论的命令）',
    comment_text            VARCHAR(1000)   DEFAULT NULL COMMENT '有效意见/原因/说明文本快照（含默认文案）',
    occurred_at             DATETIME(3)     NOT NULL COMMENT '操作发生时间',
    created_at              DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    PRIMARY KEY (id),
    KEY idx_biz_approval_record_instance (process_instance_id, occurred_at, id),
    KEY idx_biz_approval_record_operator (operator_id, action, occurred_at, id),
    KEY idx_biz_approval_record_business_key (business_key),
    KEY idx_biz_approval_record_task (task_id),
    CONSTRAINT chk_biz_approval_record_action CHECK (action IN (
        'START', 'APPROVE', 'REJECT', 'WITHDRAW', 'TRANSFER', 'ADD_SIGN', 'DELEGATE', 'URGE', 'CC'
    ))
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '业务侧审批记录表';