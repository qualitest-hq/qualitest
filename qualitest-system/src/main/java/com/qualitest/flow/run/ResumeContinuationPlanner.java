package com.qualitest.flow.run;

import com.qualitest.flow.exception.FlowErrorCode;
import com.qualitest.flow.exception.FlowExecutionException;
import lombok.Getter;
import org.springframework.stereotype.Component;

/**
 * 将用户 resume 决策翻译为续跑计划。
 * <p>
 * 2.0 只有 await_input 暂停：continueWithInput 从暂停的 Input 节点以 COMPLETE_NODE 继续
 * （flow 已由执行器按填表结果写好）；其它决策一律拒绝。
 */
@Component
public class ResumeContinuationPlanner {

    /**
     * 根据 decision 与当前暂停状态生成续跑计划。
     *
     * @throws FlowExecutionException 暂停原因不是 await_input、或决策不是 continueWithInput
     */
    public PlannedResume plan(ResumeDecision decision, RunExecutionState state) {
        if (!RunExecutionState.PAUSE_REASON_AWAIT_INPUT.equals(state.getPauseReason())) {
            throw new FlowExecutionException(FlowErrorCode.TF_RUN_RESUME_INVALID,
                    "仅 await_input 暂停可续跑");
        }
        if (!decision.isContinueWithInput()) {
            throw new FlowExecutionException(FlowErrorCode.TF_RUN_RESUME_INVALID,
                    "await_input 续跑仅支持 continueWithInput");
        }
        if (state.getPauseNodeId() == null || state.getPauseNodeId().isBlank()) {
            throw new FlowExecutionException(FlowErrorCode.TF_RUN_RESUME_INVALID, "缺少 pauseNodeId");
        }
        return PlannedResume.of(RunContinuation.builder()
                .startNodeId(state.getPauseNodeId())
                .incomingEdgeId(state.getIncomingEdgeId())
                .resumeMode(RunContinuation.ResumeMode.COMPLETE_NODE)
                .completionAssigns(decision.getCompletionAssigns())
                .build());
    }

    /** 续跑计划：图遍历起点 */
    @Getter
    public static class PlannedResume {
        private final RunContinuation continuation;

        private PlannedResume(RunContinuation continuation) {
            this.continuation = continuation;
        }

        public static PlannedResume of(RunContinuation continuation) {
            return new PlannedResume(continuation);
        }
    }
}
