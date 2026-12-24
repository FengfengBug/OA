package com.oa.workflow.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.sql.SQLException;
import java.time.Instant;
import java.util.Date;
import java.util.List;

import com.oa.common.api.PageResult;
import com.oa.common.api.ResultCode;
import com.oa.common.exception.BusinessException;
import com.oa.workflow.dto.ProcessDefinitionDeployResponse;
import com.oa.workflow.dto.ProcessDefinitionItem;

import org.flowable.bpmn.exceptions.XMLException;
import org.flowable.common.engine.api.FlowableException;
import org.flowable.engine.RepositoryService;
import org.flowable.engine.repository.Deployment;
import org.flowable.engine.repository.DeploymentBuilder;
import org.flowable.engine.repository.DeploymentQuery;
import org.flowable.engine.repository.ProcessDefinition;
import org.flowable.engine.repository.ProcessDefinitionQuery;
import org.junit.jupiter.api.Test;
import org.mockito.Answers;
import org.mockito.ArgumentCaptor;

/**
 * 流程定义服务单元测试：参数校验、分页与过滤、部署映射/回滚兜底、版本查询与挂起启用状态机。
 */
class ProcessDefinitionServiceTest {

    private static final String VALID_XML = """
            <?xml version="1.0" encoding="UTF-8"?>
            <definitions xmlns="http://www.omg.org/spec/BPMN/20100524/MODEL"
                         targetNamespace="http://oa.local/test">
              <process id="leave" name="请假流程" isExecutable="true">
                <startEvent id="start"/>
                <endEvent id="end"/>
              </process>
            </definitions>
            """;

    private final RepositoryService repositoryService = mock(RepositoryService.class);
    private final ProcessDefinitionService service = new ProcessDefinitionService(repositoryService);

    @Test
    void deployRejectsInvalidArgumentsBeforeCallingRepository() {
        BusinessException blankName = assertThrows(BusinessException.class,
                () -> service.deploy("  ", VALID_XML));
        assertEquals(ResultCode.BAD_REQUEST, blankName.getResultCode());
        assertEquals("流程部署名称不能为空", blankName.getMessage());

        BusinessException longName = assertThrows(BusinessException.class,
                () -> service.deploy("n".repeat(ProcessDefinitionService.MAX_NAME_LENGTH + 1), VALID_XML));
        assertEquals(ResultCode.BAD_REQUEST, longName.getResultCode());
        assertEquals("流程部署名称长度不能超过 128", longName.getMessage());

        BusinessException blankXml = assertThrows(BusinessException.class,
                () -> service.deploy("请假流程", "  "));
        assertEquals("BPMN 内容不能为空", blankXml.getMessage());

        BusinessException oversizedXml = assertThrows(BusinessException.class,
                () -> service.deploy("请假流程", "x".repeat(ProcessDefinitionService.MAX_BPMN_XML_LENGTH + 1)));
        assertEquals(ResultCode.BAD_REQUEST, oversizedXml.getResultCode());
        assertEquals("BPMN 内容长度不能超过 524288 字符", oversizedXml.getMessage());

        verifyNoInteractions(repositoryService);
    }

    @Test
    void deployMapsDeploymentAndGeneratedDefinitions() {
        DeploymentBuilder builder = mock(DeploymentBuilder.class, Answers.RETURNS_SELF);
        Deployment deployment = deployment("dep-new", "请假流程 v1", Instant.parse("2026-12-24T03:00:00Z"));
        when(repositoryService.createDeployment()).thenReturn(builder);
        when(builder.deploy()).thenReturn(deployment);

        ProcessDefinition definition = definition("leave:1:1", "leave", "请假流程", 1, "dep-new", false);
        ProcessDefinitionQuery query = mock(ProcessDefinitionQuery.class, Answers.RETURNS_SELF);
        when(repositoryService.createProcessDefinitionQuery()).thenReturn(query);
        when(query.list()).thenReturn(List.of(definition));

        ProcessDefinitionDeployResponse response = service.deploy("  请假流程 v1  ", VALID_XML);

        verify(builder).name("请假流程 v1");
        ArgumentCaptor<String> resourceCaptor = ArgumentCaptor.forClass(String.class);
        verify(builder).addString(resourceCaptor.capture(), eq(VALID_XML));
        assertTrue(resourceCaptor.getValue().startsWith("process-"));
        assertTrue(resourceCaptor.getValue().endsWith(".bpmn20.xml"));
        verify(query).deploymentId("dep-new");

        assertEquals("dep-new", response.deploymentId());
        assertEquals("请假流程 v1", response.deploymentName());
        assertEquals(Instant.parse("2026-12-24T03:00:00Z"), response.deploymentTime());
        assertEquals(1, response.definitions().size());
        ProcessDefinitionItem item = response.definitions().getFirst();
        assertEquals("leave:1:1", item.id());
        assertEquals("leave", item.key());
        assertEquals("请假流程", item.name());
        assertEquals(1, item.version());
        assertEquals("dep-new", item.deploymentId());
        assertEquals("请假流程 v1", item.deploymentName());
        assertFalse(item.suspended());
        assertEquals(Instant.parse("2026-12-24T03:00:00Z"), item.deploymentTime());
    }

    @Test
    void deployMapsFlowableExceptionToBadRequest() {
        DeploymentBuilder builder = mock(DeploymentBuilder.class, Answers.RETURNS_SELF);
        when(repositoryService.createDeployment()).thenReturn(builder);
        when(builder.deploy()).thenThrow(new FlowableException("XML parse error"));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.deploy("坏流程", "<not-valid/>"));

        assertEquals(ResultCode.BAD_REQUEST, ex.getResultCode());
        assertEquals("BPMN 部署失败：流程定义 XML 不合法或无法解析", ex.getMessage());
        assertNotNull(ex.getCause());
        verify(repositoryService, never()).deleteDeployment(anyString(), anyBoolean());
    }

    @Test
    void deployMapsXmlExceptionToBadRequest() {
        DeploymentBuilder builder = mock(DeploymentBuilder.class, Answers.RETURNS_SELF);
        when(repositoryService.createDeployment()).thenReturn(builder);
        when(builder.deploy()).thenThrow(new XMLException("SAXParseException"));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.deploy("坏流程", "<not-valid/>"));

        assertEquals(ResultCode.BAD_REQUEST, ex.getResultCode());
        assertEquals("BPMN 部署失败：流程定义 XML 不合法或无法解析", ex.getMessage());
        assertNotNull(ex.getCause());
        verify(repositoryService, never()).deleteDeployment(anyString(), anyBoolean());
    }

    @Test
    void deployRethrowsFlowableExceptionWithSqlCause() {
        DeploymentBuilder builder = mock(DeploymentBuilder.class, Answers.RETURNS_SELF);
        when(repositoryService.createDeployment()).thenReturn(builder);
        FlowableException sqlFailure = new FlowableException("database unavailable", new SQLException("down"));
        when(builder.deploy()).thenThrow(sqlFailure);

        FlowableException thrown = assertThrows(FlowableException.class,
                () -> service.deploy("请假流程", VALID_XML));
        assertEquals(sqlFailure, thrown);
    }

    @Test
    void deployWithoutProcessDefinitionCleansUpDeploymentAndRejects() {
        DeploymentBuilder builder = mock(DeploymentBuilder.class, Answers.RETURNS_SELF);
        Deployment deployment = deployment("dep-empty", "空流程", Instant.parse("2026-12-24T03:10:00Z"));
        when(repositoryService.createDeployment()).thenReturn(builder);
        when(builder.deploy()).thenReturn(deployment);
        ProcessDefinitionQuery query = mock(ProcessDefinitionQuery.class, Answers.RETURNS_SELF);
        when(repositoryService.createProcessDefinitionQuery()).thenReturn(query);
        when(query.list()).thenReturn(List.of());

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.deploy("空流程", "<definitions/>"));

        assertEquals(ResultCode.BAD_REQUEST, ex.getResultCode());
        assertEquals("BPMN 中未包含流程定义", ex.getMessage());
        verify(repositoryService).deleteDeployment("dep-empty", true);
    }

    @Test
    void pageDefinitionsAppliesFiltersOrderingAndClampsBounds() {
        ProcessDefinition definition = definition("leave:2:1", "leave", "请假流程", 2, "dep-1", false);
        ProcessDefinitionQuery query = mock(ProcessDefinitionQuery.class, Answers.RETURNS_SELF);
        when(repositoryService.createProcessDefinitionQuery()).thenReturn(query);
        when(query.count()).thenReturn(1L);
        when(query.listPage(0, 100)).thenReturn(List.of(definition));

        DeploymentQuery deploymentQuery = mock(DeploymentQuery.class, Answers.RETURNS_SELF);
        when(repositoryService.createDeploymentQuery()).thenReturn(deploymentQuery);
        Deployment deployment = deployment("dep-1", "请假流程 v2", Instant.parse("2026-12-24T04:00:00Z"));
        when(deploymentQuery.list()).thenReturn(List.of(deployment));

        PageResult<ProcessDefinitionItem> result = service.pageDefinitions(
                0, 500, " leave ", " 请假 ", "active");

        verify(query).processDefinitionKey("leave");
        verify(query).processDefinitionNameLike("%请假%");
        verify(query).active();
        verify(query).orderByProcessDefinitionKey();
        verify(query).orderByProcessDefinitionVersion();
        verify(deploymentQuery).deploymentIds(List.of("dep-1"));

        assertEquals(1L, result.total());
        assertEquals(1L, result.page());
        assertEquals(100L, result.size());
        assertEquals(1, result.records().size());
        ProcessDefinitionItem item = result.records().getFirst();
        assertEquals("请假流程", item.name());
        assertEquals("请假流程 v2", item.deploymentName());
        assertEquals(Instant.parse("2026-12-24T04:00:00Z"), item.deploymentTime());
    }

    @Test
    void pageDefinitionsSupportsSuspendedFilterAndSecondPageOffset() {
        ProcessDefinition definition = definition("leave:1:1", "leave", null, 1, "dep-1", true);
        ProcessDefinitionQuery query = mock(ProcessDefinitionQuery.class, Answers.RETURNS_SELF);
        when(repositoryService.createProcessDefinitionQuery()).thenReturn(query);
        when(query.count()).thenReturn(2L);
        when(query.listPage(1, 1)).thenReturn(List.of(definition));
        DeploymentQuery deploymentQuery = mock(DeploymentQuery.class, Answers.RETURNS_SELF);
        when(repositoryService.createDeploymentQuery()).thenReturn(deploymentQuery);
        Deployment deployment = deployment("dep-1", "请假流程", Instant.parse("2026-12-24T04:00:00Z"));
        when(deploymentQuery.list()).thenReturn(List.of(deployment));

        PageResult<ProcessDefinitionItem> result = service.pageDefinitions(2, 1, null, null, "SUSPENDED");

        verify(query).suspended();
        verify(query).listPage(1, 1);
        assertEquals(2L, result.total());
        assertEquals(2L, result.page());
        assertEquals(1L, result.size());
        // BPMN 未填 process name 时回退为 key
        assertEquals("leave", result.records().getFirst().name());
        assertTrue(result.records().getFirst().suspended());
    }

    @Test
    void pageDefinitionsReturnsEmptyWhenOffsetExceedsTotalWithoutListQuery() {
        ProcessDefinitionQuery query = mock(ProcessDefinitionQuery.class, Answers.RETURNS_SELF);
        when(repositoryService.createProcessDefinitionQuery()).thenReturn(query);
        when(query.count()).thenReturn(2L);

        PageResult<ProcessDefinitionItem> result = service.pageDefinitions(5, 20, null, null, null);

        verify(query, never()).listPage(anyInt(), anyInt());
        assertEquals(2L, result.total());
        assertTrue(result.records().isEmpty());
        assertEquals(5L, result.page());
    }

    @Test
    void pageDefinitionsRejectsInvalidStatusAndOverlongFilters() {
        BusinessException status = assertThrows(BusinessException.class,
                () -> service.pageDefinitions(1, 20, null, null, "PAUSED"));
        assertEquals(ResultCode.BAD_REQUEST, status.getResultCode());
        assertEquals("流程定义状态只能为 ACTIVE 或 SUSPENDED", status.getMessage());

        BusinessException key = assertThrows(BusinessException.class,
                () -> service.pageDefinitions(1, 20, "k".repeat(65), null, null));
        assertEquals(ResultCode.BAD_REQUEST, key.getResultCode());

        BusinessException name = assertThrows(BusinessException.class,
                () -> service.pageDefinitions(1, 20, null, "n".repeat(129), null));
        assertEquals(ResultCode.BAD_REQUEST, name.getResultCode());

        verifyNoInteractions(repositoryService);
    }

    @Test
    void listVersionsQueriesByKeyDescAndMapsDeployments() {
        ProcessDefinition v2 = definition("leave:2:1", "leave", "请假流程", 2, "dep-2", false);
        ProcessDefinition v1 = definition("leave:1:1", "leave", "请假流程", 1, "dep-1", true);
        ProcessDefinitionQuery query = mock(ProcessDefinitionQuery.class, Answers.RETURNS_SELF);
        when(repositoryService.createProcessDefinitionQuery()).thenReturn(query);
        when(query.list()).thenReturn(List.of(v2, v1));
        DeploymentQuery deploymentQuery = mock(DeploymentQuery.class, Answers.RETURNS_SELF);
        when(repositoryService.createDeploymentQuery()).thenReturn(deploymentQuery);
        Deployment deploymentV2 = deployment("dep-2", "请假流程 v2", Instant.parse("2026-12-24T05:00:00Z"));
        Deployment deploymentV1 = deployment("dep-1", "请假流程 v1", Instant.parse("2026-12-24T04:00:00Z"));
        when(deploymentQuery.list()).thenReturn(List.of(deploymentV2, deploymentV1));

        List<ProcessDefinitionItem> versions = service.listVersions(" leave ");

        verify(query).processDefinitionKey("leave");
        verify(query).orderByProcessDefinitionVersion();
        verify(query).desc();
        verify(deploymentQuery).deploymentIds(List.of("dep-2", "dep-1"));
        assertEquals(2, versions.size());
        assertEquals(2, versions.get(0).version());
        assertEquals("请假流程 v2", versions.get(0).deploymentName());
        assertEquals(1, versions.get(1).version());
        assertTrue(versions.get(1).suspended());
    }

    @Test
    void listVersionsRejectsBlankOrOverlongKey() {
        BusinessException blank = assertThrows(BusinessException.class, () -> service.listVersions("  "));
        assertEquals("流程 key 不能为空", blank.getMessage());
        BusinessException overlong = assertThrows(BusinessException.class,
                () -> service.listVersions("k".repeat(65)));
        assertEquals("流程 key 长度不能超过 64", overlong.getMessage());
        verifyNoInteractions(repositoryService);
    }

    @Test
    void listVersionsReturnsNotFoundWhenKeyUnknown() {
        ProcessDefinitionQuery query = mock(ProcessDefinitionQuery.class, Answers.RETURNS_SELF);
        when(repositoryService.createProcessDefinitionQuery()).thenReturn(query);
        when(query.list()).thenReturn(List.of());

        BusinessException ex = assertThrows(BusinessException.class, () -> service.listVersions("missing"));

        assertEquals(ResultCode.NOT_FOUND, ex.getResultCode());
        assertEquals("流程定义不存在: missing", ex.getMessage());
    }

    @Test
    void suspendAndActivateReturnNotFoundForUnknownDefinition() {
        ProcessDefinitionQuery query = mock(ProcessDefinitionQuery.class, Answers.RETURNS_SELF);
        when(repositoryService.createProcessDefinitionQuery()).thenReturn(query);
        when(query.singleResult()).thenReturn(null);

        BusinessException suspend = assertThrows(BusinessException.class,
                () -> service.suspendDefinition("missing-id"));
        assertEquals(ResultCode.NOT_FOUND, suspend.getResultCode());
        assertEquals("流程定义不存在: missing-id", suspend.getMessage());

        BusinessException activate = assertThrows(BusinessException.class,
                () -> service.activateDefinition("missing-id"));
        assertEquals(ResultCode.NOT_FOUND, activate.getResultCode());
        verify(repositoryService, never()).suspendProcessDefinitionById(anyString(), anyBoolean(), any(Date.class));
        verify(repositoryService, never()).activateProcessDefinitionById(anyString(), anyBoolean(), any(Date.class));
    }

    @Test
    void suspendIsIdempotentWhenAlreadySuspended() {
        ProcessDefinition definition = definition("def-1", "leave", "请假流程", 1, "dep-1", true);
        ProcessDefinitionQuery query = mock(ProcessDefinitionQuery.class, Answers.RETURNS_SELF);
        when(repositoryService.createProcessDefinitionQuery()).thenReturn(query);
        when(query.singleResult()).thenReturn(definition);
        DeploymentQuery deploymentQuery = mock(DeploymentQuery.class, Answers.RETURNS_SELF);
        when(repositoryService.createDeploymentQuery()).thenReturn(deploymentQuery);
        Deployment deployment = deployment("dep-1", "请假流程 v1", Instant.parse("2026-12-24T04:00:00Z"));
        when(deploymentQuery.singleResult()).thenReturn(deployment);

        ProcessDefinitionItem item = service.suspendDefinition("def-1");

        assertTrue(item.suspended());
        assertEquals("请假流程 v1", item.deploymentName());
        verify(repositoryService, never()).suspendProcessDefinitionById(anyString(), anyBoolean(), any(Date.class));
        verify(repositoryService, never()).deleteDeployment(anyString(), anyBoolean());
    }

    @Test
    void suspendChangesStateAndReturnsUpdatedDefinition() {
        ProcessDefinition active = definition("def-1", "leave", "请假流程", 1, "dep-1", false);
        ProcessDefinition suspended = definition("def-1", "leave", "请假流程", 1, "dep-1", true);
        ProcessDefinitionQuery query = mock(ProcessDefinitionQuery.class, Answers.RETURNS_SELF);
        when(repositoryService.createProcessDefinitionQuery()).thenReturn(query);
        when(query.singleResult()).thenReturn(active, suspended);
        DeploymentQuery deploymentQuery = mock(DeploymentQuery.class, Answers.RETURNS_SELF);
        when(repositoryService.createDeploymentQuery()).thenReturn(deploymentQuery);
        Deployment deployment = deployment("dep-1", "请假流程 v1", Instant.parse("2026-12-24T04:00:00Z"));
        when(deploymentQuery.singleResult()).thenReturn(deployment);

        ProcessDefinitionItem item = service.suspendDefinition("def-1");

        verify(repositoryService).suspendProcessDefinitionById(eq("def-1"), eq(false), isNull());
        assertTrue(item.suspended());
    }

    @Test
    void activateChangesStateAndReturnsUpdatedDefinition() {
        ProcessDefinition suspended = definition("def-1", "leave", "请假流程", 1, "dep-1", true);
        ProcessDefinition active = definition("def-1", "leave", "请假流程", 1, "dep-1", false);
        ProcessDefinitionQuery query = mock(ProcessDefinitionQuery.class, Answers.RETURNS_SELF);
        when(repositoryService.createProcessDefinitionQuery()).thenReturn(query);
        when(query.singleResult()).thenReturn(suspended, active);
        DeploymentQuery deploymentQuery = mock(DeploymentQuery.class, Answers.RETURNS_SELF);
        when(repositoryService.createDeploymentQuery()).thenReturn(deploymentQuery);
        Deployment deployment = deployment("dep-1", "请假流程 v1", Instant.parse("2026-12-24T04:00:00Z"));
        when(deploymentQuery.singleResult()).thenReturn(deployment);

        ProcessDefinitionItem item = service.activateDefinition("def-1");

        verify(repositoryService).activateProcessDefinitionById(eq("def-1"), eq(false), isNull());
        assertFalse(item.suspended());
    }

    @Test
    void suspendRaceThatEndsSuspendedIsTreatedAsIdempotent() {
        ProcessDefinition active = definition("def-1", "leave", "请假流程", 1, "dep-1", false);
        ProcessDefinition suspended = definition("def-1", "leave", "请假流程", 1, "dep-1", true);
        ProcessDefinitionQuery query = mock(ProcessDefinitionQuery.class, Answers.RETURNS_SELF);
        when(repositoryService.createProcessDefinitionQuery()).thenReturn(query);
        when(query.singleResult()).thenReturn(active, suspended);
        DeploymentQuery deploymentQuery = mock(DeploymentQuery.class, Answers.RETURNS_SELF);
        when(repositoryService.createDeploymentQuery()).thenReturn(deploymentQuery);
        Deployment deployment = deployment("dep-1", "请假流程 v1", Instant.parse("2026-12-24T04:00:00Z"));
        when(deploymentQuery.singleResult()).thenReturn(deployment);
        doThrow(new FlowableException("already suspended"))
                .when(repositoryService).suspendProcessDefinitionById(eq("def-1"), eq(false), isNull());

        ProcessDefinitionItem item = service.suspendDefinition("def-1");

        assertTrue(item.suspended());
        verify(repositoryService).suspendProcessDefinitionById(eq("def-1"), eq(false), isNull());
    }

    @Test
    void suspendRaceThatLeavesActiveReturnsConflict() {
        ProcessDefinition active = definition("def-1", "leave", "请假流程", 1, "dep-1", false);
        ProcessDefinitionQuery query = mock(ProcessDefinitionQuery.class, Answers.RETURNS_SELF);
        when(repositoryService.createProcessDefinitionQuery()).thenReturn(query);
        when(query.singleResult()).thenReturn(active, active);
        doThrow(new FlowableException("concurrent state change"))
                .when(repositoryService).suspendProcessDefinitionById(eq("def-1"), eq(false), isNull());

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.suspendDefinition("def-1"));

        assertEquals(ResultCode.CONFLICT, ex.getResultCode());
        assertEquals("流程定义状态变更冲突，请刷新后重试", ex.getMessage());
    }

    @Test
    void suspendAndActivateRejectBlankOrOverlongId() {
        BusinessException blank = assertThrows(BusinessException.class, () -> service.suspendDefinition(" "));
        assertEquals("流程定义 ID 不能为空", blank.getMessage());
        BusinessException overlong = assertThrows(BusinessException.class,
                () -> service.activateDefinition("i".repeat(129)));
        assertEquals("流程定义 ID 长度不能超过 128", overlong.getMessage());
        verifyNoInteractions(repositoryService);
    }

    private ProcessDefinition definition(String id, String key, String name, int version, String deploymentId,
            boolean suspended) {
        ProcessDefinition definition = mock(ProcessDefinition.class);
        when(definition.getId()).thenReturn(id);
        when(definition.getKey()).thenReturn(key);
        when(definition.getName()).thenReturn(name);
        when(definition.getVersion()).thenReturn(version);
        when(definition.getDeploymentId()).thenReturn(deploymentId);
        when(definition.getResourceName()).thenReturn("process-" + id + ".bpmn20.xml");
        when(definition.getDescription()).thenReturn("测试流程");
        when(definition.isSuspended()).thenReturn(suspended);
        return definition;
    }

    private Deployment deployment(String id, String name, Instant time) {
        Deployment deployment = mock(Deployment.class);
        when(deployment.getId()).thenReturn(id);
        when(deployment.getName()).thenReturn(name);
        when(deployment.getDeploymentTime()).thenReturn(Date.from(time));
        return deployment;
    }
}