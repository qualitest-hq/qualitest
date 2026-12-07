package com.qualitest.ai.tools.plugin;

import com.qualitest.plugin.enable.PluginEnableService;
import com.qualitest.plugin.manifest.PluginAiTool;
import com.qualitest.plugin.manifest.PluginAiToolsSupport;
import com.qualitest.plugin.manifest.PluginManifest;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 造流 / MCP 场景下「项目可用插件所贡献的 AI 工具」目录。
 * <p>
 * 可用判定与挂点调度一致：项目任一未删环境里该插件可用即算。
 * 工具来自说明书 {@code ai.tools[]}；同名工具跨插件时保留先出现的。
 */
@Component
@RequiredArgsConstructor
public class PluginAiToolCatalog {

    private final PluginEnableService pluginEnableService;

    /**
     * 列出项目可用插件贡献的全部 AI 工具（去重保序）。
     */
    public List<ContributedTool> listContributedTools(Long testProjectId) {
        List<ContributedTool> out = new ArrayList<>();
        Set<String> seenNames = new HashSet<>();
        for (PluginManifest manifest : activeManifestsOnProject(testProjectId)) {
            for (PluginAiTool tool : PluginAiToolsSupport.listTools(manifest)) {
                if (seenNames.add(tool.getName())) {
                    out.add(new ContributedTool(manifest.getPluginId(), manifest.getDisplayName(), tool));
                }
            }
        }
        return List.copyOf(out);
    }

    /**
     * 按工具名点查可用贡献；不可用或未声明时 null（与 {@link #listContributedTools} 同序：先出现先得）。
     */
    public ContributedTool findContributedTool(Long testProjectId, String toolName) {
        if (toolName == null || toolName.isBlank()) {
            return null;
        }
        String name = toolName.trim();
        for (PluginManifest manifest : activeManifestsOnProject(testProjectId)) {
            PluginAiTool tool = PluginAiToolsSupport.findByName(manifest, name);
            if (tool != null) {
                return new ContributedTool(manifest.getPluginId(), manifest.getDisplayName(), tool);
            }
        }
        return null;
    }

    /** 项目上可用插件的说明书，按插件去重保序 */
    private List<PluginManifest> activeManifestsOnProject(Long testProjectId) {
        Map<String, PluginManifest> byId = new LinkedHashMap<>();
        for (PluginEnableService.ActivePlugin active : pluginEnableService.listActiveOnProject(testProjectId)) {
            byId.putIfAbsent(active.pluginId(), active.manifest());
        }
        return List.copyOf(byId.values());
    }

    /**
     * 一条插件贡献的 AI 工具：含所属 pluginId、展示名与工具声明。
     */
    public record ContributedTool(
            String pluginId,
            String displayName,
            PluginAiTool tool
    ) {
    }
}
