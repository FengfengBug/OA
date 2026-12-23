package com.oa.common.exception;

import java.util.Objects;

import com.oa.common.api.ResultCode;

/**
 * 可预期的业务异常，由全局异常处理器转换为统一返回体。
 */
public class BusinessException extends RuntimeException {

    private final ResultCode resultCode;

    public BusinessException(ResultCode resultCode) {
        this(resultCode, resultCode.message());
    }

    public BusinessException(ResultCode resultCode, String message) {
        super(message);
        this.resultCode = Objects.requireNonNull(resultCode, "resultCode 不能为空");
    }

    public BusinessException(ResultCode resultCode, String message, Throwable cause) {
        super(message, cause);
        this.resultCode = Objects.requireNonNull(resultCode, "resultCode 不能为空");
    }

    public ResultCode getResultCode() {
        return resultCode;
    }
}