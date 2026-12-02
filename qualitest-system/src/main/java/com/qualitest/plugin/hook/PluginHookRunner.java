package com.qualitest.plugin.hook;

import com.alibaba.fastjson2.JSONObject;
import com.qualitest.plugin.PluginErrorCode;
import com.qualitest.plugin.PluginException;
import com.qualitest.plugin.PluginHostVersion;
import com.qualitest.plugin.config.PluginConfigJson;
import com.qualitest.plugin.enable.PluginEnableService;
import com.qualitest.plugin.invoke.PluginInvokeRequest;
import com.qualitest.plugin.invoke.PluginInvokeResult;
import com.qualitest.plugin.invoke.PluginInvoker;
import com.qualitest.plugin.manifest.PluginManifest;
import com.qualitest.project.domain.TestPluginEnvBinding;
import com.qualitest.project.domain.TestProjectEnv;
import lombok.Builder;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 按已启用插件说明书中的 hooks 调度能力。
 * 收集挂点名匹配的 invoke 列表（跳过说明书损坏或 hostVersion 不兼容的绑定），
 * 按 order 升序依次交给唯一运行入口执行。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PluginHookRunner {

    private final PluginEnableService enableService;
    private final PluginInvoker pluginInvoker;

    /**
     * 是否存在已启用且声明了指定挂点的插件。
     */
    public boolean hasEnabledHook(Long envId, String hookName) {
        return !collectJobs(envId, hookName).isEmpty();
    }

    /**
     * 跑指定挂点；按 order 升序依次 invoke。
     * 每个 job 的 args 由调用方通过 argsFactory 按绑定 config 生成。
     *
     * @return 各次调用结果（capability 顺序）
     */
    public List<HookInvokeOutcome> run(
            TestProjectEnv env,
            Long runId,
            String hookName,
            ArgsFactory argsFactory
    ) {
        if (env == null || env.getTestProjectEnvId() == null || hookName == null) {
            return List.of();
        }
        List<HookJob> jobs = collectJobs(env.getTestProjectEnvId(), hookName);
        jobs.sort(Comparator.comparingInt(HookJob::getOrder));
        List<HookInvokeOutcome> outcomes = new ArrayList<>();
        for (HookJob job : jobs) {
            Map<String, Object> args = argsFactory == null
                    ? Map.of()
                    : argsFactory.build(job.getPluginId(), job.getCapability(), job.getConfig());
            log.info("plugin hook={} pluginId={} capability={} runId={}",
                    hookName, job.getPluginId(), job.getCapability(), runId);
            PluginInvokeResult result = pluginInvoker.invoke(PluginInvokeRequest.builder()
                    .projectId(env.getTestProjectId())
                    .envId(env.getTestProjectEnvId())
                    .runId(runId)
                    .pluginId(job.getPluginId())
                    .capability(job.getCapability())
                    .args(args == null ? Map.of() : args)
                    .source(hookName)
                    .build());
            outcomes.add(HookInvokeOutcome.builder()
                    .pluginId(job.getPluginId())
                    .capability(job.getCapability())
                    .result(result)
                    .build());
        }
        return outcomes;
    }

    /**
     * onRunPrepare：从绑定 config 取 scenarioId / autoReset 等通用键写入 args。
     *
     * @return 各次 Invoke 结果，供跑流写入审计步
     */
    public List<HookInvokeOutcome> runPrepare(TestProjectEnv env, Long runId) {
        return run(env, runId, "onRunPrepare", (pluginId, capability, config) -> {
            Map<String, Object> args = new LinkedHashMap<>();
            String scenarioId = config.getString("scenarioId");
            if (scenarioId != null && !scenarioId.isBlank()) {
                args.put("scenarioId", scenarioId.trim());
            } else if ("seed.apply".equals(capability)) {
                throw new PluginException(PluginErrorCode.CONFIG_SCHEMA_INVALID,
                        "已启用 " + pluginId + " 但未配置 scenarioId");
            }
            Boolean autoReset = config.getBoolean("autoReset");
            if (Boolean.FALSE.equals(autoReset)) {
                args.put("noReset", true);
            }
            return args;
        });
    }

    /**
     * 扫描环境已启用绑定，收集挂点名等于 hookName 的全部待执行任务。
     * 绑定 config 用宽松解析；说明书无法解析、或 hostVersion 不接纳当前宿主的绑定直接跳过，
     * 不写入任务列表，也不修改绑定的启用标记。
     */
    private List<HookJob> collectJobs(Long envId, String hookName) {
        List<TestPluginEnvBinding> bindings = enableService.listEnabledBindings(envId);
        List<HookJob> jobs = new ArrayList<>();
        if (bindings == null) {
            return jobs;
        }
        for (TestPluginEnvBinding binding : bindings) {
            if (binding.getDelStatus() != null && binding.getDelStatus() != 0) {
                continue;
            }
            if (binding.getEnabled() == null || binding.getEnabled() != 1) {
                continue;
            }
            PluginManifest manifest;
            try {
                manifest = enableService.requireManifest(binding.getPluginId());
            } catch (Exception e) {
                log.warn("hook collect skip bad manifest pluginId={}", binding.getPluginId());
                continue;
            }
            // hostVersion 不兼容：本挂点不调度该插件
            if (!PluginHostVersion.isCompatible(manifest)) {
                log.warn("hook collect skip hostVersion mismatch pluginId={}", binding.getPluginId());
                continue;
            }
            JSONObject config = PluginConfigJson.parseLenient(binding.getConfigJson());
            for (PluginManifest.Hook hook : manifest.getHooks()) {
                if (!hookName.equals(hook.getName())) {
                    continue;
                }
                for (String action : hook.getInvoke()) {
                    jobs.add(HookJob.builder()
                            .pluginId(binding.getPluginId())
                            .order(hook.getOrder())
                            .capability(action)
                            .config(config)
                            .build());
                }
            }
        }
        return jobs;
    }

    /** 由调用方根据插件绑定 config 生成本次 Invoke 入参。 */
    @FunctionalInterface
    public interface ArgsFactory {
        Map<String, Object> build(String pluginId, String capability, JSONObject config);
    }

    /** 单次挂点待执行项。 */
    @Getter
    @Builder
    public static class HookJob {
        /** 插件 id */
        private final String pluginId;
        /** 同挂点内排序，越小越先 */
        private final int order;
        /** 要调用的本包能力名 */
        private final String capability;
        /** 该绑定的环境 config（已解析） */
        private final JSONObject config;
    }

    /** 单次挂点 Invoke 结果摘要。 */
    @Getter
    @Builder
    public static class HookInvokeOutcome {
        private final String pluginId;
        private final String capability;
        private final PluginInvokeResult result;
    }
}
