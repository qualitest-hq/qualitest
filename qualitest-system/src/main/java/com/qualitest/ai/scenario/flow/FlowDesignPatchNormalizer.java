package com.qualitest.ai.scenario.flow;

import cn.hutool.core.util.IdUtil;
import com.qualitest.ai.scenario.flow.model.FlowDesignScenarioPatch;
import com.qualitest.ai.scenario.flow.model.FlowDesignPatch;
import com.qualitest.ai.tools.FlowDesignIds;
import com.qualitest.flow.graph.FlowGraphLayeredLayout;
import com.qualitest.flow.graph.GraphLookupUtils;
import com.qualitest.flow.model.GraphEdge;
import com.qualitest.flow.model.GraphJson;
import com.qualitest.flow.model.GraphNode;
import com.qualitest.flow.model.GraphNodeShellSupport;
import com.qualitest.flow.model.GraphRunScenario;
import com.qualitest.flow.model.FlowNodeType;
import com.qualitest.flow.http.FlowHttpRequestBuilder;
import com.qualitest.flow.validate.AssertPathDesignGate;
import com.qualitest.flow.validate.DesignAuthRiskGates;
import com.qualitest.flow.validate.FlowGraphValidateResult;
import com.qualitest.flow.validate.FlowGraphValidateService;
import com.qualitest.flow.validate.FlowIssue;
import com.qualitest.flow.validate.GraphJsonValidator;
import com.qualitest.flow.validate.GraphValidationOptions;
import com.qualitest.flow.validate.GraphValidationResult;
import com.qualitest.project.domain.TestProject;
import com.qualitest.project.domain.TestProjectApi;
import com.qualitest.project.mapper.TestProjectApiMapper;
import com.qualitest.project.mapper.TestProjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * AI 产出画布增量的服务端规范化器。
 * <p>
 * 在提交进 Capture / 返回前端 Staging 前依次完成：
 * 补雪花 id、忽略入参坐标并为新增节点自动写入 position、校验 HTTP 接口归属、
 * 补鉴权托管头、剥离 data 壳字段、规范化场景字段等。
 * 更新节点不写坐标，合并时保留画布原位置。
 * 本类不写业务库；用户在前端确认后才持久化 graph_json。
 * <p>
 * 提供两条入口：
 * <ul>
 *   <li>{@link #normalizeUnit}：造流 {@code submit_*} 用；仅地板（idErrors）拒收，结构/鉴权/断言交给画布与开跑</li>
 *   <li>{@link #normalize}：整包严格快照（结构+断言+鉴权进 errors）；生产 submit 不用，供单测/对照</li>
 * </ul>
 */
@Component
@RequiredArgsConstructor
public class FlowDesignPatchNormalizer {

    private final TestProjectApiMapper testProjectApiMapper;
    private final TestProjectMapper testProjectMapper;
    private final GraphJsonValidator graphJsonValidator;
    private final FlowDesignPatchMerger patchMerger;
    /** 生产注入；单测可传 null，此时走下方无 finalize 的对照路径 */
    private final FlowGraphValidateService flowGraphValidateService;

    /**
     * 整包严格快照（仅单测 / 对照；非 {@code submit_*} 生产路径）。
     * 有 {@link FlowGraphValidateService} 时走画布阶段定级（与图检查同口径）；
     * 否则回退为结构 + 断言 + 鉴权字符串列表（单测无定级依赖）。
     */
    public NormalizeResult normalize(FlowDesignPatch patch, GraphJson baseGraph, Long testProjectId) {
        return normalize(patch, baseGraph, testProjectId, null);
    }

    /**
     * 整包严格快照（仅单测 / 对照）；sessionClientIdMap 为会话短名→雪花映射（可 null），解析成功时就地写入。
     */
    public NormalizeResult normalize(FlowDesignPatch patch, GraphJson baseGraph, Long testProjectId,
                                     Map<String, String> sessionClientIdMap) {
        return normalizeStrict(patch, baseGraph, testProjectId, sessionClientIdMap);
    }

    /**
     * 单 Staging 单元规范化（造流 {@code submit_*} 用）。
     * <p>
     * 仅地板拒收（idErrors：缺 id、未知引用等）；边端点允许前向短名。
     * 结构 / 断言 / AUTH 不挡收——合进 Staging 后由画布与开跑处理。
     */
    public NormalizeResult normalizeUnit(FlowDesignPatch patch, GraphJson baseGraph, Long testProjectId,
                                         Map<String, String> sessionClientIdMap) {
        List<String> normWarnings = new ArrayList<>();
        List<String> idErrors = new ArrayList<>();
        Map<String, String> clientIdMap = sessionClientIdMap != null ? sessionClientIdMap : new HashMap<>();
        patch = initAndNormalizePatch(patch, baseGraph, testProjectId, normWarnings, clientIdMap, idErrors, true);
        if (!idErrors.isEmpty()) {
            return new NormalizeResult(patch, GraphValidationResult.of(idErrors));
        }
        return new NormalizeResult(patch, GraphValidationResult.of(List.of()));
    }

    /** 整包：规范化 + 合图后结构/断言/鉴权全部进 errors（无 soft 旁路）。 */
    private NormalizeResult normalizeStrict(FlowDesignPatch patch, GraphJson baseGraph, Long testProjectId,
                                            Map<String, String> sessionClientIdMap) {
        List<String> normWarnings = new ArrayList<>();
        List<String> idErrors = new ArrayList<>();
        Map<String, String> clientIdMap = sessionClientIdMap != null ? sessionClientIdMap : new HashMap<>();
        patch = initAndNormalizePatch(patch, baseGraph, testProjectId, normWarnings, clientIdMap, idErrors, false);

        if (!idErrors.isEmpty()) {
            return new NormalizeResult(patch, GraphValidationResult.of(idErrors));
        }

        GraphJson merged = patchMerger.mergeAll(baseGraph, patch, normWarnings);
        if (flowGraphValidateService != null) {
            FlowGraphValidateResult validated = flowGraphValidateService.validate(
                    merged.toJsonString(),
                    FlowIssue.Stage.CANVAS,
                    testProjectId,
                    null,
                    false,
                    null);
            List<String> errors = new ArrayList<>();
            if (validated != null && validated.getIssues() != null) {
                for (FlowIssue issue : validated.getIssues()) {
                    if (issue != null && issue.isError() && issue.getMessage() != null) {
                        errors.add(issue.getMessage());
                    }
                }
            }
            return new NormalizeResult(patch, GraphValidationResult.of(errors));
        }
        GraphValidationResult graphResult = graphJsonValidator.validate(merged, GraphValidationOptions.full());
        List<String> errors = new ArrayList<>(graphResult.getErrors());

        Function<Long, TestProjectApi> apiResolver = apiResolver();
        AssertPathDesignGate.AssertPathGateResult assertPath =
                AssertPathDesignGate.validate(merged, apiResolver, null);
        errors.addAll(assertPath.errors());
        errors.addAll(DesignAuthRiskGates.collect(
                merged, loadProjectAuthConfig(testProjectId), apiResolver));

        return new NormalizeResult(patch, GraphValidationResult.of(errors));
    }

    /**
     * 规范化 patch 字段（id、新增节点坐标、API 绑定、壳字段剥离等），不做预合并整图校验。
     * 用于确认前单独跑规范化；第四参收集 warnings。
     */
    public FlowDesignPatch preparePatch(FlowDesignPatch patch, GraphJson baseGraph, Long testProjectId, List<String> warnings) {
        return preparePatch(patch, baseGraph, testProjectId, warnings, null);
    }

    /**
     * 规范化 patch；idErrorsOut 非 null 时写入 id 类问题（如 update 空数组误清空）。
     * Staging 确认不再用其硬拦落盘（文案可进 warnings）；submit_* 仍可据此拒收单元。
     * 确认时底图往往已是 Staging 预览态（待删对象可能已从画布抹掉），
     * 故 delete*「未知 id」只进 warnings，不写入 idErrorsOut。
     */
    public FlowDesignPatch preparePatch(FlowDesignPatch patch, GraphJson baseGraph, Long testProjectId,
                                       List<String> warnings, List<String> idErrorsOut) {
        List<String> idErrors = new ArrayList<>();
        FlowDesignPatch out = initAndNormalizePatch(patch, baseGraph, testProjectId, warnings, new HashMap<>(), idErrors, false);
        if (idErrorsOut != null) {
            for (String e : idErrors) {
                if (e == null || e.isBlank()) {
                    continue;
                }
                if (e.startsWith("deleteNode ") || e.startsWith("deleteEdge ") || e.startsWith("deleteScenario ")) {
                    if (warnings != null) {
                        warnings.add(e);
                    }
                    continue;
                }
                idErrorsOut.add(e);
            }
        }
        return out;
    }

    /** 按接口 id 查项目接口；mapper 未注入时一律返回 null */
    public Function<Long, TestProjectApi> apiResolver() {
        return testProjectApiMapper == null ? id -> null : testProjectApiMapper::selectTestProjectApiById;
    }

    /**
     * 规范化入口编排：补 suggestedDeletes 空壳、规范化 id、清空入参坐标并为新增节点自动排版、
     * 校验删除目标、告警 add 撞已有 id、Condition 分支整理、删映射、场景字段、剔除未知 data 键、
     * HTTP API 绑定、按 type 补全 data、剥离 data 禁止键。
     * unitLocal 为 true 时边端点允许前向短名（本轮稍后才会提交的节点）。
     */
    private FlowDesignPatch initAndNormalizePatch(
            FlowDesignPatch patch,
            GraphJson baseGraph,
            Long testProjectId,
            List<String> warnings,
            Map<String, String> clientIdMap,
            List<String> idErrors,
            boolean unitLocal) {
        if (patch == null) {
            patch = new FlowDesignPatch();
        }
        if (patch.getSuggestedDeletes() == null) {
            patch.setSuggestedDeletes(new FlowDesignPatch.SuggestedDeletes());
        }
        normalizeIds(patch, baseGraph, clientIdMap, idErrors, unitLocal);
        validateDeleteTargets(patch, baseGraph, idErrors);
        warnAddNodeCollisions(patch, baseGraph, warnings);
        if (idErrors != null && !idErrors.isEmpty()) {
            return patch;
        }
        // 预写的 branches.target 已清掉；此处按出边写回各分支 target
        reconcileConditionBranches(patch, baseGraph);
        pruneClientIdMapForDeletes(patch, clientIdMap);
        normalizeScenarioPatch(patch);
        forEachPatchNode(patch, baseGraph, (node, type, warningsBucket) -> {
            List<String> removed = FlowDesignNodeDataKeys.stripUnknown(type, node.getData());
            noteStrippedKeys(warningsBucket, node.getId(), removed);
        }, warnings);
        // update 若把非空数组改成空数组，视为误清空，在补全 extracts 等之前拦截
        validateUpdateArrayNotAccidentallyCleared(patch, baseGraph, idErrors);
        if (idErrors != null && !idErrors.isEmpty()) {
            return patch;
        }
        validateApiBindings(patch, baseGraph, testProjectId, warnings);
        forEachPatchNode(patch, baseGraph, (node, type, warningsBucket) -> {
            if (type.isEmpty()
                    || FlowNodeType.HTTP.matches(type)
                    || FlowNodeType.HTTP_EXTERNAL.matches(type)) {
                return;
            }
            FlowDesignNodeDataNormalizer.normalize(type, node.getData());
        }, warnings);
        return patch;
    }

    /**
     * 校验删除目标是否存在于基准图（含本轮已推进的工作图）。
     * 删不存在的节点、边或场景时写入 idErrors，阻断本单元进入 Capture。
     */
    private static void validateDeleteTargets(FlowDesignPatch patch, GraphJson baseGraph, List<String> idErrors) {
        if (patch == null || idErrors == null) {
            return;
        }
        Set<String> nodeIds = collectKnownNodeIds(baseGraph);
        Set<String> edgeIds = collectKnownEdgeIds(baseGraph);
        Set<String> scenarioIds = collectKnownScenarioIds(baseGraph);
        if (patch.getSuggestedDeletes() != null) {
            addMissingIdErrors(idErrors, patch.getSuggestedDeletes().getNodeIds(), nodeIds, "deleteNode");
            addMissingIdErrors(idErrors, patch.getSuggestedDeletes().getEdgeIds(), edgeIds, "deleteEdge");
        }
        FlowDesignScenarioPatch sp = patch.getScenarioPatch();
        if (sp != null) {
            addMissingIdErrors(idErrors, sp.getDeleteScenarioIds(), scenarioIds, "deleteScenario");
        }
    }

    /**
     * 若 ids 中某项不在 known 集合，向 idErrors 追加「label 引用未知 id」。
     */
    private static void addMissingIdErrors(List<String> idErrors, List<String> ids,
                                           Set<String> known, String label) {
        if (ids == null || known == null) {
            return;
        }
        for (String id : ids) {
            if (id == null || id.isBlank()) {
                continue;
            }
            String trimmed = id.trim();
            if (!known.contains(trimmed)) {
                idErrors.add(label + " 引用未知 id「" + trimmed + "」");
            }
        }
    }

    /**
     * addNodes 的 id 若已在基准图中存在，写入 warning（合并时会跳过重复加入）。
     * 提示模型改字段应使用 op=update，而不是再次 add。
     */
    private static void warnAddNodeCollisions(FlowDesignPatch patch, GraphJson baseGraph, List<String> warnings) {
        if (patch == null || patch.getAddNodes() == null || warnings == null) {
            return;
        }
        Set<String> baseIds = collectKnownNodeIds(baseGraph);
        for (GraphNode node : patch.getAddNodes()) {
            if (node == null || node.getId() == null || node.getId().isBlank()) {
                continue;
            }
            String id = node.getId().trim();
            if (baseIds.contains(id)) {
                warnings.add("addNode id「" + id + "」已存在，合并时不会重复加入；若要改字段请用 op=update");
            }
        }
    }

    /** 对单个 add/update 节点执行操作（节点与 type、warnings 桶） */
    @FunctionalInterface
    private interface PatchNodeAction {
        void accept(GraphNode node, String type, List<String> warnings);
    }

    /**
     * 遍历 patch 的 addNodes 与 updateNodes（跳过无 data 的项）。
     * update 缺 type 时从基准图解析有效类型。
     */
    private static void forEachPatchNode(FlowDesignPatch patch, GraphJson baseGraph,
                                         PatchNodeAction action, List<String> warnings) {
        if (patch == null || action == null) {
            return;
        }
        if (patch.getAddNodes() != null) {
            for (GraphNode node : patch.getAddNodes()) {
                if (node == null || node.getData() == null) {
                    continue;
                }
                action.accept(node, trimType(node.getType()), warnings);
            }
        }
        if (patch.getUpdateNodes() != null) {
            for (GraphNode update : patch.getUpdateNodes()) {
                if (update == null || update.getData() == null) {
                    continue;
                }
                action.accept(update, resolveEffectiveNodeType(baseGraph, update), warnings);
            }
        }
    }

    /** 把剔除的未知 data 键名写成一条 warning */
    private static void noteStrippedKeys(List<String> warnings, String nodeId, List<String> removed) {
        if (warnings == null || removed == null || removed.isEmpty()) {
            return;
        }
        warnings.add("节点 " + (nodeId != null ? nodeId : "?")
                + " 已忽略未知 data 字段：" + String.join(", ", removed));
    }

    /** 收集基准图全部边 id */
    private static Set<String> collectKnownEdgeIds(GraphJson baseGraph) {
        Set<String> ids = new HashSet<>();
        if (baseGraph == null || baseGraph.getEdges() == null) {
            return ids;
        }
        for (GraphEdge e : baseGraph.getEdges()) {
            if (e != null && e.getId() != null && !e.getId().isBlank()) {
                ids.add(e.getId().trim());
            }
        }
        return ids;
    }

    /** 收集基准图 scenario-entry 全部场景 id */
    private static Set<String> collectKnownScenarioIds(GraphJson baseGraph) {
        Set<String> ids = new HashSet<>();
        if (baseGraph == null) {
            return ids;
        }
        for (GraphRunScenario s : com.qualitest.flow.context.EntryScenarioSupport.allEntryScenarios(baseGraph)) {
            if (s != null && s.getId() != null && !s.getId().isBlank()) {
                ids.add(s.getId().trim());
            }
        }
        return ids;
    }

    /** update 缺 type 时回落基准图节点 type。 */
    private static String resolveEffectiveNodeType(GraphJson baseGraph, GraphNode update) {
        if (update.getType() != null && !update.getType().isBlank()) {
            return update.getType().trim();
        }
        if (update.getId() == null || baseGraph == null || baseGraph.getNodes() == null) {
            return "";
        }
        GraphNode existing = GraphLookupUtils.findNode(baseGraph.getNodes(), update.getId());
        return existing != null && existing.getType() != null ? existing.getType().trim() : "";
    }

    private static String trimType(String type) {
        return type != null ? type.trim() : "";
    }

    /**
     * 规范化节点/边 id：模型可用短名，落盘侧一律雪花。
     * 会话 clientIdMap 保证同会话短名稳定；同步改写边端点、update 引用与 condition branches.target。
     * 新增节点先清空入参坐标（稍后只给新增节点自动排版）；update 清空坐标字段，合并时保留画布原位置。
     * unitLocal=true 时边端点未知短名会先占位发号（前向引用），否则记入 idErrors。
     */
    private void normalizeIds(FlowDesignPatch patch, GraphJson baseGraph,
                              Map<String, String> clientIdMap, List<String> idErrors, boolean unitLocal) {
        if (clientIdMap == null) {
            clientIdMap = new HashMap<>();
        }
        if (idErrors == null) {
            idErrors = new ArrayList<>();
        }
        Set<String> knownIds = collectKnownNodeIds(baseGraph);
        Map<String, String> idRemap = new HashMap<>();

        if (patch.getAddNodes() != null) {
            for (GraphNode node : patch.getAddNodes()) {
                if (node == null) {
                    continue;
                }
                String oldId = node.getId() != null ? node.getId().trim() : "";
                String resolved = resolveAddNodeId(oldId, clientIdMap, idRemap);
                node.setId(resolved);
                knownIds.add(resolved);
                // 丢弃模型自带坐标；placePositionsForAddNodes 再统一写入
                node.setPosition(null);
            }
        }

        if (patch.getUpdateNodes() != null) {
            for (GraphNode update : patch.getUpdateNodes()) {
                if (update == null) {
                    continue;
                }
                String oldId = update.getId() != null ? update.getId().trim() : "";
                String resolved = resolveExistingRef(oldId, clientIdMap, knownIds, idRemap);
                if (resolved == null) {
                    idErrors.add("updateNodes 引用未知节点 id「" + oldId + "」：请使用本会话已登记短名、画布雪花 id，或先 addNodes");
                } else {
                    update.setId(resolved);
                }
                // 更新节点不改画布位置
                update.setPosition(null);
            }
        }

        if (patch.getAddEdges() != null) {
            for (GraphEdge edge : patch.getAddEdges()) {
                if (edge == null) {
                    continue;
                }
                if (edge.getId() == null || edge.getId().isBlank() || !isValidId(edge.getId())) {
                    String oldEdgeId = edge.getId() != null ? edge.getId().trim() : "";
                    String newEdgeId = String.valueOf(IdUtil.getSnowflakeNextId());
                    if (!oldEdgeId.isEmpty() && !isValidId(oldEdgeId)) {
                        clientIdMap.put("edge:" + oldEdgeId, newEdgeId);
                        idRemap.put(oldEdgeId, newEdgeId);
                    }
                    edge.setId(newEdgeId);
                } else if (clientIdMap.containsKey("edge:" + edge.getId().trim())) {
                    edge.setId(clientIdMap.get("edge:" + edge.getId().trim()));
                }
                edge.setSource(remapEndpoint(edge.getSource(), clientIdMap, knownIds, idRemap, idErrors, "addEdges.source", unitLocal));
                edge.setTarget(remapEndpoint(edge.getTarget(), clientIdMap, knownIds, idRemap, idErrors, "addEdges.target", unitLocal));
            }
        }

        if (patch.getUpdateEdges() != null) {
            for (GraphEdge edge : patch.getUpdateEdges()) {
                if (edge == null) {
                    continue;
                }
                String edgeId = edge.getId() != null ? edge.getId().trim() : "";
                if (!edgeId.isEmpty()) {
                    String mapped = clientIdMap.get("edge:" + edgeId);
                    if (mapped != null) {
                        edge.setId(mapped);
                    } else if (!isValidId(edgeId)) {
                        idErrors.add("updateEdges 引用未知边 id「" + edgeId + "」");
                    }
                }
                if (edge.getSource() != null && !edge.getSource().isBlank()) {
                    edge.setSource(remapEndpoint(edge.getSource(), clientIdMap, knownIds, idRemap, idErrors, "updateEdges.source", unitLocal));
                }
                if (edge.getTarget() != null && !edge.getTarget().isBlank()) {
                    edge.setTarget(remapEndpoint(edge.getTarget(), clientIdMap, knownIds, idRemap, idErrors, "updateEdges.target", unitLocal));
                }
            }
        }

        // 只给本批新增节点写坐标；已有节点与 update 节点位置不动
        placePositionsForAddNodes(patch, baseGraph);

        stripConditionBranchTargets(patch.getAddNodes());
        stripConditionBranchTargets(patch.getUpdateNodes());

        if (patch.getSuggestedDeletes() != null) {
            remapDeleteIds(patch.getSuggestedDeletes().getNodeIds(), clientIdMap, idRemap);
            remapDeleteIds(patch.getSuggestedDeletes().getEdgeIds(), clientIdMap, idRemap);
        }
    }

    /**
     * 给 patch 中的新增节点写入画布坐标。
     * 把新增节点与本批新边叠到基准图副本上，再只改这些新节点的 position：
     * 有上游则靠右落位并可折行，无上游则网格避让；已有节点坐标保持不变。
     */
    private static void placePositionsForAddNodes(FlowDesignPatch patch, GraphJson baseGraph) {
        if (patch == null || patch.getAddNodes() == null || patch.getAddNodes().isEmpty()) {
            return;
        }
        Set<String> newIds = new LinkedHashSet<>();
        List<GraphNode> toPlace = new ArrayList<>();
        for (GraphNode n : patch.getAddNodes()) {
            if (n == null || n.getId() == null || n.getId().isBlank()) {
                continue;
            }
            newIds.add(n.getId());
            toPlace.add(n);
        }
        if (newIds.isEmpty()) {
            return;
        }
        GraphJson temp = baseGraph != null ? baseGraph.copy() : GraphJson.builder().build();
        if (temp.getNodes() == null) {
            temp.setNodes(new ArrayList<>());
        }
        if (temp.getEdges() == null) {
            temp.setEdges(new ArrayList<>());
        }
        temp.getNodes().addAll(toPlace);
        if (patch.getAddEdges() != null) {
            for (GraphEdge e : patch.getAddEdges()) {
                if (e != null) {
                    temp.getEdges().add(e);
                }
            }
        }
        FlowGraphLayeredLayout.placeNewNodes(temp, newIds);
    }

    private static String resolveAddNodeId(String oldId, Map<String, String> clientIdMap,
                                           Map<String, String> idRemap) {
        if (oldId == null || oldId.isEmpty()) {
            return String.valueOf(IdUtil.getSnowflakeNextId());
        }
        String mapped = lookupMappedId(oldId, clientIdMap, idRemap);
        if (mapped != null) {
            idRemap.putIfAbsent(oldId, mapped);
            return mapped;
        }
        if (isValidId(oldId)) {
            return oldId;
        }
        String newId = String.valueOf(IdUtil.getSnowflakeNextId());
        clientIdMap.put(oldId, newId);
        idRemap.put(oldId, newId);
        return newId;
    }

    private static String resolveExistingRef(String oldId, Map<String, String> clientIdMap,
                                             Set<String> knownIds, Map<String, String> idRemap) {
        if (oldId == null || oldId.isEmpty()) {
            return null;
        }
        String mapped = lookupMappedId(oldId, clientIdMap, idRemap);
        if (mapped != null) {
            return mapped;
        }
        return isValidId(oldId) && knownIds.contains(oldId) ? oldId : null;
    }

    /**
     * 把边的 source/target 解析为已知雪花或会话映射。
     * allowForwardRef=true（单单元）：未知短名先发雪花并记入映射，便于「先连边后补节点」顺序。
     * allowForwardRef=false：未知 id 记入 idErrors。
     */
    private static String remapEndpoint(String raw, Map<String, String> clientIdMap, Set<String> knownIds,
                                        Map<String, String> idRemap, List<String> idErrors, String where,
                                        boolean allowForwardRef) {
        if (raw == null || raw.isBlank()) {
            idErrors.add(where + " 为空");
            return raw;
        }
        String oldId = raw.trim();
        String mapped = lookupMappedId(oldId, clientIdMap, idRemap);
        if (mapped != null) {
            return mapped;
        }
        if (knownIds.contains(oldId)) {
            return oldId;
        }
        if (allowForwardRef) {
            if (isValidId(oldId)) {
                return oldId;
            }
            String newId = String.valueOf(IdUtil.getSnowflakeNextId());
            clientIdMap.put(oldId, newId);
            idRemap.put(oldId, newId);
            return newId;
        }
        idErrors.add(where + " 引用未知节点 id「" + oldId + "」");
        return oldId;
    }

    /** idRemap（本轮）优先，再查会话 clientIdMap。 */
    private static String lookupMappedId(String id, Map<String, String> clientIdMap, Map<String, String> idRemap) {
        if (id == null || id.isEmpty()) {
            return null;
        }
        if (idRemap != null && idRemap.containsKey(id)) {
            return idRemap.get(id);
        }
        if (clientIdMap != null && clientIdMap.containsKey(id)) {
            return clientIdMap.get(id);
        }
        return null;
    }

    /**
     * 删除节点列表中每条 condition 的 branches[].target。
     * 条件出口只认连线，预写 target 无效，稍后按出边再写回。
     */
    private static void stripConditionBranchTargets(List<GraphNode> nodes) {
        if (nodes == null) {
            return;
        }
        for (GraphNode node : nodes) {
            if (node == null || node.getData() == null) {
                continue;
            }
            FlowDesignConditionNodeNormalizer.stripBranchTargets(node.getData());
        }
    }

    /**
     * updateNodes 显式提交空的 rules / extracts / assignments，且底图同字段非空时，
     * 视为误清空，写入 idErrors，本单元不得进入 Capture。
     * 未提交该键（省略）则不检查。
     */
    private static void validateUpdateArrayNotAccidentallyCleared(
            FlowDesignPatch patch, GraphJson baseGraph, List<String> idErrors) {
        if (patch == null || patch.getUpdateNodes() == null || idErrors == null) {
            return;
        }
        for (GraphNode update : patch.getUpdateNodes()) {
            if (update == null || update.getId() == null || update.getData() == null) {
                continue;
            }
            GraphNode existing = baseGraph != null
                    ? GraphLookupUtils.findNode(baseGraph.getNodes(), update.getId())
                    : null;
            if (existing == null || existing.getData() == null) {
                continue;
            }
            for (String key : List.of("rules", "extracts", "assignments")) {
                if (!update.getData().containsKey(key)) {
                    continue;
                }
                if (!isExplicitEmptyList(update.getData().get(key))) {
                    continue;
                }
                if (!isNonEmptyList(existing.getData().get(key))) {
                    continue;
                }
                idErrors.add("updateNode:" + update.getId().trim()
                        + " 的 data." + key + " 为空数组，但画布上该字段非空；"
                        + "update 须提交完整数组，禁止用空数组误清空。请重交完整 " + key + " 或省略该字段");
            }
        }
    }

    /** 值为空 List（含显式 []） */
    private static boolean isExplicitEmptyList(Object raw) {
        return raw instanceof List<?> list && list.isEmpty();
    }

    /** 值为非空 List */
    private static boolean isNonEmptyList(Object raw) {
        return raw instanceof List<?> list && !list.isEmpty();
    }

    private static void remapDeleteIds(List<String> ids, Map<String, String> clientIdMap,
                                       Map<String, String> idRemap) {
        if (ids == null) {
            return;
        }
        for (int i = 0; i < ids.size(); i++) {
            String id = ids.get(i);
            if (id == null || id.isBlank()) {
                continue;
            }
            String trimmed = id.trim();
            String mapped = lookupMappedId(trimmed, clientIdMap, idRemap);
            if (mapped != null) {
                ids.set(i, mapped);
            } else if (clientIdMap != null && clientIdMap.containsKey("edge:" + trimmed)) {
                ids.set(i, clientIdMap.get("edge:" + trimmed));
            }
        }
    }

    private static Set<String> collectKnownNodeIds(GraphJson baseGraph) {
        Set<String> ids = new HashSet<>();
        if (baseGraph == null || baseGraph.getNodes() == null) {
            return ids;
        }
        for (GraphNode n : baseGraph.getNodes()) {
            if (n != null && n.getId() != null && !n.getId().isBlank()) {
                ids.add(n.getId().trim());
            }
        }
        return ids;
    }

    private static void pruneClientIdMapForDeletes(FlowDesignPatch patch, Map<String, String> clientIdMap) {
        if (patch == null || patch.getSuggestedDeletes() == null || clientIdMap == null) {
            return;
        }
        List<String> nodeIds = patch.getSuggestedDeletes().getNodeIds();
        if (nodeIds != null && !nodeIds.isEmpty()) {
            FlowDesignClientIdMapSupport.pruneBySnowflakeIds(clientIdMap, nodeIds);
        }
        List<String> edgeIds = patch.getSuggestedDeletes().getEdgeIds();
        if (edgeIds != null && !edgeIds.isEmpty()) {
            Set<String> edgeDrop = new HashSet<>();
            for (String edgeId : edgeIds) {
                if (edgeId != null && !edgeId.isBlank()) {
                    edgeDrop.add(edgeId.trim());
                }
            }
            clientIdMap.entrySet().removeIf(e ->
                    e.getKey() != null && e.getKey().startsWith("edge:") && edgeDrop.contains(e.getValue()));
        }
    }

    /**
     * 按出边回填条件节点各分支的 {@code target}。
     * 每条分支用出边 label 匹配到边则写入目标节点 id；匹配不到则清除 target（表示本流在此结束）。
     * 模型预写的 target 不保留，一律以当前出边为准。
     */
    @SuppressWarnings("unchecked")
    private static void reconcileConditionBranches(FlowDesignPatch patch, GraphJson baseGraph) {
        if (patch == null) {
            return;
        }
        Map<String, List<GraphEdge>> outEdgesBySource = new HashMap<>();
        collectOutEdges(baseGraph != null ? baseGraph.getEdges() : null, outEdgesBySource);
        collectOutEdges(patch.getAddEdges(), outEdgesBySource);

        List<GraphNode> nodes = new ArrayList<>();
        if (patch.getAddNodes() != null) {
            nodes.addAll(patch.getAddNodes());
        }
        if (patch.getUpdateNodes() != null) {
            nodes.addAll(patch.getUpdateNodes());
        }

        for (GraphNode node : nodes) {
            if (node == null || node.getData() == null) {
                continue;
            }
            String type = node.getType() != null ? node.getType().trim() : "";
            if (!type.isEmpty() && !"condition".equalsIgnoreCase(type)) {
                // update 可能省略 type，有 branches 字段仍按条件节点处理
                if (!(node.getData().get("branches") instanceof List<?>)) {
                    continue;
                }
            }
            Object branchesObj = node.getData().get("branches");
            if (!(branchesObj instanceof List<?> rawBranches) || rawBranches.isEmpty()) {
                continue;
            }
            List<Map<String, Object>> branches = new ArrayList<>();
            for (Object item : rawBranches) {
                if (item instanceof Map<?, ?> m) {
                    branches.add((Map<String, Object>) m);
                }
            }
            if (branches.isEmpty()) {
                continue;
            }

            List<GraphEdge> outs = outEdgesBySource.getOrDefault(node.getId(), List.of());
            Set<String> usedEdgeIds = new HashSet<>();

            for (Map<String, Object> branch : branches) {
                String branchId = stringVal(branch.get("id"));
                String kind = branchKind(branch);
                GraphEdge matched = matchOutEdge(outs, branchId, kind, usedEdgeIds);
                if (matched != null) {
                    branch.put("target", matched.getTarget());
                    if (matched.getId() != null) {
                        usedEdgeIds.add(matched.getId());
                    }
                } else {
                    branch.remove("target");
                }
            }

            node.getData().put("branches", branches);
        }
    }

    /** 按 source 汇总出边，忽略缺少端点的边。 */
    private static void collectOutEdges(List<GraphEdge> edges, Map<String, List<GraphEdge>> outEdgesBySource) {
        if (edges == null) {
            return;
        }
        for (GraphEdge e : edges) {
            if (e == null || e.getSource() == null || e.getTarget() == null) {
                continue;
            }
            outEdgesBySource.computeIfAbsent(e.getSource().trim(), k -> new ArrayList<>()).add(e);
        }
    }

    /**
     * 为一条条件分支匹配出边。
     * <p>
     * 优先级：label 等于 {@code out-<分支id>} → label 等于分支 id → label 等于分支种类
     * （{@code if}/{@code elif}/{@code else}）。已被其它分支占用的边跳过。
     * 分支已有种类但上述均未命中时返回 null（该分支视为结束或未接线）。
     * 分支没有种类时，才允许用无 label 的边做兜底。
     *
     * @param outs         同源出边
     * @param branchId     分支 id
     * @param kind         分支种类，可为空
     * @param usedEdgeIds  本轮已分配给其它分支的边 id
     * @return 匹配到的边，未匹配为 null
     */
    private static GraphEdge matchOutEdge(List<GraphEdge> outs, String branchId, String kind, Set<String> usedEdgeIds) {
        if (outs == null || outs.isEmpty()) {
            return null;
        }
        String handle = branchId != null ? "out-" + branchId : null;
        boolean kindSet = kind != null && !kind.isEmpty();
        GraphEdge byBranchId = null;
        GraphEdge byKind = null;
        GraphEdge firstFree = null;
        for (GraphEdge e : outs) {
            if (e.getId() != null && usedEdgeIds.contains(e.getId())) {
                continue;
            }
            String label = e.getLabel() != null ? e.getLabel().trim() : "";
            if (handle != null && handle.equalsIgnoreCase(label)) {
                return e;
            }
            if (byBranchId == null && branchId != null && !branchId.isEmpty() && branchId.equalsIgnoreCase(label)) {
                byBranchId = e;
            }
            if (byKind == null && kindSet && kind.equalsIgnoreCase(label)) {
                byKind = e;
            }
            if (firstFree == null && label.isEmpty()) {
                firstFree = e;
            }
        }
        if (byBranchId != null) {
            return byBranchId;
        }
        if (byKind != null) {
            return byKind;
        }
        if (kindSet) {
            return null;
        }
        return firstFree;
    }

    /** 读取分支的 {@code kind} 并转小写；没有则返回空串。不读 name/type。 */
    private static String branchKind(Map<String, Object> branch) {
        String kind = stringVal(branch.get("kind"));
        return kind == null ? "" : kind.trim().toLowerCase(Locale.ROOT);
    }

    private static String stringVal(Object raw) {
        if (raw == null) {
            return null;
        }
        String s = String.valueOf(raw).trim();
        return s.isEmpty() ? null : s;
    }

    /**
     * 规范化 scenarioPatch：为新增场景补雪花 id、空 inSeed 与占位名称。
     */
    private void normalizeScenarioPatch(FlowDesignPatch patch) {
        FlowDesignScenarioPatch scenarioPatch = patch.getScenarioPatch();
        if (scenarioPatch == null || !FlowDesignScenarioPatch.hasChanges(scenarioPatch)) {
            return;
        }
        if (scenarioPatch.getAddScenarios() != null) {
            int index = 1;
            for (GraphRunScenario scenario : scenarioPatch.getAddScenarios()) {
                if (scenario == null) {
                    continue;
                }
                if (scenario.getId() == null || scenario.getId().isBlank() || !isValidId(scenario.getId())) {
                    scenario.setId(String.valueOf(IdUtil.getSnowflakeNextId()));
                }
                if (scenario.getInSeed() == null) {
                    scenario.setInSeed(new HashMap<>());
                }
                if (scenario.getName() == null || scenario.getName().isBlank()) {
                    scenario.setName("新场景 " + index);
                }
                if (scenario.getEnvId() == null) {
                    scenario.setEnvId("");
                }
                if (scenario.getRemark() == null) {
                    scenario.setRemark("");
                }
                index++;
            }
        }
    }

    /** 画布节点/边 id 须为可解析的数字雪花 id */
    private static boolean isValidId(String id) {
        return FlowDesignIds.parseLongId(id) != null;
    }

    /** 校验 patch 中 HTTP 节点（新增或更新）绑定的 API 是否属于当前项目，并按项目鉴权补托管头 */
    private void validateApiBindings(FlowDesignPatch patch, GraphJson baseGraph, Long testProjectId, List<String> warnings) {
        String projectAuthJson = loadProjectAuthConfig(testProjectId);
        if (patch.getAddNodes() != null) {
            for (GraphNode node : patch.getAddNodes()) {
                validateHttpNodeApiBinding(node, testProjectId, projectAuthJson, warnings);
            }
        }
        if (patch.getUpdateNodes() != null) {
            for (GraphNode update : patch.getUpdateNodes()) {
                GraphNode effective = resolveUpdateNodeForApiValidation(baseGraph, update);
                validateHttpNodeApiBinding(effective, testProjectId, projectAuthJson, warnings);
                syncApiBindingFieldsToUpdate(update, effective);
            }
        }
    }

    /**
     * 读取当前测试项目的鉴权配置 JSON。
     * 无项目 id、无 mapper 或项目不存在时返回 null。
     */
    private String loadProjectAuthConfig(Long testProjectId) {
        if (testProjectId == null || testProjectMapper == null) {
            return null;
        }
        TestProject project = testProjectMapper.selectTestProjectById(testProjectId);
        return project != null ? project.getAuthConfig() : null;
    }

    /**
     * updateNodes 的 patch 通常只含 data 增量；校验 API 绑定前与基准图节点合并 type 等上下文。
     */
    private static GraphNode resolveUpdateNodeForApiValidation(GraphJson baseGraph, GraphNode update) {
        if (update == null || update.getId() == null) {
            return update;
        }
        GraphNode existing = baseGraph != null && baseGraph.getNodes() != null
                ? GraphLookupUtils.findNode(baseGraph.getNodes(), update.getId())
                : null;
        if (existing == null) {
            return update;
        }
        String type = update.getType() != null && !update.getType().isBlank()
                ? update.getType()
                : existing.getType();
        Map<String, Object> mergedData = new HashMap<>();
        if (existing.getData() != null) {
            mergedData.putAll(existing.getData());
        }
        if (update.getData() != null) {
            mergedData.putAll(update.getData());
        }
        return GraphNode.builder()
                .id(update.getId())
                .type(type)
                .data(mergedData)
                .build();
    }

    /** 将 API 校验结果（置空/补全/鉴权头）写回 updateNodes 的增量 data */
    private static void syncApiBindingFieldsToUpdate(GraphNode update, GraphNode effective) {
        if (update == null || effective == null || effective.getData() == null) {
            return;
        }
        Map<String, Object> updateData = update.getData() != null
                ? new HashMap<>(update.getData())
                : new HashMap<>();
        Map<String, Object> effectiveData = effective.getData();
        if (updateData.containsKey("testProjectApiId") || effectiveData.containsKey("testProjectApiId")) {
            updateData.put("testProjectApiId", effectiveData.get("testProjectApiId"));
        }
        if (effectiveData.get("apiPath") != null) {
            updateData.put("apiPath", effectiveData.get("apiPath"));
        }
        // 规范化只作用于「底图 + 增量」合并副本：把派生结果写回增量，否则厚字段会原样落进合并
        for (String key : List.of("requestValue", "extracts", "retryUntil")) {
            if (updateData.containsKey(key) && effectiveData.containsKey(key)) {
                updateData.put(key, effectiveData.get(key));
            }
        }
        if (effectiveData.containsKey("successCheck")) {
            updateData.put("successCheck", effectiveData.get("successCheck"));
        }
        for (String key : List.of("requestBody", "requestConfig", "headers", "cookies",
                "statusCheck", "apiAuthMode", "authProfileId")) {
            if (!effectiveData.containsKey(key)) {
                updateData.remove(key);
            }
        }
        update.setData(updateData);
    }

    /** 校验 http / http-external 节点绑定与 data 规范化。 */
    private void validateHttpNodeApiBinding(
            GraphNode node, Long testProjectId, String projectAuthJson, List<String> warnings) {
        if (node == null) {
            return;
        }
        Map<String, Object> data = node.getData();
        if (data == null) {
            return;
        }
        String type = node.getType() != null && !node.getType().isBlank()
                ? node.getType().trim()
                : FlowNodeType.HTTP.getCode();
        String nodeLabel = GraphNodeShellSupport.displayName(node);

        Object callModeObj = data.get("callMode");
        if (callModeObj != null && !String.valueOf(callModeObj).trim().isBlank()) {
            warnings.add("节点「" + nodeLabel + "」已废弃 callMode，外联请使用 type=http-external");
        }
        if (hasLegacyExternalFields(data)) {
            warnings.add("节点「" + nodeLabel + "」含已废弃外联字段，请改用 http-external 节点");
        }

        if (FlowNodeType.HTTP_EXTERNAL.matches(type)) {
            Object url = data.get("url");
            if (url == null || String.valueOf(url).isBlank()) {
                warnings.add("外联 HTTP 节点「" + nodeLabel + "」缺少 url");
            }
            if (data.get("testProjectApiId") != null) {
                data.remove("testProjectApiId");
                warnings.add("外联 HTTP 节点「" + nodeLabel + "」不可填写 testProjectApiId，已删除");
            }
            FlowDesignHttpNodeNormalizer.normalizeHttpExternal(data);
            return;
        }
        if (!FlowNodeType.HTTP.matches(type)) {
            return;
        }

        TestProjectApi boundApi = null;
        Object rawId = data.get("testProjectApiId");
        if (rawId != null && !String.valueOf(rawId).isBlank()) {
            Long apiId = FlowDesignIds.parseLong(rawId);
            if (apiId == null) {
                data.put("testProjectApiId", null);
                warnings.add("HTTP 节点「" + nodeLabel + "」testProjectApiId 无效，已置空");
            } else {
                TestProjectApi api = testProjectApiMapper != null
                        ? testProjectApiMapper.selectTestProjectApiById(apiId)
                        : null;
                if (api == null || api.getTestProjectId() == null || !api.getTestProjectId().equals(testProjectId)) {
                    data.put("testProjectApiId", null);
                    warnings.add("HTTP 节点「" + nodeLabel + "」API 不属于当前项目，已置空");
                } else {
                    data.put("testProjectApiId", String.valueOf(apiId));
                    boundApi = api;
                }
            }
        }

        FlowDesignHttpNodeNormalizer.normalizeHttpProject(data, boundApi);
    }

    private static boolean hasLegacyExternalFields(Map<String, Object> data) {
        if (data == null) {
            return false;
        }
        for (String key : List.of("externalUrl", "preScript", "postScript")) {
            Object val = data.get(key);
            if (val == null) {
                continue;
            }
            if (val instanceof String s && s.isBlank()) {
                continue;
            }
            return true;
        }
        return false;
    }

    /**
     * 单次规范化结果：patch + 拒收用 errors（单元=地板；整包=结构/断言/鉴权）。
     * {@code graph.ok} 为 true 时可接受进 Staging / Capture。
     */
    public record NormalizeResult(FlowDesignPatch patch, GraphValidationResult graph) {
        public boolean ok() {
            return graph != null && graph.isOk();
        }

        public List<String> errors() {
            return graph != null && graph.getErrors() != null ? graph.getErrors() : List.of();
        }
    }

    /**
     * 将规范化 patch 合并到基准图。
     * 增量写图在行锁内重读最新图后调用，只应用本次操作。
     *
     * @param baseGraph 基准图
     * @param patch     已规范化 patch
     * @param warnings  合并告警输出，可空
     * @return 合并后的图
     */
    public GraphJson mergeOnto(GraphJson baseGraph, FlowDesignPatch patch, List<String> warnings) {
        List<String> w = warnings != null ? warnings : new ArrayList<>();
        return patchMerger.mergeAll(baseGraph, patch, w);
    }
}
