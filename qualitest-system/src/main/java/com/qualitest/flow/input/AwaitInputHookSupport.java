package com.qualitest.flow.input;

import com.alibaba.fastjson2.JSONObject;
import com.qualitest.flow.context.FlowRunContext;
import com.qualitest.flow.model.GraphNode;
import com.qualitest.plugin.hook.PluginHookRunner;
import com.qualitest.plugin.manifest.PluginHookName;
import com.qualitest.project.domain.TestProjectEnv;
import com.qualitest.project.service.ITestProjectEnvService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Input 节点可选自动填表：调度宿主挂点 {@code onAwaitInput}。
 * <p>
 * 本环境无可用插件声明该挂点时返回 empty，调用方再按 pausePermitted 决定暂停或失败。
 * 有则向插件传入 nodeId、fields、hintText（暂停提示文案）及插件自身 config；
 * 取第一个成功且回包含非空 {@code inputs} 的插件结果作为自动填表值，单个插件失败不影响其余插件。
 * 插件只负责给出字段值，不得改 Run 状态；校验写入 flow、置 passed / paused / failed 由 Input 节点处理器完成。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AwaitInputHookSupport {

    private final PluginHookRunner pluginHookRunner;
    private final ITestProjectEnvService testProjectEnvService;

    /**
     * 尝试让已启用插件自动填 Input 字段。
     *
     * @param ctx  当前 Run 上下文（须带 testProjectEnvId）
     * @param node Input 节点
     * @return 填好的字段 name→值；无法自动填时 empty
     */
    public Optional<Map<String, Object>> tryAutoFill(FlowRunContext ctx, GraphNode node) {
        if (ctx == null || ctx.getTestProjectEnvId() == null) {
            return Optional.empty();
        }
        if (!pluginHookRunner.hasEnabledHook(ctx.getTestProjectEnvId(), PluginHookName.ON_AWAIT_INPUT)) {
            return Optional.empty();
        }
        TestProjectEnv env = testProjectEnvService.selectTestProjectEnvById(ctx.getTestProjectEnvId());
        if (env == null) {
            return Optional.empty();
        }
        Map<String, Object> data = node != null && node.getData() != null ? node.getData() : Map.of();
        List<PluginHookRunner.HookAttempt> attempts = pluginHookRunner.runTolerant(
                env,
                ctx.getTestFlowRunId(),
                PluginHookName.ON_AWAIT_INPUT,
                (pluginId, capability, config) -> {
                    Map<String, Object> args = new LinkedHashMap<>();
                    args.put("nodeId", node != null ? node.getId() : null);
                    args.put("fields", data.get("fields"));
                    args.put(InputNodeHintTextSupport.KEY_HINT_TEXT, InputNodeHintTextSupport.read(data));
                    if (config != null && !config.isEmpty()) {
                        args.put("config", config);
                    }
                    return args;
                });
        for (PluginHookRunner.HookAttempt attempt : attempts) {
            Optional<Map<String, Object>> inputs = extractInputs(attempt);
            if (inputs.isPresent()) {
                return inputs;
            }
        }
        return Optional.empty();
    }

    /**
     * 从单次成功调用的标准输出 JSON 中取出 {@code inputs} 对象；失败、无 inputs 或为空则 empty。
     */
    private static Optional<Map<String, Object>> extractInputs(PluginHookRunner.HookAttempt attempt) {
        if (!attempt.ok() || attempt.result() == null) {
            return Optional.empty();
        }
        JSONObject json = attempt.result().jsonOrNull();
        JSONObject inputs = json == null ? null : json.getJSONObject("inputs");
        if (inputs == null || inputs.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(new LinkedHashMap<>(inputs));
    }
}
