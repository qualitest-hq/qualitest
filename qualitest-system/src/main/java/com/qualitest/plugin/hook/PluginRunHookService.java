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
     * 调度跑前挂点：从环境绑定配置取出造数场景、是否自动复位、拨钟绝对时间，写入本次调用参数。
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

    /**
     * 按挂点名调度各插件调用。每次成功后立刻把审计步骤交给 sink；
     * 记录相邻两次成功之间的耗时，供时间线展示。
     */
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

    /**
     * 组装跑前调用参数：造数写入 scenarioId；拨钟 clock.set 把 prepareAt 写成 at；
     * autoReset 为 false 时写入 noReset。seed.apply 缺 scenarioId、clock.set 缺 prepareAt 时拒绝调度。
     */
    private static Map<String, Object> prepareArgs(String pluginId, String capability, JSONObject config) {
        Map<String, Object> args = new LinkedHashMap<>();
        putScenarioId(args, pluginId, capability, config);
        putClockSetAt(args, pluginId, capability, config);
        if (Boolean.FALSE.equals(config.getBoolean("autoReset"))) {
            args.put("noReset", true);
        }
        return args;
    }

    /**
     * 造数参数：配置里有 scenarioId 则去掉两侧空白后写入。
     * 当前能力是 seed.apply 且缺少 scenarioId 时抛出配置错误，拒绝继续跑流。
     */
    private static void putScenarioId(Map<String, Object> args, String pluginId, String capability, JSONObject config) {
        String scenarioId = config.getString("scenarioId");
        if (scenarioId != null && !scenarioId.isBlank()) {
            args.put("scenarioId", scenarioId.trim());
        } else if ("seed.apply".equals(capability)) {
            throw new PluginException(PluginErrorCode.CONFIG_SCHEMA_INVALID,
                    "已启用 " + pluginId + " 但未配置 scenarioId");
        }
    }

    /**
     * 拨钟参数：仅当能力为 clock.set 时生效。
     * 把环境配置里的 prepareAt 去掉两侧空白后写入 at，供设钟命令使用；缺少该字段则拒绝调度。
     */
    private static void putClockSetAt(Map<String, Object> args, String pluginId, String capability, JSONObject config) {
        if (!"clock.set".equals(capability)) {
            return;
        }
        String prepareAt = config.getString("prepareAt");
        if (prepareAt == null || prepareAt.isBlank()) {
            throw new PluginException(PluginErrorCode.CONFIG_SCHEMA_INVALID,
                    "已启用 " + pluginId + " 但未配置 prepareAt");
        }
        args.put("at", prepareAt.trim());
    }
}
