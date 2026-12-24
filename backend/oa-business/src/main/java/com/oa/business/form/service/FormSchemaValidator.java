package com.oa.business.form.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

import com.oa.common.api.ResultCode;
import com.oa.common.exception.BusinessException;

import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

/**
 * 动态表单定义 JSON（schemaVersion=1）严格校验与规范化器。
 *
 * <p>校验通过后返回按固定顺序重建的规范化 JSON：补齐默认值（columns、submitLabel、required、span），
 * 仅保留约定属性，并拒绝未知属性、重复字段 key、非法选项/校验配置、非法条件依赖与循环依赖。
 * 不执行任何脚本或表达式求值，避免注入风险；任何不合法输入统一抛出 40000/BAD_REQUEST。</p>
 *
 * <p>结构摘要（完整契约见 docs/DYNAMIC_FORM.md）：</p>
 * <ul>
 *   <li>根节点：schemaVersion(=1)、title?、description?、columns?(1|2)、submitLabel?、fields(1..60)。</li>
 *   <li>字段：key、label、type、required?、span?、placeholder?、helpText?、defaultValue?、options?、
 *       validation?、visibleWhen?；类型支持 text/textarea/number/select/radio/checkbox/switch/date/datetime。</li>
 *   <li>visibleWhen：单条规则 {@code {field,operator,value?}} 或单层条件组
 *       {@code {logic:"all|any",conditions:[rule...]}}；操作符支持 eq/ne/gt/gte/lt/lte/in/notIn/contains/notEmpty/empty。</li>
 * </ul>
 */
@Component
public class FormSchemaValidator {

    private static final Set<String> ROOT_KEYS = Set.of(
            "schemaVersion", "title", "description", "columns", "submitLabel", "fields");
    private static final Set<String> FIELD_KEYS = Set.of(
            "key", "label", "type", "required", "span", "placeholder", "helpText",
            "defaultValue", "options", "validation", "visibleWhen");
    private static final Set<String> OPTION_KEYS = Set.of("label", "value");
    private static final Set<String> CONDITION_RULE_KEYS = Set.of("field", "operator", "value");
    private static final Set<String> CONDITION_GROUP_KEYS = Set.of("logic", "conditions");

    private static final Set<String> FIELD_TYPES = Set.of(
            FormConstants.TYPE_TEXT, FormConstants.TYPE_TEXTAREA, FormConstants.TYPE_NUMBER,
            FormConstants.TYPE_SELECT, FormConstants.TYPE_RADIO, FormConstants.TYPE_CHECKBOX,
            FormConstants.TYPE_SWITCH, FormConstants.TYPE_DATE, FormConstants.TYPE_DATETIME);
    private static final Set<String> OPTION_TYPES = Set.of(
            FormConstants.TYPE_SELECT, FormConstants.TYPE_RADIO, FormConstants.TYPE_CHECKBOX);
    private static final Set<String> PLACEHOLDER_TYPES = Set.of(
            FormConstants.TYPE_TEXT, FormConstants.TYPE_TEXTAREA, FormConstants.TYPE_NUMBER,
            FormConstants.TYPE_SELECT, FormConstants.TYPE_DATE, FormConstants.TYPE_DATETIME);
    private static final Set<String> OPERATORS = Set.of(
            FormConstants.OP_EQ, FormConstants.OP_NE, FormConstants.OP_GT, FormConstants.OP_GTE,
            FormConstants.OP_LT, FormConstants.OP_LTE, FormConstants.OP_IN, FormConstants.OP_NOT_IN,
            FormConstants.OP_CONTAINS, FormConstants.OP_NOT_EMPTY, FormConstants.OP_EMPTY);

    private static final Pattern KEY_PATTERN = Pattern.compile("^[A-Za-z][A-Za-z0-9_]{0,63}$");
    private static final Pattern DATE_PATTERN = Pattern.compile("^\\d{4}-\\d{2}-\\d{2}$");
    private static final Pattern DATETIME_PATTERN = Pattern.compile("^\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}$");
    private static final int MAX_TEXT_VALUE_LENGTH = 2000;
    private static final int MAX_PATTERN_LENGTH = 256;
    private static final int MAX_CONDITION_VALUE_ARRAY = 20;

    private final JsonMapper jsonMapper;

    public FormSchemaValidator(JsonMapper jsonMapper) {
        this.jsonMapper = jsonMapper;
    }

    /**
     * 校验并返回规范化后的表单定义 JSON。
     */
    public ObjectNode validateAndNormalize(JsonNode schema) {
        if (schema == null || !schema.isObject()) {
            throw bad("根节点必须为 JSON 对象");
        }
        validateSchemaSize(schema);
        checkAllowedProperties(schema, "schema", ROOT_KEYS);

        JsonNode versionNode = schema.get("schemaVersion");
        if (versionNode == null || versionNode.isNull()) {
            throw bad("schemaVersion 不能为空");
        }
        int schemaVersion = requireInt(versionNode, "schemaVersion", 1, 1);
        if (schemaVersion != FormConstants.SCHEMA_VERSION) {
            throw bad("schemaVersion 仅支持 1");
        }
        String title = optionalText(schema.get("title"), "title", 128);
        String description = optionalText(schema.get("description"), "description", FormConstants.MAX_DESCRIPTION_LENGTH);
        int columns = 1;
        if (hasValue(schema, "columns")) {
            columns = requireInt(schema.get("columns"), "columns", 1, 2);
        }
        String submitLabel = hasValue(schema, "submitLabel")
                ? requiredText(schema.get("submitLabel"), "submitLabel", 32)
                : "提交";

        JsonNode fieldsNode = schema.get("fields");
        if (fieldsNode == null || fieldsNode.isNull()) {
            throw bad("fields 不能为空");
        }
        if (!fieldsNode.isArray()) {
            throw bad("fields 必须为数组");
        }
        if (fieldsNode.size() < 1 || fieldsNode.size() > FormConstants.MAX_FIELDS) {
            throw bad("fields 数量必须在 1~" + FormConstants.MAX_FIELDS + " 之间");
        }

        Map<String, FieldMeta> metas = new LinkedHashMap<>();
        List<ParsedField> parsedFields = new ArrayList<>(fieldsNode.size());
        for (int i = 0; i < fieldsNode.size(); i++) {
            ParsedField parsed = parseField(fieldsNode.get(i), i, columns, metas);
            parsedFields.add(parsed);
        }

        Map<String, Set<String>> dependencyGraph = new LinkedHashMap<>();
        for (ParsedField parsed : parsedFields) {
            Set<String> dependencies = new LinkedHashSet<>();
            JsonNode rawCondition = parsed.rawVisibleWhen();
            if (rawCondition != null && !rawCondition.isNull()) {
                ConditionResult condition = normalizeCondition(
                        rawCondition, "fields[" + parsed.index() + "].visibleWhen", parsed.key(), metas);
                parsed.normalized().set("visibleWhen", condition.node());
                dependencies.addAll(condition.dependencies());
            }
            dependencyGraph.put(parsed.key(), dependencies);
        }
        detectDependencyCycles(dependencyGraph);

        ObjectNode root = objectNode();
        root.put("schemaVersion", FormConstants.SCHEMA_VERSION);
        if (title != null) {
            root.put("title", title);
        }
        if (description != null) {
            root.put("description", description);
        }
        root.put("columns", columns);
        root.put("submitLabel", submitLabel);
        ArrayNode normalizedFields = arrayNode();
        for (ParsedField parsed : parsedFields) {
            normalizedFields.add(parsed.normalized());
        }
        root.set("fields", normalizedFields);

        validateSchemaSize(root);
        return root;
    }

    private void validateSchemaSize(JsonNode schema) {
        try {
            byte[] bytes = jsonMapper.writeValueAsBytes(schema);
            if (bytes.length > FormConstants.MAX_SCHEMA_BYTES) {
                throw bad("JSON 大小不能超过 " + FormConstants.MAX_SCHEMA_BYTES + " 字节");
            }
        } catch (BusinessException ex) {
            throw ex;
        } catch (RuntimeException ex) {
            throw bad("JSON 无法序列化");
        }
    }

    // ---------------------------------------------------------------------
    // 字段解析
    // ---------------------------------------------------------------------

    private ParsedField parseField(JsonNode node, int index, int columns, Map<String, FieldMeta> metas) {
        String path = "fields[" + index + "]";
        if (node == null || !node.isObject()) {
            throw bad(path + " 必须为对象");
        }
        checkAllowedProperties(node, path, FIELD_KEYS);

        String key = requiredText(node.get("key"), path + ".key", 64);
        if (!KEY_PATTERN.matcher(key).matches()) {
            throw bad(path + ".key 必须以字母开头，仅包含字母、数字或下划线");
        }
        if (metas.containsKey(key)) {
            throw bad("字段 key 重复: " + key);
        }
        String label = requiredText(node.get("label"), path + ".label", 64);
        String type = requiredText(node.get("type"), path + ".type", 32);
        if (!FIELD_TYPES.contains(type)) {
            throw bad(path + ".type 不支持: " + type);
        }
        boolean required = optionalBoolean(node.get("required"), path + ".required", false);

        int span = columns == 1 ? 1 : (FormConstants.TYPE_TEXTAREA.equals(type) ? 2 : 1);
        if (hasValue(node, "span")) {
            span = requireInt(node.get("span"), path + ".span", 1, 2);
            if (columns == 1 && span != 1) {
                throw bad(path + ".span 在单列布局下只能为 1");
            }
        }

        String placeholder = null;
        if (hasValue(node, "placeholder")) {
            if (!PLACEHOLDER_TYPES.contains(type)) {
                throw bad(path + ".placeholder 仅 text/textarea/number/select/date/datetime 支持");
            }
            placeholder = requiredText(node.get("placeholder"), path + ".placeholder", 128);
        }
        String helpText = optionalText(node.get("helpText"), path + ".helpText", 256);

        List<JsonNode> optionValues = List.of();
        ArrayNode normalizedOptions = null;
        if (OPTION_TYPES.contains(type)) {
            OptionParseResult parsedOptions = parseOptions(node.get("options"), path + ".options");
            normalizedOptions = parsedOptions.normalized();
            optionValues = parsedOptions.values();
        } else if (hasValue(node, "options")) {
            throw bad(path + ".options 仅 select/radio/checkbox 支持");
        }

        ObjectNode normalizedValidation = parseValidation(
                node.get("validation"), path + ".validation", type, optionValues);
        JsonNode normalizedDefault = null;
        if (hasValue(node, "defaultValue")) {
            normalizedDefault = validateDefaultValue(
                    node.get("defaultValue"), path + ".defaultValue", type, optionValues, normalizedValidation);
        }

        JsonNode rawVisibleWhen = node.get("visibleWhen");
        ObjectNode normalized = objectNode();
        normalized.put("key", key);
        normalized.put("label", label);
        normalized.put("type", type);
        normalized.put("required", required);
        normalized.put("span", span);
        if (placeholder != null) {
            normalized.put("placeholder", placeholder);
        }
        if (helpText != null) {
            normalized.put("helpText", helpText);
        }
        if (normalizedDefault != null) {
            normalized.set("defaultValue", normalizedDefault);
        }
        if (normalizedOptions != null) {
            normalized.set("options", normalizedOptions);
        }
        if (normalizedValidation != null) {
            normalized.set("validation", normalizedValidation);
        }
        metas.put(key, new FieldMeta(key, type, optionValues, normalizedValidation, normalizedDefault));
        return new ParsedField(index, key, normalized, rawVisibleWhen);
    }

    private OptionParseResult parseOptions(JsonNode node, String path) {
        if (node == null || node.isNull()) {
            throw bad(path + " 不能为空");
        }
        if (!node.isArray()) {
            throw bad(path + " 必须为数组");
        }
        if (node.size() < 1 || node.size() > FormConstants.MAX_OPTIONS) {
            throw bad(path + " 选项数量必须在 1~" + FormConstants.MAX_OPTIONS + " 之间");
        }
        ArrayNode normalized = arrayNode();
        List<JsonNode> values = new ArrayList<>(node.size());
        Set<String> seenValues = new LinkedHashSet<>();
        for (int i = 0; i < node.size(); i++) {
            JsonNode option = node.get(i);
            String optPath = path + "[" + i + "]";
            if (option == null || !option.isObject()) {
                throw bad(optPath + " 必须为对象");
            }
            checkAllowedProperties(option, optPath, OPTION_KEYS);
            String optLabel = requiredText(option.get("label"), optPath + ".label", 64);
            JsonNode optValue = option.get("value");
            validateOptionValue(optValue, optPath + ".value");
            String canonical = scalarKey(optValue);
            if (!seenValues.add(canonical)) {
                throw bad(path + " 存在重复选项值: " + optValue);
            }
            ObjectNode out = objectNode();
            out.put("label", optLabel);
            out.set("value", optValue.deepCopy());
            normalized.add(out);
            values.add(optValue.deepCopy());
        }
        return new OptionParseResult(normalized, values);
    }

    private void validateOptionValue(JsonNode value, String path) {
        if (value == null || value.isNull()) {
            throw bad(path + " 不能为空");
        }
        if (value.isString()) {
            String text = value.asString();
            if (text.isBlank() || text.length() > 128) {
                throw bad(path + " 必须为非空字符串且长度不超过 128");
            }
            return;
        }
        if (value.isNumber()) {
            if (!Double.isFinite(value.doubleValue())) {
                throw bad(path + " 必须为有限数字");
            }
            return;
        }
        throw bad(path + " 必须为字符串或数字");
    }

    private ObjectNode parseValidation(JsonNode node, String path, String type, List<JsonNode> optionValues) {
        if (node == null || node.isNull()) {
            return null;
        }
        if (!node.isObject()) {
            throw bad(path + " 必须为对象");
        }
        Set<String> allowed = new LinkedHashSet<>();
        allowed.add("message");
        switch (type) {
            case FormConstants.TYPE_TEXT, FormConstants.TYPE_TEXTAREA ->
                    allowed.addAll(Set.of("minLength", "maxLength", "pattern"));
            case FormConstants.TYPE_NUMBER -> allowed.addAll(Set.of("min", "max"));
            case FormConstants.TYPE_CHECKBOX -> allowed.addAll(Set.of("minSelected", "maxSelected"));
            default -> {
                // 其余类型仅支持自定义 message
            }
        }
        checkAllowedProperties(node, path, allowed);

        ObjectNode out = objectNode();
        String message = optionalText(node.get("message"), path + ".message", 200);
        switch (type) {
            case FormConstants.TYPE_TEXT, FormConstants.TYPE_TEXTAREA -> {
                Integer minLength = optionalInt(node.get("minLength"), path + ".minLength", 0, 5000);
                Integer maxLength = optionalInt(node.get("maxLength"), path + ".maxLength", 0, 5000);
                if (minLength != null && maxLength != null && minLength > maxLength) {
                    throw bad(path + " 的 minLength 不能大于 maxLength");
                }
                String pattern = null;
                if (hasValue(node, "pattern")) {
                    JsonNode patternNode = node.get("pattern");
                    if (!patternNode.isString()) {
                        throw bad(path + ".pattern 必须为字符串");
                    }
                    pattern = patternNode.asString();
                    if (pattern.isEmpty() || pattern.length() > MAX_PATTERN_LENGTH) {
                        throw bad(path + ".pattern 长度必须在 1~" + MAX_PATTERN_LENGTH + " 之间");
                    }
                    try {
                        Pattern.compile(pattern);
                    } catch (PatternSyntaxException ex) {
                        throw bad(path + ".pattern 不是合法的正则表达式");
                    }
                }
                if (minLength != null) {
                    out.put("minLength", minLength);
                }
                if (maxLength != null) {
                    out.put("maxLength", maxLength);
                }
                if (pattern != null) {
                    out.put("pattern", pattern);
                }
            }
            case FormConstants.TYPE_NUMBER -> {
                BigDecimal min = optionalNumber(node.get("min"), path + ".min");
                BigDecimal max = optionalNumber(node.get("max"), path + ".max");
                if (min != null && max != null && min.compareTo(max) > 0) {
                    throw bad(path + " 的 min 不能大于 max");
                }
                if (min != null) {
                    out.put("min", min);
                }
                if (max != null) {
                    out.put("max", max);
                }
            }
            case FormConstants.TYPE_CHECKBOX -> {
                Integer minSelected = optionalInt(node.get("minSelected"), path + ".minSelected", 0,
                        FormConstants.MAX_OPTIONS);
                Integer maxSelected = optionalInt(node.get("maxSelected"), path + ".maxSelected", 0,
                        FormConstants.MAX_OPTIONS);
                if (minSelected != null && maxSelected != null && minSelected > maxSelected) {
                    throw bad(path + " 的 minSelected 不能大于 maxSelected");
                }
                if (minSelected != null && minSelected > optionValues.size()) {
                    throw bad(path + " 的 minSelected 不能超过选项数量 " + optionValues.size());
                }
                if (maxSelected != null && maxSelected > optionValues.size()) {
                    throw bad(path + " 的 maxSelected 不能超过选项数量 " + optionValues.size());
                }
                if (minSelected != null) {
                    out.put("minSelected", minSelected);
                }
                if (maxSelected != null) {
                    out.put("maxSelected", maxSelected);
                }
            }
            default -> {
                // 无额外约束
            }
        }
        if (message != null) {
            out.put("message", message);
        }
        return out.isEmpty() ? null : out;
    }

    private JsonNode validateDefaultValue(JsonNode value, String path, String type,
            List<JsonNode> optionValues, ObjectNode validation) {
        switch (type) {
            case FormConstants.TYPE_TEXT, FormConstants.TYPE_TEXTAREA -> {
                if (!value.isString()) {
                    throw bad(path + " 必须为字符串");
                }
                String text = value.asString();
                Integer minLength = validation == null ? null : optionalIntValue(validation.get("minLength"));
                Integer maxLength = validation == null ? null : optionalIntValue(validation.get("maxLength"));
                if (minLength != null && text.length() < minLength) {
                    throw bad(path + " 长度不能小于 minLength=" + minLength);
                }
                if (maxLength != null && text.length() > maxLength) {
                    throw bad(path + " 长度不能超过 maxLength=" + maxLength);
                }
                JsonNode patternNode = validation == null ? null : validation.get("pattern");
                if (patternNode != null && !Pattern.compile(patternNode.asString()).matcher(text).matches()) {
                    throw bad(path + " 不匹配 pattern 约束");
                }
                return value.deepCopy();
            }
            case FormConstants.TYPE_NUMBER -> {
                BigDecimal number = requireNumber(value, path);
                if (validation != null) {
                    BigDecimal min = optionalNumberValue(validation.get("min"));
                    BigDecimal max = optionalNumberValue(validation.get("max"));
                    if (min != null && number.compareTo(min) < 0) {
                        throw bad(path + " 不能小于 min=" + min.toPlainString());
                    }
                    if (max != null && number.compareTo(max) > 0) {
                        throw bad(path + " 不能大于 max=" + max.toPlainString());
                    }
                }
                return value.deepCopy();
            }
            case FormConstants.TYPE_SELECT, FormConstants.TYPE_RADIO -> {
                requireOptionMatch(value, path, optionValues);
                return value.deepCopy();
            }
            case FormConstants.TYPE_CHECKBOX -> {
                if (!value.isArray()) {
                    throw bad(path + " 必须为选项值数组");
                }
                Set<String> seen = new LinkedHashSet<>();
                for (int i = 0; i < value.size(); i++) {
                    JsonNode item = value.get(i);
                    requireOptionMatch(item, path + "[" + i + "]", optionValues);
                    if (!seen.add(scalarKey(item))) {
                        throw bad(path + " 存在重复选项值: " + item);
                    }
                }
                if (validation != null) {
                    Integer minSelected = optionalIntValue(validation.get("minSelected"));
                    Integer maxSelected = optionalIntValue(validation.get("maxSelected"));
                    if (minSelected != null && value.size() < minSelected) {
                        throw bad(path + " 选项数量不能少于 minSelected=" + minSelected);
                    }
                    if (maxSelected != null && value.size() > maxSelected) {
                        throw bad(path + " 选项数量不能超过 maxSelected=" + maxSelected);
                    }
                }
                ArrayNode normalized = arrayNode();
                for (JsonNode item : value) {
                    normalized.add(item.deepCopy());
                }
                return normalized;
            }
            case FormConstants.TYPE_SWITCH -> {
                if (!value.isBoolean()) {
                    throw bad(path + " 必须为布尔值");
                }
                return value.deepCopy();
            }
            case FormConstants.TYPE_DATE -> {
                if (!value.isString() || !isValidDate(value.asString())) {
                    throw bad(path + " 必须为 yyyy-MM-dd 格式的合法日期");
                }
                return value.deepCopy();
            }
            case FormConstants.TYPE_DATETIME -> {
                if (!value.isString() || !isValidDateTime(value.asString())) {
                    throw bad(path + " 必须为 yyyy-MM-ddTHH:mm 格式的合法日期时间");
                }
                return value.deepCopy();
            }
            default -> throw bad(path + " 类型不支持");
        }
    }

    private void requireOptionMatch(JsonNode value, String path, List<JsonNode> optionValues) {
        if (value == null || value.isNull() || !(value.isString() || value.isNumber())) {
            throw bad(path + " 必须为选项值（字符串或数字）");
        }
        for (JsonNode option : optionValues) {
            if (scalarEquals(value, option)) {
                return;
            }
        }
        throw bad(path + " 不在字段选项范围内: " + value);
    }

    // ---------------------------------------------------------------------
    // visibleWhen 条件
    // ---------------------------------------------------------------------

    private ConditionResult normalizeCondition(JsonNode node, String path, String ownerKey,
            Map<String, FieldMeta> metas) {
        if (!node.isObject()) {
            throw bad(path + " 必须为对象");
        }
        if (node.has("logic") || node.has("conditions")) {
            return normalizeConditionGroup(node, path, ownerKey, metas);
        }
        RuleResult rule = normalizeRule(node, path, ownerKey, metas);
        return new ConditionResult(rule.node(), rule.dependencies());
    }

    private ConditionResult normalizeConditionGroup(JsonNode node, String path, String ownerKey,
            Map<String, FieldMeta> metas) {
        checkAllowedProperties(node, path, CONDITION_GROUP_KEYS);
        String logic = requiredText(node.get("logic"), path + ".logic", 8);
        if (!FormConstants.LOGIC_ALL.equals(logic) && !FormConstants.LOGIC_ANY.equals(logic)) {
            throw bad(path + ".logic 仅支持 all 或 any");
        }
        JsonNode conditionsNode = node.get("conditions");
        if (conditionsNode == null || conditionsNode.isNull()) {
            throw bad(path + ".conditions 不能为空");
        }
        if (!conditionsNode.isArray()) {
            throw bad(path + ".conditions 必须为数组");
        }
        if (conditionsNode.size() < 1 || conditionsNode.size() > FormConstants.MAX_CONDITION_RULES) {
            throw bad(path + ".conditions 数量必须在 1~" + FormConstants.MAX_CONDITION_RULES + " 之间");
        }
        ArrayNode normalizedConditions = arrayNode();
        Set<String> dependencies = new LinkedHashSet<>();
        for (int i = 0; i < conditionsNode.size(); i++) {
            JsonNode condition = conditionsNode.get(i);
            String childPath = path + ".conditions[" + i + "]";
            if (condition == null || !condition.isObject()) {
                throw bad(childPath + " 必须为对象");
            }
            if (condition.has("logic") || condition.has("conditions")) {
                throw bad(childPath + " 条件组仅支持单层规则，不支持嵌套");
            }
            RuleResult rule = normalizeRule(condition, childPath, ownerKey, metas);
            normalizedConditions.add(rule.node());
            dependencies.addAll(rule.dependencies());
        }
        ObjectNode out = objectNode();
        out.put("logic", logic);
        out.set("conditions", normalizedConditions);
        return new ConditionResult(out, dependencies);
    }

    private RuleResult normalizeRule(JsonNode node, String path, String ownerKey,
            Map<String, FieldMeta> metas) {
        checkAllowedProperties(node, path, CONDITION_RULE_KEYS);
        String field = requiredText(node.get("field"), path + ".field", 64);
        FieldMeta target = metas.get(field);
        if (target == null) {
            throw bad(path + ".field 引用了不存在的字段: " + field);
        }
        if (field.equals(ownerKey)) {
            throw bad(path + ".field 不能依赖字段自身: " + ownerKey);
        }
        String operator = requiredText(node.get("operator"), path + ".operator", 16);
        if (!OPERATORS.contains(operator)) {
            throw bad(path + ".operator 不支持: " + operator);
        }
        validateOperatorCompatibility(operator, target, path);

        ObjectNode out = objectNode();
        out.put("field", field);
        out.put("operator", operator);
        if (FormConstants.OP_EMPTY.equals(operator) || FormConstants.OP_NOT_EMPTY.equals(operator)) {
            if (hasValue(node, "value")) {
                throw bad(path + " 操作符 " + operator + " 不需要 value");
            }
        } else {
            JsonNode valueNode = node.get("value");
            if (valueNode == null || valueNode.isNull()) {
                throw bad(path + ".value 不能为空");
            }
            if (FormConstants.OP_IN.equals(operator) || FormConstants.OP_NOT_IN.equals(operator)) {
                if (!valueNode.isArray()) {
                    throw bad(path + ".value 在 " + operator + " 下必须为数组");
                }
                if (valueNode.size() < 1 || valueNode.size() > MAX_CONDITION_VALUE_ARRAY) {
                    throw bad(path + ".value 数组长度必须在 1~" + MAX_CONDITION_VALUE_ARRAY + " 之间");
                }
                ArrayNode values = arrayNode();
                for (int i = 0; i < valueNode.size(); i++) {
                    values.add(validateConditionValue(target, valueNode.get(i), path + ".value[" + i + "]"));
                }
                out.set("value", values);
            } else {
                out.set("value", validateConditionValue(target, valueNode, path + ".value"));
            }
        }
        return new RuleResult(out, Set.of(field));
    }

    private void validateOperatorCompatibility(String operator, FieldMeta target, String path) {
        String type = target.type();
        boolean allowed;
        switch (operator) {
            case FormConstants.OP_EQ, FormConstants.OP_NE ->
                    allowed = !FormConstants.TYPE_CHECKBOX.equals(type);
            case FormConstants.OP_GT, FormConstants.OP_GTE, FormConstants.OP_LT, FormConstants.OP_LTE ->
                    allowed = FormConstants.TYPE_NUMBER.equals(type)
                            || FormConstants.TYPE_DATE.equals(type)
                            || FormConstants.TYPE_DATETIME.equals(type);
            case FormConstants.OP_IN, FormConstants.OP_NOT_IN ->
                    allowed = !FormConstants.TYPE_CHECKBOX.equals(type);
            case FormConstants.OP_CONTAINS -> allowed = FormConstants.TYPE_CHECKBOX.equals(type)
                    || FormConstants.TYPE_TEXT.equals(type) || FormConstants.TYPE_TEXTAREA.equals(type);
            case FormConstants.OP_NOT_EMPTY, FormConstants.OP_EMPTY -> allowed = !FormConstants.TYPE_SWITCH.equals(type);
            default -> allowed = false;
        }
        if (!allowed) {
            throw bad(path + ".operator " + operator + " 不适用于 " + target.type() + " 字段 " + target.key());
        }
    }

    private JsonNode validateConditionValue(FieldMeta target, JsonNode value, String path) {
        if (value == null || value.isNull() || value.isObject() || value.isArray()) {
            throw bad(path + " 必须为字符串、数字或布尔值");
        }
        switch (target.type()) {
            case FormConstants.TYPE_SWITCH -> {
                if (!value.isBoolean()) {
                    throw bad(path + " 必须为布尔值（字段 " + target.key() + " 为 switch 类型）");
                }
            }
            case FormConstants.TYPE_NUMBER -> {
                requireNumber(value, path);
            }
            case FormConstants.TYPE_SELECT, FormConstants.TYPE_RADIO, FormConstants.TYPE_CHECKBOX -> {
                requireOptionMatch(value, path, target.optionValues());
            }
            case FormConstants.TYPE_DATE -> {
                if (!value.isString() || !isValidDate(value.asString())) {
                    throw bad(path + " 必须为 yyyy-MM-dd 格式的合法日期");
                }
            }
            case FormConstants.TYPE_DATETIME -> {
                if (!value.isString() || !isValidDateTime(value.asString())) {
                    throw bad(path + " 必须为 yyyy-MM-ddTHH:mm 格式的合法日期时间");
                }
            }
            case FormConstants.TYPE_TEXT, FormConstants.TYPE_TEXTAREA -> {
                if (!value.isString()) {
                    throw bad(path + " 必须为字符串");
                }
                if (value.asString().length() > MAX_TEXT_VALUE_LENGTH) {
                    throw bad(path + " 长度不能超过 " + MAX_TEXT_VALUE_LENGTH);
                }
            }
            default -> throw bad(path + " 字段类型不支持条件比较");
        }
        return value.deepCopy();
    }

    private void detectDependencyCycles(Map<String, Set<String>> graph) {
        Map<String, Integer> state = new LinkedHashMap<>();
        List<String> stack = new ArrayList<>();
        for (String key : graph.keySet()) {
            visitDependency(key, graph, state, stack);
        }
    }

    private void visitDependency(String key, Map<String, Set<String>> graph,
            Map<String, Integer> state, List<String> stack) {
        int current = state.getOrDefault(key, 0);
        if (current == 1) {
            int start = stack.indexOf(key);
            List<String> cycle = new ArrayList<>(stack.subList(Math.max(start, 0), stack.size()));
            cycle.add(key);
            throw bad("visibleWhen 字段依赖存在循环: " + String.join(" -> ", cycle));
        }
        if (current == 2) {
            return;
        }
        state.put(key, 1);
        stack.add(key);
        for (String dependency : graph.getOrDefault(key, Set.of())) {
            if (graph.containsKey(dependency)) {
                visitDependency(dependency, graph, state, stack);
            }
        }
        stack.remove(stack.size() - 1);
        state.put(key, 2);
    }

    // ---------------------------------------------------------------------
    // 基础类型工具
    // ---------------------------------------------------------------------

    private ObjectNode objectNode() {
        return JsonNodeFactory.instance.objectNode();
    }

    private ArrayNode arrayNode() {
        return JsonNodeFactory.instance.arrayNode();
    }

    private void checkAllowedProperties(JsonNode node, String path, Set<String> allowed) {
        for (Map.Entry<String, JsonNode> entry : node.properties()) {
            if (!allowed.contains(entry.getKey())) {
                throw bad(path + " 存在不支持的属性: " + entry.getKey());
            }
        }
    }

    private boolean hasValue(JsonNode parent, String field) {
        JsonNode node = parent.get(field);
        return node != null && !node.isNull();
    }

    private String requiredText(JsonNode node, String path, int maxLength) {
        if (node == null || node.isNull()) {
            throw bad(path + " 不能为空");
        }
        if (!node.isString()) {
            throw bad(path + " 必须为字符串");
        }
        String value = node.asString().trim();
        if (value.isEmpty()) {
            throw bad(path + " 不能为空");
        }
        if (value.length() > maxLength) {
            throw bad(path + " 长度不能超过 " + maxLength);
        }
        return value;
    }

    private String optionalText(JsonNode node, String path, int maxLength) {
        if (node == null || node.isNull()) {
            return null;
        }
        if (!node.isString()) {
            throw bad(path + " 必须为字符串");
        }
        String value = node.asString().trim();
        if (value.isEmpty()) {
            return null;
        }
        if (value.length() > maxLength) {
            throw bad(path + " 长度不能超过 " + maxLength);
        }
        return value;
    }

    private boolean optionalBoolean(JsonNode node, String path, boolean defaultValue) {
        if (node == null || node.isNull()) {
            return defaultValue;
        }
        if (!node.isBoolean()) {
            throw bad(path + " 必须为布尔值");
        }
        return node.asBoolean();
    }

    private int requireInt(JsonNode node, String path, int min, int max) {
        if (node == null || node.isNull() || !node.isIntegralNumber() || !node.canConvertToInt()) {
            throw bad(path + " 必须为整数");
        }
        int value = node.intValue();
        if (value < min || value > max) {
            if (min == max) {
                throw bad(path + " 仅支持 " + min);
            }
            throw bad(path + " 必须在 " + min + "~" + max + " 之间");
        }
        return value;
    }

    private Integer optionalInt(JsonNode node, String path, int min, int max) {
        if (node == null || node.isNull()) {
            return null;
        }
        return requireInt(node, path, min, max);
    }

    private Integer optionalIntValue(JsonNode node) {
        if (node == null || node.isNull() || !node.isIntegralNumber() || !node.canConvertToInt()) {
            return null;
        }
        return node.intValue();
    }

    private BigDecimal requireNumber(JsonNode node, String path) {
        if (node == null || node.isNull() || !node.isNumber()) {
            throw bad(path + " 必须为数字");
        }
        if (!Double.isFinite(node.doubleValue())) {
            throw bad(path + " 必须为有限数字");
        }
        return node.decimalValue();
    }

    private BigDecimal optionalNumber(JsonNode node, String path) {
        if (node == null || node.isNull()) {
            return null;
        }
        return requireNumber(node, path);
    }

    private BigDecimal optionalNumberValue(JsonNode node) {
        if (node == null || node.isNull() || !node.isNumber()) {
            return null;
        }
        return node.decimalValue();
    }

    private boolean scalarEquals(JsonNode left, JsonNode right) {
        if (left == null || right == null) {
            return false;
        }
        if (left.isNumber() && right.isNumber()) {
            return left.decimalValue().compareTo(right.decimalValue()) == 0;
        }
        if (left.isString() && right.isString()) {
            return left.asString().equals(right.asString());
        }
        if (left.isBoolean() && right.isBoolean()) {
            return left.asBoolean() == right.asBoolean();
        }
        return false;
    }

    private String scalarKey(JsonNode node) {
        if (node.isNumber()) {
            BigDecimal number = node.decimalValue().stripTrailingZeros();
            return "N:" + number.toPlainString();
        }
        if (node.isString()) {
            return "S:" + node.asString();
        }
        if (node.isBoolean()) {
            return "B:" + node.asBoolean();
        }
        return "X:" + node.toString();
    }

    private boolean isValidDate(String value) {
        if (!DATE_PATTERN.matcher(value).matches()) {
            return false;
        }
        try {
            LocalDate.parse(value);
            return true;
        } catch (DateTimeParseException ex) {
            return false;
        }
    }

    private boolean isValidDateTime(String value) {
        if (!DATETIME_PATTERN.matcher(value).matches()) {
            return false;
        }
        try {
            LocalDateTime.parse(value);
            return true;
        } catch (DateTimeParseException ex) {
            return false;
        }
    }

    private BusinessException bad(String message) {
        return new BusinessException(ResultCode.BAD_REQUEST, "表单定义不合法：" + message);
    }

    private record FieldMeta(String key, String type, List<JsonNode> optionValues,
            ObjectNode validation, JsonNode defaultValue) {
    }

    private record ParsedField(int index, String key, ObjectNode normalized, JsonNode rawVisibleWhen) {
    }

    private record OptionParseResult(ArrayNode normalized, List<JsonNode> values) {
    }

    private record ConditionResult(ObjectNode node, Set<String> dependencies) {
    }

    private record RuleResult(ObjectNode node, Set<String> dependencies) {
    }
}