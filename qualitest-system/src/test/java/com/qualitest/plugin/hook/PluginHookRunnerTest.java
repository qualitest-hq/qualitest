package com.qualitest.plugin.hook;

import com.qualitest.plugin.PluginErrorCode;
import com.qualitest.plugin.PluginException;
import com.qualitest.plugin.enable.PluginEnableService;
import com.qualitest.plugin.invoke.PluginInvokeRequest;
import com.qualitest.plugin.invoke.PluginInvokeResult;
import com.qualitest.plugin.invoke.PluginInvoker;
import com.qualitest.plugin.manifest.PluginHookName;
import com.qualitest.plugin.manifest.PluginManifest;
import com.qualitest.project.domain.TestPluginEnvBinding;
import com.qualitest.project.domain.TestProjectEnv;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 测 PluginHookRunner：只按 listActive 的结果调度，按挂点名与 order 收集任务；
 * run 遇错即停并已回调成功项，runTolerant 单插件失败不影响其余插件。
 *
 * 边界：可用性过滤由 PluginEnableService 负责，本类不再自行判断启用 / hostVersion。
 *
 * 单跑：mvn test -DskipTests=false -pl qualitest-system -am -Dtest=PluginHookRunnerTest
 */
@ExtendWith(MockitoExtension.class)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class PluginHookRunnerTest {

    private static final Long ENV_ID = 3L;

    @Mock
    private PluginEnableService enableService;
    @Mock
    private PluginInvoker pluginInvoker;

    @InjectMocks
    private PluginHookRunner runner;

    /**
     * 前提：环境唯一可用插件只声明了 onRunPrepare。
     * 期望：onRunPrepare 有挂点；onCheckpoint 没有。
     */
    @Test
    @Order(1)
    @DisplayName("按挂点名判断是否有可用插件")
    void hasEnabledHook_matchesHookName() {
        when(enableService.listActive(ENV_ID)).thenReturn(List.of(
                active("p.seed", PluginHookName.ON_RUN_PREPARE, 10, "seed.apply")));

        assertTrue(runner.hasEnabledHook(ENV_ID, PluginHookName.ON_RUN_PREPARE));
        assertFalse(runner.hasEnabledHook(ENV_ID, PluginHookName.ON_CHECKPOINT));
    }

    /**
     * 前提：两个插件声明同一挂点，order 分别为 50 与 10。
     * 期望：order 小的先调；Invoke 请求带 hookName。
     */
    @Test
    @Order(2)
    @DisplayName("同挂点按 order 升序调度并带 hookName")
    void run_sortsByOrderAndStampsHookName() {
        when(enableService.listActive(ENV_ID)).thenReturn(List.of(
                active("p.late", PluginHookName.ON_RUN_FINALIZE, 50, "late.cap"),
                active("p.early", PluginHookName.ON_RUN_FINALIZE, 10, "early.cap")));
        when(pluginInvoker.invoke(any())).thenReturn(okResult());

        runner.run(env(), 1L, PluginHookName.ON_RUN_FINALIZE, null, "success", null);

        ArgumentCaptor<PluginInvokeRequest> cap = ArgumentCaptor.forClass(PluginInvokeRequest.class);
        verify(pluginInvoker, times(2)).invoke(cap.capture());
        assertEquals("p.early", cap.getAllValues().get(0).getPluginId());
        assertEquals("p.late", cap.getAllValues().get(1).getPluginId());
        assertEquals(PluginHookName.ON_RUN_FINALIZE, cap.getAllValues().get(0).getHookName());
        assertEquals("success", cap.getAllValues().get(0).getRunOutcome());
    }

    /**
     * 前提：两个 onRunPrepare 插件，第二个调用失败。
     * 期望：run 抛出；第一个成功项已经回调给 onEach（审计步不丢）。
     */
    @Test
    @Order(3)
    @DisplayName("run 中途失败前已成功项已回调")
    void run_callsBackSuccessBeforeFailure() {
        when(enableService.listActive(ENV_ID)).thenReturn(List.of(
                active("p.a", PluginHookName.ON_RUN_PREPARE, 10, "a.cap"),
                active("p.b", PluginHookName.ON_RUN_PREPARE, 20, "b.cap")));
        when(pluginInvoker.invoke(any()))
                .thenReturn(okResult())
                .thenThrow(new PluginException(PluginErrorCode.INVOKE_FAILED, "boom"));
        List<String> seen = new ArrayList<>();

        assertThrows(PluginException.class,
                () -> runner.run(env(), 1L, PluginHookName.ON_RUN_PREPARE, null, null,
                        a -> seen.add(a.pluginId())));
        assertEquals(List.of("p.a"), seen);
    }

    /**
     * 前提：两个 onFlowInspect 插件，第一个调用失败。
     * 期望：runTolerant 返回两条，第一条带错误，第二条成功。
     */
    @Test
    @Order(4)
    @DisplayName("runTolerant 单插件失败不影响其余")
    void runTolerant_continuesAfterFailure() {
        when(enableService.listActive(ENV_ID)).thenReturn(List.of(
                active("p.bad", PluginHookName.ON_FLOW_INSPECT, 10, "bad.cap"),
                active("p.good", PluginHookName.ON_FLOW_INSPECT, 20, "good.cap")));
        when(pluginInvoker.invoke(any()))
                .thenThrow(new PluginException(PluginErrorCode.CLI_UNREACHABLE, "down"))
                .thenReturn(okResult());

        List<PluginHookRunner.HookAttempt> attempts =
                runner.runTolerant(env(), null, PluginHookName.ON_FLOW_INSPECT, null);

        assertEquals(2, attempts.size());
        assertFalse(attempts.get(0).ok());
        assertEquals("p.bad", attempts.get(0).pluginId());
        assertTrue(attempts.get(1).ok());
    }

    private static TestProjectEnv env() {
        return TestProjectEnv.builder().testProjectEnvId(ENV_ID).testProjectId(1L).build();
    }

    private static PluginInvokeResult okResult() {
        return PluginInvokeResult.builder().exitCode(0).stdout("{}").build();
    }

    private static PluginEnableService.ActivePlugin active(String pluginId, PluginHookName hook, int order, String cap) {
        TestPluginEnvBinding binding = TestPluginEnvBinding.builder()
                .testProjectEnvId(ENV_ID).pluginId(pluginId).enabled(1).delStatus(0).configJson("{}").build();
        PluginManifest manifest = PluginManifest.builder()
                .pluginId(pluginId)
                .pluginVersion("0.1.0")
                .hooks(List.of(PluginManifest.Hook.builder()
                        .name(hook.code()).order(order).invoke(List.of(cap)).build()))
                .capabilities(List.of(PluginManifest.Capability.builder().name(cap).effect("read").build()))
                .build();
        return new PluginEnableService.ActivePlugin(binding, manifest);
    }
}
