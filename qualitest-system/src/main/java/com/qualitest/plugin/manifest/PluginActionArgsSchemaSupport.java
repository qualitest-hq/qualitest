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
     * 节点解析结果：成功带步骤，失败带原因。
     *
     * @param pluginId      去空白后的插件 id
     * @param paletteNodeId 去空白后的调色板步骤 id
     * @param node          命中的调色板步骤；失败时为 null
     * @param error         失败原因；成功时为 null
     */
    public record Resolved(String pluginId, String paletteNodeId, PluginPaletteNode node, String error) {

        /** 是否解析成功。 */
        public boolean ok() {
            return error == null && node != null;
        }
    }

    /**
     * 按已登记说明书解析节点对应的调色板步骤，保存校验与运行执行共用。
     * 缺 id 时不查说明书。
     */
    public Resolved resolve(Map<String, Object> data) {
        String pluginId = PluginActionDataKeys.str(data, PluginActionDataKeys.PLUGIN_ID);
        String paletteNodeId = PluginActionDataKeys.str(data, PluginActionDataKeys.PALETTE_NODE_ID);
        if (pluginId.isEmpty()) {
            return new Resolved(pluginId, paletteNodeId, null, "缺少 pluginId");
        }
        if (paletteNodeId.isEmpty()) {
            return new Resolved(pluginId, paletteNodeId, null, "缺少 paletteNodeId");
        }
        Optional<PluginManifest> manifest = pluginEnableService.findManifest(pluginId);
        if (manifest.isEmpty()) {
            return new Resolved(pluginId, paletteNodeId, null, "插件 " + pluginId + " 未登记");
        }
        PluginPaletteNode node = PluginPaletteSupport.findByPaletteNodeId(manifest.get(), paletteNodeId);
        if (node == null) {
            return new Resolved(pluginId, paletteNodeId, null,
                    "调色板步骤 " + paletteNodeId + " 在插件 " + pluginId + " 中不存在");
        }
        return new Resolved(pluginId, paletteNodeId, node, null);
    }

    /**
     * 按已登记说明书解析节点对应的调色板步骤；未登记或步骤不存在返回空。
     */
    public Optional<PluginPaletteNode> resolvePaletteNode(Map<String, Object> data) {
        return Optional.ofNullable(resolve(data).node());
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
        String head = pathPrefix + " 插件步骤「" + displayName + "」";
        if (PluginActionDataKeys.str(data, PluginActionDataKeys.PLUGIN_ID).isEmpty()) {
            return;
        }
        Resolved resolved = resolve(data);
        if (!resolved.ok()) {
            errors.add(head + resolved.error());
            return;
        }
        PluginPaletteNode node = resolved.node();
        String paletteNodeId = resolved.paletteNodeId();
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
