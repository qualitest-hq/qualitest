package com.qualitest.plugin.invoke;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.qualitest.plugin.PluginErrorCode;
import com.qualitest.plugin.PluginException;
import com.qualitest.plugin.audit.PluginAuditRecorder;
import com.qualitest.plugin.channel.EnvExecChannelSupport;
import com.qualitest.plugin.channel.ExecAgentChannel;
import com.qualitest.plugin.channel.LocalExecChannel;
import com.qualitest.plugin.config.PluginProperties;
import com.qualitest.plugin.enable.PluginEnableService;
import com.qualitest.plugin.manifest.PluginHookName;
import com.qualitest.plugin.manifest.PluginManifest;
import com.qualitest.project.domain.TestPluginEnvBinding;
import com.qualitest.project.domain.TestProjectEnv;
import com.qualitest.project.service.ITestProjectEnvService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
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
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 测 PluginInvoker：不可用插件拒绝调用、挂载不合格直接失败、临时 config 字段边界、跑后挂点写入 runOutcome、成败都记审计。
 *
 * 边界：可用性由 requireActive 统一判定；临时 config 不含 args / envConfig / projectMount / audit；
 * 只有 hookName 为 onRunFinalize 时才写入 runOutcome（source 字面量不参与判断）。
 * 调用失败时也会写入失败审计。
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
    private LocalExecChannel localExecChannel;
    @Mock
    private ExecAgentChannel execAgentChannel;
    @Mock
    private EnvExecChannelSupport channelSupport;
    @Mock
    private PluginProperties pluginProperties;
    @Mock
    private PluginAuditRecorder auditRecorder;

    private PluginInvoker invoker;

    /**
     * 构造调用入口。CLI 探活和能力执行都经过通道执行支撑，再落到本机通道或执行代理通道。
     */
    @BeforeEach
    void setUpInvoker() {
        invoker = new PluginInvoker(enableService, envService,
                new PluginCliExecSupport(localExecChannel, execAgentChannel),
                channelSupport, pluginProperties, auditRecorder);
    }

    /**
     * 前提：环境存在，requireActive 因 hostVersion 不兼容抛 HOST_VERSION_MISMATCH。
     * 期望：原样抛出，不起 CLI。
     */
    @Test
    @Order(1)
    @DisplayName("插件不可用 → 原因码原样抛出且不起 CLI")
    void invoke_rejectsWhenNotActive() {
        Long envId = 9L;
        String pluginId = "qualitest.x";
        when(envService.selectTestProjectEnvById(envId)).thenReturn(TestProjectEnv.builder()
                .testProjectEnvId(envId).testProjectId(1L).build());
        when(enableService.requireActive(envId, pluginId)).thenThrow(
                new PluginException(PluginErrorCode.HOST_VERSION_MISMATCH, "不兼容"));

        PluginException ex = assertThrows(PluginException.class, () -> invoker.invoke(request(envId, pluginId)
                .capability("a.read").source("test").build()));

        assertEquals(PluginErrorCode.HOST_VERSION_MISMATCH, ex.getErrorCode());
        verify(localExecChannel, never()).exec(anyString(), any(), any(), anyLong());
        verify(auditRecorder).recordInvoke(any(), eq(false), eq(ex), eq(null));
    }

    /**
     * 前提：说明书兼容当前宿主；绑定 config 含业务键；Invoke 带 runId、args，source 写成 onRunFinalize 但无 hookName。
     * 期望：临时 config 含平台键与绑定字段；不含独立对象键；因无 hookName，也不含 runOutcome。
     */
    @Test
    @Order(2)
    @DisplayName("普通 Invoke config 白名单不含 runOutcome 与独立对象键")
    void invoke_configWhitelistWithoutRunOutcome() {
        Long envId = 11L;
        Long projectId = 2L;
        String pluginId = "qualitest.clock";
        stubSuccessfulInvoke(envId, projectId, pluginId, "{\"resetPolicy\":\"ntp\",\"custom\":\"keep\"}");

        invoker.invoke(request(envId, pluginId)
                .projectId(projectId)
                .runId(100L)
                .capability("clock.read")
                .args(Map.of("by", "P1D"))
                .source("onRunFinalize")
                .runOutcome("success")
                .build());

        JSONObject config = captureConfigText();
        assertEquals(pluginId, config.getString("pluginId"));
        assertEquals(String.valueOf(projectId), config.getString("projectId"));
        assertEquals(String.valueOf(envId), config.getString("envId"));
        assertEquals("100", config.getString("runId"));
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
     * 前提：hookName=onRunFinalize，且 runOutcome=failed。
     * 期望：临时 config 含 runOutcome=failed，仍无独立对象键。
     */
    @Test
    @Order(3)
    @DisplayName("onRunFinalize 挂点写入 runOutcome")
    void invoke_finalizeWritesRunOutcome() {
        Long envId = 12L;
        Long projectId = 3L;
        String pluginId = "qualitest.clock";
        stubSuccessfulInvoke(envId, projectId, pluginId, "{}");

        invoker.invoke(request(envId, pluginId)
                .projectId(projectId)
                .runId(200L)
                .capability("clock.reset")
                .source("onRunFinalize")
                .hookName(PluginHookName.ON_RUN_FINALIZE)
                .runOutcome("failed")
                .build());

        JSONObject config = captureConfigText();
        assertEquals("failed", config.getString("runOutcome"));
        assertFalse(config.containsKey("args"));
        Set<String> required = Set.of("pluginId", "projectId", "envId", "runId", "allowDestructive", "runOutcome");
        assertTrue(config.keySet().containsAll(required));
    }

    /**
     * 前提：插件可用，但合并项目挂载时抛 PROJECT_MOUNT_REQUIRED。
     * 期望：调用直接失败，不再沿用绑定配置静默继续，也不起 CLI。
     */
    @Test
    @Order(4)
    @DisplayName("挂载缺失时调用失败而非静默继续")
    void invoke_failsWhenMountMissing() {
        Long envId = 13L;
        String pluginId = "qualitest.clock";
        when(envService.selectTestProjectEnvById(envId)).thenReturn(TestProjectEnv.builder()
                .testProjectEnvId(envId).testProjectId(4L).build());
        when(enableService.requireActive(envId, pluginId)).thenReturn(active(pluginId, "{}"));
        doThrow(new PluginException(PluginErrorCode.PROJECT_MOUNT_REQUIRED, "缺挂载"))
                .when(enableService).mergeMountIntoConfig(eq(4L), any(), any());

        PluginException ex = assertThrows(PluginException.class, () -> invoker.invoke(request(envId, pluginId)
                .capability("clock.read").source("test").build()));

        assertEquals(PluginErrorCode.PROJECT_MOUNT_REQUIRED, ex.getErrorCode());
        verify(localExecChannel, never()).exec(anyString(), any(), any(), anyLong());
    }

    /**
     * 前提：绑定 configJson 不是合法 JSON。
     * 期望：CONFIG_SCHEMA_INVALID，不起 CLI。
     */
    @Test
    @Order(5)
    @DisplayName("绑定 config 损坏时严格失败")
    void invoke_failsOnBrokenBindingConfig() {
        Long envId = 14L;
        String pluginId = "qualitest.clock";
        when(envService.selectTestProjectEnvById(envId)).thenReturn(TestProjectEnv.builder()
                .testProjectEnvId(envId).testProjectId(5L).build());
        when(enableService.requireActive(envId, pluginId)).thenReturn(active(pluginId, "{not json"));

        PluginException ex = assertThrows(PluginException.class, () -> invoker.invoke(request(envId, pluginId)
                .capability("clock.read").source("test").build()));

        assertEquals(PluginErrorCode.CONFIG_SCHEMA_INVALID, ex.getErrorCode());
        verify(localExecChannel, never()).exec(anyString(), any(), any(), anyLong());
        verify(auditRecorder).recordInvoke(any(), eq(false), eq(ex), eq(null));
    }

    /**
     * 前提：能力声明 destructive，环境未开破坏性总闸。
     * 期望：GATE_DENIED，不起 CLI，并记下失败审计。
     */
    @Test
    @Order(6)
    @DisplayName("总闸未开拒绝破坏性 Invoke 并落审计")
    void invoke_gateDeniedRecordsAudit() {
        Long envId = 15L;
        String pluginId = "qualitest.clock";
        when(envService.selectTestProjectEnvById(envId)).thenReturn(TestProjectEnv.builder()
                .testProjectEnvId(envId).testProjectId(6L).allowDestructiveReset(0).build());
        when(enableService.requireActive(envId, pluginId)).thenReturn(active(pluginId, "{}"));

        PluginException ex = assertThrows(PluginException.class, () -> invoker.invoke(request(envId, pluginId)
                .capability("clock.reset").source("test").build()));

        assertEquals(PluginErrorCode.GATE_DENIED, ex.getErrorCode());
        verify(localExecChannel, never()).exec(anyString(), any(), any(), anyLong());
        verify(auditRecorder).recordInvoke(any(), eq(false), eq(ex), eq(null));
    }

    /**
     * 前提：普通读能力 Invoke 成功。
     * 期望：返回结果，并记下成功审计。
     */
    @Test
    @Order(7)
    @DisplayName("Invoke 成功也落审计")
    void invoke_successRecordsAudit() {
        Long envId = 16L;
        Long projectId = 7L;
        String pluginId = "qualitest.clock";
        stubSuccessfulInvoke(envId, projectId, pluginId, "{}");

        invoker.invoke(request(envId, pluginId).capability("clock.read").source("test").build());

        verify(auditRecorder).recordInvoke(any(), eq(true), eq(null), eq(null));
    }

    private static PluginInvokeRequest.PluginInvokeRequestBuilder request(Long envId, String pluginId) {
        return PluginInvokeRequest.builder().envId(envId).pluginId(pluginId).args(Map.of());
    }

    private static PluginEnableService.ActivePlugin active(String pluginId, String configJson) {
        return new PluginEnableService.ActivePlugin(
                TestPluginEnvBinding.builder().pluginId(pluginId).enabled(1).delStatus(0).configJson(configJson).build(),
                PluginManifest.builder()
                        .pluginId(pluginId)
                        .pluginVersion("0.1.0")
                        .capabilities(List.of(
                                PluginManifest.Capability.builder().name("clock.read").effect("read").build(),
                                PluginManifest.Capability.builder().name("clock.reset").effect("write")
                                        .gate("destructive").build()))
                        .runtime(PluginManifest.RuntimeSpec.builder()
                                .cli(PluginManifest.CliSpec.builder().bin("qt-clock").pingArgs(List.of("ping")).build())
                                .build())
                        .build());
    }

    /**
     * 准备一次能够走通的本机调用。探活和能力执行都返回成功。
     * 探活输出没有 version，因此调用不会因为版本比对被拦住。
     */
    private void stubSuccessfulInvoke(Long envId, Long projectId, String pluginId, String configJson) {
        when(envService.selectTestProjectEnvById(envId)).thenReturn(TestProjectEnv.builder()
                .testProjectEnvId(envId)
                .testProjectId(projectId)
                .allowDestructiveReset(1)
                .build());
        when(enableService.requireActive(envId, pluginId)).thenReturn(active(pluginId, configJson));
        when(channelSupport.resolve(envId)).thenReturn(EnvExecChannelSupport.ChannelEndpoint.local());
        when(pluginProperties.getExecTimeoutMs()).thenReturn(30_000L);
        when(pluginProperties.getPingTimeoutMs()).thenReturn(30_000L);
        LocalExecChannel.ExecResult ok = LocalExecChannel.ExecResult.builder()
                .exitCode(0)
                .stdout("{\"ok\":true}")
                .stderr("")
                .build();
        when(localExecChannel.exec(anyString(), any(), anyString(), anyLong())).thenReturn(ok);
    }

    private JSONObject captureConfigText() {
        ArgumentCaptor<String> configCaptor = ArgumentCaptor.forClass(String.class);
        verify(localExecChannel, atLeastOnce()).exec(anyString(), any(), configCaptor.capture(), anyLong());
        return JSON.parseObject(configCaptor.getValue());
    }
}
