package com.oa.common.exception;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Method;
import java.sql.SQLException;

import org.junit.jupiter.api.Test;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.context.request.async.AsyncRequestNotUsableException;

import com.oa.common.api.Result;
import com.oa.common.api.ResultCode;

class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    void businessExceptionUsesItsResultCodeAndHttpStatus() {
        ResponseEntity<Result<Void>> response = handler.handleBusinessException(
                new BusinessException(ResultCode.NOT_FOUND, "配置项不存在"));

        assertEquals(HttpStatus.NOT_FOUND, response.getStatusCode());
        Result<Void> body = response.getBody();
        assertEquals(40400, body.code());
        assertEquals("配置项不存在", body.message());
        assertNull(body.data());
    }

    @Test
    void unexpectedExceptionHidesInternalDetails() {
        ResponseEntity<Result<Void>> response = handler.handleUnexpectedException(
                new IllegalStateException("internal-secret-detail"));

        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, response.getStatusCode());
        Result<Void> body = response.getBody();
        assertEquals(50000, body.code());
        assertEquals(ResultCode.INTERNAL_ERROR.message(), body.message());
        assertFalse(body.message().contains("internal-secret-detail"));
    }

    @Test
    void missingRequestParameterReturnsBadRequest() {
        ResponseEntity<Result<Void>> response = handler.handleBadRequest(
                new MissingServletRequestParameterException("configKey", "String"));

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertEquals(40000, response.getBody().code());
        assertTrue(response.getBody().message().contains("configKey"));
    }

    @Test
    void methodNotSupportedReturnsMethodNotAllowed() {
        ResponseEntity<Result<Void>> response = handler.handleMethodNotSupported(
                new HttpRequestMethodNotSupportedException("PUT"));

        assertEquals(HttpStatus.METHOD_NOT_ALLOWED, response.getStatusCode());
        assertEquals(40500, response.getBody().code());
        assertTrue(response.getBody().message().contains("PUT"));
    }

    @Test
    void methodArgumentNotValidReturnsValidationError() throws NoSuchMethodException {
        Method method = DummyTarget.class.getDeclaredMethod("handle", String.class);
        MethodParameter parameter = new MethodParameter(method, 0);
        BeanPropertyBindingResult bindingResult = new BeanPropertyBindingResult(new Object(), "dto");
        bindingResult.addError(new FieldError("dto", "name", "不能为空"));
        MethodArgumentNotValidException ex = new MethodArgumentNotValidException(parameter, bindingResult);

        ResponseEntity<Result<Void>> response = handler.handleMethodArgumentNotValid(ex);

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertEquals(40001, response.getBody().code());
        assertEquals("name: 不能为空", response.getBody().message());
    }

    @Test
    void wrappedDatabaseDeadlockMapsToConflictWithoutLeakingInternalDetails() {
        SQLException deadlock = new SQLException("Deadlock found when trying to get lock", "40001", 1213);
        RuntimeException wrapped = new RuntimeException("mybatis wrapper", new IllegalStateException(deadlock));

        ResponseEntity<Result<Void>> response = handler.handleUnexpectedException(wrapped);

        assertEquals(HttpStatus.CONFLICT, response.getStatusCode());
        assertEquals(40900, response.getBody().code());
        assertEquals("操作冲突，请稍后重试", response.getBody().message());
        assertFalse(response.getBody().message().contains("mybatis wrapper"));
    }

    @Test
    void lockWaitTimeoutMapsToConflict() {
        SQLException lockWait = new SQLException("Lock wait timeout exceeded", "HY000", 1205);

        ResponseEntity<Result<Void>> response = handler.handleUnexpectedException(
                new RuntimeException("mybatis wrapper", lockWait));

        assertEquals(HttpStatus.CONFLICT, response.getStatusCode());
        assertEquals(40900, response.getBody().code());
        assertEquals("操作冲突，请稍后重试", response.getBody().message());
        assertNull(response.getBody().data());
    }

    @Test
    void disconnectedAsyncRequestIsSwallowedWithoutWritingJson() {
        AsyncRequestNotUsableException ex = new AsyncRequestNotUsableException("Response not usable after response errors");
        assertDoesNotThrow(() -> handler.handleAsyncRequestNotUsable(ex));
    }

    private static class DummyTarget {
        @SuppressWarnings("unused")
        void handle(String name) {
        }
    }
}