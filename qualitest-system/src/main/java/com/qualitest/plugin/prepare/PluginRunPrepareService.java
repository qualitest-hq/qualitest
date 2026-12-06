package com.qualitest.plugin.prepare;

import com.qualitest.flow.node.StepResult;
import com.qualitest.flow.run.StepResultWriter;
import com.qualitest.plugin.hook.PluginHookAuditSteps;
import com.qualitest.plugin.hook.PluginHookRunner;
import com.qualitest.project.domain.TestProjectEnv;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 跑流开始挂点调度。
 * 首次 execute 在图遍历之前调用：收集环境里已启用且声明了 onRunPrepare 的插件，
 * 按 hooks.order 依次 Invoke（例如场景造数），并把每次调用写成可落库的审计步骤。
 * 续跑 paused 的 Run 不会再次调用本服务。
 */
@Service
@RequiredArgsConstructor
public class PluginRunPrepareService {

    private final PluginHookRunner hookRunner;
    private final StepResultWriter stepResultWriter;

    /**
     * 调度 onRunPrepare，并转成步骤结果列表。
     * 没有任何匹配插件时返回空列表。
     *
     * @param env   当前跑流环境
     * @param runId 当前 Run 主键
     * @return 每个被调度能力对应一条步骤结果，由执行器写入时间线
     */
    public List<StepResult> runPrepare(TestProjectEnv env, Long runId) {
        long t0 = System.currentTimeMillis();
        return PluginHookAuditSteps.toSteps(
                hookRunner.runPrepare(env, runId),
                "onRunPrepare",
                stepResultWriter,
                t0);
    }
}
