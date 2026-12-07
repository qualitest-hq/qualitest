package com.qualitest.flow.inspect;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.qualitest.flow.validate.FlowIssue;
import com.qualitest.flow.validate.FlowIssueCodes;
import com.qualitest.plugin.hook.PluginHookRunner;
import com.qualitest.plugin.manifest.PluginHookName;
import com.qualitest.project.domain.TestProjectEnv;
import com.qualitest.project.service.ITestProjectEnvService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 开跑阶段调度环境可用插件的流检查挂点，并把回包转成统一问题列表。
 * 单个插件调用失败或回包无法解析时，产出一条带该插件前缀的 WARNING，其余插件照常收集。
 */
@Component
@RequiredArgsConstructor
public class PluginInvokeInspectionCollector {

    private final PluginHookRunner hookRunner;
    private final ITestProjectEnvService envService;

    /**
     * 对指定环境执行插件流检查。
     *
     * @param envId          跑流环境 id；为空则跳过
     * @param testProjectId  项目 id，写入挂点入参
     * @param testFlowId     当前流 id，写入挂点入参
     * @param graphJson      当前图 JSON
     * @param stage          问题阶段；为空时按开跑阶段
     */
    public List<FlowIssue> collect(
            Long envId,
            Long testProjectId,
            Long testFlowId,
            String graphJson,
            FlowIssue.Stage stage) {
        if (envId == null) {
            return List.of();
        }
        FlowIssue.Stage effective = stage != null ? stage : FlowIssue.Stage.RUN;
        TestProjectEnv env = envService.selectTestProjectEnvById(envId);
        if (env == null) {
            return List.of();
        }
        List<PluginHookRunner.HookAttempt> attempts = hookRunner.runTolerant(
                env,
                null,
                PluginHookName.ON_FLOW_INSPECT,
                (pluginId, capability, config) -> {
                    Map<String, Object> args = new LinkedHashMap<>();
                    args.put("graphJson", graphJson);
                    args.put("testProjectId", testProjectId);
                    args.put("testFlowId", testFlowId);
                    args.put("testProjectEnvId", envId);
                    return args;
                });
        List<FlowIssue> issues = new ArrayList<>();
        for (PluginHookRunner.HookAttempt attempt : attempts) {
            issues.addAll(parseAttempt(attempt, effective));
        }
        return issues;
    }

    /**
     * 解析单个插件挂点结果。
     * 失败或回包不是 JSON 对象时记一条带插件前缀的 WARNING；
     * 成功时读取 {@code issues[]}，每条至少要有短码，缺文案时用短码顶替。
     */
    private List<FlowIssue> parseAttempt(PluginHookRunner.HookAttempt attempt, FlowIssue.Stage stage) {
        List<FlowIssue> issues = new ArrayList<>();
        String pluginId = attempt.pluginId();
        if (!attempt.ok()) {
            String msg = attempt.error().getMessage();
            issues.add(invokeWarning(pluginId, stage,
                    "流检查失败：" + (msg == null || msg.isBlank() ? attempt.error().getClass().getSimpleName() : msg)));
            return issues;
        }
        String stdout = attempt.result().getStdout();
        if (stdout == null || stdout.isBlank()) {
            return issues;
        }
        JSONObject root = attempt.result().jsonOrNull();
        if (root == null) {
            issues.add(invokeWarning(pluginId, stage, "流检查回包无法解析"));
            return issues;
        }
        JSONArray arr = root.getJSONArray("issues");
        if (arr == null || arr.isEmpty()) {
            return issues;
        }
        for (int i = 0; i < arr.size(); i++) {
            JSONObject o = arr.getJSONObject(i);
            if (o == null) {
                continue;
            }
            String shortCode = o.getString("code");
            if (shortCode == null || shortCode.isBlank()) {
                continue;
            }
            String message = o.getString("message");
            if (message == null || message.isBlank()) {
                message = shortCode;
            }
            issues.add(FlowIssue.error(
                    PluginInspectionManifestSupport.qualifiedCode(pluginId, shortCode.trim()),
                    stage,
                    o.getString("nodeId"),
                    message));
        }
        return issues;
    }

    private static FlowIssue invokeWarning(String pluginId, FlowIssue.Stage stage, String detail) {
        return FlowIssue.warning(
                PluginInspectionManifestSupport.qualifiedCode(pluginId, FlowIssueCodes.INSPECT_INVOKE_FAILED),
                stage,
                null,
                "插件「" + pluginId + "」" + detail);
    }
}
