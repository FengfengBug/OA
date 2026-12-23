package com.oa.boot.audit;

import java.lang.reflect.Method;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;

import com.oa.boot.dto.auth.AuthTokenResponse;
import com.oa.boot.dto.auth.UserProfile;
import com.oa.boot.security.JwtTokenService;
import com.oa.common.api.Result;
import com.oa.common.log.OperationLog;
import com.oa.system.entity.SysOperLog;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.aop.support.AopUtils;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

/**
 * 操作日志 AOP 切面：拦截标注 {@link OperationLog} 的控制器方法。
 *
 * <p>成功与异常返回均记录（异常记录后原样抛出）；请求参数脱敏并截断；当前认证用户从
 * {@code SecurityContext} 的 JWT 主体获取。日志写入异常被隔离，不影响业务结果。</p>
 */
@Aspect
@Component
public class OperationLogAspect {

    private static final Logger log = LoggerFactory.getLogger(OperationLogAspect.class);

    private final OperLogService operLogService;
    private final OperationLogSanitizer sanitizer;

    public OperationLogAspect(OperLogService operLogService, OperationLogSanitizer sanitizer) {
        this.operLogService = operLogService;
        this.sanitizer = sanitizer;
    }

    @Around("@annotation(com.oa.common.log.OperationLog) || @within(com.oa.common.log.OperationLog)")
    public Object around(ProceedingJoinPoint joinPoint) throws Throwable {
        MethodSignature signature = (MethodSignature) joinPoint.getSignature();
        OperationLog annotation = resolveAnnotation(joinPoint, signature);
        if (annotation == null) {
            return joinPoint.proceed();
        }

        long startNanos = System.nanoTime();
        long startMillis = System.currentTimeMillis();
        Throwable failure = null;
        Object result = null;
        try {
            result = joinPoint.proceed();
            return result;
        } catch (Throwable ex) {
            failure = ex;
            throw ex;
        } finally {
            try {
                SysOperLog entry = buildEntry(joinPoint, signature, annotation, result, failure,
                        startNanos, startMillis);
                operLogService.record(entry);
            } catch (RuntimeException ex) {
                log.warn("记录操作日志失败: module={}, operation={}",
                        annotation.module(), annotation.operation(), ex);
            }
        }
    }

    private SysOperLog buildEntry(ProceedingJoinPoint joinPoint, MethodSignature signature,
            OperationLog annotation, Object result, Throwable failure, long startNanos, long startMillis) {
        SysOperLog entry = new SysOperLog();
        entry.setModule(annotation.module());
        entry.setOperation(annotation.operation());
        entry.setOperType(annotation.type().name());
        entry.setJavaMethod(javaMethod(joinPoint, signature));
        entry.setRequestParams(annotation.saveParams() ? sanitizer.sanitize(signature, joinPoint.getArgs()) : null);
        entry.setStatus(failure == null ? OperLogService.STATUS_SUCCESS : OperLogService.STATUS_FAILURE);
        entry.setErrorMsg(failure == null ? null : errorMessage(failure));
        long elapsedNanos = Math.max(0L, System.nanoTime() - startNanos);
        entry.setCostMs(elapsedNanos / 1_000_000L);
        entry.setOperAt(LocalDateTime.ofInstant(Instant.ofEpochMilli(startMillis), ZoneId.systemDefault()));

        ClientRequestInfo requestInfo = ClientRequestInfo.current();
        entry.setRequestMethod(requestInfo.method());
        entry.setRequestUri(requestInfo.uri());
        entry.setIp(requestInfo.ip());
        entry.setUserAgent(requestInfo.userAgent());

        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.isAuthenticated()
                && authentication.getPrincipal() instanceof Jwt jwt) {
            entry.setUserId(parseUserId(jwt.getSubject()));
            Object usernameClaim = jwt.getClaims().get(JwtTokenService.CLAIM_USERNAME);
            entry.setUsername(usernameClaim == null ? null : String.valueOf(usernameClaim));
        }
        // 刷新令牌接口通常不携带访问令牌：成功时从返回的用户资料补齐操作人，便于审计归属
        Object payload = result instanceof Result<?> resultWrapper ? resultWrapper.data() : result;
        if (entry.getUserId() == null && payload instanceof AuthTokenResponse tokenResponse) {
            UserProfile user = tokenResponse.user();
            if (user != null) {
                entry.setUserId(user.id());
                entry.setUsername(user.username());
            }
        }
        return entry;
    }

    private OperationLog resolveAnnotation(ProceedingJoinPoint joinPoint, MethodSignature signature) {
        Method method = signature.getMethod();
        OperationLog annotation = AnnotatedElementUtils.findMergedAnnotation(method, OperationLog.class);
        if (annotation != null) {
            return annotation;
        }
        Object target = joinPoint.getTarget();
        if (target != null) {
            Method specificMethod = AopUtils.getMostSpecificMethod(method, target.getClass());
            annotation = AnnotatedElementUtils.findMergedAnnotation(specificMethod, OperationLog.class);
            if (annotation != null) {
                return annotation;
            }
            annotation = AnnotatedElementUtils.findMergedAnnotation(target.getClass(), OperationLog.class);
            if (annotation != null) {
                return annotation;
            }
        }
        return AnnotatedElementUtils.findMergedAnnotation(signature.getDeclaringType(), OperationLog.class);
    }

    private String javaMethod(ProceedingJoinPoint joinPoint, MethodSignature signature) {
        Method method = signature.getMethod();
        Object target = joinPoint.getTarget();
        if (target != null) {
            method = AopUtils.getMostSpecificMethod(method, target.getClass());
        }
        return method.getDeclaringClass().getName() + "#" + method.getName();
    }

    private String errorMessage(Throwable failure) {
        if (failure == null) {
            return null;
        }
        String message = failure.getMessage();
        if (message == null || message.isBlank()) {
            return failure.getClass().getSimpleName();
        }
        return AuditValues.truncate(message, AuditValues.ERROR_MSG_MAX);
    }

    private static Long parseUserId(String subject) {
        if (subject == null || subject.isBlank()) {
            return null;
        }
        try {
            return Long.valueOf(subject);
        } catch (NumberFormatException ex) {
            return null;
        }
    }
}