package com.qualitest.flow.run;

import com.qualitest.flow.exception.FlowErrorCode;
import com.qualitest.flow.exception.FlowExecutionException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * 测 ResumeContinuationPlanner：await_input 暂停的续跑决策翻译。
 * 边界：纯内存；不跑图。
 * 单跑：mvn test -DskipTests=false -pl qualitest-system -am -Dtest=ResumeContinuationPlannerTest
 */
class ResumeContinuationPlannerTest {

    private final ResumeContinuationPlanner planner = new ResumeContinuationPlanner();

    /**
     * 前提：await_input + continueWithInput。
     * 期望：COMPLETE_NODE；从暂停节点继续；带 completionAssigns。
     */
    @Test
    @DisplayName("continueWithInput 使用 COMPLETE_NODE")
    void plan_continueWithInput_usesCompleteNode() {
        RunExecutionState state = RunExecutionState.builder()
                .pauseNodeId("in1")
                .incomingEdgeId("e0")
                .pauseReason(RunExecutionState.PAUSE_REASON_AWAIT_INPUT)
                .build();
        List<?> assigns = List.of(Map.of("name", "code", "after", "1"));

        ResumeContinuationPlanner.PlannedResume planned = planner.plan(
                ResumeDecision.builder()
                        .decision(ResumeDecision.CONTINUE_WITH_INPUT)
                        .completionAssigns(assigns)
                        .build(),
                state);

        assertEquals(RunContinuation.ResumeMode.COMPLETE_NODE, planned.getContinuation().getResumeMode());
        assertEquals("in1", planned.getContinuation().getStartNodeId());
        assertEquals("e0", planned.getContinuation().getIncomingEdgeId());
        assertEquals(assigns, planned.getContinuation().getCompletionAssigns());
    }

    /**
     * 前提：await_input 但 decision=abort（由执行器先处理，规划器不接）。
     * 期望：TF_RUN_RESUME_INVALID。
     */
    @Test
    @DisplayName("await_input 拒绝非 continueWithInput 决策")
    void plan_awaitInput_rejectsOtherDecisions() {
        RunExecutionState state = RunExecutionState.builder()
                .pauseNodeId("in1")
                .pauseReason(RunExecutionState.PAUSE_REASON_AWAIT_INPUT)
                .build();

        FlowExecutionException ex = assertThrows(FlowExecutionException.class,
                () -> planner.plan(ResumeDecision.builder().decision(ResumeDecision.ABORT).build(), state));
        assertEquals(FlowErrorCode.TF_RUN_RESUME_INVALID, ex.getErrorCode());
    }

    /**
     * 前提：暂停原因不是 await_input。
     * 期望：TF_RUN_RESUME_INVALID。
     */
    @Test
    @DisplayName("非 await_input 暂停拒绝续跑")
    void plan_nonAwaitInput_rejects() {
        RunExecutionState state = RunExecutionState.builder().pauseNodeId("n1").build();

        FlowExecutionException ex = assertThrows(FlowExecutionException.class,
                () -> planner.plan(ResumeDecision.builder()
                        .decision(ResumeDecision.CONTINUE_WITH_INPUT).build(), state));
        assertEquals(FlowErrorCode.TF_RUN_RESUME_INVALID, ex.getErrorCode());
    }

    /**
     * 前提：await_input 但缺 pauseNodeId。
     * 期望：TF_RUN_RESUME_INVALID。
     */
    @Test
    @DisplayName("缺少暂停节点拒绝续跑")
    void plan_missingPauseNode_rejects() {
        RunExecutionState state = RunExecutionState.builder()
                .pauseReason(RunExecutionState.PAUSE_REASON_AWAIT_INPUT)
                .build();

        FlowExecutionException ex = assertThrows(FlowExecutionException.class,
                () -> planner.plan(ResumeDecision.builder()
                        .decision(ResumeDecision.CONTINUE_WITH_INPUT).build(), state));
        assertEquals(FlowErrorCode.TF_RUN_RESUME_INVALID, ex.getErrorCode());
    }
}
