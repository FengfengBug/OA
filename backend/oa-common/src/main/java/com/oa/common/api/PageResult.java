package com.oa.common.api;

import java.util.List;

/**
 * 统一分页返回体。
 *
 * @param total   总记录数
 * @param page    当前页码（从 1 开始）
 * @param size    每页条数
 * @param records 当前页记录
 * @param <T>     记录类型
 */
public record PageResult<T>(long total, long page, long size, List<T> records) {

    public PageResult {
        records = records == null ? List.of() : List.copyOf(records);
    }

    public static <T> PageResult<T> of(long total, long page, long size, List<T> records) {
        return new PageResult<>(total, page, size, records);
    }
}