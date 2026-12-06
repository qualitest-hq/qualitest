package com.qualitest.plugin.hook;

import com.qualitest.flow.node.StepResult;
import com.qualitest.flow.run.StepResultWriter;
import com.qualitest.plugin.invoke.PluginInvokeResult;

import java.util.ArrayList;
import java.util.List;

/**
 * 把插件挂点的一批 Invoke 结果，转成跑流时间线里可落库的审计步骤。
 * 跑前挂点、跑后挂点共用本转换，避免两处各自拼步骤字段。
 */
public final class PluginHookAuditSteps {

    private PluginHookAuditSteps() {
    }

    /**
     * 将挂点调用结果列表写成步骤结果列表。
     * 无结果或写入器为空时返回空列表。
     * 整批耗时按结果条数均摊到每条步骤的 durationMs。
     * 摘要优先用解析后的 JSON 文本，否则用标准输出。
     *
     * @param outcomes        挂点调度产出的各次调用结果
     * @param hookName        写入步骤的挂点名，例如 onRunPrepare、onRunFinalize
     * @param stepResultWriter 步骤落库字段组装器
     * @param startedAtMs     本批挂点开始的毫秒时间戳，用于计算耗时
     * @return 与 outcomes 一一对应的步骤结果；无输入时为空列表
     */
    public static List<StepResult> toSteps(
            List<PluginHookRunner.HookInvokeOutcome> outcomes,
            String hookName,
            StepResultWriter stepResultWriter,
            long startedAtMs
    ) {
        List<StepResult> steps = new ArrayList<>();
        if (outcomes == null || outcomes.isEmpty() || stepResultWriter == null) {
            return steps;
        }
        long durationMs = Math.max(0, System.currentTimeMillis() - startedAtMs);
        long per = Math.max(0, durationMs / outcomes.size());
        for (PluginHookRunner.HookInvokeOutcome o : outcomes) {
            PluginInvokeResult r = o.getResult();
            String summary = r == null ? null : (r.getParsedJson() != null ? r.getParsedJson() : r.getStdout());
            steps.add(stepResultWriter.toPluginInvokeStepResult(
                    o.getPluginId(),
                    o.getCapability(),
                    hookName,
                    r != null && r.isOk(),
                    summary,
                    per));
        }
        return steps;
    }
}
