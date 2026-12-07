package com.qualitest.plugin.manifest;

/**
 * 插件步骤（pluginAction）节点 data 的键名。
 * 匹配调色板步骤只认 pluginId + paletteNodeId；capability 仅作展示，运行时取步骤声明的能力。
 */
public final class PluginActionDataKeys {

    /** 插件 id */
    public static final String PLUGIN_ID = "pluginId";
    /** 调色板步骤 id（说明书 ui.palette.nodes[].id） */
    public static final String PALETTE_NODE_ID = "paletteNodeId";
    /** 能力名，仅展示 */
    public static final String CAPABILITY = "capability";
    /** 步骤参数，按调色板步骤 argsSchema 校验；无 schema 时为无参步骤 */
    public static final String CONFIG = "config";

    private PluginActionDataKeys() {
    }

    /** 取 data 中某键的 trim 字符串；缺失为空串 */
    public static String str(java.util.Map<String, Object> data, String key) {
        Object raw = data == null ? null : data.get(key);
        return raw == null ? "" : String.valueOf(raw).trim();
    }
}
