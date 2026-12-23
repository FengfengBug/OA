package com.oa.common.api;

import java.time.Instant;

/**
 * 统一接口返回体。
 *
 * @param code      业务状态码，0 表示成功
 * @param message   提示信息
 * @param data      响应数据
 * @param timestamp 响应时间（UTC）
 * @param <T>       数据类型
 */
public record Result<T>(int code, String message, T data, Instant timestamp) {

    public static <T> Result<T> ok() {
        return ok(null);
    }

    public static <T> Result<T> ok(T data) {
        return ok(data, ResultCode.SUCCESS.message());
    }

    public static <T> Result<T> ok(T data, String message) {
        return new Result<>(ResultCode.SUCCESS.code(), message, data, Instant.now());
    }

    public static <T> Result<T> fail(ResultCode resultCode) {
        return fail(resultCode, resultCode.message());
    }

    public static <T> Result<T> fail(ResultCode resultCode, String message) {
        return fail(resultCode.code(), message);
    }

    public static <T> Result<T> fail(int code, String message) {
        return new Result<>(code, message, null, Instant.now());
    }
}