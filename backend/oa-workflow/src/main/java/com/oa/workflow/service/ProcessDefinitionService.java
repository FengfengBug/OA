package com.oa.workflow.service;

import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import com.oa.common.api.PageResult;
import com.oa.common.api.ResultCode;
import com.oa.common.exception.BusinessException;
import com.oa.workflow.dto.ProcessDefinitionDeployResponse;
import com.oa.workflow.dto.ProcessDefinitionItem;

import org.flowable.bpmn.exceptions.XMLException;
import org.flowable.common.engine.api.FlowableException;
import org.flowable.engine.RepositoryService;
import org.flowable.engine.repository.Deployment;
import org.flowable.engine.repository.ProcessDefinition;
import org.flowable.engine.repository.ProcessDefinitionQuery;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 流程定义管理服务：部署、分页列表、版本列表、挂起与启用。
 *
 * <p>仅操作 Flowable 仓库服务（RepositoryService），不提供流程实例启动/审批等运行期能力（由后续任务实现）。
 * 挂起/启用针对单个流程定义 ID，{@code suspendProcessInstances/activateProcessInstances} 恒为 false：
 * 已有流程实例继续运行，仅阻止挂起后新启动流程实例。流程定义属于全局系统资源，不做数据权限过滤，
 * 访问控制由 Controller 的按钮权限完成。</p>
 */
@Service
public class ProcessDefinitionService {

    public static final int DEFAULT_PAGE_SIZE = 20;
    public static final int MAX_PAGE_SIZE = 100;
    public static final int MAX_NAME_LENGTH = 128;
    public static final int MAX_KEY_LENGTH = 64;
    public static final int MAX_ID_LENGTH = 128;
    public static final int MAX_BPMN_XML_LENGTH = 512 * 1024;

    private static final Logger log = LoggerFactory.getLogger(ProcessDefinitionService.class);
    private static final String INVALID_BPMN_MESSAGE = "BPMN 部署失败：流程定义 XML 不合法或无法解析";

    private final RepositoryService repositoryService;

    public ProcessDefinitionService(RepositoryService repositoryService) {
        this.repositoryService = repositoryService;
    }

    /**
     * 部署流程定义：解析 BPMN 2.0 XML，创建部署并自动生成/递增流程定义版本。
     *
     * <p>若解析失败、未包含流程定义或事务回滚，不会遗留部署与资源记录。方法开启事务，
     * Flowable 的部署命令参与同一事务；同时在“无流程定义”分支显式删除部署作为兜底。</p>
     */
    @Transactional(rollbackFor = Exception.class)
    public ProcessDefinitionDeployResponse deploy(String name, String bpmnXml) {
        String safeName = requireText(name, MAX_NAME_LENGTH,
                "流程部署名称不能为空", "流程部署名称长度不能超过 " + MAX_NAME_LENGTH);
        if (bpmnXml == null || bpmnXml.isBlank()) {
            throw new BusinessException(ResultCode.BAD_REQUEST, "BPMN 内容不能为空");
        }
        if (bpmnXml.length() > MAX_BPMN_XML_LENGTH) {
            throw new BusinessException(ResultCode.BAD_REQUEST,
                    "BPMN 内容长度不能超过 " + MAX_BPMN_XML_LENGTH + " 字符");
        }

        String resourceName = "process-" + UUID.randomUUID() + ".bpmn20.xml";
        Deployment deployment;
        try {
            deployment = repositoryService.createDeployment()
                    .name(safeName)
                    .addString(resourceName, bpmnXml)
                    .deploy();
        } catch (FlowableException | XMLException ex) {
            if (hasCause(ex, SQLException.class)) {
                throw ex;
            }
            log.warn("流程定义部署失败: name={}, reason={}", safeName, ex.getMessage());
            throw new BusinessException(ResultCode.BAD_REQUEST, INVALID_BPMN_MESSAGE, ex);
        }

        List<ProcessDefinition> definitions = repositoryService.createProcessDefinitionQuery()
                .deploymentId(deployment.getId())
                .list();
        if (definitions == null || definitions.isEmpty()) {
            cleanupDeploymentQuietly(deployment.getId());
            throw new BusinessException(ResultCode.BAD_REQUEST, "BPMN 中未包含流程定义");
        }

        List<ProcessDefinitionItem> items = definitions.stream()
                .map(definition -> toItem(definition, deployment))
                .toList();
        return new ProcessDefinitionDeployResponse(
                deployment.getId(),
                deployment.getName(),
                toInstant(deployment.getDeploymentTime()),
                items);
    }

    /**
     * 分页查询流程定义。
     *
     * @param page   页码（从 1 开始，服务层兜底为不小于 1）
     * @param size   每页条数（服务层兜底为 1..100，小于 1 时取默认 20）
     * @param key    流程定义 key，精确匹配
     * @param name   流程定义名称，模糊匹配
     * @param status 状态过滤：ACTIVE / SUSPENDED，忽略大小写；为空不过滤
     */
    public PageResult<ProcessDefinitionItem> pageDefinitions(int page, int size, String key, String name,
            String status) {
        long safePage = normalizePage(page);
        long safeSize = normalizeSize(size);
        Boolean suspendedFilter = parseStatusFilter(status);
        String safeKey = optionalText(key, MAX_KEY_LENGTH, "流程 key 长度不能超过 " + MAX_KEY_LENGTH);
        String safeName = optionalText(name, MAX_NAME_LENGTH, "流程名称长度不能超过 " + MAX_NAME_LENGTH);

        ProcessDefinitionQuery query = repositoryService.createProcessDefinitionQuery();
        if (safeKey != null) {
            query.processDefinitionKey(safeKey);
        }
        if (safeName != null) {
            query.processDefinitionNameLike("%" + safeName + "%");
        }
        if (Boolean.TRUE.equals(suspendedFilter)) {
            query.suspended();
        } else if (Boolean.FALSE.equals(suspendedFilter)) {
            query.active();
        }
        query.orderByProcessDefinitionKey().asc().orderByProcessDefinitionVersion().desc();

        long total = query.count();
        long offset = (safePage - 1) * safeSize;
        List<ProcessDefinition> definitions;
        if (total <= 0 || offset >= total || offset > Integer.MAX_VALUE) {
            definitions = List.of();
        } else {
            List<ProcessDefinition> pageRows = query.listPage((int) offset, (int) safeSize);
            definitions = pageRows == null ? List.of() : pageRows;
        }
        return PageResult.of(total, safePage, safeSize, toItems(definitions));
    }

    /**
     * 查询某个流程 key 的全部版本，按版本号倒序（最新版本在前）。
     */
    public List<ProcessDefinitionItem> listVersions(String key) {
        String safeKey = requireText(key, MAX_KEY_LENGTH,
                "流程 key 不能为空", "流程 key 长度不能超过 " + MAX_KEY_LENGTH);
        List<ProcessDefinition> definitions = repositoryService.createProcessDefinitionQuery()
                .processDefinitionKey(safeKey)
                .orderByProcessDefinitionVersion()
                .desc()
                .list();
        if (definitions == null || definitions.isEmpty()) {
            throw new BusinessException(ResultCode.NOT_FOUND, "流程定义不存在: " + safeKey);
        }
        return toItems(definitions);
    }

    /**
     * 挂起流程定义（仅挂起该定义，不挂起已有流程实例）。已挂起时幂等返回当前状态。
     */
    public ProcessDefinitionItem suspendDefinition(String definitionId) {
        return changeSuspensionState(definitionId, true);
    }

    /**
     * 启用流程定义（仅启用该定义，已挂起期间创建的实例不受影响）。已启用时幂等返回当前状态。
     */
    public ProcessDefinitionItem activateDefinition(String definitionId) {
        return changeSuspensionState(definitionId, false);
    }

    private ProcessDefinitionItem changeSuspensionState(String definitionId, boolean suspend) {
        String safeId = requireText(definitionId, MAX_ID_LENGTH,
                "流程定义 ID 不能为空", "流程定义 ID 长度不能超过 " + MAX_ID_LENGTH);
        ProcessDefinition current = findByDefinitionId(safeId);
        if (current == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "流程定义不存在: " + safeId);
        }
        if (current.isSuspended() == suspend) {
            return toItem(current, findDeployment(current.getDeploymentId()));
        }

        try {
            if (suspend) {
                repositoryService.suspendProcessDefinitionById(safeId, false, null);
            } else {
                repositoryService.activateProcessDefinitionById(safeId, false, null);
            }
        } catch (FlowableException ex) {
            ProcessDefinition latest = findByDefinitionId(safeId);
            if (latest == null) {
                throw new BusinessException(ResultCode.NOT_FOUND, "流程定义不存在: " + safeId);
            }
            if (latest.isSuspended() == suspend) {
                return toItem(latest, findDeployment(latest.getDeploymentId()));
            }
            log.warn("流程定义状态变更冲突: definitionId={}, targetSuspended={}, reason={}",
                    safeId, suspend, ex.getMessage());
            throw new BusinessException(ResultCode.CONFLICT, "流程定义状态变更冲突，请刷新后重试", ex);
        }

        ProcessDefinition updated = findByDefinitionId(safeId);
        if (updated == null) {
            throw new BusinessException(ResultCode.NOT_FOUND, "流程定义不存在: " + safeId);
        }
        if (updated.isSuspended() != suspend) {
            throw new BusinessException(ResultCode.CONFLICT, "流程定义状态变更未生效，请刷新后重试");
        }
        return toItem(updated, findDeployment(updated.getDeploymentId()));
    }

    private ProcessDefinition findByDefinitionId(String definitionId) {
        return repositoryService.createProcessDefinitionQuery()
                .processDefinitionId(definitionId)
                .singleResult();
    }

    private Deployment findDeployment(String deploymentId) {
        if (deploymentId == null || deploymentId.isBlank()) {
            return null;
        }
        return repositoryService.createDeploymentQuery()
                .deploymentId(deploymentId)
                .singleResult();
    }

    private List<ProcessDefinitionItem> toItems(List<ProcessDefinition> definitions) {
        if (definitions == null || definitions.isEmpty()) {
            return List.of();
        }
        Map<String, Deployment> deployments = loadDeployments(definitions);
        List<ProcessDefinitionItem> items = new ArrayList<>(definitions.size());
        for (ProcessDefinition definition : definitions) {
            items.add(toItem(definition, deployments.get(definition.getDeploymentId())));
        }
        return List.copyOf(items);
    }

    private Map<String, Deployment> loadDeployments(List<ProcessDefinition> definitions) {
        List<String> deploymentIds = definitions.stream()
                .map(ProcessDefinition::getDeploymentId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (deploymentIds.isEmpty()) {
            return Map.of();
        }
        List<Deployment> rows = repositoryService.createDeploymentQuery()
                .deploymentIds(deploymentIds)
                .list();
        Map<String, Deployment> result = new LinkedHashMap<>();
        if (rows != null) {
            for (Deployment deployment : rows) {
                if (deployment.getId() != null) {
                    result.putIfAbsent(deployment.getId(), deployment);
                }
            }
        }
        return result;
    }

    private ProcessDefinitionItem toItem(ProcessDefinition definition, Deployment deployment) {
        String name = definition.getName();
        if (name == null || name.isBlank()) {
            name = definition.getKey();
        }
        return new ProcessDefinitionItem(
                definition.getId(),
                definition.getKey(),
                name,
                definition.getVersion(),
                definition.getDeploymentId(),
                deployment == null ? null : deployment.getName(),
                definition.getResourceName(),
                definition.getDescription(),
                definition.isSuspended(),
                deployment == null ? null : toInstant(deployment.getDeploymentTime()));
    }

    private Boolean parseStatusFilter(String status) {
        String normalized = trimToNull(status);
        if (normalized == null) {
            return null;
        }
        return switch (normalized.toUpperCase(Locale.ROOT)) {
            case "ACTIVE" -> Boolean.FALSE;
            case "SUSPENDED" -> Boolean.TRUE;
            default -> throw new BusinessException(ResultCode.BAD_REQUEST,
                    "流程定义状态只能为 ACTIVE 或 SUSPENDED");
        };
    }

    private String requireText(String value, int maxLength, String blankMessage, String tooLongMessage) {
        String trimmed = trimToNull(value);
        if (trimmed == null) {
            throw new BusinessException(ResultCode.BAD_REQUEST, blankMessage);
        }
        if (trimmed.length() > maxLength) {
            throw new BusinessException(ResultCode.BAD_REQUEST, tooLongMessage);
        }
        return trimmed;
    }

    private String optionalText(String value, int maxLength, String tooLongMessage) {
        String trimmed = trimToNull(value);
        if (trimmed != null && trimmed.length() > maxLength) {
            throw new BusinessException(ResultCode.BAD_REQUEST, tooLongMessage);
        }
        return trimmed;
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private long normalizePage(int page) {
        return page < 1 ? 1L : page;
    }

    private long normalizeSize(int size) {
        if (size < 1) {
            return DEFAULT_PAGE_SIZE;
        }
        return Math.min(size, MAX_PAGE_SIZE);
    }

    private void cleanupDeploymentQuietly(String deploymentId) {
        if (deploymentId == null || deploymentId.isBlank()) {
            return;
        }
        try {
            repositoryService.deleteDeployment(deploymentId, true);
        } catch (RuntimeException ex) {
            // 外层事务会回滚本次部署；此处销毁仅作为无流程定义分支的兜底清理
            log.warn("清理无效流程部署失败: deploymentId={}, reason={}", deploymentId, ex.getMessage());
        }
    }

    private boolean hasCause(Throwable throwable, Class<? extends Throwable> type) {
        Throwable current = throwable;
        int depth = 0;
        while (current != null && depth++ < 32) {
            if (type.isInstance(current)) {
                return true;
            }
            if (current.getCause() == current) {
                break;
            }
            current = current.getCause();
        }
        return false;
    }

    private Instant toInstant(Date date) {
        return date == null ? null : date.toInstant();
    }
}