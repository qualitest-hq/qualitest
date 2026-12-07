package com.qualitest.plugin.channel;

import com.qualitest.plugin.PluginErrorCode;
import com.qualitest.plugin.PluginException;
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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;

/**
 * 测 EnvExecChannelSupport：只在环境可用插件中找 providesExecChannel 且配了 baseUrl 的那个。
 *
 * 边界：可用性（启用、hostVersion）由 listActive 负责；缺 baseUrl 回落本机；requireExecAgent 本机时抛 CLI_UNREACHABLE。
 *
 * 单跑：mvn test -DskipTests=false -pl qualitest-system -am -Dtest=EnvExecChannelSupportTest
 */
@ExtendWith(MockitoExtension.class)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class EnvExecChannelSupportTest {

    private static final String AGENT = "qualitest.sut-exec-agent";

    @Mock
    private PluginEnableService enableService;

    @InjectMocks
    private EnvExecChannelSupport support;

    /**
     * 前提：环境无可用插件。
     * 期望：本机直跑。
     */
    @Test
    @Order(1)
    @DisplayName("无可用通道插件时本机直跑")
    void resolve_localWithoutChannelPlugin() {
        when(enableService.listActive(7L)).thenReturn(List.of());

        EnvExecChannelSupport.ChannelEndpoint ep = support.resolve(7L);

        assertEquals(ExecChannelKind.LOCAL_EXEC, ep.getKind());
        assertNull(ep.getPluginId());
    }

    /**
     * 前提：可用执行代理配置了 baseUrl。
     * 期望：resolve 为 EXEC_AGENT 并带基址。
     */
    @Test
    @Order(2)
    @DisplayName("可用执行代理走 exec-agent")
    void resolve_usesActiveExecChannel() {
        when(enableService.listActive(8L)).thenReturn(List.of(agent("{\"baseUrl\":\"http://127.0.0.1:9090\"}")));

        EnvExecChannelSupport.ChannelEndpoint ep = support.resolve(8L);

        assertEquals(ExecChannelKind.EXEC_AGENT, ep.getKind());
        assertEquals(AGENT, ep.getPluginId());
        assertEquals("http://127.0.0.1:9090", ep.getBaseUrl());
    }

    /**
     * 前提：可用执行代理未配置 baseUrl。
     * 期望：resolve 回落本机；requireExecAgent 抛 CLI_UNREACHABLE。
     */
    @Test
    @Order(3)
    @DisplayName("缺 baseUrl 回落本机且 requireExecAgent 拒绝")
    void resolve_localWithoutBaseUrl() {
        when(enableService.listActive(9L)).thenReturn(List.of(agent("{}")));

        assertEquals(ExecChannelKind.LOCAL_EXEC, support.resolve(9L).getKind());
        PluginException ex = assertThrows(PluginException.class, () -> support.requireExecAgent(9L));
        assertEquals(PluginErrorCode.CLI_UNREACHABLE, ex.getErrorCode());
    }

    private static PluginEnableService.ActivePlugin agent(String configJson) {
        return new PluginEnableService.ActivePlugin(
                TestPluginEnvBinding.builder().pluginId(AGENT).enabled(1).delStatus(0).configJson(configJson).build(),
                PluginManifest.builder().pluginId(AGENT).pluginVersion("0.1.0").providesExecChannel(true).build());
    }
}
