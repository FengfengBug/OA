package com.oa.boot.it;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import java.util.UUID;

import org.flowable.engine.HistoryService;
import org.flowable.engine.ManagementService;
import org.flowable.engine.ProcessEngine;
import org.flowable.engine.RepositoryService;
import org.flowable.engine.RuntimeService;
import org.flowable.engine.TaskService;
import org.flowable.engine.repository.Deployment;
import org.flowable.engine.runtime.ProcessInstance;
import org.flowable.task.api.Task;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Flowable 8.0.0 与 Spring Boot 4.2.1 + Java 25 + MySQL 8.4 集成验证（默认不随单元测试执行）。
 *
 * <p>运行方式：启动 MySQL 后设置 {@code OA_RUN_MYSQL_IT=true} 以及数据库/JWT 环境变量，
 * 执行 {@code mvnw -B -pl oa-boot -am test -Dtest=FlowableIntegrationIT
 * -Dsurefire.failIfNoSpecifiedTests=false}。测试仅使用临时部署，结束后级联删除，不遗留流程定义、
 * 运行实例或历史记录。</p>
 */
@SpringBootTest
@EnabledIfEnvironmentVariable(named = "OA_RUN_MYSQL_IT", matches = "true")
class FlowableIntegrationIT {

    private static final String PROCESS_KEY = "oaItLeaveFlow";
    private static final String DEPLOYMENT_PREFIX = "OA-Flowable-IT-";

    @Autowired
    private ProcessEngine processEngine;

    @Autowired
    private RepositoryService repositoryService;

    @Autowired
    private RuntimeService runtimeService;

    @Autowired
    private TaskService taskService;

    @Autowired
    private HistoryService historyService;

    @Autowired
    private ManagementService managementService;

    @Autowired
    private JdbcTemplate jdbc;

    private String deploymentId;

    @AfterEach
    void cleanupDeployment() {
        if (deploymentId != null) {
            repositoryService.deleteDeployment(deploymentId, true);
            deploymentId = null;
        }
        assertThat(repositoryService.createDeploymentQuery().deploymentNameLike(DEPLOYMENT_PREFIX + "%").count())
                .isZero();
        assertThat(runtimeService.createProcessInstanceQuery().count()).isZero();
        assertThat(historyService.createHistoricProcessInstanceQuery().count()).isZero();
        assertThat(historyService.createHistoricTaskInstanceQuery().count()).isZero();
    }

    @Test
    void engineStartsWithBoot42AndFlowableSchemaInitialized() {
        assertThat(processEngine.getName()).isEqualTo("default");
        assertThat(ProcessEngine.VERSION).isEqualTo("8.0.0.0");

        // catalog 必须绑定到当前连接的数据库，避免同一 MySQL 实例多库时误判 ACT_GE_PROPERTY 是否存在
        String currentDatabase = jdbc.queryForObject("SELECT DATABASE()", String.class);
        assertThat(processEngine.getProcessEngineConfiguration().getDatabaseCatalog()).isEqualTo(currentDatabase);

        Map<String, String> properties = managementService.getProperties();
        assertThat(properties.get("schema.version")).isEqualTo("8.0.0.0");
        assertThat(properties.get("common.schema.version")).isEqualTo("8.0.0.0");
        assertThat(properties.get("schema.history")).isEqualTo("create(8.0.0.0)");

        Integer actTableCount = jdbc.queryForObject("""
                SELECT COUNT(*) FROM information_schema.tables
                WHERE table_schema = DATABASE() AND table_name LIKE 'ACT_%'
                """, Integer.class);
        assertThat(actTableCount).isEqualTo(39);

        for (String table : new String[] {
                "ACT_GE_PROPERTY", "ACT_RE_DEPLOYMENT", "ACT_RE_PROCDEF", "ACT_RU_EXECUTION",
                "ACT_RU_TASK", "ACT_HI_PROCINST", "ACT_HI_TASKINST", "ACT_ID_USER" }) {
            Integer count = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = DATABASE() AND table_name = ?",
                    Integer.class, table);
            assertThat(count).as("Flowable 表 %s 应存在", table).isEqualTo(1);
        }

        // OA 业务表仍由 Flyway 管理（当前 V1-V3），Flowable 不应改动 Flyway 历史
        Integer flywayCount = jdbc.queryForObject("SELECT COUNT(*) FROM flyway_schema_history WHERE success = 1",
                Integer.class);
        assertThat(flywayCount).isGreaterThanOrEqualTo(3);
        Integer seededIdentityUsers = jdbc.queryForObject("SELECT COUNT(*) FROM ACT_ID_USER", Integer.class);
        assertThat(seededIdentityUsers).isZero();
    }

    @Test
    void deployStartCompleteAndQueryHistory() {
        Deployment deployment = repositoryService.createDeployment()
                .name(DEPLOYMENT_PREFIX + UUID.randomUUID())
                .addString("oa-it-leave.bpmn20.xml", bpmnXml())
                .deploy();
        deploymentId = deployment.getId();

        var definition = repositoryService.createProcessDefinitionQuery()
                .deploymentId(deployment.getId())
                .singleResult();
        assertThat(definition).isNotNull();
        assertThat(definition.getKey()).isEqualTo(PROCESS_KEY);
        assertThat(definition.getVersion()).isEqualTo(1);
        assertThat(definition.isSuspended()).isFalse();

        String businessKey = "IT-FLOWABLE-" + UUID.randomUUID();
        ProcessInstance instance = runtimeService.startProcessInstanceByKey(PROCESS_KEY, businessKey,
                Map.of("days", 2, "reason", "年假"));
        assertThat(instance.getId()).isNotBlank();
        assertThat(instance.getBusinessKey()).isEqualTo(businessKey);

        Task task = taskService.createTaskQuery().processInstanceId(instance.getId()).singleResult();
        assertThat(task).isNotNull();
        assertThat(task.getName()).isEqualTo("部门审批");
        assertThat(task.getAssignee()).isEqualTo("it_flowable_approver");

        taskService.complete(task.getId(), Map.of("approved", true));
        assertThat(runtimeService.createProcessInstanceQuery().processInstanceId(instance.getId()).singleResult())
                .isNull();
        assertThat(taskService.createTaskQuery().processInstanceId(instance.getId()).count()).isZero();

        var historicProcess = historyService.createHistoricProcessInstanceQuery()
                .processInstanceId(instance.getId())
                .singleResult();
        assertThat(historicProcess).isNotNull();
        assertThat(historicProcess.getBusinessKey()).isEqualTo(businessKey);
        assertThat(historicProcess.getProcessDefinitionKey()).isEqualTo(PROCESS_KEY);
        assertThat(historicProcess.getEndTime()).isNotNull();
        assertThat(historicProcess.getDurationInMillis()).isNotNull().isGreaterThanOrEqualTo(0L);

        var historicTask = historyService.createHistoricTaskInstanceQuery()
                .processInstanceId(instance.getId())
                .singleResult();
        assertThat(historicTask).isNotNull();
        assertThat(historicTask.getTaskDefinitionKey()).isEqualTo("approveTask");
        assertThat(historicTask.getAssignee()).isEqualTo("it_flowable_approver");
        assertThat(historicTask.getEndTime()).isNotNull();

        var daysVariable = historyService.createHistoricVariableInstanceQuery()
                .processInstanceId(instance.getId())
                .variableName("days")
                .singleResult();
        assertThat(daysVariable).isNotNull();
        assertThat(daysVariable.getValue()).isEqualTo(2);
        var reasonVariable = historyService.createHistoricVariableInstanceQuery()
                .processInstanceId(instance.getId())
                .variableName("reason")
                .singleResult();
        assertThat(reasonVariable).isNotNull();
        assertThat(reasonVariable.getValue()).isEqualTo("年假");

        repositoryService.deleteDeployment(deployment.getId(), true);
        deploymentId = null;
        assertThat(historyService.createHistoricProcessInstanceQuery().processInstanceId(instance.getId()).count())
                .isZero();
    }

    private static String bpmnXml() {
        return """
                <?xml version="1.0" encoding="UTF-8"?>
                <definitions xmlns="http://www.omg.org/spec/BPMN/20100524/MODEL"
                             xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
                             xmlns:flowable="http://flowable.org/bpmn"
                             targetNamespace="http://oa.local/flowable/it">
                  <process id="oaItLeaveFlow" name="IT 请假流程" isExecutable="true">
                    <startEvent id="start" name="开始"/>
                    <sequenceFlow id="flowStart" sourceRef="start" targetRef="approveTask"/>
                    <userTask id="approveTask" name="部门审批" flowable:assignee="it_flowable_approver"/>
                    <sequenceFlow id="flowEnd" sourceRef="approveTask" targetRef="end"/>
                    <endEvent id="end" name="结束"/>
                  </process>
                </definitions>
                """;
    }
}