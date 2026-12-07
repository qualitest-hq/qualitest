package com.qualitest.plugin.manifest;

import com.qualitest.plugin.PluginException;
import com.qualitest.plugin.enable.PluginEnableService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * pluginAction 节点保存时的调色板步骤校验：只认 pluginId + paletteNodeId。
 * <p>
 * 插件未登记、缺 paletteNodeId、步骤不存在记错误；步骤有 argsSchema 时按 schema 校验 config，
 * 无 schema 为无参数步骤，不校验 config。环境启用配置用的说明书顶层 configSchema 不在本类处理范围。
 */
@Component
@RequiredArgsConstructor
public class PluginActionArgsSchemaSupport {

    private final PluginEnableService pluginEnableService;
    private final PluginConfigSchemaValidator configSchemaValidator;

    /**
     * 按已登记说明书解析节点对应的调色板步骤；未登记或步骤不存在返回空。
     */
    public Optional<PluginPaletteNode> resolvePaletteNode(Map<String, Object> data) {
        String pluginId = PluginActionDataKeys.str(data, PluginActionDataKeys.PLUGIN_ID);
        String paletteNodeId = PluginActionDataKeys.str(data, PluginActionDataKeys.PALETTE_NODE_ID);
        if (pluginId.isEmpty() || paletteNodeId.isEmpty()) {
            return Optional.empty();
        }
        return pluginEnableService.findManifest(pluginId)
                .map(m -> PluginPaletteSupport.findByPaletteNodeId(m, paletteNodeId));
    }

    /**
     * 图结构校验入口：把步骤匹配与 config 校验的失败信息写入 errors。
     *
     * @param pathPrefix  报错路径前缀（如节点路径）
     * @param displayName 节点展示名
     * @param data        节点 data 映射
     * @param errors      错误文案收集列表
     */
    public void appendGraphConfigErrors(String pathPrefix, String displayName,
                                        Map<String, Object> data, List<String> errors) {
        if (data == null || errors == null) {
            return;
        }
        String pluginId = PluginActionDataKeys.str(data, PluginActionDataKeys.PLUGIN_ID);
        String paletteNodeId = PluginActionDataKeys.str(data, PluginActionDataKeys.PALETTE_NODE_ID);
        String head = pathPrefix + " 插件步骤「" + displayName + "」";
        if (pluginId.isEmpty()) {
            return;
        }
        if (paletteNodeId.isEmpty()) {
            errors.add(head + "缺少 paletteNodeId");
            return;
        }
        Optional<PluginManifest> manifest = pluginEnableService.findManifest(pluginId);
        if (manifest.isEmpty()) {
            errors.add(head + "插件 " + pluginId + " 未登记");
            return;
        }
        PluginPaletteNode node = PluginPaletteSupport.findByPaletteNodeId(manifest.get(), paletteNodeId);
        if (node == null) {
            errors.add(head + "调色板步骤 " + paletteNodeId + " 在插件 " + pluginId + " 中不存在");
            return;
        }
        if (!node.hasArgsSchema()) {
            return;
        }
        Object config = data.get(PluginActionDataKeys.CONFIG);
        try {
            configSchemaValidator.validate(node.getArgsSchema(), config == null ? Map.of() : config);
        } catch (PluginException e) {
            errors.add(head + "config 不符合调色板步骤 " + paletteNodeId + " 的 argsSchema: " + e.getMessage());
        }
    }
}
