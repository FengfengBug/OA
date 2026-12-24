package com.oa.business.form.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.oa.business.form.dto.FormDefinitionDetail;
import com.oa.business.form.dto.FormDefinitionSummary;
import com.oa.business.form.entity.FormDefinition;
import com.oa.business.form.mapper.FormDefinitionMapper;
import com.oa.common.api.PageResult;
import com.oa.common.api.ResultCode;
import com.oa.common.exception.BusinessException;

import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DuplicateKeyException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 动态表单定义服务单元测试：版本创建、规范化落库、分页过滤、详情/已发布查询、发布归档与回滚、异常参数。
 */
class FormDefinitionServiceTest {

    private static final String VALID_SCHEMA = """
            {"schemaVersion":1,"title":" 请假申请 ","columns":2,"fields":[
              {"key":"leaveType","label":"请假类型","type":"select","required":true,
               "options":[{"label":"年假","value":"annual"},{"label":"病假","value":"sick"}]},
              {"key":"days","label":"天数","type":"number","validation":{"min":0.5,"max":30}},
              {"key":"note","label":"说明","type":"textarea",
               "visibleWhen":{"field":"leaveType","operator":"eq","value":"sick"}}
            ]}
            """;

    private JsonMapper jsonMapper;
    private FormDefinitionMapper mapper;
    private FormDefinitionService service;

    @BeforeEach
    void setUp() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), FormDefinition.class);
        jsonMapper = JsonMapper.builder().build();
        mapper = mock(FormDefinitionMapper.class);
        service = new FormDefinitionService(mapper, new FormSchemaValidator(jsonMapper), jsonMapper);
    }

    @Test
    void createDraftAssignsNextVersionAndStoresNormalizedSchema() {
        FormDefinition latest = entity(9L, "leave_application", 2, FormConstants.STATUS_ARCHIVED, VALID_SCHEMA);
        when(mapper.selectOne(any(Wrapper.class))).thenReturn(latest);
        AtomicReference<FormDefinition> insertedRef = new AtomicReference<>();
        when(mapper.insert(any(FormDefinition.class))).thenAnswer(invocation -> {
            FormDefinition inserted = invocation.getArgument(0);
            inserted.setId(101L);
            insertedRef.set(inserted);
            return 1;
        });
        when(mapper.selectById(101L)).thenAnswer(invocation -> insertedRef.get());

        FormDefinitionDetail detail = service.createDraft(
                " leave_application ", " 请假申请 ", " 员工请假流程 ", jsonMapper.readTree(VALID_SCHEMA), 10000L);

        assertEquals(101L, detail.id());
        assertEquals("leave_application", detail.formKey());
        assertEquals("请假申请", detail.formName());
        assertEquals("员工请假流程", detail.description());
        assertEquals(3, detail.version());
        assertEquals(FormConstants.STATUS_DRAFT, detail.status());
        assertNull(detail.publishedAt());
        assertEquals(10000L, detail.createdBy());
        assertEquals(10000L, detail.updatedBy());
        assertEquals(3, detail.fieldCount());
        assertTrue(detail.schema().get("fields").get(0).get("required").asBoolean());
        assertEquals(2, detail.schema().get("fields").get(2).get("span").intValue());

        ArgumentCaptor<FormDefinition> captor = ArgumentCaptor.forClass(FormDefinition.class);
        verify(mapper).insert(captor.capture());
        FormDefinition saved = captor.getValue();
        assertEquals(3, saved.getVersion());
        assertEquals(FormConstants.STATUS_DRAFT, saved.getStatus());
        assertTrue(saved.getSchemaJson().contains("\"columns\":2"));
        assertTrue(saved.getSchemaJson().contains("\"submitLabel\":\"提交\""));
    }

    @Test
    void createDraftFirstVersionStartsAtOneAndBlankDescriptionBecomesNull() {
        when(mapper.selectOne(any(Wrapper.class))).thenReturn(null);
        AtomicReference<FormDefinition> insertedRef = new AtomicReference<>();
        when(mapper.insert(any(FormDefinition.class))).thenAnswer(invocation -> {
            FormDefinition inserted = invocation.getArgument(0);
            inserted.setId(55L);
            insertedRef.set(inserted);
            return 1;
        });
        when(mapper.selectById(55L)).thenAnswer(invocation -> insertedRef.get());

        FormDefinitionDetail detail = service.createDraft(
                "leave_application", " 请假申请 ", "   ", jsonMapper.readTree("""
                        {"schemaVersion":1,"fields":[{"key":"reason","label":"原因","type":"text"}]}
                        """), 7L);

        assertEquals(1, detail.version());
        assertNull(detail.description());
        assertEquals("请假申请", detail.formName());
        assertEquals(1, detail.fieldCount());
    }

    @Test
    void createDraftRejectsInvalidParametersAndSchema() {
        assertCode(ResultCode.BAD_REQUEST, () -> service.createDraft(
                " ", "请假", null, jsonMapper.readTree("{\"schemaVersion\":1,\"fields\":[{\"key\":\"a\",\"label\":\"A\",\"type\":\"text\"}]}"), 1L));
        assertCode(ResultCode.BAD_REQUEST, () -> service.createDraft(
                "Leave", "请假", null, jsonMapper.readTree("{\"schemaVersion\":1,\"fields\":[{\"key\":\"a\",\"label\":\"A\",\"type\":\"text\"}]}"), 1L));
        assertCode(ResultCode.BAD_REQUEST, () -> service.createDraft(
                "a".repeat(65), "请假", null, jsonMapper.readTree("{\"schemaVersion\":1,\"fields\":[{\"key\":\"a\",\"label\":\"A\",\"type\":\"text\"}]}"), 1L));
        assertCode(ResultCode.BAD_REQUEST, () -> service.createDraft(
                "leave", "  ", null, jsonMapper.readTree("{\"schemaVersion\":1,\"fields\":[{\"key\":\"a\",\"label\":\"A\",\"type\":\"text\"}]}"), 1L));
        assertCode(ResultCode.BAD_REQUEST, () -> service.createDraft(
                "leave", "请假", "x".repeat(501), jsonMapper.readTree("{\"schemaVersion\":1,\"fields\":[{\"key\":\"a\",\"label\":\"A\",\"type\":\"text\"}]}"), 1L));
        assertCode(ResultCode.BAD_REQUEST, () -> service.createDraft("leave", "请假", null, null, 1L));
        assertCode(ResultCode.BAD_REQUEST, () -> service.createDraft(
                "leave", "请假", null, jsonMapper.readTree("{\"schemaVersion\":1,\"fields\":[]}"), 1L));
        assertCode(ResultCode.UNAUTHORIZED, () -> service.createDraft(
                "leave", "请假", null, jsonMapper.readTree(VALID_SCHEMA), null));
        verifyNoInteractions(mapper);
    }

    @Test
    void createDraftMapsDuplicateKeyToConflictAndVersionCapToConflict() {
        when(mapper.selectOne(any(Wrapper.class))).thenReturn(null);
        when(mapper.insert(any(FormDefinition.class))).thenThrow(new DuplicateKeyException("duplicate"));
        assertCode(ResultCode.CONFLICT, () -> service.createDraft(
                "leave", "请假", null, jsonMapper.readTree(VALID_SCHEMA), 1L));

        setUp();
        when(mapper.selectOne(any(Wrapper.class)))
                .thenReturn(entity(1L, "leave", FormConstants.MAX_VERSION, FormConstants.STATUS_DRAFT, VALID_SCHEMA));
        assertCode(ResultCode.CONFLICT, () -> service.createDraft(
                "leave", "请假", null, jsonMapper.readTree(VALID_SCHEMA), 1L));
        verify(mapper, never()).insert(any(FormDefinition.class));
    }

    @Test
    void pageDefinitionsNormalizesPaginationAndMapsSummary() {
        FormDefinition v2 = entity(2L, "leave_application", 2, FormConstants.STATUS_PUBLISHED, VALID_SCHEMA);
        FormDefinition v1 = entity(1L, "leave_application", 1, FormConstants.STATUS_ARCHIVED, VALID_SCHEMA);
        when(mapper.selectPage(any(Page.class), any(Wrapper.class))).thenAnswer(invocation -> {
            Page<FormDefinition> page = invocation.getArgument(0);
            page.setTotal(2L);
            page.setRecords(List.of(v2, v1));
            return page;
        });

        PageResult<FormDefinitionSummary> result = service.pageDefinitions(0, 500,
                " leave_application ", " 请 ", " published ");

        assertEquals(2L, result.total());
        assertEquals(1L, result.page());
        assertEquals(100L, result.size());
        assertEquals(2, result.records().size());
        assertEquals(2, result.records().get(0).version());
        assertEquals(FormConstants.STATUS_PUBLISHED, result.records().get(0).status());
        assertEquals(3, result.records().get(0).fieldCount());
        assertEquals("请假申请", result.records().get(0).formName());

        ArgumentCaptor<Page> pageCaptor = ArgumentCaptor.forClass(Page.class);
        verify(mapper).selectPage(pageCaptor.capture(), any(Wrapper.class));
        assertEquals(1L, pageCaptor.getValue().getCurrent());
        assertEquals(100L, pageCaptor.getValue().getSize());

        assertCode(ResultCode.BAD_REQUEST, () -> service.pageDefinitions(1, 20, null, null, "UNKNOWN"));
        assertCode(ResultCode.BAD_REQUEST, () -> service.pageDefinitions(1, 20, "x".repeat(65), null, null));
        assertCode(ResultCode.BAD_REQUEST, () -> service.pageDefinitions(1, 20, null, "x".repeat(129), null));
    }

    @Test
    void getDefinitionAndPublishedLookupHandleFoundMissingAndInvalid() {
        FormDefinition entity = entity(7L, "leave_application", 2, FormConstants.STATUS_PUBLISHED, VALID_SCHEMA);
        entity.setPublishedAt(LocalDateTime.of(2026, 12, 24, 10, 0));
        when(mapper.selectById(7L)).thenReturn(entity);
        FormDefinitionDetail detail = service.getDefinition(7L);
        assertEquals(7L, detail.id());
        assertEquals(2, detail.version());
        assertTrue(detail.publishedAt() != null);
        assertEquals(3, detail.fieldCount());

        assertCode(ResultCode.BAD_REQUEST, () -> service.getDefinition(0L));
        assertCode(ResultCode.BAD_REQUEST, () -> service.getDefinition(null));
        assertCode(ResultCode.NOT_FOUND, () -> service.getDefinition(999L));

        when(mapper.selectOne(any(Wrapper.class))).thenReturn(entity);
        FormDefinitionDetail published = service.getPublishedByKey("leave_application");
        assertEquals(FormConstants.STATUS_PUBLISHED, published.status());
        assertCode(ResultCode.BAD_REQUEST, () -> service.getPublishedByKey("Bad Key"));

        FormDefinitionService emptyService = new FormDefinitionService(
                mock(FormDefinitionMapper.class), new FormSchemaValidator(jsonMapper), jsonMapper);
        assertCode(ResultCode.NOT_FOUND, () -> emptyService.getPublishedByKey("leave_application"));
    }

    @Test
    void publishArchivesPreviousVersionAndIsIdempotent() {
        FormDefinition draft = entity(10L, "leave_application", 2, FormConstants.STATUS_DRAFT, VALID_SCHEMA);
        FormDefinition published = entity(10L, "leave_application", 2, FormConstants.STATUS_PUBLISHED, VALID_SCHEMA);
        published.setPublishedAt(LocalDateTime.of(2026, 12, 24, 10, 30));
        when(mapper.selectById(10L)).thenReturn(draft, published);
        when(mapper.update(isNull(), any(Wrapper.class))).thenReturn(1);

        FormDefinitionDetail result = service.publish(10L, 10000L);

        assertEquals(FormConstants.STATUS_PUBLISHED, result.status());
        assertEquals(FormConstants.STATUS_PUBLISHED, result.status());
        assertTrue(result.publishedAt() != null);
        verify(mapper, times(2)).update(isNull(), any(Wrapper.class));

        // 已发布版本重复发布：幂等返回，不再更新数据库
        FormDefinition alreadyPublished = entity(11L, "leave_application", 3, FormConstants.STATUS_PUBLISHED, VALID_SCHEMA);
        when(mapper.selectById(11L)).thenReturn(alreadyPublished);
        FormDefinitionDetail idempotent = service.publish(11L, 10000L);
        assertEquals(FormConstants.STATUS_PUBLISHED, idempotent.status());
        verify(mapper, times(2)).update(isNull(), any(Wrapper.class));
    }

    @Test
    void publishRejectsInvalidOperatorAndMissingDefinition() {
        assertCode(ResultCode.UNAUTHORIZED, () -> service.publish(1L, null));
        assertCode(ResultCode.BAD_REQUEST, () -> service.publish(0L, 1L));
        assertCode(ResultCode.NOT_FOUND, () -> service.publish(404L, 1L));
        verify(mapper, never()).update(isNull(), any(Wrapper.class));
    }

    private FormDefinition entity(Long id, String formKey, int version, String status, String schemaJson) {
        // noinspection unused: helper keeps test fixtures concise
        FormDefinition entity = new FormDefinition();
        entity.setId(id);
        entity.setFormKey(formKey);
        entity.setFormName("请假申请");
        entity.setDescription("员工请假");
        entity.setVersion(version);
        entity.setStatus(status);
        entity.setSchemaJson(schemaJson);
        entity.setCreatedBy(10000L);
        entity.setUpdatedBy(10000L);
        entity.setCreatedAt(LocalDateTime.of(2026, 12, 24, 9, 0));
        entity.setUpdatedAt(LocalDateTime.of(2026, 12, 24, 9, 0));
        return entity;
    }

    private JsonNode read(String json) {
        return jsonMapper.readTree(json);
    }

    private void assertCode(ResultCode expected, org.junit.jupiter.api.function.Executable action) {
        BusinessException ex = assertThrows(BusinessException.class, action);
        assertEquals(expected, ex.getResultCode(), ex.getMessage());
    }
}