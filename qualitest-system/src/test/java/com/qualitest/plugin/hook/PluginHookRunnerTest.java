package com.qualitest.plugin.hook;

import com.qualitest.plugin.PluginHostVersion;
import com.qualitest.plugin.enable.PluginEnableService;
import com.qualitest.plugin.invoke.PluginInvoker;
import com.qualitest.plugin.manifest.PluginManifest;
import com.qualitest.project.domain.TestPluginEnvBinding;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

/**
 * 测 PluginHookRunner：hostVersion 不接纳当前宿主的已启用绑定不进入挂点任务。
 *
 * 边界：enabled=1 且声明了挂点，不兼容时 hasEnabledHook 为 false。
 *
 * 单跑：mvn test -DskipTests=false -pl qualitest-system -am -Dtest=PluginHookRunnerTest
 */
@ExtendWith(MockitoExtension.class)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class PluginHookRunnerTest {

    @Mock
    private PluginEnableService enableService;
    @Mock
    private PluginInvoker pluginInvoker;

    @InjectMocks
    private PluginHookRunner runner;

    /**
     * 前提：已启用绑定声明 onRunPrepare，但 hostVersion.min 大于宿主当前代际。
     * 期望：hasEnabledHook 为 false；收集时跳过该绑定，不修改启用标记。
     */
    @Test
    @Order(1)
    @DisplayName("hostVersion 不兼容时挂点视为未启用贡献")
    void hasEnabledHook_skipsIncompatibleBinding() {
        Long envId = 3L;
        String pluginId = "qualitest.old";
        when(enableService.listEnabledBindings(envId)).thenReturn(List.of(
                TestPluginEnvBinding.builder()
                        .testProjectEnvId(envId)
                        .pluginId(pluginId)
                        .enabled(1)
                        .delStatus(0)
                        .configJson("{}")
                        .build()));
        when(enableService.requireManifest(pluginId)).thenReturn(PluginManifest.builder()
                .pluginId(pluginId)
                .pluginVersion("0.1.0")
                .hostVersion(PluginManifest.HostVersionSpec.builder()
                        .min(PluginHostVersion.CURRENT + 1)
                        .build())
                .hooks(List.of(PluginManifest.Hook.builder()
                        .name("onRunPrepare")
                        .order(10)
                        .invoke(List.of("seed.apply"))
                        .build()))
                .capabilities(List.of(PluginManifest.Capability.builder()
                        .name("seed.apply")
                        .effect("write")
                        .build()))
                .build());

        assertFalse(runner.hasEnabledHook(envId, "onRunPrepare"));
    }

    /**
     * 前提：已启用绑定 hostVersion 兼容且声明 onRunPrepare。
     * 期望：hasEnabledHook 为 true。
     */
    @Test
    @Order(2)
    @DisplayName("hostVersion 兼容时挂点可收集")
    void hasEnabledHook_includesCompatibleBinding() {
        Long envId = 4L;
        String pluginId = "qualitest.ok";
        when(enableService.listEnabledBindings(envId)).thenReturn(List.of(
                TestPluginEnvBinding.builder()
                        .testProjectEnvId(envId)
                        .pluginId(pluginId)
                        .enabled(1)
                        .delStatus(0)
                        .configJson("{}")
                        .build()));
        when(enableService.requireManifest(pluginId)).thenReturn(PluginManifest.builder()
                .pluginId(pluginId)
                .pluginVersion("0.1.0")
                .hostVersion(PluginManifest.HostVersionSpec.builder()
                        .min(1)
                        .build())
                .hooks(List.of(PluginManifest.Hook.builder()
                        .name("onRunPrepare")
                        .order(10)
                        .invoke(List.of("seed.apply"))
                        .build()))
                .capabilities(List.of(PluginManifest.Capability.builder()
                        .name("seed.apply")
                        .effect("write")
                        .build()))
                .build());

        assertTrue(runner.hasEnabledHook(envId, "onRunPrepare"));
    }
}
