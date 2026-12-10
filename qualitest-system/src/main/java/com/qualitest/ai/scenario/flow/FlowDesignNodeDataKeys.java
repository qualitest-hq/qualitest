package com.qualitest.ai.scenario.flow;

import com.qualitest.plugin.manifest.PluginActionDataKeys;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * AI 提交节点时 data 字段白名单。
 * <p>
 * 规范化阶段删除不在名单内的键：臆造键记警告；2.0 已废弃键记硬错误（不软兼容）。
 * 未知节点类型返回空名单，不做剔除。
 */
public final class FlowDesignNodeDataKeys {

    /**
     * 2.0 已废弃、出现即拒的键（导入/AI/保存均不双读）。
     */
    public static final Set<String> LEGACY_FORBIDDEN = Set.of(
            "callMode",
            "statusCheck",
            "requestBody",
            "requestConfig",
            "apiAuthMode",
            "authProfileId",
            "externalUrl",
            "preScript",
            "postScript",
            "headers",
            "cookies",
            "apiName",
            "apiPath",
            "httpMethod",
            "designHints",
            "testValueConfig",
            "configVersion",
            "examplesById",
            "declaredHeaders",
            "removedParams",
            "archivedExamples");

    /** 展示名写在节点顶层；data 白名单仅含各 type 业务键 */
    private static final Set<String> COMMON = Set.of();

    /**
     * HTTP 节点 data 允许键。
     * extractsOnFailure：步骤失败时是否仍执行抽取（skip 默认不写，write 失败也写内存）。
     * successCheck.status / successCheck.bizCode：HTTP 状态与业务码两层成功判定。
     * alwaysRun：业务失败后继续阶段是否仍执行本节点；snapshotBefore：执行前是否打被测数据快照。
     * retryUntil：重试直到通过。
     * requestValue：本跳完整测值（headers/cookies/auth/query/path/body），跑流只读此字段。
     */
    private static final Set<String> HTTP = Set.of(
            "testProjectApiId", "requestValue", "extracts", "extractsOnFailure",
            "successCheck", "timeoutMs", "preRequestScript", "postRequestScript",
            "alwaysRun", "snapshotBefore", "retryUntil");

    /** 外联 HTTP（http-external）节点 data 允许键。 */
    private static final Set<String> HTTP_EXTERNAL = Set.of(
            "url", "method", "requestValue", "extracts", "extractsOnFailure",
            "successCheck", "timeoutMs", "preRequestScript", "postRequestScript",
            "alwaysRun", "snapshotBefore", "retryUntil");

    /** 断言节点：rules（比较规则）+ alwaysRun（失败后继续阶段是否仍执行） */
    private static final Set<String> ASSERT = Set.of("rules", "alwaysRun");

    /** 条件分支：branches（分支列表）+ alwaysRun（失败后继续阶段是否仍执行） */
    private static final Set<String> CONDITION = Set.of("branches", "alwaysRun");

    /**
     * 赋值节点：assignments、alwaysRun、snapshotBefore。
     */
    private static final Set<String> ASSIGN = Set.of("assignments", "alwaysRun", "snapshotBefore");

    /** 延时：ms（毫秒）+ alwaysRun（失败后继续阶段是否仍执行） */
    private static final Set<String> DELAY = Set.of("ms", "alwaysRun");

    /**
     * 脚本：language、source、alwaysRun、snapshotBefore。
     * 不含 timeoutMs：AI 提交路径刻意不收该键（会被剔除）；人手画布仍可本地配置并由运行时读取。
     */
    private static final Set<String> SCRIPT = Set.of("language", "source", "alwaysRun", "snapshotBefore");

    /**
     * 子流节点 data 允许键。
     * inputs：父流程向子流程注入的 in/flow 种子；
     * alwaysRun：业务失败后继续阶段是否仍执行本子流节点；
     * 子图定稿出参由子图内 subflow-return（或入口 fallbackOut）挂父 nodes.&lt;id&gt;.out。
     */
    private static final Set<String> SUBFLOW = Set.of(
            "subflowId", "subflowName", "inputs", "alwaysRun", "templateId");

    /**
     * 人工输入节点 data 允许键。
     * fields：待填字段列表（写入 flow 的变量定义）；
     * hintText：暂停等人填表时展示的提示文案（给人看，不是大模型提示词）；
     * alwaysRun：失败后继续阶段是否仍执行。
     */
    private static final Set<String> INPUT = Set.of("fields", "hintText", "alwaysRun");

    /**
     * 插件步骤（pluginAction）data 允许键。
     * pluginId / paletteNodeId 标识调色板步骤；capability 仅作展示；
     * config 为该步骤的参数；alwaysRun 控制失败后继续阶段是否仍执行。
     */
    private static final Set<String> PLUGIN_ACTION = Set.of(
            PluginActionDataKeys.PLUGIN_ID, PluginActionDataKeys.PALETTE_NODE_ID,
            PluginActionDataKeys.CAPABILITY, PluginActionDataKeys.CONFIG, "alwaysRun");

    /** http-return：out 来源路径、可选 HTTP 状态码、alwaysRun */
    private static final Set<String> HTTP_RETURN = Set.of("from", "status", "alwaysRun");

    /** subflow-return：子流定稿 out 来源路径 + alwaysRun */
    private static final Set<String> SUBFLOW_RETURN = Set.of("from", "alwaysRun");

    /** 平台入口壳：单次 Run 步数上限（协议入口同样认此键，不另发明名） */
    private static final String ENTRY_MAX_STEPS = "maxSteps";

    /** scenario-entry：入口说明、步数上限、入参键提示与可批量执行的场景列表 */
    private static final Set<String> SCENARIO_ENTRY = Set.of(
            "doc", ENTRY_MAX_STEPS, "inSeedKeys", "scenarios");

    /** http-entry：开放路由 method/path、环境、步数上限与收束兜底出参 */
    private static final Set<String> HTTP_ENTRY = Set.of(
            "method", "path", "envId", "fallbackOut", "doc", "inputShape", ENTRY_MAX_STEPS);

    /** subflow-entry：扁平入参声明、兜底出参、说明与步数上限（不使用 HTTP 三节 inputShape） */
    private static final Set<String> SUBFLOW_ENTRY = Set.of(
            "fallbackOut", "doc", "inputDecl", ENTRY_MAX_STEPS);

    private FlowDesignNodeDataKeys() {
    }

    /** 是否为 2.0 已废弃、须硬拒的键名。 */
    public static boolean isLegacyForbidden(String key) {
        return key != null && LEGACY_FORBIDDEN.contains(key);
    }

    /**
     * 返回指定节点类型允许的 data 键集合。
     * 无法识别的 type 返回空集合。
     */
    public static Set<String> allowedFor(String type) {
        String t = type != null ? type.trim().toLowerCase(Locale.ROOT) : "";
        Set<String> keys = new LinkedHashSet<>(COMMON);
        switch (t) {
            case "http" -> keys.addAll(HTTP);
            case "http-external" -> keys.addAll(HTTP_EXTERNAL);
            case "assert" -> keys.addAll(ASSERT);
            case "condition" -> keys.addAll(CONDITION);
            case "assign" -> keys.addAll(ASSIGN);
            case "delay" -> keys.addAll(DELAY);
            case "script" -> keys.addAll(SCRIPT);
            case "subflow" -> keys.addAll(SUBFLOW);
            case "input" -> keys.addAll(INPUT);
            case "pluginaction" -> keys.addAll(PLUGIN_ACTION);
            case "http-return" -> keys.addAll(HTTP_RETURN);
            case "subflow-return" -> keys.addAll(SUBFLOW_RETURN);
            case "scenario-entry" -> keys.addAll(SCENARIO_ENTRY);
            case "http-entry" -> keys.addAll(HTTP_ENTRY);
            case "subflow-entry" -> keys.addAll(SUBFLOW_ENTRY);
            default -> {
                return Collections.emptySet();
            }
        }
        return Set.copyOf(keys);
    }

    /**
     * 原地删除 data 中不在白名单的键；空白键名一并删除。
     *
     * @return 被删除的键名列表（保持遍历顺序）；未删除时返回空列表
     */
    public static List<String> stripUnknown(String type, Map<String, Object> data) {
        if (data == null || data.isEmpty()) {
            return List.of();
        }
        Set<String> allowed = allowedFor(type);
        if (allowed.isEmpty()) {
            return List.of();
        }
        List<String> removed = new ArrayList<>();
        Iterator<Map.Entry<String, Object>> it = data.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<String, Object> e = it.next();
            String key = e.getKey();
            if (key == null || key.isBlank()) {
                it.remove();
                continue;
            }
            if (!allowed.contains(key)) {
                removed.add(key);
                it.remove();
            }
        }
        return removed;
    }
}
