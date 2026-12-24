package com.oa.business.form.service;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.oa.business.form.dto.FormDefinitionDetail;
import com.oa.business.form.dto.FormDefinitionSummary;
import com.oa.business.form.entity.FormDefinition;
import com.oa.business.form.mapper.FormDefinitionMapper;
import com.oa.common.api.PageResult;
import com.oa.common.api.ResultCode;
import com.oa.common.exception.BusinessException;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 动态表单定义服务（Task5.1）：创建草稿版本、分页查询、详情查询、发布与读取已发布版本。
 *
 * <p>版本模型：同一 {@code formKey} 每次创建产生一个新的 DRAFT 版本（版本号递增）；发布某版本时，
 * 同一 {@code formKey} 下原先 PUBLISHED 的版本归档为 ARCHIVED，目标版本置为 PUBLISHED 并记录
 * {@code publishedAt}。发布已发布版本幂等；已归档版本可重新发布用于回滚。schema 写入前由
 * {@link FormSchemaValidator} 严格校验并规范化，不执行任何脚本。访问控制由控制器按钮权限完成，
 * 表单定义为全局资源，不做数据权限过滤。</p>
 */
@Service
public class FormDefinitionService {

    public static final int DEFAULT_PAGE_SIZE = 20;
    public static final int MAX_PAGE_SIZE = 100;

    private static final Set<String> STATUSES = Set.of(
            FormConstants.STATUS_DRAFT, FormConstants.STATUS_PUBLISHED, FormConstants.STATUS_ARCHIVED);
    private static final Pattern FORM_KEY_PATTERN = Pattern.compile("^[a-z][a-z0-9_-]{0,63}$");

    private final FormDefinitionMapper formDefinitionMapper;
    private final FormSchemaValidator formSchemaValidator;
    private final JsonMapper jsonMapper;

    public FormDefinitionService(
            FormDefinitionMapper formDefinitionMapper,
            FormSchemaValidator formSchemaValidator,
            JsonMapper jsonMapper) {
        this.formDefinitionMapper = formDefinitionMapper;
        this.formSchemaValidator = formSchemaValidator;
        this.jsonMapper = jsonMapper;
    }

    /**
     * 创建新的表单定义草稿版本（同 formKey 版本号自动 +1）。
     */
    @Transactional(rollbackFor = Exception.class)
    public FormDefinitionDetail createDraft(String formKey, String formName, String description,
            JsonNode schema, Long operatorId) {
        Long safeOperatorId = requireOperatorId(operatorId);
        String safeKey = requireFormKey(formKey);
        String safeName = requireFormName(formName);
        String safeDescription = optionalDescription(description);
        if (schema == null || schema.isNull()) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "表单定义 JSON 不能为空");
        }
        JsonNode normalizedSchema = formSchemaValidator.validateAndNormalize(schema);
        String schemaJson;
        try {
            schemaJson = jsonMapper.writeValueAsString(normalizedSchema);
        } catch (RuntimeException ex) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "表单定义 JSON 序列化失败");
        }

        FormDefinition latest = formDefinitionMapper.selectOne(Wrappers.<FormDefinition>lambdaQuery()
                .eq(FormDefinition::getFormKey, safeKey)
                .orderByDesc(FormDefinition::getVersion)
                .last("LIMIT 1"));
        int nextVersion = latest == null ? 1 : latest.getVersion() + 1;
        if (nextVersion > FormConstants.MAX_VERSION) {
            throw new BusinessException(ResultCode.CONFLICT,
                    "表单版本数量已达上限（" + FormConstants.MAX_VERSION + "）: " + safeKey);
        }

        LocalDateTime now = LocalDateTime.now();
        FormDefinition entity = new FormDefinition();
        entity.setFormKey(safeKey);
        entity.setFormName(safeName);
        entity.setDescription(safeDescription);
        entity.setVersion(nextVersion);
        entity.setStatus(FormConstants.STATUS_DRAFT);
        entity.setSchemaJson(schemaJson);
        entity.setCreatedBy(safeOperatorId);
        entity.setUpdatedBy(safeOperatorId);
        entity.setCreatedAt(now);
        entity.setUpdatedAt(now);
        try {
            formDefinitionMapper.insert(entity);
        } catch (DuplicateKeyException ex) {
            throw new BusinessException(ResultCode.CONFLICT, "表单版本创建冲突，请重试");
        }
        return getDefinition(entity.getId());
    }

    /**
     * 分页查询表单定义：支持 formKey 精确、formName 模糊、status 过滤，按 formKey 升序、version 倒序。
     */
    public PageResult<FormDefinitionSummary> pageDefinitions(int page, int size, String formKey,
            String formName, String status) {
        int safePage = Math.max(page, 1);
        int safeSize = size < 1 ? DEFAULT_PAGE_SIZE : Math.min(size, MAX_PAGE_SIZE);
        String safeKey = optionalText(formKey, FormConstants.MAX_FORM_KEY_LENGTH,
                "表单标识长度不能超过 " + FormConstants.MAX_FORM_KEY_LENGTH);
        String safeName = optionalText(formName, FormConstants.MAX_FORM_NAME_LENGTH,
                "表单名称长度不能超过 " + FormConstants.MAX_FORM_NAME_LENGTH);
        String safeStatus = normalizeStatusFilter(status);

        var query = Wrappers.<FormDefinition>lambdaQuery();
        if (safeKey != null) {
            query.eq(FormDefinition::getFormKey, safeKey);
        }
        if (safeName != null) {
            query.like(FormDefinition::getFormName, safeName);
        }
        if (safeStatus != null) {
            query.eq(FormDefinition::getStatus, safeStatus);
        }
        query.orderByAsc(FormDefinition::getFormKey)
                .orderByDesc(FormDefinition::getVersion)
                .orderByDesc(FormDefinition::getId);

        Page<FormDefinition> result = formDefinitionMapper.selectPage(new Page<>(safePage, safeSize), query);
        List<FormDefinitionSummary> records = result.getRecords() == null
                ? List.of()
                : result.getRecords().stream().map(this::toSummary).toList();
        return PageResult.of(result.getTotal(), safePage, safeSize, records);
    }

    /**
     * 按 ID 查询表单定义详情（含完整 schema）。
     */
    public FormDefinitionDetail getDefinition(Long id) {
        FormDefinition entity = requireEntity(id);
        return toDetail(entity);
    }

    /**
     * 按表单标识查询当前已发布版本（同一 formKey 至多一个 PUBLISHED 版本）。
     */
    public FormDefinitionDetail getPublishedByKey(String formKey) {
        String safeKey = requireFormKey(formKey);
        FormDefinition entity = formDefinitionMapper.selectOne(Wrappers.<FormDefinition>lambdaQuery()
                .eq(FormDefinition::getFormKey, safeKey)
                .eq(FormDefinition::getStatus, FormConstants.STATUS_PUBLISHED)
                .orderByDesc(FormDefinition::getVersion)
                .last("LIMIT 1"));
        if (entity == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "已发布的表单定义不存在: " + safeKey);
        }
        return toDetail(entity);
    }

    /**
     * 发布指定版本：归档同 formKey 的其他 PUBLISHED 版本并发布目标版本；对已发布版本幂等。
     */
    @Transactional(rollbackFor = Exception.class)
    public FormDefinitionDetail publish(Long id, Long operatorId) {
        Long safeOperatorId = requireOperatorId(operatorId);
        FormDefinition entity = requireEntity(id);
        if (FormConstants.STATUS_PUBLISHED.equals(entity.getStatus())) {
            return toDetail(entity);
        }

        LocalDateTime now = LocalDateTime.now();
        formDefinitionMapper.update(null, Wrappers.<FormDefinition>lambdaUpdate()
                .eq(FormDefinition::getFormKey, entity.getFormKey())
                .eq(FormDefinition::getStatus, FormConstants.STATUS_PUBLISHED)
                .ne(FormDefinition::getId, entity.getId())
                .set(FormDefinition::getStatus, FormConstants.STATUS_ARCHIVED)
                .set(FormDefinition::getUpdatedBy, safeOperatorId)
                .set(FormDefinition::getUpdatedAt, now));

        formDefinitionMapper.update(null, Wrappers.<FormDefinition>lambdaUpdate()
                .eq(FormDefinition::getId, entity.getId())
                .set(FormDefinition::getStatus, FormConstants.STATUS_PUBLISHED)
                .set(FormDefinition::getPublishedAt, now)
                .set(FormDefinition::getUpdatedBy, safeOperatorId)
                .set(FormDefinition::getUpdatedAt, now));

        return getDefinition(entity.getId());
    }

    // ---------------------------------------------------------------------
    // 校验与映射
    // ---------------------------------------------------------------------

    private FormDefinition requireEntity(Long id) {
        if (id == null || id <= 0) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "表单定义 ID 必须大于 0");
        }
        FormDefinition entity = formDefinitionMapper.selectById(id);
        if (entity == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "表单定义不存在: " + id);
        }
        return entity;
    }

    private Long requireOperatorId(Long operatorId) {
        if (operatorId == null || operatorId <= 0) {
            throw new BusinessException(ResultCode.UNAUTHORIZED, "未登录或登录已过期");
        }
        return operatorId;
    }

    private String requireFormKey(String formKey) {
        String safe = formKey == null ? "" : formKey.trim();
        if (safe.isEmpty()) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "表单标识不能为空");
        }
        if (!FORM_KEY_PATTERN.matcher(safe).matches()) {
            throw new BusinessException(ResultCode.BAD_REQUEST,
                    "表单标识必须以小写字母开头，仅包含小写字母、数字、下划线或短横线（最长 64）");
        }
        return safe;
    }

    private String requireFormName(String formName) {
        String safe = formName == null ? "" : formName.trim();
        if (safe.isEmpty()) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "表单名称不能为空");
        }
        if (safe.length() > FormConstants.MAX_FORM_NAME_LENGTH) {
            throw new BusinessException(ResultCode.BAD_REQUEST,
                    "表单名称长度不能超过 " + FormConstants.MAX_FORM_NAME_LENGTH);
        }
        return safe;
    }

    private String optionalDescription(String description) {
        if (description == null) {
            return null;
        }
        String safe = description.trim();
        if (safe.isEmpty()) {
            return null;
        }
        if (safe.length() > FormConstants.MAX_DESCRIPTION_LENGTH) {
            throw new BusinessException(ResultCode.BAD_REQUEST,
                    "表单说明长度不能超过 " + FormConstants.MAX_DESCRIPTION_LENGTH);
        }
        return safe;
    }

    private String optionalText(String value, int maxLength, String tooLongMessage) {
        if (value == null) {
            return null;
        }
        String safe = value.trim();
        if (safe.isEmpty()) {
            return null;
        }
        if (safe.length() > maxLength) {
            throw new BusinessException(ResultCode.BAD_REQUEST, tooLongMessage);
        }
        return safe;
    }

    private String normalizeStatusFilter(String status) {
        String safe = optionalText(status, 16, "状态长度不能超过 16");
        if (safe == null) {
            return null;
        }
        String normalized = safe.toUpperCase(Locale.ROOT);
        if (!STATUSES.contains(normalized)) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "表单状态只支持 DRAFT/PUBLISHED/ARCHIVED");
        }
        return normalized;
    }

    private FormDefinitionDetail toDetail(FormDefinition entity) {
        JsonNode schema = parseSchema(entity.getSchemaJson());
        return new FormDefinitionDetail(
                entity.getId(),
                entity.getFormKey(),
                entity.getFormName(),
                entity.getDescription(),
                entity.getVersion(),
                entity.getStatus(),
                schema,
                fieldCount(schema),
                toInstant(entity.getPublishedAt()),
                entity.getCreatedBy(),
                entity.getUpdatedBy(),
                toInstant(entity.getCreatedAt()),
                toInstant(entity.getUpdatedAt()));
    }

    private FormDefinitionSummary toSummary(FormDefinition entity) {
        JsonNode schema = parseSchema(entity.getSchemaJson());
        return new FormDefinitionSummary(
                entity.getId(),
                entity.getFormKey(),
                entity.getFormName(),
                entity.getDescription(),
                entity.getVersion(),
                entity.getStatus(),
                fieldCount(schema),
                toInstant(entity.getPublishedAt()),
                entity.getCreatedBy(),
                toInstant(entity.getCreatedAt()),
                toInstant(entity.getUpdatedAt()));
    }

    private JsonNode parseSchema(String schemaJson) {
        return jsonMapper.readTree(schemaJson == null ? "{}" : schemaJson);
    }

    private int fieldCount(JsonNode schema) {
        if (schema == null) {
            return 0;
        }
        JsonNode fields = schema.get("fields");
        return fields != null && fields.isArray() ? fields.size() : 0;
    }

    private Instant toInstant(LocalDateTime value) {
        return value == null ? null : value.atZone(ZoneId.systemDefault()).toInstant();
    }
}