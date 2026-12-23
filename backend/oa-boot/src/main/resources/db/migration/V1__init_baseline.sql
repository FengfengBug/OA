-- V1: OA 系统基线表结构
-- 系统参数配置表：保存可运行时调整的全局参数（如系统名称），也用于 Task1.5 基线联调验证。

CREATE TABLE sys_config (
    id           BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    config_key   VARCHAR(100)    NOT NULL COMMENT '参数键',
    config_value VARCHAR(500)    NOT NULL COMMENT '参数值',
    config_name  VARCHAR(100)    NOT NULL COMMENT '参数名称',
    remark       VARCHAR(500)    DEFAULT NULL COMMENT '备注',
    created_at   DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_at   DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_sys_config_key (config_key)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '系统参数配置表';

INSERT INTO sys_config (config_key, config_value, config_name, remark)
VALUES ('system.name', 'OA 工作流协同办公系统', '系统名称', 'Flyway 基线迁移初始化');