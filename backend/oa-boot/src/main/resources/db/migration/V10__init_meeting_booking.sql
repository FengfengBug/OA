-- V10: 会议室预约与时间冲突校验（Task7.2）
-- 1) meeting_room：会议室主表（ENABLED 可用 / DISABLED 停用，不物理删除）。
-- 2) meeting_booking：预约记录表（BOOKED 已预约 / CANCELLED 已取消）。
-- 3) 时间冲突口径：同一会议室、BOOKED 状态、半开区间 [start_time, end_time) 重叠即冲突；服务层对会议室行加 FOR UPDATE 锁串行化。

CREATE TABLE meeting_room (
    id          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    name        VARCHAR(64)     NOT NULL COMMENT '会议室名称（唯一）',
    location    VARCHAR(128)    NOT NULL COMMENT '位置（楼栋/楼层/房间号）',
    capacity    INT UNSIGNED    NOT NULL COMMENT '容纳人数',
    equipment   VARCHAR(255)    NULL COMMENT '设备说明（如：电视、白板、视频会议）',
    description VARCHAR(500)    NULL COMMENT '补充说明',
    status      VARCHAR(16)     NOT NULL DEFAULT 'ENABLED' COMMENT '状态：ENABLED 可用 / DISABLED 停用',
    sort_order  INT             NOT NULL DEFAULT 0 COMMENT '排序值（越小越靠前）',
    created_by  BIGINT UNSIGNED NOT NULL COMMENT '创建人用户ID',
    updated_by  BIGINT UNSIGNED NULL COMMENT '最后更新人用户ID',
    created_at  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_at  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_meeting_room_name (name),
    KEY idx_meeting_room_status (status, sort_order, id),
    CONSTRAINT chk_meeting_room_capacity CHECK (capacity BETWEEN 1 AND 500),
    CONSTRAINT chk_meeting_room_status CHECK (status IN ('ENABLED', 'DISABLED')),
    CONSTRAINT chk_meeting_room_name_len CHECK (CHAR_LENGTH(name) BETWEEN 1 AND 64),
    CONSTRAINT chk_meeting_room_location_len CHECK (CHAR_LENGTH(location) BETWEEN 1 AND 128)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '会议室主表';

CREATE TABLE meeting_booking (
    id             BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键ID',
    booking_no     VARCHAR(32)     NOT NULL COMMENT '预约编号（MB-yyyyMMdd-8位大写十六进制）',
    room_id        BIGINT UNSIGNED NOT NULL COMMENT '会议室ID（meeting_room.id）',
    title          VARCHAR(100)    NOT NULL COMMENT '会议主题',
    purpose        VARCHAR(500)    NULL COMMENT '会议说明/用途',
    attendee_count INT UNSIGNED    NULL COMMENT '参会人数（可选，不得超过会议室容量）',
    organizer_id   BIGINT UNSIGNED NOT NULL COMMENT '预约人用户ID',
    organizer_name VARCHAR(64)     NOT NULL COMMENT '预约人显示名（创建时快照）',
    start_time     DATETIME        NOT NULL COMMENT '预约开始时间（含）',
    end_time       DATETIME        NOT NULL COMMENT '预约结束时间（不含）',
    status         VARCHAR(16)     NOT NULL DEFAULT 'BOOKED' COMMENT '状态：BOOKED 已预约 / CANCELLED 已取消',
    cancelled_at   DATETIME        NULL COMMENT '取消时间',
    cancelled_by   BIGINT UNSIGNED NULL COMMENT '取消操作人用户ID',
    cancel_reason  VARCHAR(200)    NULL COMMENT '取消原因（可选）',
    created_by     BIGINT UNSIGNED NOT NULL COMMENT '创建人用户ID',
    updated_by     BIGINT UNSIGNED NULL COMMENT '最后更新人用户ID',
    created_at     DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_at     DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_meeting_booking_no (booking_no),
    KEY idx_meeting_booking_room_time (room_id, status, start_time, end_time),
    KEY idx_meeting_booking_organizer (organizer_id, start_time),
    KEY idx_meeting_booking_start (status, start_time),
    CONSTRAINT fk_meeting_booking_room FOREIGN KEY (room_id) REFERENCES meeting_room (id),
    CONSTRAINT chk_meeting_booking_time CHECK (end_time > start_time),
    CONSTRAINT chk_meeting_booking_title_len CHECK (CHAR_LENGTH(title) BETWEEN 1 AND 100),
    CONSTRAINT chk_meeting_booking_attendee CHECK (attendee_count IS NULL OR attendee_count BETWEEN 1 AND 500),
    CONSTRAINT chk_meeting_booking_status CHECK (status IN ('BOOKED', 'CANCELLED')),
    CONSTRAINT chk_meeting_booking_cancelled CHECK (status = 'BOOKED' OR cancelled_at IS NOT NULL)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '会议室预约记录表';