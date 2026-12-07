package com.qualitest.plugin.hook;

import com.alibaba.fastjson2.JSONObject;
import com.qualitest.flow.node.StepResult;
import com.qualitest.flow.run.StepResultWriter;
import com.qualitest.plugin.PluginErrorCode;
import com.qualitest.plugin.PluginException;
import com.qualitest.plugin.manifest.PluginHookName;
import com.qualitest.project.domain.TestProjectEnv;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;

/**
 * 跑流前后挂点：onRunPrepare（首次执行、图遍历前）与 onRunFinalize（写终态前；图成功、失败、用户中止都会调，暂停不调）。
 * 按 hooks.order 依次 Invoke，每次成功立即把审计步交给 sink 落库；任一失败即抛出，已成功的审计步仍留在时间线上。
 */
@Service
@RequiredArgsConstructor
public class PluginRunHookService {

    private final PluginHookRunner hookRunner;
    private final StepResultWriter stepResultWriter;

    /**
     * 调度 onRunPrepare：从绑定 config 取 scenarioId / autoReset 写入参数。
     *
     * @param sink 审计步落库回调
     */
    public void runPrepare(TestProjectEnv env, Long runId, Consumer<StepResult> sink) {
        dispatch(env, runId, PluginHookName.ON_RUN_PREPARE, PluginRunHookService::prepareArgs, null, sink);
    }

    /**
     * 调度 onRunFinalize；runOutcome 由运行入口写入 CLI 临时配置。
     *
     * @param runOutcome success（图通过）/ failed（图失败或异常）/ aborted（用户中止）
     * @param sink       审计步落库回调
     */
    public void runFinalize(TestProjectEnv env, Long runId, String runOutcome, Consumer<StepResult> sink) {
        dispatch(env, runId, PluginHookName.ON_RUN_FINALIZE, null, runOutcome, sink);
    }

    private void dispatch(TestProjectEnv env, Long runId, PluginHookName hook,
                          PluginHookRunner.ArgsFactory argsFactory, String runOutcome, Consumer<StepResult> sink) {
        long[] lastAt = {System.currentTimeMillis()};
        hookRunner.run(env, runId, hook, argsFactory, runOutcome, a -> {
            long now = System.currentTimeMillis();
            long duration = Math.max(0, now - lastAt[0]);
            lastAt[0] = now;
            sink.accept(stepResultWriter.toPluginInvokeStepResult(
                    a.pluginId(), a.capability(), hook.code(), true,
                    a.result() == null ? null : a.result().getStdout(), duration));
        });
    }

    /** 造数类挂点：配了 scenarioId 则传入；seed.apply 缺 scenarioId 拒跑；autoReset=false 传 noReset */
    private static Map<String, Object> prepareArgs(String pluginId, String capability, JSONObject config) {
        Map<String, Object> args = new LinkedHashMap<>();
        String scenarioId = config.getString("scenarioId");
        if (scenarioId != null && !scenarioId.isBlank()) {
            args.put("scenarioId", scenarioId.trim());
        } else if ("seed.apply".equals(capability)) {
            throw new PluginException(PluginErrorCode.CONFIG_SCHEMA_INVALID,
                    "已启用 " + pluginId + " 但未配置 scenarioId");
        }
        if (Boolean.FALSE.equals(config.getBoolean("autoReset"))) {
            args.put("noReset", true);
        }
        return args;
    }
}
