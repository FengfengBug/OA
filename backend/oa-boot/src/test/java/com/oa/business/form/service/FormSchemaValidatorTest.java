package com.oa.business.form.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.oa.common.api.ResultCode;
import com.oa.common.exception.BusinessException;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * 动态表单定义 JSON 校验器单元测试：规范化、默认值、字段/选项/校验约束、默认值与条件可见性、循环依赖与大小限制。
 */
class FormSchemaValidatorTest {

    private JsonMapper jsonMapper;
    private FormSchemaValidator validator;

    @BeforeEach
    void setUp() {
        jsonMapper = JsonMapper.builder().build();
        validator = new FormSchemaValidator(jsonMapper);
    }

    @Test
    void validRichSchemaIsNormalizedWithDefaults() {
        ObjectNode root = validator.validateAndNormalize(json("""
                {
                  "schemaVersion": 1,
                  "title": " 请假申请 ",
                  "description": " 员工请假 ",
                  "columns": 2,
                  "fields": [
                    {"key": "leaveType", "label": "请假类型", "type": "select", "required": true,
                     "placeholder": "请选择", "options": [
                       {"label": "年假", "value": "annual"}, {"label": "病假", "value": "sick"}
                     ], "defaultValue": "annual"},
                    {"key": "days", "label": "天数", "type": "number", "span": 1,
                     "validation": {"min": 0.5, "max": 30, "message": "请输入 0.5~30 天"}},
                    {"key": "note", "label": "说明", "type": "textarea", "helpText": "补充说明",
                     "validation": {"minLength": 2, "maxLength": 200},
                     "visibleWhen": {"field": "leaveType", "operator": "eq", "value": "sick"}},
                    {"key": "urgent", "label": "加急", "type": "switch", "defaultValue": false,
                     "visibleWhen": {"logic": "all", "conditions": [
                       {"field": "leaveType", "operator": "in", "value": ["annual", "sick"]},
                       {"field": "days", "operator": "gte", "value": 3}
                     ]}}
                  ]
                }
                """));
        assertEquals(1, root.get("schemaVersion").intValue());
        assertEquals("请假申请", root.get("title").asString());
        assertEquals("员工请假", root.get("description").asString());
        assertEquals(2, root.get("columns").intValue());
        assertEquals("提交", root.get("submitLabel").asString());
        assertEquals(4, root.get("fields").size());

        JsonNode leaveType = root.get("fields").get(0);
        assertEquals("leaveType", leaveType.get("key").asString());
        assertEquals(1, leaveType.get("span").intValue());
        assertTrue(leaveType.get("required").asBoolean());
        assertEquals("请选择", leaveType.get("placeholder").asString());
        assertEquals(2, leaveType.get("options").size());
        assertFalse(leaveType.has("visibleWhen"));

        JsonNode days = root.get("fields").get(1);
        assertFalse(days.get("required").asBoolean());
        assertEquals(0.5, days.get("validation").get("min").doubleValue());
        assertEquals("请输入 0.5~30 天", days.get("validation").get("message").asString());

        JsonNode note = root.get("fields").get(2);
        assertEquals(2, note.get("span").intValue());
        assertEquals(200, note.get("validation").get("maxLength").intValue());
        assertEquals("eq", note.get("visibleWhen").get("operator").asString());

        JsonNode urgent = root.get("fields").get(3);
        assertEquals(1, urgent.get("span").intValue());
        assertEquals("all", urgent.get("visibleWhen").get("logic").asString());
        assertEquals(2, urgent.get("visibleWhen").get("conditions").size());

        // 规范化结果可幂等再次规范化，说明输出确定且无隐式差异
        ObjectNode again = validator.validateAndNormalize(root);
        assertEquals(root, again);
        assertEquals(root.toString(), again.toString());
    }

    @Test
    void singleColumnLayoutForcesSpanOneAndDefaults() {
        ObjectNode root = validator.validateAndNormalize(json("""
                {"schemaVersion": 1, "fields": [
                  {"key": "remark", "label": "备注", "type": "textarea"},
                  {"key": "reason", "label": "原因", "type": "text"}
                ]}
                """));
        assertEquals(1, root.get("columns").intValue());
        assertEquals(1, root.get("fields").get(0).get("span").intValue());
        assertEquals(1, root.get("fields").get(1).get("span").intValue());

        assertInvalid("""
                {"schemaVersion": 1, "columns": 1, "fields": [
                  {"key": "remark", "label": "备注", "type": "textarea", "span": 2}
                ]}
                """, "单列布局下只能为 1");
    }

    @Test
    void rejectsInvalidRootAndMetadata() {
        assertInvalid("[]", "根节点必须为 JSON 对象");
        assertInvalid("{}", "schemaVersion 不能为空");
        assertInvalid("{\"schemaVersion\": 2, \"fields\": []}", "仅支持 1");
        assertInvalid("{\"schemaVersion\": 1, \"fields\": [], \"extra\": 1}", "不支持的属性: extra");
        assertInvalid("{\"schemaVersion\": 1, \"columns\": 3, \"fields\": []}", "columns");
        assertInvalid("{\"schemaVersion\": 1, \"submitLabel\": \"  \", \"fields\": [{\"key\": \"a\", \"label\": \"A\", \"type\": \"text\"}]}",
                "submitLabel 不能为空");
        assertInvalid("{\"schemaVersion\": 1, \"fields\": []}", "fields 数量必须在 1~60 之间");

        Map<String, Object> tooMany = new LinkedHashMap<>();
        tooMany.put("schemaVersion", 1);
        List<Map<String, Object>> fields = new ArrayList<>();
        for (int i = 0; i < 61; i++) {
            fields.add(Map.of("key", "f" + i, "label", "F" + i, "type", "text"));
        }
        tooMany.put("fields", fields);
        assertInvalid(toJson(tooMany), "fields 数量必须在 1~60 之间");
    }

    @Test
    void rejectsInvalidFieldKeysTypesAndUnknownProperties() {
        assertInvalid(schemaWithField("{\"key\": \"1bad\", \"label\": \"A\", \"type\": \"text\"}"),
                "key 必须以字母开头");
        // 重复 key
        assertInvalid("""
                {"schemaVersion": 1, "fields": [
                  {"key": "a", "label": "A", "type": "text"},
                  {"key": "a", "label": "B", "type": "text"}
                ]}
                """, "字段 key 重复: a");
        assertInvalid(schemaWithField("{\"key\": \"a\", \"label\": \"A\", \"type\": \"file\"}"),
                "type 不支持: file");
        assertInvalid(schemaWithField("{\"key\": \"a\", \"label\": \"A\", \"type\": \"text\", \"bogus\": 1}"),
                "不支持的属性: bogus");
        assertInvalid(schemaWithField("{\"key\": \"a\", \"label\": \"A\", \"type\": \"switch\", \"placeholder\": \"x\"}"),
                "placeholder 仅");
        assertInvalid(schemaWithField("{\"key\": \"a\", \"label\": \"A\", \"type\": \"text\", \"required\": \"yes\"}"),
                "required 必须为布尔值");
    }

    @Test
    void validatesOptions() {
        assertInvalid(schemaWithField("{\"key\": \"a\", \"label\": \"A\", \"type\": \"select\"}"),
                "options 不能为空");
        assertInvalid(schemaWithField("{\"key\": \"a\", \"label\": \"A\", \"type\": \"text\", \"options\": []}"),
                "options 仅 select/radio/checkbox 支持");
        assertInvalid(schemaWithField("""
                {"key": "a", "label": "A", "type": "select", "options": [
                  {"label": "甲", "value": "x"}, {"label": "乙", "value": "x"}
                ]}
                """), "重复选项值: \"x\"");
        assertInvalid(schemaWithField("""
                {"key": "a", "label": "A", "type": "radio", "options": [
                  {"label": "甲", "value": true}
                ]}
                """), "必须为字符串或数字");
        assertInvalid(schemaWithField("""
                {"key": "a", "label": "A", "type": "checkbox", "options": [
                  {"label": "甲", "value": "x", "extra": 1}
                ]}
                """), "不支持的属性: extra");
        assertInvalid(schemaWithField("""
                {"key": "a", "label": "A", "type": "select", "options": [
                  {"label": " ", "value": "x"}
                ]}
                """), "label 不能为空");
    }

    @Test
    void validatesTypeSpecificValidationRules() {
        assertInvalid(schemaWithField("""
                {"key": "a", "label": "A", "type": "text", "validation": {"minLength": 5, "maxLength": 2}}
                """), "minLength 不能大于 maxLength");
        assertInvalid(schemaWithField("""
                {"key": "a", "label": "A", "type": "text", "validation": {"pattern": "["}}
                """), "不是合法的正则表达式");
        assertInvalid(schemaWithField("""
                {"key": "a", "label": "A", "type": "text", "validation": {"min": 1}}
                """), "不支持的属性: min");
        assertInvalid(schemaWithField("""
                {"key": "a", "label": "A", "type": "number", "validation": {"min": 10, "max": 1}}
                """), "min 不能大于 max");
        assertInvalid(schemaWithField("""
                {"key": "a", "label": "A", "type": "checkbox", "options": [{"label": "甲", "value": "x"}],
                 "validation": {"minSelected": 2}}
                """), "minSelected 不能超过选项数量 1");
        assertInvalid(schemaWithField("""
                {"key": "a", "label": "A", "type": "date", "validation": {"pattern": ".*"}}
                """), "不支持的属性: pattern");
    }

    @Test
    void validatesDefaultValuesAgainstTypeAndConstraints() {
        assertInvalid(schemaWithField("{\"key\": \"a\", \"label\": \"A\", \"type\": \"text\", \"defaultValue\": 1}"),
                "defaultValue 必须为字符串");
        assertInvalid(schemaWithField("""
                {"key": "a", "label": "A", "type": "text",
                 "validation": {"minLength": 3, "pattern": "^[A-Z]+$"}, "defaultValue": "ab"}
                """), "长度不能小于 minLength=3");
        assertInvalid(schemaWithField("""
                {"key": "a", "label": "A", "type": "number", "validation": {"min": 1, "max": 5}, "defaultValue": 6}
                """), "不能大于 max=5");
        assertInvalid(schemaWithField("""
                {"key": "a", "label": "A", "type": "select", "options": [{"label": "甲", "value": "x"}],
                 "defaultValue": "y"}
                """), "不在字段选项范围内");
        assertInvalid(schemaWithField("""
                {"key": "a", "label": "A", "type": "checkbox",
                 "options": [{"label": "甲", "value": "x"}, {"label": "乙", "value": "y"}],
                 "defaultValue": ["x", "x"]}
                """), "存在重复选项值");
        assertInvalid(schemaWithField("""
                {"key": "a", "label": "A", "type": "switch", "defaultValue": "true"}
                """), "defaultValue 必须为布尔值");
        assertInvalid(schemaWithField("""
                {"key": "a", "label": "A", "type": "date", "defaultValue": "2026-02-30"}
                """), "合法日期");
        assertInvalid(schemaWithField("""
                {"key": "a", "label": "A", "type": "datetime", "defaultValue": "2026-12-24 10:00"}
                """), "yyyy-MM-ddTHH:mm");
    }

    @Test
    void validatesConditionRulesAndValueCompatibility() {
        assertInvalid("""
                {"schemaVersion": 1, "fields": [
                  {"key": "a", "label": "A", "type": "text", "visibleWhen": {"field": "missing", "operator": "eq", "value": "x"}}
                ]}
                """, "引用了不存在的字段: missing");
        assertInvalid("""
                {"schemaVersion": 1, "fields": [
                  {"key": "a", "label": "A", "type": "text", "visibleWhen": {"field": "a", "operator": "eq", "value": "x"}}
                ]}
                """, "不能依赖字段自身");
        assertInvalid("""
                {"schemaVersion": 1, "fields": [
                  {"key": "a", "label": "A", "type": "checkbox", "options": [{"label": "甲", "value": "x"}],
                   "visibleWhen": {"field": "a", "operator": "eq", "value": "x"}}
                ]}
                """, "不能依赖字段自身");
        assertInvalid("""
                {"schemaVersion": 1, "fields": [
                  {"key": "a", "label": "A", "type": "switch"},
                  {"key": "b", "label": "B", "type": "text", "visibleWhen": {"field": "a", "operator": "gt", "value": true}}
                ]}
                """, "不适用于 switch 字段");
        assertInvalid("""
                {"schemaVersion": 1, "fields": [
                  {"key": "a", "label": "A", "type": "checkbox", "options": [{"label": "甲", "value": "x"}]},
                  {"key": "b", "label": "B", "type": "text", "visibleWhen": {"field": "a", "operator": "contains", "value": "y"}}
                ]}
                """, "不在字段选项范围内");
        assertInvalid("""
                {"schemaVersion": 1, "fields": [
                  {"key": "days", "label": "天数", "type": "number"},
                  {"key": "reason", "label": "原因", "type": "text",
                   "visibleWhen": {"field": "days", "operator": "in", "value": 3}}
                ]}
                """, "必须为数组");
        assertInvalid("""
                {"schemaVersion": 1, "fields": [
                  {"key": "days", "label": "天数", "type": "number"},
                  {"key": "reason", "label": "原因", "type": "text",
                   "visibleWhen": {"field": "days", "operator": "notEmpty", "value": 1}}
                ]}
                """, "不需要 value");
        assertInvalid("""
                {"schemaVersion": 1, "fields": [
                  {"key": "days", "label": "天数", "type": "number"},
                  {"key": "reason", "label": "原因", "type": "text",
                   "visibleWhen": {"field": "days", "operator": "gt", "value": "3"}}
                ]}
                """, "必须为数字");
    }

    @Test
    void supportsGroupsAndRejectsNestedGroupsAndCycles() {
        ObjectNode valid = validator.validateAndNormalize(json("""
                {"schemaVersion": 1, "fields": [
                  {"key": "amount", "label": "金额", "type": "number"},
                  {"key": "urgent", "label": "加急", "type": "switch"},
                  {"key": "reason", "label": "原因", "type": "textarea",
                   "visibleWhen": {"logic": "any", "conditions": [
                     {"field": "amount", "operator": "gt", "value": 5000},
                     {"field": "urgent", "operator": "eq", "value": true},
                     {"field": "amount", "operator": "notEmpty"}
                   ]}}
                ]}
                """));
        assertEquals("any", valid.get("fields").get(2).get("visibleWhen").get("logic").asString());
        assertEquals(3, valid.get("fields").get(2).get("visibleWhen").get("conditions").size());
        assertFalse(valid.get("fields").get(2).get("visibleWhen").get("conditions").get(2).has("value"));

        // A -> B -> A 循环
        assertInvalid("""
                {"schemaVersion": 1, "fields": [
                  {"key": "a", "label": "A", "type": "switch",
                   "visibleWhen": {"field": "b", "operator": "eq", "value": true}},
                  {"key": "b", "label": "B", "type": "switch",
                   "visibleWhen": {"field": "a", "operator": "eq", "value": true}}
                ]}
                """, "循环: a -> b -> a");
        assertInvalid("""
                {"schemaVersion": 1, "fields": [
                  {"key": "a", "label": "A", "type": "switch"},
                  {"key": "b", "label": "B", "type": "text",
                   "visibleWhen": {"logic": "all", "conditions": [
                     {"logic": "any", "conditions": [{"field": "a", "operator": "eq", "value": true}]}
                   ]}}
                ]}
                """, "仅支持单层规则");
    }

    @Test
    void rejectsOversizedSchema() {
        String bigLabel = "x".repeat(2000);
        Map<String, Object> page = new LinkedHashMap<>();
        page.put("schemaVersion", 1);
        List<Map<String, Object>> fields = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            Map<String, Object> field = new LinkedHashMap<>();
            field.put("key", "f" + i);
            field.put("label", bigLabel);
            field.put("type", "text");
            fields.add(field);
        }
        page.put("fields", fields);
        BusinessException ex = assertThrows(BusinessException.class,
                () -> validator.validateAndNormalize(json(toJson(page))));
        assertEquals(ResultCode.BAD_REQUEST, ex.getResultCode());
        assertTrue(ex.getMessage().contains("65536"), ex.getMessage());
    }

    @Test
    void numericOptionValuesAndConditionComparisonAreTypeStrict() {
        ObjectNode root = validator.validateAndNormalize(json("""
                {"schemaVersion": 1, "fields": [
                  {"key": "budget", "label": "预算", "type": "select", "options": [
                    {"label": "一万", "value": 10000}, {"label": "五万", "value": 50000}
                  ], "defaultValue": 10000},
                  {"key": "detail", "label": "说明", "type": "textarea",
                   "visibleWhen": {"field": "budget", "operator": "eq", "value": 10000}}
                ]}
                """));
        assertNotNull(root.get("fields").get(0).get("defaultValue"));
        assertTrue(root.get("fields").get(0).get("defaultValue").isNumber());
        assertTrue(root.get("fields").get(1).get("visibleWhen").get("value").isNumber());

        // 数值型选项不匹配字符串条件值，或对 select 使用大小比较操作符，均拒绝
        assertInvalid("""
                {"schemaVersion": 1, "fields": [
                  {"key": "budget", "label": "预算", "type": "select", "options": [
                    {"label": "一万", "value": 10000}
                  ]},
                  {"key": "detail", "label": "说明", "type": "textarea",
                   "visibleWhen": {"field": "budget", "operator": "eq", "value": "10000"}}
                ]}
                """, "不在字段选项范围内");
        assertInvalid("""
                {"schemaVersion": 1, "fields": [
                  {"key": "budget", "label": "预算", "type": "select", "options": [
                    {"label": "一万", "value": 10000}, {"label": "五万", "value": 50000}
                  ]},
                  {"key": "detail", "label": "说明", "type": "textarea",
                   "visibleWhen": {"field": "budget", "operator": "gte", "value": 50000}}
                ]}
                """, "不适用于 select 字段");

        assertInvalid("""
                {"schemaVersion": 1, "fields": [
                  {"key": "budget", "label": "预算", "type": "select", "options": [
                    {"label": "一万", "value": 10000}
                  ], "defaultValue": "10000"}
                ]}
                """, "不在字段选项范围内");
        assertInvalid("""
                {"schemaVersion": 1, "fields": [
                  {"key": "days", "label": "天数", "type": "number"},
                  {"key": "detail", "label": "说明", "type": "text",
                   "visibleWhen": {"logic": "all", "conditions": []}}
                ]}
                """, "conditions 数量必须在 1~8 之间");
    }

    private String schemaWithField(String fieldJson) {
        return "{\"schemaVersion\":1,\"fields\":[" + fieldJson + "]}";
    }

    private JsonNode json(String content) {
        return jsonMapper.readTree(content);
    }

    private String toJson(Object value) {
        return jsonMapper.writeValueAsString(value);
    }

    private void assertInvalid(String content, String expectedMessagePart) {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> validator.validateAndNormalize(json(content)), content);
        assertEquals(ResultCode.BAD_REQUEST, ex.getResultCode(), ex.getMessage());
        assertTrue(ex.getMessage().contains(expectedMessagePart),
                "期望包含 [" + expectedMessagePart + "]，实际: " + ex.getMessage());
    }
}