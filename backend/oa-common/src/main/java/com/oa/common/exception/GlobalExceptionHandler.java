package com.oa.common.exception;

import java.sql.SQLException;
import java.util.stream.Collectors;

import jakarta.validation.ConstraintViolationException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.BindException;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.async.AsyncRequestNotUsableException;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import com.oa.common.api.Result;
import com.oa.common.api.ResultCode;

/**
 * 全局异常处理器：将业务异常与常见 Web 异常统一转换为 {@link Result}。
 *
 * <p>HTTP 状态码与 {@link ResultCode#httpStatus()} 保持一致，响应体结构统一为
 * {@code {code, message, data, timestamp}}；未知异常只返回通用提示，不暴露堆栈或内部信息。</p>
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<Result<Void>> handleBusinessException(BusinessException ex) {
        ResultCode resultCode = ex.getResultCode();
        String message = ex.getMessage() == null || ex.getMessage().isBlank()
                ? resultCode.message()
                : ex.getMessage();
        log.debug("业务异常: code={}, message={}", resultCode.code(), message);
        return build(resultCode, message);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Result<Void>> handleMethodArgumentNotValid(MethodArgumentNotValidException ex) {
        String detail = ex.getBindingResult().getFieldErrors().stream()
                .map(this::formatFieldError)
                .collect(Collectors.joining("; "));
        return buildValidationError(detail);
    }

    @ExceptionHandler(BindException.class)
    public ResponseEntity<Result<Void>> handleBindException(BindException ex) {
        String detail = ex.getBindingResult().getFieldErrors().stream()
                .map(this::formatFieldError)
                .collect(Collectors.joining("; "));
        return buildValidationError(detail);
    }

    @ExceptionHandler(HandlerMethodValidationException.class)
    public ResponseEntity<Result<Void>> handleHandlerMethodValidation(HandlerMethodValidationException ex) {
        String detail = ex.getParameterValidationResults().stream()
                .flatMap(result -> {
                    String parameterName = result.getMethodParameter().getParameterName();
                    String prefix = parameterName == null || parameterName.isBlank() ? "" : parameterName + ": ";
                    return result.getResolvableErrors().stream()
                            .map(error -> prefix + error.getDefaultMessage());
                })
                .distinct()
                .collect(Collectors.joining("; "));
        return buildValidationError(detail);
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<Result<Void>> handleConstraintViolation(ConstraintViolationException ex) {
        String detail = ex.getConstraintViolations().stream()
                .map(violation -> violation.getPropertyPath() + ": " + violation.getMessage())
                .collect(Collectors.joining("; "));
        return buildValidationError(detail);
    }

    @ExceptionHandler({
            MissingServletRequestParameterException.class,
            MethodArgumentTypeMismatchException.class,
            HttpMessageNotReadableException.class
    })
    public ResponseEntity<Result<Void>> handleBadRequest(Exception ex) {
        String message;
        if (ex instanceof MissingServletRequestParameterException missing) {
            message = "缺少必填参数: " + missing.getParameterName();
        } else if (ex instanceof MethodArgumentTypeMismatchException mismatch) {
            message = "参数类型错误: " + mismatch.getName();
        } else {
            message = "请求体格式错误或无法解析";
        }
        log.debug("请求参数异常: {}", message);
        return build(ResultCode.BAD_REQUEST, message);
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<Result<Void>> handleMaxUploadSizeExceeded(MaxUploadSizeExceededException ex) {
        return build(ResultCode.BAD_REQUEST, "上传文件大小超过系统限制");
    }

    @ExceptionHandler(MissingServletRequestPartException.class)
    public ResponseEntity<Result<Void>> handleMissingServletRequestPart(MissingServletRequestPartException ex) {
        return build(ResultCode.BAD_REQUEST, "缺少必填文件字段: " + ex.getRequestPartName());
    }

    @ExceptionHandler(MultipartException.class)
    public ResponseEntity<Result<Void>> handleMultipart(MultipartException ex) {
        log.debug("文件上传请求异常: {}", ex.getMessage());
        return build(ResultCode.BAD_REQUEST, "文件上传请求格式错误");
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<Result<Void>> handleNoResourceFound(NoResourceFoundException ex) {
        return build(ResultCode.NOT_FOUND, ResultCode.NOT_FOUND.message());
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<Result<Void>> handleMethodNotSupported(HttpRequestMethodNotSupportedException ex) {
        String method = ex.getMethod() == null ? "" : " " + ex.getMethod();
        return build(ResultCode.METHOD_NOT_ALLOWED, "不支持的请求方法:" + method);
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<Result<Void>> handleMediaTypeNotSupported(HttpMediaTypeNotSupportedException ex) {
        return build(ResultCode.UNSUPPORTED_MEDIA_TYPE, ResultCode.UNSUPPORTED_MEDIA_TYPE.message());
    }

    /**
     * SSE 等流式请求的连接被客户端关闭后响应已不可写，此时不能再序列化统一的 JSON 错误体。
     */
    @ExceptionHandler(AsyncRequestNotUsableException.class)
    public void handleAsyncRequestNotUsable(AsyncRequestNotUsableException ex) {
        log.debug("异步请求连接已断开: {}", ex.getMessage());
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<Result<Void>> handleUnexpectedException(Exception ex) {
        if (isTransientConcurrencyFailure(ex)) {
            log.warn("并发冲突（已转换为可重试冲突）: {}", ex.getMessage());
            return build(ResultCode.CONFLICT, "操作冲突，请稍后重试");
        }
        log.error("未处理的系统异常", ex);
        return build(ResultCode.INTERNAL_ERROR, ResultCode.INTERNAL_ERROR.message());
    }

    /**
     * 数据库死锁/锁等待超时（MySQL 1213/1205、SQLState 40xxx）或 Spring 并发异常属于可重试瞬态错误，统一返回 409。
     */
    private boolean isTransientConcurrencyFailure(Throwable error) {
        Throwable current = error;
        int depth = 0;
        while (current != null && depth++ < 20) {
            if (current instanceof SQLException sql && (sql.getErrorCode() == 1213 || sql.getErrorCode() == 1205
                    || (sql.getSQLState() != null && sql.getSQLState().startsWith("40")))) {
                return true;
            }
            String className = current.getClass().getName();
            if ("org.springframework.dao.ConcurrencyFailureException".equals(className)
                    || "org.springframework.dao.DeadlockLoserDataAccessException".equals(className)
                    || "org.springframework.dao.CannotAcquireLockException".equals(className)
                    || "org.springframework.dao.OptimisticLockingFailureException".equals(className)) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }

    private ResponseEntity<Result<Void>> buildValidationError(String detail) {
        String message = detail == null || detail.isBlank()
                ? ResultCode.VALIDATION_ERROR.message()
                : detail;
        return build(ResultCode.VALIDATION_ERROR, message);
    }

    private String formatFieldError(FieldError error) {
        return error.getField() + ": " + error.getDefaultMessage();
    }

    private ResponseEntity<Result<Void>> build(ResultCode resultCode, String message) {
        return ResponseEntity.status(resultCode.httpStatus())
                .body(Result.fail(resultCode, message));
    }
}