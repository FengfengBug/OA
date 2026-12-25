package com.oa.business.dashboard.dto;

/**
 * 考勤状态分布条目。
 *
 * @param status 状态编码
 * @param label  中文标签
 * @param count  记录数
 */
public record AttendanceStatusCount(String status, String label, long count) {
}