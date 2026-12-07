package com.qualitest.plugin.manifest;

import java.util.Arrays;
import java.util.stream.Collectors;

/**
 * 平台识别的跑流挂点名全集。
 * 说明书 hooks[].name 只能取其中之一；写错名字在解析阶段直接失败，避免装包成功却永远不会被调度。
 */
public enum PluginHookName {

    /** 跑流开始前：造数、重置等 */
    ON_RUN_PREPARE("onRunPrepare"),
    /** 跑流结束后：按结局收尾 */
    ON_RUN_FINALIZE("onRunFinalize"),
    /** 开了 snapshotBefore 的节点执行前：打被测数据快照 */
    ON_CHECKPOINT("onCheckpoint"),
    /** 流检查：插件追加诊断项 */
    ON_FLOW_INSPECT("onFlowInspect"),
    /** input 节点暂停前：插件尝试自动填值 */
    ON_AWAIT_INPUT("onAwaitInput");

    private final String code;

    PluginHookName(String code) {
        this.code = code;
    }

    /** 说明书与审计里使用的挂点名 */
    public String code() {
        return code;
    }

    /**
     * 按说明书挂点名查找；未知或空返回 null。
     */
    public static PluginHookName fromCode(String code) {
        if (code == null) {
            return null;
        }
        for (PluginHookName h : values()) {
            if (h.code.equals(code.trim())) {
                return h;
            }
        }
        return null;
    }

    /** 报错文案用：全部挂点名以「 / 」拼接 */
    public static String allowedLabel() {
        return Arrays.stream(values()).map(PluginHookName::code).collect(Collectors.joining(" / "));
    }
}
