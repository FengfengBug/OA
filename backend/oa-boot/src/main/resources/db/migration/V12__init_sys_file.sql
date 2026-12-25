-- V12: 文件中心元数据表（Task7.4）
-- 文件内容存入 MinIO（oa.storage.minio.bucket，默认 oa-files），数据库仅保存元数据与对象键；
-- 对象键由服务端生成，格式 file-center/{yyyy}/{MM}/{uuid}.{ext}，不接受客户端指定，避免路径穿越。
-- 删除采用软删除（deleted=1），对象删除为尽力而为，文件列表/下载/删除均按数据权限过滤。

CREATE TABLE sys_file (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    original_name VARCHAR(200) NOT NULL COMMENT '原始文件名（已清洗路径与控制字符）',
    extension VARCHAR(16) NOT NULL COMMENT '小写扩展名（不含点）',
    content_type VARCHAR(100) NOT NULL COMMENT '服务端按扩展名解析的 MIME 类型',
    size_bytes BIGINT UNSIGNED NOT NULL COMMENT '文件大小（字节）',
    sha256 CHAR(64) NOT NULL COMMENT '内容 SHA-256 十六进制摘要',
    category VARCHAR(16) NOT NULL DEFAULT 'GENERAL' COMMENT '文件分类：GENERAL/CONTRACT/INVOICE/ATTENDANCE/OTHER',
    object_key VARCHAR(255) NOT NULL COMMENT 'MinIO 对象键',
    uploader_id BIGINT UNSIGNED NOT NULL COMMENT '上传人用户ID（数据权限归属人列）',
    uploader_name VARCHAR(64) NOT NULL COMMENT '上传人显示名（保存时快照）',
    dept_id BIGINT UNSIGNED NOT NULL COMMENT '上传人所属部门ID（保存时快照，数据权限归属部门列）',
    dept_name VARCHAR(100) NULL COMMENT '上传人所属部门名称（保存时快照）',
    remark VARCHAR(200) NULL COMMENT '备注',
    deleted TINYINT NOT NULL DEFAULT 0 COMMENT '逻辑删除：0 未删除 / 1 已删除',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '上传时间',
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_sys_file_object_key (object_key),
    KEY idx_sys_file_uploader (uploader_id),
    KEY idx_sys_file_dept (dept_id),
    KEY idx_sys_file_category (category),
    KEY idx_sys_file_created (created_at),
    CONSTRAINT chk_sys_file_size CHECK (size_bytes >= 1 AND size_bytes <= 104857600),
    CONSTRAINT chk_sys_file_category CHECK (category IN ('GENERAL', 'CONTRACT', 'INVOICE', 'ATTENDANCE', 'OTHER')),
    CONSTRAINT chk_sys_file_deleted CHECK (deleted IN (0, 1)),
    CONSTRAINT chk_sys_file_sha256 CHECK (CHAR_LENGTH(sha256) = 64)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='文件中心元数据表';