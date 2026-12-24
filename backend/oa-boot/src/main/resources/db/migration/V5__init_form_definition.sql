-- V5: 动态表单定义（Task5.1）
-- 详细设计见 docs/ER.md §3.13 与 docs/DYNAMIC_FORM.md。
-- 约定：
--   - wf_form_definition 每行是一个不可变的表单版本；同一 form_key 每次创建草稿版本号 +1，
--     历史版本保留用于追溯。修改表单应创建新版本后发布，不原地覆盖已发布版本。
--   - status：DRAFT 草稿 / PUBLISHED 当前发布版本 / ARCHIVED 已归档（被新发布版本替代或历史版本）。
--     同一 form_key 同一时刻至多一个 PUBLISHED 版本，由 FormDefinitionService 在事务内维护。
--   - schema_json 为表单定义 JSON（schemaVersion=1，字段类型/校验/条件可见性等），写入前由服务端
--     严格校验并规范化为确定顺序，详见 docs/DYNAMIC_FORM.md；不存可执行脚本或任意 HTML。
--   - created_by / updated_by 为逻辑引用 sys_user.id，不建外键，保留创建人与发布人审计信息。

CREATE TABLE wf_form_definition (
    id           BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    form_key     VARCHAR(64)     NOT NULL COMMENT '表单标识（同 key 多版本）',
    form_name    VARCHAR(128)    NOT NULL COMMENT '表单名称',
    description  VARCHAR(500)    DEFAULT NULL COMMENT '表单说明',
    version      INT UNSIGNED    NOT NULL COMMENT '版本号（同 form_key 从 1 递增）',
    status       VARCHAR(16)     NOT NULL DEFAULT 'DRAFT' COMMENT '状态：DRAFT草稿 PUBLISHED已发布 ARCHIVED已归档',
    schema_json  JSON            NOT NULL COMMENT '表单定义 JSON（schemaVersion/columns/fields/validation/visibleWhen）',
    published_at DATETIME        DEFAULT NULL COMMENT '发布时间（PUBLISHED/ARCHIVED 的历史发布时间）',
    created_by   BIGINT UNSIGNED NOT NULL COMMENT '创建人用户ID（逻辑引用 sys_user.id）',
    updated_by   BIGINT UNSIGNED DEFAULT NULL COMMENT '最后更新人用户ID（逻辑引用 sys_user.id）',
    created_at   DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_at   DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_wf_form_definition_key_version (form_key, version),
    KEY idx_wf_form_definition_key_status (form_key, status),
    KEY idx_wf_form_definition_status (status),
    CONSTRAINT chk_wf_form_definition_status CHECK (status IN ('DRAFT', 'PUBLISHED', 'ARCHIVED'))
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '动态表单定义表';