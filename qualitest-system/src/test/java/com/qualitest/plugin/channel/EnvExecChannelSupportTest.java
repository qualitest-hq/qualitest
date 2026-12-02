package com.qualitest.plugin.channel;

import com.qualitest.plugin.PluginHostVersion;
import com.qualitest.plugin.enable.PluginEnableService;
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.when;

/**
 * 测 EnvExecChannelSupport：hostVersion 不接纳当前宿主的执行代理不参与通道推断。
 *
 * 边界：providesExecChannel 且配置了 baseUrl，不兼容时回落本机直跑。
 *
 * 单跑：mvn test -DskipTests=false -pl qualitest-system -am -Dtest=EnvExecChannelSupportTest
 */
@ExtendWith(MockitoExtension.class)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class EnvExecChannelSupportTest {

    @Mock
    private PluginEnableService enableService;

    @InjectMocks
    private EnvExecChannelSupport support;

    /**
     * 前提：已启用执行代理绑定含 baseUrl，但 hostVersion.min 大于宿主当前代际。
     * 期望：resolve 回落本机直跑通道。
     */
    @Test
    @Order(1)
    @DisplayName("hostVersion 不兼容的 exec-agent 不参与通道")
    void resolve_skipsIncompatibleExecChannel() {
        Long envId = 7L;
        String pluginId = "qualitest.sut-exec-agent";
        when(enableService.listEnabledBindings(envId)).thenReturn(List.of(
                TestPluginEnvBinding.builder()
                        .testProjectEnvId(envId)
                        .pluginId(pluginId)
                        .enabled(1)
                        .delStatus(0)
                        .configJson("{\"baseUrl\":\"http://127.0.0.1:9090\"}")
                        .build()));
        when(enableService.requireManifest(pluginId)).thenReturn(PluginManifest.builder()
                .pluginId(pluginId)
                .pluginVersion("0.1.0")
                .hostVersion(PluginManifest.HostVersionSpec.builder()
                        .min(PluginHostVersion.CURRENT + 1)
                        .build())
                .providesExecChannel(true)
                .build());

        EnvExecChannelSupport.ChannelEndpoint ep = support.resolve(envId);

        assertEquals(ExecChannelKind.LOCAL_EXEC, ep.getKind());
        assertNull(ep.getPluginId());
    }

    /**
     * 前提：已启用执行代理兼容且配置 baseUrl。
     * 期望：resolve 为 EXEC_AGENT。
     */
    @Test
    @Order(2)
    @DisplayName("hostVersion 兼容时走 exec-agent")
    void resolve_usesCompatibleExecChannel() {
        Long envId = 8L;
        String pluginId = "qualitest.sut-exec-agent";
        when(enableService.listEnabledBindings(envId)).thenReturn(List.of(
                TestPluginEnvBinding.builder()
                        .testProjectEnvId(envId)
                        .pluginId(pluginId)
                        .enabled(1)
                        .delStatus(0)
                        .configJson("{\"baseUrl\":\"http://127.0.0.1:9090\"}")
                        .build()));
        when(enableService.requireManifest(pluginId)).thenReturn(PluginManifest.builder()
                .pluginId(pluginId)
                .pluginVersion("0.1.0")
                .hostVersion(PluginManifest.HostVersionSpec.builder().min(1).build())
                .providesExecChannel(true)
                .build());

        EnvExecChannelSupport.ChannelEndpoint ep = support.resolve(envId);

        assertEquals(ExecChannelKind.EXEC_AGENT, ep.getKind());
        assertEquals(pluginId, ep.getPluginId());
        assertEquals("http://127.0.0.1:9090", ep.getBaseUrl());
    }
}
