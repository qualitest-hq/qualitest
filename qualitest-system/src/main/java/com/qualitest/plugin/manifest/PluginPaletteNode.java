package com.qualitest.plugin.manifest;

import lombok.Builder;
import lombok.Getter;

import java.util.Collections;
import java.util.Map;

/**
 * 插件说明书里一颗可落图画布步骤（ui.palette.nodes 数组的一项）。
 * <p>
 * 落图后写入节点 data：paletteNodeId←id，capability←capability，config 按 argsSchema 约束。
 * 引擎节点类型固定为 pluginAction，不为本插件新增 FlowNodeType。
 */
@Getter
@Builder
public class PluginPaletteNode {

    /** 调色板步骤 id，写入图节点 data.paletteNodeId */
    private final String id;
    /** 画布与工具上的展示名 */
    private final String label;
    /** 本插件可 Invoke 的能力短名，须属于说明书 capabilities 列表 */
    private final String capability;
    /**
     * 本步骤 data.config 的 JSON Schema，只认说明书里的 `argsSchema` 字段。
     */
    private final Map<String, Object> argsSchema;

    /** 返回 argsSchema；未声明时为空 Map（不可变视图） */
    public Map<String, Object> getArgsSchema() {
        return argsSchema == null ? Collections.emptyMap() : argsSchema;
    }

    /**
     * 是否声明了可用 argsSchema：有 type，或有非空 properties（与前端 isUsableArgsSchema 同一规则）。
     * 否则为无参数步骤：保存不校验 config，运行时不传参数。
     */
    public boolean hasArgsSchema() {
        if (argsSchema == null || argsSchema.isEmpty()) {
            return false;
        }
        Object type = argsSchema.get("type");
        if (type != null && !String.valueOf(type).isBlank()) {
            return true;
        }
        return argsSchema.get("properties") instanceof Map<?, ?> props && !props.isEmpty();
    }
}
