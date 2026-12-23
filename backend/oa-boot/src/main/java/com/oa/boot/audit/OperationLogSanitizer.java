package com.oa.boot.audit;

import java.io.InputStream;
import java.io.OutputStream;
import java.io.Reader;
import java.io.Writer;
import java.security.Principal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpSession;

import com.oa.common.log.OperationLog;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;
import org.springframework.validation.Errors;
import org.springframework.web.multipart.MultipartFile;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

/**
 * 操作日志请求参数脱敏器：跳过不可序列化/敏感参数，递归替换密码、令牌等敏感字段。
 */
@Component
public class OperationLogSanitizer {

    public static final String MASKED_VALUE = "***";

    private static final List<String> SENSITIVE_KEYWORDS = List.of(
            "password", "passwd", "pwd", "secret", "token", "authorization", "credential", "privatekey");

    private final JsonMapper jsonMapper;

    public OperationLogSanitizer(JsonMapper jsonMapper) {
        this.jsonMapper = jsonMapper;
    }

    /**
     * 将方法入参序列化为脱敏 JSON；没有可记录参数时返回 {@code null}。
     */
    public String sanitize(MethodSignature signature, Object[] args) {
        if (args == null || args.length == 0) {
            return null;
        }
        String[] names = signature == null ? null : signature.getParameterNames();
        Map<String, JsonNode> params = new LinkedHashMap<>();
        for (int i = 0; i < args.length; i++) {
            Object arg = args[i];
            if (isIgnored(arg)) {
                continue;
            }
            String name = names != null && i < names.length && names[i] != null && !names[i].isBlank()
                    ? names[i]
                    : "arg" + i;
            JsonNode node;
            try {
                node = jsonMapper.valueToTree(arg);
            } catch (RuntimeException ex) {
                node = JsonNodeFactory.instance.textNode("[不可序列化]");
            }
            if (node == null) {
                node = JsonNodeFactory.instance.nullNode();
            }
            sanitizeNode(node);
            params.put(name, node);
        }
        if (params.isEmpty()) {
            return null;
        }
        try {
            return AuditValues.truncate(jsonMapper.writeValueAsString(params), AuditValues.REQUEST_PARAMS_MAX);
        } catch (RuntimeException ex) {
            return "{\"_serialization_error\":true}";
        }
    }

    private void sanitizeNode(JsonNode node) {
        if (node == null) {
            return;
        }
        if (node.isObject()) {
            ObjectNode objectNode = node.asObject();
            List<Map.Entry<String, JsonNode>> entries = new ArrayList<>(objectNode.properties());
            for (Map.Entry<String, JsonNode> entry : entries) {
                if (isSensitiveKey(entry.getKey())) {
                    objectNode.put(entry.getKey(), MASKED_VALUE);
                } else {
                    sanitizeNode(entry.getValue());
                }
            }
        } else if (node.isArray()) {
            for (JsonNode item : node.asArray()) {
                sanitizeNode(item);
            }
        }
    }

    static boolean isSensitiveKey(String key) {
        if (key == null || key.isBlank()) {
            return false;
        }
        String normalized = key.toLowerCase(Locale.ROOT).replace("_", "").replace("-", "");
        for (String keyword : SENSITIVE_KEYWORDS) {
            if (normalized.contains(keyword)) {
                return true;
            }
        }
        return false;
    }

    private boolean isIgnored(Object arg) {
        if (arg == null) {
            return false;
        }
        return arg instanceof ServletRequest
                || arg instanceof ServletResponse
                || arg instanceof HttpSession
                || arg instanceof Principal
                || arg instanceof Authentication
                || arg instanceof Jwt
                || arg instanceof Errors
                || arg instanceof MultipartFile
                || arg instanceof InputStream
                || arg instanceof OutputStream
                || arg instanceof Reader
                || arg instanceof Writer;
    }
}