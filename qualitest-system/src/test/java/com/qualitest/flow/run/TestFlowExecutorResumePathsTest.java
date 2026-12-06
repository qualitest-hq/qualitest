package com.qualitest.flow.run;

import com.qualitest.flow.context.FlowRunContext;
import com.qualitest.flow.context.FlowRunContextPersistence;
import com.qualitest.flow.exception.FlowErrorCode;
import com.qualitest.flow.model.GraphJson;
import com.qualitest.flow.model.GraphNode;
import com.qualitest.flow.node.NodeHandlerRegistry;
import com.qualitest.flow.node.StepResult;
import com.qualitest.flow.node.impl.AbstractStubNodeHandler;
import com.qualitest.flow.node.impl.AssertNodeHandler;
import com.qualitest.flow.snapshot.SnapshotCheckpointService;
import com.qualitest.flow.model.FlowNodeType;
import com.qualitest.project.domain.TestFlowRun;
import com.qualitest.project.domain.TestProjectEnv;
import com.qualitest.project.service.ITestFlowRunService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 测 TestFlowExecutor.resume：幂等与 abort。
 * 边界：Mock 落库与 SnapshotCheckpointService；夹具 flow/linear-run-graph.json。
 * 单跑：mvn test -DskipTests=false -pl qualitest-system -am -Dtest=TestFlowExecutorResumePathsTest
 */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class TestFlowExecutorResumePathsTest {

    private ITestFlowRunService runService;
    private RunPersistenceService runPersistenceService;
    private TestFlowExecutor executor;
    private TestFlowRun pausedRun;

    @BeforeEach
    void setUp() {
        runService = mock(ITestFlowRunService.class);
        runPersistenceService = mock(RunPersistenceService.class);

        doAnswer(inv -> null).when(runPersistenceService).insertStep(any());
        when(runPersistenceService.casMarkRunningFromPaused(any())).thenReturn(true);
        doAnswer(inv -> {
            TestFlowRun update = inv.getArgument(0);
            if (pausedRun != null && pausedRun.getTestFlowRunId().equals(update.getTestFlowRunId())) {
                if (update.getStatus() != null) {
                    pausedRun.setStatus(update.getStatus());
                }
                if (update.getRunExecutionState() != null) {
                    pausedRun.setRunExecutionState(update.getRunExecutionState());
                }
                if (Boolean.TRUE.equals(update.getClearExecutionState())) {
                    pausedRun.setRunExecutionState(null);
                }
            }
            return null;
        }).when(runPersistenceService).updateRun(any());

        SnapshotCheckpointService snapshotCheckpointService = mock(SnapshotCheckpointService.class);
        when(snapshotCheckpointService.maybeCheckpoint(any(), any(), any(), any(), any())).thenReturn(null);

        NodeHandlerRegistry registry = new NodeHandlerRegistry(List.of(
                new com.qualitest.flow.node.impl.EntryNodeHandler(),
                new AbstractStubNodeHandler(FlowNodeType.HTTP) {
                    @Override
                    public StepResult execute(FlowRunContext ctx, GraphNode node, String incomingEdgeId) {
                        return StepResult.builder()
                                .nodeId(node.getId())
                                .nodeType("http")
                                .status(RunStatus.PASSED.getCode())
                                .durationMs(1)
                                .flowAfter(new HashMap<>(ctx.getFlow()))
                                .build();
                    }
                },
                new AssertNodeHandler()
        ));

        executor = new TestFlowExecutor(
                registry, new FlowGraphRunner(), runService, runPersistenceService,
                new RunStatusUpdater(
                        runPersistenceService,
                        mock(com.qualitest.project.runhub.EnvRunSlotLifecycle.class)),
                new StepResultWriter(),
                new SnapshotPreExecuteHookFactory(snapshotCheckpointService, new StepResultWriter()),
                new ResumeContinuationPlanner(),
                mock(com.qualitest.plugin.prepare.PluginRunPrepareService.class),
                mock(com.qualitest.plugin.finalize.PluginRunFinalizeService.class),
                mock(com.qualitest.plugin.enable.PluginEnableService.class));
    }

    /**
     * 前提：Run 非 paused，再次 resume。
     * 期望：幂等返回 TF_RUN_NOT_PAUSED。
     */
    @Test
    @Order(1)
    @DisplayName("非暂停态续跑幂等返回 TF_RUN_NOT_PAUSED")
    void resume_idempotentWhenNotPaused() {
        pausedRun = TestFlowRun.builder().testFlowRunId(1L).status(RunStatus.PASSED.getCode()).build();
        when(runService.selectTestFlowRunById(1L)).thenReturn(pausedRun);

        ExecutionOutcome outcome = executor.resume(1L,
                ResumeDecision.builder().decision(ResumeDecision.CONTINUE_WITH_INPUT).build(),
                TestProjectEnv.builder().build());

        assertTrue(outcome.isIdempotent());
        assertEquals(FlowErrorCode.TF_RUN_NOT_PAUSED.getCode(), outcome.getErrorCode());
    }

    /**
     * 前提：paused Run；decision=abort。
     * 期望：终态 aborted。
     */
    @Test
    @Order(2)
    @DisplayName("abort 决策将运行标记为 aborted")
    void resume_abort_marksAborted() {
        GraphJson graph = loadGraph("flow/linear-run-graph.json");
        pausedRun = buildPausedRun(2L, graph, "n4");
        when(runService.selectTestFlowRunById(2L)).thenReturn(pausedRun);

        ExecutionOutcome outcome = executor.resume(2L,
                ResumeDecision.builder().decision(ResumeDecision.ABORT).operator("u").build(),
                env());

        assertTrue(outcome.isAborted());
        assertEquals(RunStatus.ABORTED.getCode(), pausedRun.getStatus());
    }

    private static TestFlowRun buildPausedRun(Long runId, GraphJson graph, String pauseNodeId) {
        RunExecutionState state = RunExecutionState.builder()
                .nextStepIndex(5)
                .pauseNodeId(pauseNodeId)
                .pauseReason(RunExecutionState.PAUSE_REASON_AWAIT_INPUT)
                .context(FlowRunContextPersistence.toMap(
                        FlowRunContext.builder().flow(new HashMap<>(Map.of("code", 0))).build()))
                .build();
        return TestFlowRun.builder()
                .testFlowRunId(runId)
                .testProjectEnvId(100L)
                .runScenarioId("sc-default")
                .status(RunStatus.PAUSED.getCode())
                .graphJsonSnapshot(graph.toJsonString())
                .runExecutionState(state.toJson())
                .build();
    }

    private static TestProjectEnv env() {
        return TestProjectEnv.builder().envUrl("http://localhost:8801").allowDestructiveReset(1).build();
    }

    private static GraphJson loadGraph(String path) {
        try (InputStream in = TestFlowExecutorResumePathsTest.class.getClassLoader().getResourceAsStream(path)) {
            return GraphJson.parse(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
}
