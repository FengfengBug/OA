-- V2: 认证与 RBAC 基础表结构
-- 详细设计见 docs/ER.md。
-- 关系约定：
--   - sys_dept.parent_id / sys_menu.parent_id 使用 0 作为虚拟根节点，不建立自引用外键，树结构由服务层维护。
--   - sys_user.dept_id -> sys_dept.id（RESTRICT：部门下存在用户时禁止物理删除）。
--   - sys_user_role / sys_role_menu 为多对多关联表（物理删除关联记录时级联清理）。
--   - leader_user_id / created_by / updated_by 为逻辑引用，不建外键以避免循环依赖并保留审计信息。
-- 状态约定：
--   - status：1 启用 / 0 停用；deleted：0 正常 / 1 已逻辑删除。
--   - sys_role.data_scope：1 本人 / 2 本部门 / 3 本部门及下级 / 4 全公司。
--   - sys_menu.menu_type：M 目录 / C 菜单 / F 按钮。

CREATE TABLE sys_dept (
    id             BIGINT UNSIGNED  NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    parent_id      BIGINT UNSIGNED  NOT NULL DEFAULT 0 COMMENT '父部门ID，0 表示根部门',
    ancestors      VARCHAR(500)     NOT NULL DEFAULT '0' COMMENT '祖先路径（逗号分隔且不含自身），如 0,1,3',
    dept_name      VARCHAR(100)     NOT NULL COMMENT '部门名称',
    dept_code      VARCHAR(64)      NOT NULL COMMENT '部门编码（全局唯一）',
    leader_user_id BIGINT UNSIGNED  DEFAULT NULL COMMENT '部门负责人用户ID（逻辑引用 sys_user.id）',
    sort_order     INT              NOT NULL DEFAULT 0 COMMENT '同级排序值（升序）',
    phone          VARCHAR(32)      DEFAULT NULL COMMENT '联系电话',
    email          VARCHAR(128)     DEFAULT NULL COMMENT '邮箱',
    status         TINYINT UNSIGNED NOT NULL DEFAULT 1 COMMENT '状态：1启用 0停用',
    deleted        TINYINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '逻辑删除：0正常 1已删除',
    remark         VARCHAR(500)     DEFAULT NULL COMMENT '备注',
    created_by     BIGINT UNSIGNED  DEFAULT NULL COMMENT '创建人用户ID',
    updated_by     BIGINT UNSIGNED  DEFAULT NULL COMMENT '更新人用户ID',
    created_at     DATETIME         NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_at     DATETIME         NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_sys_dept_code (dept_code),
    KEY idx_sys_dept_parent_id (parent_id),
    KEY idx_sys_dept_ancestors (ancestors(191)),
    KEY idx_sys_dept_leader_user_id (leader_user_id),
    CONSTRAINT chk_sys_dept_status CHECK (status IN (0, 1)),
    CONSTRAINT chk_sys_dept_deleted CHECK (deleted IN (0, 1))
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '部门表（树形结构，ancestors 为物化祖先路径）';

CREATE TABLE sys_user (
    id            BIGINT UNSIGNED  NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    username      VARCHAR(64)      NOT NULL COMMENT '登录账号（全局唯一）',
    password      VARCHAR(255)     NOT NULL COMMENT '密码哈希（BCrypt/Argon2，禁止存储明文）',
    real_name     VARCHAR(64)      NOT NULL COMMENT '真实姓名',
    nickname      VARCHAR(64)      DEFAULT NULL COMMENT '显示昵称',
    job_title     VARCHAR(64)      DEFAULT NULL COMMENT '岗位/职位名称',
    dept_id       BIGINT UNSIGNED  NOT NULL COMMENT '所属部门ID',
    email         VARCHAR(128)     DEFAULT NULL COMMENT '邮箱',
    phone         VARCHAR(32)      DEFAULT NULL COMMENT '手机号',
    avatar_url    VARCHAR(500)     DEFAULT NULL COMMENT '头像地址',
    status        TINYINT UNSIGNED NOT NULL DEFAULT 1 COMMENT '状态：1启用 0停用',
    last_login_at DATETIME         DEFAULT NULL COMMENT '最后登录时间',
    last_login_ip VARCHAR(45)      DEFAULT NULL COMMENT '最后登录IP（兼容IPv6）',
    deleted       TINYINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '逻辑删除：0正常 1已删除',
    remark        VARCHAR(500)     DEFAULT NULL COMMENT '备注',
    created_by    BIGINT UNSIGNED  DEFAULT NULL COMMENT '创建人用户ID',
    updated_by    BIGINT UNSIGNED  DEFAULT NULL COMMENT '更新人用户ID',
    created_at    DATETIME         NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_at    DATETIME         NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_sys_user_username (username),
    KEY idx_sys_user_dept_id (dept_id),
    KEY idx_sys_user_status_deleted (status, deleted),
    CONSTRAINT fk_sys_user_dept FOREIGN KEY (dept_id) REFERENCES sys_dept (id)
        ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT chk_sys_user_status CHECK (status IN (0, 1)),
    CONSTRAINT chk_sys_user_deleted CHECK (deleted IN (0, 1))
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '系统用户表';

CREATE TABLE sys_role (
    id         BIGINT UNSIGNED  NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    role_name  VARCHAR(64)      NOT NULL COMMENT '角色名称',
    role_code  VARCHAR(64)      NOT NULL COMMENT '角色编码（全局唯一，如 ADMIN/DEPT_MANAGER）',
    data_scope TINYINT UNSIGNED NOT NULL DEFAULT 1 COMMENT '数据权限范围：1本人 2本部门 3本部门及下级 4全公司',
    sort_order INT              NOT NULL DEFAULT 0 COMMENT '排序值（升序）',
    status     TINYINT UNSIGNED NOT NULL DEFAULT 1 COMMENT '状态：1启用 0停用',
    deleted    TINYINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '逻辑删除：0正常 1已删除',
    remark     VARCHAR(500)     DEFAULT NULL COMMENT '备注',
    created_by BIGINT UNSIGNED  DEFAULT NULL COMMENT '创建人用户ID',
    updated_by BIGINT UNSIGNED  DEFAULT NULL COMMENT '更新人用户ID',
    created_at DATETIME         NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_at DATETIME         NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_sys_role_name (role_name),
    UNIQUE KEY uk_sys_role_code (role_code),
    KEY idx_sys_role_status_deleted (status, deleted),
    CONSTRAINT chk_sys_role_data_scope CHECK (data_scope BETWEEN 1 AND 4),
    CONSTRAINT chk_sys_role_status CHECK (status IN (0, 1)),
    CONSTRAINT chk_sys_role_deleted CHECK (deleted IN (0, 1))
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '系统角色表（含数据权限范围）';

CREATE TABLE sys_menu (
    id         BIGINT UNSIGNED  NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    parent_id  BIGINT UNSIGNED  NOT NULL DEFAULT 0 COMMENT '父菜单ID，0 表示根菜单',
    menu_name  VARCHAR(64)      NOT NULL COMMENT '菜单/权限名称',
    menu_type  CHAR(1)          NOT NULL COMMENT '类型：M目录 C菜单 F按钮',
    path       VARCHAR(200)     DEFAULT NULL COMMENT '前端路由路径（M/C）',
    component  VARCHAR(200)     DEFAULT NULL COMMENT '前端组件路径（C）',
    redirect   VARCHAR(200)     DEFAULT NULL COMMENT '重定向路径（M）',
    permission VARCHAR(128)     DEFAULT NULL COMMENT '权限标识（如 system:user:list；非空时全局唯一）',
    icon       VARCHAR(64)      DEFAULT NULL COMMENT '图标名称',
    sort_order INT              NOT NULL DEFAULT 0 COMMENT '排序值（升序）',
    visible    TINYINT UNSIGNED NOT NULL DEFAULT 1 COMMENT '菜单可见性：1显示 0隐藏',
    status     TINYINT UNSIGNED NOT NULL DEFAULT 1 COMMENT '状态：1启用 0停用',
    deleted    TINYINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '逻辑删除：0正常 1已删除',
    remark     VARCHAR(500)     DEFAULT NULL COMMENT '备注',
    created_by BIGINT UNSIGNED  DEFAULT NULL COMMENT '创建人用户ID',
    updated_by BIGINT UNSIGNED  DEFAULT NULL COMMENT '更新人用户ID',
    created_at DATETIME         NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_at DATETIME         NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_sys_menu_permission (permission),
    KEY idx_sys_menu_parent_id (parent_id),
    KEY idx_sys_menu_type_status (menu_type, status),
    CONSTRAINT chk_sys_menu_type CHECK (menu_type IN ('M', 'C', 'F')),
    CONSTRAINT chk_sys_menu_visible CHECK (visible IN (0, 1)),
    CONSTRAINT chk_sys_menu_status CHECK (status IN (0, 1)),
    CONSTRAINT chk_sys_menu_deleted CHECK (deleted IN (0, 1))
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '系统菜单表（目录/菜单/按钮权限）';

CREATE TABLE sys_user_role (
    user_id    BIGINT UNSIGNED NOT NULL COMMENT '用户ID',
    role_id    BIGINT UNSIGNED NOT NULL COMMENT '角色ID',
    created_at DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '授权时间',
    PRIMARY KEY (user_id, role_id),
    KEY idx_sys_user_role_role_id (role_id),
    CONSTRAINT fk_sys_user_role_user FOREIGN KEY (user_id) REFERENCES sys_user (id)
        ON DELETE CASCADE ON UPDATE RESTRICT,
    CONSTRAINT fk_sys_user_role_role FOREIGN KEY (role_id) REFERENCES sys_role (id)
        ON DELETE CASCADE ON UPDATE RESTRICT
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '用户-角色关联表';

CREATE TABLE sys_role_menu (
    role_id    BIGINT UNSIGNED NOT NULL COMMENT '角色ID',
    menu_id    BIGINT UNSIGNED NOT NULL COMMENT '菜单ID',
    created_at DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '授权时间',
    PRIMARY KEY (role_id, menu_id),
    KEY idx_sys_role_menu_menu_id (menu_id),
    CONSTRAINT fk_sys_role_menu_role FOREIGN KEY (role_id) REFERENCES sys_role (id)
        ON DELETE CASCADE ON UPDATE RESTRICT,
    CONSTRAINT fk_sys_role_menu_menu FOREIGN KEY (menu_id) REFERENCES sys_menu (id)
        ON DELETE CASCADE ON UPDATE RESTRICT
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '角色-菜单关联表';