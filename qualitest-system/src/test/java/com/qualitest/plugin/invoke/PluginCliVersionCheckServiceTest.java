package com.qualitest.plugin.invoke;

import com.qualitest.plugin.PluginErrorCode;
import com.qualitest.plugin.PluginException;
import com.qualitest.plugin.channel.EnvExecChannelSupport;
import com.qualitest.plugin.channel.ExecAgentChannel;
import com.qualitest.plugin.channel.ExecChannelKind;
import com.qualitest.plugin.channel.LocalExecChannel;
import com.qualitest.plugin.config.PluginProperties;
import com.qualitest.plugin.enable.PluginEnableService;
import com.qualitest.plugin.manifest.PluginManifest;
import com.qualitest.project.domain.TestPluginEnvBinding;
import com.qualitest.project.domain.TestProjectEnv;
import com.qualitest.project.service.ITestPluginEnvBindingService;
import com.qualitest.project.service.ITestProjectEnvService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 测 PluginCliVersionCheckService：环境页对照包版本与 CLI ping 版本，并给出升级方式。
 *
 * 边界：探活输出不是 JSON 对象，或缺少非空 version 时不比对版本；ping 失败和挂载不合格写入结果；
 * 插件未启用也可检查；执行代理自身在代理通道上读取 HTTP ping 版本。
 *
 * 单跑：mvn test -DskipTests=false -pl qualitest-system -am -Dtest=PluginCliVersionCheckServiceTest
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class PluginCliVersionCheckServiceTest {

    private static final Long ENV_ID = 21L;
    private static final Long PROJECT_ID = 3L;
    private static final String PLUGIN_ID = "qualitest.sut-db-archive-point";
    private static final String AGENT_ID = "qualitest.sut-exec-agent";

    @Mock
    private PluginEnableService enableService;
    @Mock
    private ITestProjectEnvService envService;
    @Mock
    private ITestPluginEnvBindingService bindingService;
    @Mock
    private LocalExecChannel localExecChannel;
    @Mock
    private ExecAgentChannel execAgentChannel;
    @Mock
    private EnvExecChannelSupport channelSupport;
    @Mock
    private PluginProperties pluginProperties;

    private PluginCliVersionCheckService service;

    /**
     * 准备版本检查服务。默认环境走本机通道，插件绑定处于停用，用来确认未启用时仍可检查。
     */
    @BeforeEach
    void setUp() {
        service = new PluginCliVersionCheckService(enableService, envService, bindingService, execAgentChannel,
                new PluginCliExecSupport(localExecChannel, execAgentChannel), channelSupport, pluginProperties);
        when(envService.selectTestProjectEnvById(ENV_ID)).thenReturn(TestProjectEnv.builder()
                .testProjectEnvId(ENV_ID).testProjectId(PROJECT_ID).delStatus(0).build());
        when(pluginProperties.getPingTimeoutMs()).thenReturn(30_000L);
        when(channelSupport.resolve(ENV_ID)).thenReturn(EnvExecChannelSupport.ChannelEndpoint.local());
        when(bindingService.selectTestPluginEnvBindingList(any())).thenReturn(List.of(
                TestPluginEnvBinding.builder().pluginId(PLUGIN_ID).enabled(0).delStatus(0).configJson("{}").build()));
    }

    /** 构造带 CLI 的业务插件说明书；push 为 true 时同时声明推送制品。 */
    private PluginManifest business(boolean push) {
        PluginManifest.PluginManifestBuilder b = PluginManifest.builder()
                .pluginId(PLUGIN_ID)
                .pluginVersion("0.1.0")
                .runtime(PluginManifest.RuntimeSpec.builder()
                        .cli(PluginManifest.CliSpec.builder().bin("sdap").pingArgs(List.of("ping")).build())
                        .build());
        if (push) {
            b.pushProducts(List.of(PluginManifest.PushProduct.builder().productId("sdap").artifact("cli/sdap").build()));
        }
        return b.build();
    }

    /** 模拟本机通道执行 CLI 探活，返回指定退出码和输出。 */
    private void localPing(int exit, String stdout, String stderr) {
        when(localExecChannel.exec(anyString(), any(), any(), anyLong())).thenReturn(
                LocalExecChannel.ExecResult.builder().exitCode(exit).stdout(stdout).stderr(stderr).build());
    }

    /** 构造当前环境使用执行代理通道时的端点。 */
    private EnvExecChannelSupport.ChannelEndpoint agentChannel() {
        return EnvExecChannelSupport.ChannelEndpoint.builder()
                .kind(ExecChannelKind.EXEC_AGENT)
                .pluginId(AGENT_ID)
                .baseUrl("http://127.0.0.1:8790")
                .token("t")
                .build();
    }

    /**
     * 前提：本机通道，CLI ping 输出的 version 与说明书版本相同；绑定处于停用。
     * 期望：状态 MATCH，升级方式为本机安装脚本。
     */
    @Test
    @Order(1)
    @DisplayName("版本一致 → MATCH")
    void match() {
        when(enableService.requireManifest(PLUGIN_ID)).thenReturn(business(true));
        localPing(0, "{\"ok\":true,\"version\":\"0.1.0\"}", "");

        Map<String, Object> out = service.check(ENV_ID, PLUGIN_ID);

        assertEquals("MATCH", out.get("status"));
        assertEquals("0.1.0", out.get("packageVersion"));
        assertEquals("0.1.0", out.get("cliVersion"));
        assertEquals("local-exec", out.get("channelKind"));
        assertEquals("LOCAL_INSTALL", out.get("upgradeMode"));
    }

    /**
     * 前提：本机通道，CLI 回报 0.0.9，登记版本 0.1.0。
     * 期望：状态 MISMATCH，提示升级，升级方式 LOCAL_INSTALL。
     */
    @Test
    @Order(2)
    @DisplayName("版本不一致 → MISMATCH，同机引导安装脚本")
    void mismatchLocal() {
        when(enableService.requireManifest(PLUGIN_ID)).thenReturn(business(true));
        localPing(0, "{\"ok\":true,\"version\":\"0.0.9\"}", "");

        Map<String, Object> out = service.check(ENV_ID, PLUGIN_ID);

        assertEquals("MISMATCH", out.get("status"));
        assertEquals("0.0.9", out.get("cliVersion"));
        assertEquals("LOCAL_INSTALL", out.get("upgradeMode"));
        assertTrue(String.valueOf(out.get("message")).contains("请升级被测端"));
    }

    /**
     * 前提：CLI ping 退出码非 0。
     * 期望：状态 UNREACHABLE，message 带失败输出。
     */
    @Test
    @Order(3)
    @DisplayName("ping 失败 → UNREACHABLE")
    void unreachable() {
        when(enableService.requireManifest(PLUGIN_ID)).thenReturn(business(true));
        localPing(2, "", "not found");

        Map<String, Object> out = service.check(ENV_ID, PLUGIN_ID);

        assertEquals("UNREACHABLE", out.get("status"));
        assertTrue(String.valueOf(out.get("message")).contains("not found"));
    }

    /**
     * 前提：本机起不了 CLI，通道抛 CLI_UNREACHABLE。
     * 期望：不向外抛错，状态 UNREACHABLE。
     */
    @Test
    @Order(4)
    @DisplayName("无法启动 CLI → UNREACHABLE")
    void startFailure() {
        when(enableService.requireManifest(PLUGIN_ID)).thenReturn(business(false));
        when(localExecChannel.exec(anyString(), any(), any(), anyLong())).thenThrow(
                new PluginException(PluginErrorCode.CLI_UNREACHABLE, "无法启动 CLI: sdap"));

        Map<String, Object> out = service.check(ENV_ID, PLUGIN_ID);

        assertEquals("UNREACHABLE", out.get("status"));
        assertTrue(String.valueOf(out.get("message")).contains("无法启动 CLI"));
    }

    /**
     * 前提：ping 成功，但输出不是 JSON，或 JSON 中没有 version。
     * 期望：两种情况都是 VERSION_UNKNOWN。
     */
    @Test
    @Order(5)
    @DisplayName("非 JSON 或缺少 version → VERSION_UNKNOWN")
    void versionUnknown() {
        when(enableService.requireManifest(PLUGIN_ID)).thenReturn(business(true));
        localPing(0, "pong", "");
        assertEquals("VERSION_UNKNOWN", service.check(ENV_ID, PLUGIN_ID).get("status"));

        localPing(0, "{\"ok\":true}", "");
        Map<String, Object> out = service.check(ENV_ID, PLUGIN_ID);
        assertEquals("VERSION_UNKNOWN", out.get("status"));
        assertNull(out.get("cliVersion"));
    }

    /**
     * 前提：说明书既没有 runtime.cli，也不是执行代理。
     * 期望：状态 NO_CLI，不执行 ping。
     */
    @Test
    @Order(6)
    @DisplayName("无 CLI → NO_CLI")
    void noCli() {
        when(enableService.requireManifest("qualitest.ui-only")).thenReturn(PluginManifest.builder()
                .pluginId("qualitest.ui-only").pluginVersion("1.0.0").build());

        Map<String, Object> out = service.check(ENV_ID, "qualitest.ui-only");

        assertEquals("NO_CLI", out.get("status"));
        verify(localExecChannel, never()).exec(anyString(), any(), any(), anyLong());
    }

    /**
     * 前提：执行代理通道，业务插件声明推送制品，经代理代跑的 ping 回报旧版本。
     * 期望：MISMATCH，升级方式 PUSH，带回制品 id。
     */
    @Test
    @Order(7)
    @DisplayName("执行代理通道且有推送制品 → PUSH")
    void mismatchPush() {
        when(enableService.requireManifest(PLUGIN_ID)).thenReturn(business(true));
        when(channelSupport.resolve(ENV_ID)).thenReturn(agentChannel());
        when(execAgentChannel.exec(anyString(), anyString(), anyString(), any(), any(), anyLong())).thenReturn(
                LocalExecChannel.ExecResult.builder().exitCode(0).stdout("{\"version\":\"0.0.1\"}").stderr("").build());

        Map<String, Object> out = service.check(ENV_ID, PLUGIN_ID);

        assertEquals("MISMATCH", out.get("status"));
        assertEquals("exec-agent", out.get("channelKind"));
        assertEquals("PUSH", out.get("upgradeMode"));
        assertEquals(List.of("sdap"), out.get("pushProductIds"));
    }

    /**
     * 前提：执行代理通道，业务插件没有推送制品。
     * 期望：升级方式 MANUAL。
     */
    @Test
    @Order(8)
    @DisplayName("执行代理通道但无推送制品 → MANUAL")
    void agentChannelWithoutPush() {
        when(enableService.requireManifest(PLUGIN_ID)).thenReturn(business(false));
        when(channelSupport.resolve(ENV_ID)).thenReturn(agentChannel());
        when(execAgentChannel.exec(anyString(), anyString(), anyString(), any(), any(), anyLong())).thenReturn(
                LocalExecChannel.ExecResult.builder().exitCode(0).stdout("{\"version\":\"0.1.0\"}").stderr("").build());

        assertEquals("MANUAL", service.check(ENV_ID, PLUGIN_ID).get("upgradeMode"));
    }

    /**
     * 前提：检查执行代理插件自身，当前通道就是该代理，HTTP ping 回报 0.2.0，登记版本 0.1.0。
     * 期望：读取代理 HTTP ping 版本，状态 MISMATCH，升级方式 MANUAL，不代跑 CLI。
     */
    @Test
    @Order(9)
    @DisplayName("执行代理自身读取 HTTP ping 版本")
    void execAgentVersion() {
        when(enableService.requireManifest(AGENT_ID)).thenReturn(PluginManifest.builder()
                .pluginId(AGENT_ID)
                .pluginVersion("0.1.0")
                .providesExecChannel(true)
                .runtime(PluginManifest.RuntimeSpec.builder()
                        .cli(PluginManifest.CliSpec.builder().bin("qt-sut-exec-agent").build())
                        .build())
                .build());
        when(channelSupport.resolve(ENV_ID)).thenReturn(agentChannel());
        when(execAgentChannel.ping("http://127.0.0.1:8790", "t")).thenReturn(ExecAgentChannel.PingResult.builder()
                .ok(true).version("0.2.0").raw("{\"ok\":true,\"version\":\"0.2.0\"}").build());

        Map<String, Object> out = service.check(ENV_ID, AGENT_ID);

        assertEquals("MISMATCH", out.get("status"));
        assertEquals("0.2.0", out.get("cliVersion"));
        assertEquals("MANUAL", out.get("upgradeMode"));
        verify(execAgentChannel, never()).exec(anyString(), anyString(), anyString(), any(), any(), anyLong());
    }

    /**
     * 前提：项目挂载不合格，mergeMountIntoConfig 抛错；CLI ping 仍成功且版本一致。
     * 期望：状态仍为 MATCH，message 保持版本一致说明，挂载原因写入 configWarning。
     */
    @Test
    @Order(10)
    @DisplayName("挂载不合格 → 原因写入结果")
    void mountInvalidIncluded() {
        when(enableService.requireManifest(PLUGIN_ID)).thenReturn(business(true));
        doThrow(new PluginException(PluginErrorCode.PROJECT_MOUNT_REQUIRED, "请先在项目设置挂载插件: " + PLUGIN_ID))
                .when(enableService).mergeMountIntoConfig(any(), any(), any());
        localPing(0, "{\"version\":\"0.1.0\"}", "");

        Map<String, Object> out = service.check(ENV_ID, PLUGIN_ID);

        assertEquals("MATCH", out.get("status"));
        assertEquals("CLI 版本与包版本一致", out.get("message"));
        assertTrue(String.valueOf(out.get("configWarning")).contains("请先在项目设置挂载插件"));
    }
}
