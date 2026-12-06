package com.qualitest.plugin.invoke;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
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
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 测 PluginInvoker：宿主代际拒绝调用、临时 config 字段边界、跑后挂点写入 runOutcome。
 *
 * 边界：绑定已启用但 hostVersion 不接纳时仍拒绝；临时 config 不含 args / envConfig / projectMount / audit；
 * 只有调用来源为 onRunFinalize 时才写入 runOutcome。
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

    /**
     * 前提：说明书兼容当前宿主；绑定 config 含业务键；Invoke 带 runId、args，且误带了 runOutcome。
     * 期望：临时 config 含平台键与绑定字段；不含独立 args/envConfig/projectMount/audit；
     * 因来源不是 onRunFinalize，也不含 runOutcome。
     */
    @Test
    @Order(2)
    @DisplayName("普通 Invoke config 白名单不含 runOutcome 与独立对象键")
    void invoke_configWhitelistWithoutRunOutcome() {
        Long envId = 11L;
        Long projectId = 2L;
        Long runId = 100L;
        String pluginId = "qualitest.clock";
        stubSuccessfulInvoke(envId, projectId, pluginId, "{\"resetPolicy\":\"ntp\",\"custom\":\"keep\"}");

        invoker.invoke(PluginInvokeRequest.builder()
                .projectId(projectId)
                .envId(envId)
                .runId(runId)
                .pluginId(pluginId)
                .capability("clock.read")
                .args(Map.of("by", "P1D"))
                .source("pluginAction")
                .runOutcome("success")
                .build());

        JSONObject config = captureConfigText();
        assertEquals(pluginId, config.getString("pluginId"));
        assertEquals(String.valueOf(projectId), config.getString("projectId"));
        assertEquals(String.valueOf(envId), config.getString("envId"));
        assertEquals(String.valueOf(runId), config.getString("runId"));
        assertTrue(config.containsKey("allowDestructive"));
        assertEquals("ntp", config.getString("resetPolicy"));
        assertEquals("keep", config.getString("custom"));
        assertFalse(config.containsKey("runOutcome"));
        assertFalse(config.containsKey("args"));
        assertFalse(config.containsKey("envConfig"));
        assertFalse(config.containsKey("projectMount"));
        assertFalse(config.containsKey("audit"));
    }

    /**
     * 前提：调用来源为 onRunFinalize，且 runOutcome=failed。
     * 期望：临时 config 含 runOutcome=failed，仍无独立 args / envConfig / projectMount / audit。
     */
    @Test
    @Order(3)
    @DisplayName("onRunFinalize 写入 runOutcome")
    void invoke_finalizeWritesRunOutcome() {
        Long envId = 12L;
        Long projectId = 3L;
        String pluginId = "qualitest.clock";
        stubSuccessfulInvoke(envId, projectId, pluginId, "{}");

        invoker.invoke(PluginInvokeRequest.builder()
                .projectId(projectId)
                .envId(envId)
                .runId(200L)
                .pluginId(pluginId)
                .capability("clock.reset")
                .args(Map.of())
                .source("onRunFinalize")
                .runOutcome("failed")
                .build());

        JSONObject config = captureConfigText();
        assertEquals("failed", config.getString("runOutcome"));
        assertFalse(config.containsKey("args"));
        assertFalse(config.containsKey("envConfig"));
        assertFalse(config.containsKey("projectMount"));
        assertFalse(config.containsKey("audit"));
        Set<String> required = Set.of("pluginId", "projectId", "envId", "runId", "allowDestructive", "runOutcome");
        assertTrue(config.keySet().containsAll(required));
    }

    private void stubSuccessfulInvoke(Long envId, Long projectId, String pluginId, String configJson) {
        when(envService.selectTestProjectEnvById(envId)).thenReturn(TestProjectEnv.builder()
                .testProjectEnvId(envId)
                .testProjectId(projectId)
                .allowDestructiveReset(1)
                .build());
        when(enableService.requireEnabledBinding(envId, pluginId)).thenReturn(TestPluginEnvBinding.builder()
                .testProjectEnvId(envId)
                .pluginId(pluginId)
                .enabled(1)
                .configJson(configJson)
                .build());
        when(enableService.requireManifest(pluginId)).thenReturn(PluginManifest.builder()
                .pluginId(pluginId)
                .pluginVersion("0.1.0")
                .hostVersion(PluginManifest.HostVersionSpec.builder().min(1).build())
                .capabilities(List.of(
                        PluginManifest.Capability.builder().name("clock.read").effect("read").build(),
                        PluginManifest.Capability.builder().name("clock.reset").effect("write")
                                .gate("destructive").build()))
                .runtime(PluginManifest.RuntimeSpec.builder()
                        .cli(PluginManifest.CliSpec.builder().bin("qt-clock").pingArgs(List.of("ping")).build())
                        .build())
                .build());
        when(channelSupport.resolve(envId)).thenReturn(EnvExecChannelSupport.ChannelEndpoint.local());
        when(pluginProperties.getExecTimeoutMs()).thenReturn(30_000L);
        LocalExecChannel.ExecResult ok = LocalExecChannel.ExecResult.builder()
                .exitCode(0)
                .stdout("{\"ok\":true}")
                .stderr("")
                .build();
        when(localExecChannel.exec(anyString(), any(), anyString(), anyLong())).thenReturn(ok);
        when(packageService.selectTestPluginPackageOne(any())).thenReturn(null);
    }

    private JSONObject captureConfigText() {
        ArgumentCaptor<String> configCaptor = ArgumentCaptor.forClass(String.class);
        verify(localExecChannel, atLeastOnce()).exec(anyString(), any(), configCaptor.capture(), anyLong());
        return JSON.parseObject(configCaptor.getValue());
    }
}
