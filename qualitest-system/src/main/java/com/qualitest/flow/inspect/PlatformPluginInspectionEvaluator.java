package com.qualitest.flow.inspect;

import cn.hutool.core.util.StrUtil;
import com.qualitest.flow.model.GraphJson;
import com.qualitest.flow.model.GraphNode;
import com.qualitest.flow.validate.FlowIssue;
import com.qualitest.plugin.enable.PluginEnableService;
import com.qualitest.plugin.manifest.PluginManifest;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 执行插件流检查中「平台侧」求值项，不启动插件进程。
 * 说明书与检查定义取自目录服务已解析的插件包，避免重复解析。
 */
@Component
@RequiredArgsConstructor
public class PlatformPluginInspectionEvaluator {

    private final FlowInspectionCatalogService catalogService;
    private final PluginEnableService enableService;

    /**
     * 收集平台侧流检查问题。
     * 画布与开跑阶段均可调用。图或项目 id 为空时直接返回空列表。
     */
    public List<FlowIssue> evaluate(GraphJson graph, Long testProjectId, FlowIssue.Stage stage) {
        if (graph == null || testProjectId == null) {
            return List.of();
        }
        FlowIssue.Stage effective = stage != null ? stage : FlowIssue.Stage.CANVAS;
        List<FlowIssue> issues = new ArrayList<>();
        Set<String> enabledAnywhere = enabledPluginIdsInProject(testProjectId);
        boolean needsSnapshot = graphNeedsSnapshotPlugin(graph);
        for (PluginInspectionBundle bundle : catalogService.listPluginBundles()) {
            PluginManifest manifest = bundle.getManifest();
            for (FlowInspectionDef def : bundle.getDefs()) {
                InspectionEvaluator evaluator = def.getEvaluator();
                if (evaluator == null || !evaluator.isPlatform()) {
                    continue;
                }
                switch (evaluator) {
                    case PROJECT_MOUNT_REQUIRED -> {
                        // 项目已启用该插件，或图上开了执行前快照时才检查挂载
                        boolean relevant = enabledAnywhere.contains(def.getPluginId()) || needsSnapshot;
                        if (relevant) {
                            FlowIssue issue = evalProjectMountRequired(
                                    def, manifest, testProjectId, effective);
                            if (issue != null) {
                                issues.add(issue);
                            }
                        }
                    }
                    case GRAPH_REQUIRES_PLUGIN_ENABLED -> {
                        FlowIssue issue = evalRequiresPluginEnabled(
                                def, needsSnapshot, enabledAnywhere, effective);
                        if (issue != null) {
                            issues.add(issue);
                        }
                    }
                    default -> {
                        // Invoke 类检查不在此处理
                    }
                }
            }
        }
        return issues;
    }

    /**
     * 按说明书挂载声明校验项目挂载 JSON。
     * 校验失败时产出一条 ERROR 问题；通过则返回 null。
     */
    private FlowIssue evalProjectMountRequired(
            FlowInspectionDef def,
            PluginManifest manifest,
            Long testProjectId,
            FlowIssue.Stage stage) {
        PluginEnableService.MountState state = enableService.readMount(testProjectId, manifest);
        if (state.status() == PluginEnableService.MountStatus.NOT_DECLARED
                || state.status() == PluginEnableService.MountStatus.OK) {
            return null;
        }
        return FlowIssue.error(
                def.getCode(),
                stage,
                null,
                "插件「" + StrUtil.blankToDefault(manifest.getDisplayName(), def.getPluginId())
                        + "」" + StrUtil.blankToDefault(state.message(), "挂载未完成"));
    }

    /**
     * 图上开了执行前快照，但项目没有任何环境启用该插件时产出 ERROR。
     */
    private FlowIssue evalRequiresPluginEnabled(
            FlowInspectionDef def,
            boolean needsSnapshot,
            Set<String> enabledAnywhere,
            FlowIssue.Stage stage) {
        if (!needsSnapshot || enabledAnywhere.contains(def.getPluginId())) {
            return null;
        }
        return FlowIssue.error(
                def.getCode(),
                stage,
                null,
                "图中启用了执行前快照，但项目尚无环境启用插件「" + def.getPluginId() + "」");
    }

    /** 图中是否存在节点开启了执行前快照 */
    private static boolean graphNeedsSnapshotPlugin(GraphJson graph) {
        if (graph.getNodes() == null) {
            return false;
        }
        for (GraphNode node : graph.getNodes()) {
            if (node == null || node.getData() == null) {
                continue;
            }
            Object raw = node.getData().get("snapshotBefore");
            if (Boolean.TRUE.equals(raw) || "true".equalsIgnoreCase(String.valueOf(raw))) {
                return true;
            }
        }
        return false;
    }

    /** 收集本项目任一未删环境里可用的插件 id */
    private Set<String> enabledPluginIdsInProject(Long testProjectId) {
        Set<String> ids = new HashSet<>();
        for (PluginEnableService.ActivePlugin active : enableService.listActiveOnProject(testProjectId)) {
            ids.add(active.pluginId());
        }
        return ids;
    }
}
