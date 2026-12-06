package com.qualitest.plugin.finalize;

import com.qualitest.flow.node.StepResult;
import com.qualitest.flow.run.StepResultWriter;
import com.qualitest.plugin.hook.PluginHookAuditSteps;
import com.qualitest.plugin.hook.PluginHookRunner;
import com.qualitest.project.domain.TestProjectEnv;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 跑流结束挂点调度。
 * 在写入 Run 终态之前调用：收集环境里已启用且声明了 onRunFinalize 的插件，
 * 按 hooks.order 依次 Invoke，并把每次调用写成可落库的审计步骤。
 * 图成功、图失败、用户中止都会走到这里；暂停等人时不会调用。
 */
@Service
@RequiredArgsConstructor
public class PluginRunFinalizeService {

    private final PluginHookRunner hookRunner;
    private final StepResultWriter stepResultWriter;

    /**
     * 调度 onRunFinalize，并转成步骤结果列表。
     * 没有任何匹配插件时返回空列表。
     *
     * @param env        当前跑流环境；为空时挂点侧直接返回空
     * @param runId      当前 Run 主键，写入 CLI 临时配置与审计
     * @param runOutcome 本跑结局：success（图通过）、failed（图失败或异常）、aborted（用户中止）
     * @return 每个被调度能力对应一条步骤结果
     */
    public List<StepResult> runFinalize(TestProjectEnv env, Long runId, String runOutcome) {
        long t0 = System.currentTimeMillis();
        return PluginHookAuditSteps.toSteps(
                hookRunner.runFinalize(env, runId, runOutcome),
                "onRunFinalize",
                stepResultWriter,
                t0);
    }
}
