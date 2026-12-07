package com.qualitest.flow.context;

import com.qualitest.flow.graph.GraphLookupUtils;
import com.qualitest.flow.model.GraphJson;
import com.qualitest.flow.model.GraphNode;
import com.qualitest.flow.snapshot.RunSnapshotPolicy;
import com.qualitest.plugin.enable.PluginEnableService;
import com.qualitest.plugin.manifest.PluginHookName;

import java.util.List;

/**
 * 开跑策略字段解析与合成：入口 {@code data.maxSteps}、快照插件环境 {@code onSnapshotFailure}。
 */
public final class EntryRunPolicySupport {

    private EntryRunPolicySupport() {
    }

    /**
     * 解析本次入口节点 id：优先上下文已写的 entryNodeId，否则用场景解析结果。
     */
    public static String resolveEntryNodeId(FlowRunContext ctx, ResolvedRunScenario scenario) {
        if (ctx != null && ctx.getEntryNodeId() != null && !ctx.getEntryNodeId().isBlank()) {
            return ctx.getEntryNodeId().trim();
        }
        if (scenario != null && scenario.getEntryNodeId() != null && !scenario.getEntryNodeId().isBlank()) {
            return scenario.getEntryNodeId().trim();
        }
        return null;
    }

    /**
     * 从入口与环境可用插件合成开跑策略。
     *
     * @param graph         运行图快照
     * @param entryNodeId   入口节点 id，可空（maxSteps 走默认）
     * @param activePlugins 环境可用插件，可空
     */
    public static RunSnapshotPolicy compose(
            GraphJson graph,
            String entryNodeId,
            List<PluginEnableService.ActivePlugin> activePlugins
    ) {
        return RunSnapshotPolicy.compose(
                maxStepsOfEntry(graph, entryNodeId),
                onSnapshotFailureOf(activePlugins));
    }

    /**
     * 读取入口节点 {@code data.maxSteps}；缺节点 / 缺字段 / 非法 → null（由策略侧补默认）。
     */
    public static Integer maxStepsOfEntry(GraphJson graph, String entryNodeId) {
        if (graph == null || entryNodeId == null || entryNodeId.isBlank()) {
            return null;
        }
        GraphNode node = GraphLookupUtils.findNode(graph.getNodes(), entryNodeId);
        if (node == null || node.getData() == null) {
            return null;
        }
        return coercePositiveInt(node.getData().get("maxSteps"));
    }

    /**
     * 从环境可用插件中、声明了 onCheckpoint 挂点的那个取 {@code onSnapshotFailure}；无此插件或未配 → null。
     */
    public static String onSnapshotFailureOf(List<PluginEnableService.ActivePlugin> activePlugins) {
        if (activePlugins == null || activePlugins.isEmpty()) {
            return null;
        }
        for (PluginEnableService.ActivePlugin active : activePlugins) {
            if (active == null || !active.manifest().hasHook(PluginHookName.ON_CHECKPOINT)) {
                continue;
            }
            Object raw = active.config().get("onSnapshotFailure");
            if (raw == null) {
                return null;
            }
            String s = String.valueOf(raw).trim();
            return s.isEmpty() ? null : s;
        }
        return null;
    }

    private static Integer coercePositiveInt(Object raw) {
        if (raw == null) {
            return null;
        }
        if (raw instanceof Number n) {
            return n.intValue();
        }
        String s = String.valueOf(raw).trim();
        if (s.isEmpty()) {
            return null;
        }
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException e) {
            return null;
        }
    }

}
