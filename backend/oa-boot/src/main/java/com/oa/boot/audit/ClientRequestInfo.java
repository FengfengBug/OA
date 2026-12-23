package com.oa.boot.audit;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * 当前 HTTP 请求的审计元数据。
 *
 * <p>客户端 IP 直接取 Servlet 容器的 {@code remoteAddr}，不信任客户端可伪造的
 * {@code X-Forwarded-For}；若部署在反向代理之后，应通过容器/Spring Boot 的
 * forward-headers 配置解析可信代理头。</p>
 *
 * @param method    HTTP 方法
 * @param uri       请求路径
 * @param ip        客户端 IP
 * @param userAgent 客户端 User-Agent
 */
public record ClientRequestInfo(String method, String uri, String ip, String userAgent) {

    private static final ClientRequestInfo EMPTY = new ClientRequestInfo(null, null, null, null);

    public static ClientRequestInfo from(HttpServletRequest request) {
        if (request == null) {
            return EMPTY;
        }
        return new ClientRequestInfo(
                AuditValues.blankToNull(request.getMethod(), AuditValues.REQUEST_METHOD_MAX),
                AuditValues.blankToNull(request.getRequestURI(), AuditValues.REQUEST_URI_MAX),
                AuditValues.blankToNull(request.getRemoteAddr(), AuditValues.IP_MAX),
                AuditValues.blankToNull(request.getHeader("User-Agent"), AuditValues.USER_AGENT_MAX));
    }

    public static ClientRequestInfo current() {
        RequestAttributes attributes = RequestContextHolder.getRequestAttributes();
        if (attributes instanceof ServletRequestAttributes servletAttributes) {
            return from(servletAttributes.getRequest());
        }
        return EMPTY;
    }
}