package com.qualitest.plugin.invoke;

import com.qualitest.plugin.manifest.PluginHookName;
import lombok.Builder;
import lombok.Getter;

import java.util.Map;

/**
 * 插件一次 Invoke 的入参。
 * 标明在哪个环境、调哪个插件的哪项能力，以及能力参数与调用来源。
 */
@Getter
@Builder
public class PluginInvokeRequest {

    /** 项目 ID；为空时由调用方用环境所属项目补齐 */
    private final Long projectId;
    /** 测试环境 ID（必填） */
    private final Long envId;
    /** 测流运行 ID；写入 CLI 临时配置，便于按本次运行区分产物 */
    private final Long runId;
    /** 插件标识（必填） */
    private final String pluginId;
    /** 能力名，须属于该插件说明书中的 capabilities（必填） */
    private final String capability;
    /** 能力参数，例如 saveId、storeKey、force、by */
    private final Map<String, Object> args;
    /**
     * 调用来源，仅写入审计日志。
     * 常见取值：挂点名、pluginAction、pluginHost 等。
     */
    private final String source;
    /** 由挂点调度时的挂点；非挂点调用为 null */
    private final PluginHookName hookName;
    /**
     * 跑流结局字符串，仅当 hookName 为 onRunFinalize 时写入 CLI 临时配置。
     * 取值：success（图通过）、failed（图失败或异常）、aborted（用户中止）。
     */
    private final String runOutcome;
}
