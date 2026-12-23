package com.oa.common.api;

import org.springframework.http.HttpStatus;

/**
 * 统一业务状态码。
 *
 * <p>成功码为 0；错误码采用 5 位数字：前 3 位对应 HTTP 状态码，后 2 位为业务细分。</p>
 */
public enum ResultCode {

    SUCCESS(0, "操作成功", HttpStatus.OK),

    BAD_REQUEST(40000, "请求参数错误", HttpStatus.BAD_REQUEST),
    VALIDATION_ERROR(40001, "参数校验失败", HttpStatus.BAD_REQUEST),

    UNAUTHORIZED(40100, "未登录或登录已过期", HttpStatus.UNAUTHORIZED),
    FORBIDDEN(40300, "无权访问该资源", HttpStatus.FORBIDDEN),
    NOT_FOUND(40400, "请求的资源不存在", HttpStatus.NOT_FOUND),
    METHOD_NOT_ALLOWED(40500, "请求方法不支持", HttpStatus.METHOD_NOT_ALLOWED),
    CONFLICT(40900, "资源状态冲突", HttpStatus.CONFLICT),
    UNSUPPORTED_MEDIA_TYPE(41500, "不支持的媒体类型", HttpStatus.UNSUPPORTED_MEDIA_TYPE),

    INTERNAL_ERROR(50000, "系统内部错误", HttpStatus.INTERNAL_SERVER_ERROR);

    private final int code;
    private final String message;
    private final HttpStatus httpStatus;

    ResultCode(int code, String message, HttpStatus httpStatus) {
        this.code = code;
        this.message = message;
        this.httpStatus = httpStatus;
    }

    public int code() {
        return code;
    }

    public String message() {
        return message;
    }

    public HttpStatus httpStatus() {
        return httpStatus;
    }
}