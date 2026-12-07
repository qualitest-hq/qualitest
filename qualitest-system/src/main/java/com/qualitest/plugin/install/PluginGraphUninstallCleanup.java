package com.qualitest.plugin.install;

import com.qualitest.flow.model.FlowNodeType;
import com.qualitest.flow.model.GraphEdge;
import com.qualitest.flow.model.GraphJson;
import com.qualitest.flow.model.GraphNode;
import com.qualitest.flow.snapshot.GraphNodeSnapshotSupport;
import com.qualitest.flow.validate.GraphNodeBooleanFieldRules;
import com.qualitest.plugin.manifest.PluginActionDataKeys;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 卸包时改写测试流图：去掉指定插件的 pluginAction 节点与相连边，
 * 以及在允许时清除内置节点上开启的 snapshotBefore。
 */
public final class PluginGraphUninstallCleanup {

    private PluginGraphUninstallCleanup() {
    }

    /**
     * 单张图的清理计数。
     *
     * @param removedPluginActions 删掉的插件步骤数
     * @param clearedSnapshots     关掉的 snapshotBefore 数
     */
    public record Removed(int removedPluginActions, int clearedSnapshots) {
        public boolean any() {
            return removedPluginActions > 0 || clearedSnapshots > 0;
        }
    }

    /**
     * 粗筛图文本是否可能需要清理，避免对无关流加行锁重读。
     */
    public static boolean mayNeedCleanup(String graphJson, String pluginId, boolean clearSnapshotBefore) {
        if (graphJson == null || graphJson.isBlank()) {
            return false;
        }
        return graphJson.contains(pluginId)
                || (clearSnapshotBefore && graphJson.contains(GraphNodeSnapshotSupport.KEY_SNAPSHOT_BEFORE));
    }

    /**
     * 就地去掉指向 pluginId 的插件步骤与相连边；可选把 http/script/assign 上开启的 snapshotBefore 写成 false。
     *
     * @param graph               待改写的图
     * @param pluginId            要摘掉的插件 id
     * @param clearSnapshotBefore 是否关掉内置节点上的 snapshotBefore
     */
    public static Removed strip(GraphJson graph, String pluginId, boolean clearSnapshotBefore) {
        if (graph == null || graph.getNodes() == null || pluginId == null || pluginId.isBlank()) {
            return new Removed(0, 0);
        }
        String want = pluginId.trim();
        List<GraphNode> nodes = graph.getNodes();

        Set<String> removeIds = new HashSet<>();
        for (GraphNode node : nodes) {
            if (node != null && node.getId() != null
                    && FlowNodeType.PLUGIN_ACTION.matches(node.getType())
                    && node.getData() != null
                    && want.equals(PluginActionDataKeys.str(node.getData(), PluginActionDataKeys.PLUGIN_ID))) {
                removeIds.add(node.getId());
            }
        }
        if (!removeIds.isEmpty()) {
            nodes.removeIf(node -> node != null && removeIds.contains(node.getId()));
            List<GraphEdge> edges = graph.getEdges();
            if (edges != null) {
                edges.removeIf(edge -> edge != null
                        && (removeIds.contains(edge.getSource()) || removeIds.contains(edge.getTarget())));
            }
        }

        int clearedSnapshots = 0;
        if (clearSnapshotBefore) {
            for (GraphNode node : nodes) {
                if (node == null || node.getData() == null || node.getType() == null
                        || !GraphNodeBooleanFieldRules.SNAPSHOT_BEFORE_ALLOWED_TYPES.contains(
                                node.getType().trim().toLowerCase(Locale.ROOT))) {
                    continue;
                }
                Object raw = node.getData().get(GraphNodeSnapshotSupport.KEY_SNAPSHOT_BEFORE);
                if (Boolean.TRUE.equals(raw) || "true".equalsIgnoreCase(String.valueOf(raw))) {
                    node.getData().put(GraphNodeSnapshotSupport.KEY_SNAPSHOT_BEFORE, false);
                    clearedSnapshots++;
                }
            }
        }
        return new Removed(removeIds.size(), clearedSnapshots);
    }
}
