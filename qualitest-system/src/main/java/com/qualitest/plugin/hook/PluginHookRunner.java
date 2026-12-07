package com.qualitest.plugin.hook;

import com.alibaba.fastjson2.JSONObject;
import com.qualitest.plugin.enable.PluginEnableService;
import com.qualitest.plugin.invoke.PluginInvokeRequest;
import com.qualitest.plugin.invoke.PluginInvokeResult;
import com.qualitest.plugin.invoke.PluginInvoker;
import com.qualitest.plugin.manifest.PluginHookName;
import com.qualitest.plugin.manifest.PluginManifest;
import com.qualitest.project.domain.TestProjectEnv;
import lombok.Builder;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * 按环境可用插件说明书中的 hooks 调度能力。
 * 收集挂点匹配的 invoke 列表，按 order 升序依次交给唯一运行入口执行。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PluginHookRunner {

    private final PluginEnableService enableService;
    private final PluginInvoker pluginInvoker;

    /**
     * 是否存在可用且声明了指定挂点的插件。
     */
    public boolean hasEnabledHook(Long envId, PluginHookName hook) {
        return !collectJobs(envId, hook).isEmpty();
    }

    /**
     * 跑指定挂点：按 hooks.order 升序依次 Invoke，任一失败即抛出。
     * 能力参数由 argsFactory 根据绑定 config 生成（为空则传空参数表）；
     * runOutcome 仅 onRunFinalize 写进 CLI 临时配置；onEach 在每次成功后立即回调，
     * 供调用方在后续插件失败前就落下已成功的审计。
     *
     * @param argsFactory 参数工厂，可为 null
     * @param runOutcome  跑流结局：success / failed / aborted；非跑后挂点传 null
     * @param onEach      单次调用成功后的回调，可为 null
     * @return 各次调用结果（均成功），顺序与调度顺序一致
     */
    public List<HookAttempt> run(
            TestProjectEnv env,
            Long runId,
            PluginHookName hook,
            ArgsFactory argsFactory,
            String runOutcome,
            Consumer<HookAttempt> onEach
    ) {
        if (env == null || env.getTestProjectEnvId() == null || hook == null) {
            return List.of();
        }
        List<HookAttempt> attempts = new ArrayList<>();
        for (HookJob job : collectJobs(env.getTestProjectEnvId(), hook)) {
            HookAttempt attempt = new HookAttempt(job.getPluginId(), job.getCapability(),
                    invokeJob(env, runId, hook, job, argsFactory, runOutcome), null);
            attempts.add(attempt);
            if (onEach != null) {
                onEach.accept(attempt);
            }
        }
        return attempts;
    }

    /**
     * 跑指定挂点，单个插件失败不影响其余插件：每个任务各得一条结果或错误。
     * 用于流检查、自动填表这类「尽力而为」的挂点。
     */
    public List<HookAttempt> runTolerant(TestProjectEnv env, Long runId, PluginHookName hook, ArgsFactory argsFactory) {
        if (env == null || env.getTestProjectEnvId() == null || hook == null) {
            return List.of();
        }
        List<HookAttempt> attempts = new ArrayList<>();
        for (HookJob job : collectJobs(env.getTestProjectEnvId(), hook)) {
            try {
                attempts.add(new HookAttempt(job.getPluginId(), job.getCapability(),
                        invokeJob(env, runId, hook, job, argsFactory, null), null));
            } catch (RuntimeException e) {
                log.warn("plugin hook={} pluginId={} capability={} 失败: {}",
                        hook.code(), job.getPluginId(), job.getCapability(), e.getMessage());
                attempts.add(new HookAttempt(job.getPluginId(), job.getCapability(), null, e));
            }
        }
        return attempts;
    }

    /** 为单个任务生成参数并经唯一运行入口调用。 */
    private PluginInvokeResult invokeJob(TestProjectEnv env, Long runId, PluginHookName hook, HookJob job,
                                         ArgsFactory argsFactory, String runOutcome) {
        Map<String, Object> args = argsFactory == null
                ? Map.of()
                : argsFactory.build(job.getPluginId(), job.getCapability(), job.getConfig());
        log.info("plugin hook={} pluginId={} capability={} runId={} runOutcome={}",
                hook.code(), job.getPluginId(), job.getCapability(), runId, runOutcome);
        return pluginInvoker.invoke(PluginInvokeRequest.builder()
                .projectId(env.getTestProjectId())
                .envId(env.getTestProjectEnvId())
                .runId(runId)
                .pluginId(job.getPluginId())
                .capability(job.getCapability())
                .args(args == null ? Map.of() : args)
                .source(hook.code())
                .hookName(hook)
                .runOutcome(runOutcome)
                .build());
    }

    /**
     * 收集环境可用插件在指定挂点上的全部待执行任务，按 order 升序（同 order 保持说明书顺序）。
     */
    private List<HookJob> collectJobs(Long envId, PluginHookName hook) {
        List<HookJob> jobs = new ArrayList<>();
        for (PluginEnableService.ActivePlugin active : enableService.listActive(envId)) {
            JSONObject config = active.config();
            for (PluginManifest.Hook h : active.manifest().hooksOf(hook)) {
                for (String action : h.getInvoke()) {
                    jobs.add(HookJob.builder()
                            .pluginId(active.pluginId())
                            .order(h.getOrder())
                            .capability(action)
                            .config(config)
                            .build());
                }
            }
        }
        jobs.sort(Comparator.comparingInt(HookJob::getOrder));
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

    /**
     * 单个挂点任务的结果；run 下 error 恒为 null，runTolerant 下失败项带 error。
     *
     * @param result 成功时的调用结果；失败为 null
     * @param error  失败原因；成功为 null
     */
    public record HookAttempt(String pluginId, String capability, PluginInvokeResult result, RuntimeException error) {
        public boolean ok() {
            return error == null;
        }
    }
}
