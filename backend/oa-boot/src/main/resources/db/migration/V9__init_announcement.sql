-- V9: 公告通知与已读/未读统计（Task7.1）
-- 1) cms_notice：公告主表（草稿 DRAFT / 已发布 PUBLISHED / 已下架 WITHDRAWN，逻辑删除）。
-- 2) cms_notice_read：公告已读回执表（公告 + 用户唯一，幂等标记已读）。
-- 3) 统计口径：接收人 = 当前启用且未删除的 sys_user；发布时自动为发布人写入已读回执。

CREATE TABLE cms_notice (
    id              BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    notice_no       VARCHAR(32)     NOT NULL COMMENT '公告编号（AN-yyyyMMdd-8位随机大写十六进制）',
    title           VARCHAR(150)    NOT NULL COMMENT '公告标题',
    category        VARCHAR(16)     NOT NULL COMMENT '公告分类：NOTICE 通知 / POLICY 制度 / ACTIVITY 活动 / SYSTEM 系统',
    priority        VARCHAR(16)     NOT NULL DEFAULT 'NORMAL' COMMENT '优先级：NORMAL 普通 / IMPORTANT 重要 / URGENT 紧急',
    pinned          TINYINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '是否置顶：0 否 / 1 是',
    summary         VARCHAR(255)    NULL COMMENT '摘要（可选；列表缺省时由正文截取展示）',
    content         MEDIUMTEXT      NOT NULL COMMENT '公告正文（纯文本，1–20000 字符）',
    status          VARCHAR(16)     NOT NULL DEFAULT 'DRAFT' COMMENT '状态：DRAFT 草稿 / PUBLISHED 已发布 / WITHDRAWN 已下架',
    publisher_id    BIGINT UNSIGNED NOT NULL COMMENT '发布人用户ID',
    publisher_name  VARCHAR(64)     NOT NULL COMMENT '发布人显示名（创建时快照）',
    published_at    DATETIME        NULL COMMENT '发布时间（发布时写入）',
    withdrawn_at    DATETIME        NULL COMMENT '下架时间',
    withdrawn_by    BIGINT UNSIGNED NULL COMMENT '下架操作人用户ID',
    withdraw_reason VARCHAR(200)    NULL COMMENT '下架原因（可选）',
    deleted         TINYINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '逻辑删除：0 未删除 / 1 已删除',
    created_by      BIGINT UNSIGNED NOT NULL COMMENT '创建人用户ID',
    updated_by      BIGINT UNSIGNED NULL COMMENT '最后更新人用户ID',
    created_at      DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_at      DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_cms_notice_no (notice_no),
    KEY idx_cms_notice_feed (status, deleted, pinned, published_at),
    KEY idx_cms_notice_publisher (publisher_id, created_at),
    KEY idx_cms_notice_created (deleted, created_at),
    CONSTRAINT chk_cms_notice_category CHECK (category IN ('NOTICE', 'POLICY', 'ACTIVITY', 'SYSTEM')),
    CONSTRAINT chk_cms_notice_priority CHECK (priority IN ('NORMAL', 'IMPORTANT', 'URGENT')),
    CONSTRAINT chk_cms_notice_pinned CHECK (pinned IN (0, 1)),
    CONSTRAINT chk_cms_notice_status CHECK (status IN ('DRAFT', 'PUBLISHED', 'WITHDRAWN')),
    CONSTRAINT chk_cms_notice_deleted CHECK (deleted IN (0, 1)),
    CONSTRAINT chk_cms_notice_title_len CHECK (CHAR_LENGTH(title) BETWEEN 1 AND 150),
    CONSTRAINT chk_cms_notice_content_len CHECK (CHAR_LENGTH(content) BETWEEN 1 AND 20000),
    CONSTRAINT chk_cms_notice_published CHECK (status = 'DRAFT' OR published_at IS NOT NULL)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '公告通知主表';

CREATE TABLE cms_notice_read (
    id        BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    notice_id BIGINT UNSIGNED NOT NULL COMMENT '公告ID（cms_notice.id）',
    user_id   BIGINT UNSIGNED NOT NULL COMMENT '已读用户ID（sys_user.id）',
    read_at   DATETIME        NOT NULL COMMENT '首次已读时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_cms_notice_read_notice_user (notice_id, user_id),
    KEY idx_cms_notice_read_user (user_id, read_at),
    CONSTRAINT fk_cms_notice_read_notice FOREIGN KEY (notice_id) REFERENCES cms_notice (id) ON DELETE CASCADE
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '公告已读回执表';