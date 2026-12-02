package com.qualitest.plugin.invoke;

import com.qualitest.plugin.PluginErrorCode;
import com.qualitest.plugin.PluginException;
import com.qualitest.plugin.PluginHostVersion;
import com.qualitest.plugin.channel.EnvExecChannelSupport;
import com.qualitest.plugin.channel.ExecAgentChannel;
import com.qualitest.plugin.channel.LocalExecChannel;
import com.qualitest.plugin.config.PluginProperties;
import com.qualitest.plugin.enable.PluginEnableService;
import com.qualitest.plugin.manifest.PluginManifest;
import com.qualitest.project.domain.TestPluginEnvBinding;
import com.qualitest.project.domain.TestProjectEnv;
import com.qualitest.project.service.ITestPluginPackageService;
import com.qualitest.project.service.ITestProjectEnvService;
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
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;

/**
 * 测 PluginInvoker：已启用但 hostVersion 不接纳当前宿主时拒绝调用。
 *
 * 边界：绑定 enabled=1 仍抛 HOST_VERSION_MISMATCH；不进入 CLI。
 *
 * 单跑：mvn test -DskipTests=false -pl qualitest-system -am -Dtest=PluginInvokerTest
 */
@ExtendWith(MockitoExtension.class)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class PluginInvokerTest {

    @Mock
    private PluginEnableService enableService;
    @Mock
    private ITestProjectEnvService envService;
    @Mock
    private ITestPluginPackageService packageService;
    @Mock
    private LocalExecChannel localExecChannel;
    @Mock
    private ExecAgentChannel execAgentChannel;
    @Mock
    private EnvExecChannelSupport channelSupport;
    @Mock
    private PluginProperties pluginProperties;

    @InjectMocks
    private PluginInvoker invoker;

    /**
     * 前提：环境存在、绑定已启用，说明书 hostVersion.min 大于宿主当前代际。
     * 期望：Invoke 抛 HOST_VERSION_MISMATCH，不进入能力与 CLI。
     */
    @Test
    @Order(1)
    @DisplayName("已启用但 hostVersion 不兼容 → HOST_VERSION_MISMATCH")
    void invoke_rejectsWhenHostVersionIncompatible() {
        Long envId = 9L;
        String pluginId = "qualitest.x";
        when(envService.selectTestProjectEnvById(envId)).thenReturn(TestProjectEnv.builder()
                .testProjectEnvId(envId)
                .testProjectId(1L)
                .build());
        when(enableService.requireEnabledBinding(envId, pluginId)).thenReturn(TestPluginEnvBinding.builder()
                .testProjectEnvId(envId)
                .pluginId(pluginId)
                .enabled(1)
                .build());
        when(enableService.requireManifest(pluginId)).thenReturn(PluginManifest.builder()
                .pluginId(pluginId)
                .pluginVersion("0.1.0")
                .hostVersion(PluginManifest.HostVersionSpec.builder()
                        .min(PluginHostVersion.CURRENT + 1)
                        .build())
                .capabilities(List.of(PluginManifest.Capability.builder()
                        .name("a.read")
                        .effect("read")
                        .build()))
                .runtime(PluginManifest.RuntimeSpec.builder()
                        .cli(PluginManifest.CliSpec.builder().bin("x").build())
                        .build())
                .build());

        PluginException ex = assertThrows(PluginException.class, () -> invoker.invoke(PluginInvokeRequest.builder()
                .envId(envId)
                .pluginId(pluginId)
                .capability("a.read")
                .args(Map.of())
                .source("test")
                .build()));

        assertEquals(PluginErrorCode.HOST_VERSION_MISMATCH, ex.getErrorCode());
    }
}
