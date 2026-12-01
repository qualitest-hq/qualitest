package com.qualitest.flow.snapshot;

import com.qualitest.flow.exception.FlowErrorCode;
import com.qualitest.flow.model.GraphNode;
import lombok.Getter;

/**
 * 单次 checkpoint 尝试的结果。
 * <p>
 * 用于生成快照审计步，并决定 checkpoint 失败后是继续还是中止 Run（不再暂停）。
 */
@Getter
public class CheckpointAttempt {

    private final GraphNode node;
    private final boolean passed;
    private final SnapshotRef snapshotRef;
    private final FlowErrorCode errorCode;
    private final String errorMessage;
    /** 执行 checkpoint 的通道/提供者描述（如 local-exec） */
    private final String provider;
    private final SnapshotScope scope;
    private final String label;
    private final long durationMs;
    /** checkpoint 失败且策略为 abort 时为 true */
    private final boolean abortRun;

    private CheckpointAttempt(
            GraphNode node,
            boolean passed,
            SnapshotRef snapshotRef,
            FlowErrorCode errorCode,
            String errorMessage,
            String provider,
            SnapshotScope scope,
            String label,
            long durationMs,
            boolean abortRun
    ) {
        this.node = node;
        this.passed = passed;
        this.snapshotRef = snapshotRef;
        this.errorCode = errorCode;
        this.errorMessage = errorMessage;
        this.provider = provider;
        this.scope = scope;
        this.label = label;
        this.durationMs = durationMs;
        this.abortRun = abortRun;
    }

    public static CheckpointAttempt success(
            GraphNode node,
            SnapshotRef ref,
            String provider,
            SnapshotScope scope,
            String label,
            long durationMs
    ) {
        return new CheckpointAttempt(node, true, ref, null, null, provider, scope, label, durationMs, false);
    }

    public static CheckpointAttempt failure(
            GraphNode node,
            FlowErrorCode errorCode,
            String errorMessage,
            String provider,
            SnapshotScope scope,
            String label,
            long durationMs,
            RunSnapshotPolicy policy
    ) {
        RunSnapshotPolicy effective = policy != null ? policy : RunSnapshotPolicy.defaults();
        return new CheckpointAttempt(
                node, false, null, errorCode, errorMessage, provider, scope, label, durationMs,
                effective.shouldAbortOnSnapshotFailure());
    }

    /**
     * checkpoint 失败但策略为 continue：记失败审计步后仍执行节点业务逻辑。
     */
    public boolean shouldContinueDespiteFailure() {
        return !passed && !abortRun;
    }
}
