-- V3: 登录日志与操作日志
-- 详细设计见 docs/ER.md 与 docs/AUDIT_LOG.md。
-- 约定：
--   - user_id 为逻辑引用（不建外键），账号或用户被删除后仍保留历史审计记录。
--   - status：1 成功 / 0 失败。
--   - sys_login_log 记录每次登录尝试的结果；sys_oper_log 记录标注 @OperationLog 的控制器操作。
--   - sys_oper_log.request_params 只保存脱敏并截断后的 JSON，禁止保存密码、令牌等敏感明文。

CREATE TABLE sys_login_log (
    id         BIGINT UNSIGNED  NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    user_id    BIGINT UNSIGNED  DEFAULT NULL COMMENT '用户ID（账号不存在时为空，逻辑引用 sys_user.id）',
    username   VARCHAR(64)      NOT NULL COMMENT '登录账号（失败时记录输入的账号）',
    status     TINYINT UNSIGNED NOT NULL COMMENT '登录结果：1成功 0失败',
    ip         VARCHAR(45)      DEFAULT NULL COMMENT '客户端IP（兼容IPv6）',
    user_agent VARCHAR(500)     DEFAULT NULL COMMENT '客户端 User-Agent',
    message    VARCHAR(500)     DEFAULT NULL COMMENT '结果说明（失败时为通用原因，不记录密码）',
    login_at   DATETIME         NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '登录时间',
    PRIMARY KEY (id),
    KEY idx_sys_login_log_user_id (user_id),
    KEY idx_sys_login_log_username (username),
    KEY idx_sys_login_log_login_at (login_at),
    KEY idx_sys_login_log_status (status),
    CONSTRAINT chk_sys_login_log_status CHECK (status IN (0, 1))
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '登录日志表';

CREATE TABLE sys_oper_log (
    id             BIGINT UNSIGNED  NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    user_id        BIGINT UNSIGNED  DEFAULT NULL COMMENT '操作人用户ID（逻辑引用 sys_user.id）',
    username       VARCHAR(64)      DEFAULT NULL COMMENT '操作人登录账号',
    module         VARCHAR(64)      NOT NULL COMMENT '业务模块',
    operation      VARCHAR(128)     NOT NULL COMMENT '操作名称',
    oper_type      VARCHAR(16)      NOT NULL COMMENT '操作类型：LOGIN/LOGOUT/REFRESH/CREATE/UPDATE/DELETE/QUERY/EXPORT/IMPORT/OTHER',
    request_method VARCHAR(10)      DEFAULT NULL COMMENT 'HTTP 请求方法',
    request_uri    VARCHAR(500)     DEFAULT NULL COMMENT '请求路径',
    java_method    VARCHAR(255)     NOT NULL COMMENT '切点方法（全限定类名#方法名）',
    request_params TEXT             DEFAULT NULL COMMENT '脱敏并截断后的请求参数 JSON',
    status         TINYINT UNSIGNED NOT NULL DEFAULT 1 COMMENT '操作结果：1成功 0失败',
    error_msg      VARCHAR(1000)    DEFAULT NULL COMMENT '失败异常信息',
    cost_ms        BIGINT UNSIGNED  NOT NULL DEFAULT 0 COMMENT '耗时（毫秒）',
    ip             VARCHAR(45)      DEFAULT NULL COMMENT '客户端IP（兼容IPv6）',
    user_agent     VARCHAR(500)     DEFAULT NULL COMMENT '客户端 User-Agent',
    oper_at        DATETIME         NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '操作时间',
    PRIMARY KEY (id),
    KEY idx_sys_oper_log_user_id (user_id),
    KEY idx_sys_oper_log_oper_at (oper_at),
    KEY idx_sys_oper_log_type_status (oper_type, status),
    KEY idx_sys_oper_log_module (module),
    CONSTRAINT chk_sys_oper_log_status CHECK (status IN (0, 1)),
    CONSTRAINT chk_sys_oper_log_type CHECK (oper_type IN (
        'LOGIN', 'LOGOUT', 'REFRESH', 'CREATE', 'UPDATE', 'DELETE',
        'QUERY', 'EXPORT', 'IMPORT', 'OTHER'
    ))
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '操作日志表';