package com.qualitest.plugin.snapshot;

import com.qualitest.plugin.PluginErrorCode;
import com.qualitest.plugin.PluginException;
import com.qualitest.plugin.hook.PluginHookRunner;
import com.qualitest.plugin.manifest.PluginHookName;
import com.qualitest.project.domain.TestProjectEnv;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/**
 * 跑流快照挂点：经 PluginHookRunner 调度环境可用插件的 onCheckpoint。
 */
@Component
@RequiredArgsConstructor
public class PluginSnapshotSupport {

    private final PluginHookRunner hookRunner;

    /**
     * 当前环境是否有可用的 onCheckpoint 插件。
     */
    public boolean isCheckpointProviderEnabled(Long envId) {
        return hookRunner.hasEnabledHook(envId, PluginHookName.ON_CHECKPOINT);
    }

    /**
     * 打存档：调度 onCheckpoint；saveId 由 runId、nodeId 与单调序号拼成。
     *
     * @return CLI 返回或回退使用的 saveId
     */
    public String createSave(TestProjectEnv env, Long runId, String nodeId, String label, int seq) {
        String saveId = sanitizeSaveId(runId + "-" + nodeId + "-" + Math.max(1, seq));
        List<PluginHookRunner.HookAttempt> attempts = hookRunner.run(
                env, runId, PluginHookName.ON_CHECKPOINT,
                (pluginId, capability, config) -> Map.of("saveId", saveId), null, null);
        if (attempts.isEmpty()) {
            throw new PluginException(PluginErrorCode.PROVIDER_NOT_FOUND, "未启用声明 onCheckpoint 的插件");
        }
        String returned = attempts.get(0).result().getString("saveId");
        return returned == null || returned.isBlank() ? saveId : returned;
    }

    /** 审计文案：当前环境的快照提供方。 */
    public String describeCheckpointProvider(Long envId) {
        return isCheckpointProviderEnabled(envId) ? "plugin:" + PluginHookName.ON_CHECKPOINT.code() : "none";
    }

    private String sanitizeSaveId(String raw) {
        String s = raw.replaceAll("[^a-zA-Z0-9._-]", "-");
        if (s.isBlank()) {
            s = "save";
        }
        if (s.length() > 128) {
            s = s.substring(0, 128);
        }
        if (!Character.isLetterOrDigit(s.charAt(0))) {
            s = "s" + s;
        }
        return s;
    }
}
