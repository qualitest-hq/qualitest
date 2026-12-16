package com.qualitest.plugin.enable;

import com.qualitest.plugin.PluginErrorCode;
import com.qualitest.plugin.PluginException;
import com.qualitest.plugin.PluginHostVersion;
import com.qualitest.plugin.audit.PluginAuditRecorder;
import com.qualitest.plugin.channel.ExecAgentChannel;
import com.qualitest.plugin.manifest.PluginConfigSchemaValidator;
import com.qualitest.plugin.manifest.PluginManifest;
import com.qualitest.plugin.manifest.PluginManifestParser;
import com.qualitest.project.domain.TestPluginEnvBinding;
import com.qualitest.project.domain.TestPluginPackage;
import com.qualitest.project.domain.TestProjectEnv;
import com.qualitest.project.params.TestPluginEnvBindingParams;
import com.qualitest.project.params.TestPluginPackageParams;
import com.qualitest.project.service.ITestPluginEnvBindingService;
import com.qualitest.project.service.ITestPluginPackageService;
import com.qualitest.project.service.ITestPluginProjectMountService;
import com.qualitest.project.service.ITestProjectEnvService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 测 PluginEnableService「插件在环境里是否可用」的唯一口径：listActive / listActiveOnProject / requireActive，
 * 以及启用时拒绝第二个执行通道插件、Prepare 设钟缺 prepareAt。
 *
 * 边界：可用 = 绑定未删且 enabled=1、包已登记未删、说明书可解析、hostVersion 兼容；
 * 任一不满足时 listActive 静默跳过，requireActive 按原因码抛出。
 *
 * 单跑：mvn test -DskipTests=false -pl qualitest-system -am -Dtest=PluginEnableServiceActiveTest
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class PluginEnableServiceActiveTest {

    private static final Long ENV_ID = 5L;
    private static final Long PROJECT_ID = 1L;

    @Mock
    private ITestPluginPackageService packageService;
    @Mock
    private ITestPluginEnvBindingService bindingService;
    @Mock
    private ITestPluginProjectMountService mountService;
    @Mock
    private ITestProjectEnvService envService;
    @Mock
    private PluginManifestParser manifestParser;
    @Mock
    private PluginConfigSchemaValidator configSchemaValidator;
    @Mock
    private ExecAgentChannel execAgentChannel;
    @Mock
    private PluginAuditRecorder auditRecorder;

    @InjectMocks
    private PluginEnableService enableService;

    /** pluginId → 包行；不在表中视为未登记 */
    private final Map<String, TestPluginPackage> packages = new HashMap<>();
    /** manifestJson → 说明书；不在表中解析抛 RuntimeException */
    private final Map<String, PluginManifest> manifests = new HashMap<>();
    /** pluginId → 绑定行，供 requireActive 查单行 */
    private final Map<String, TestPluginEnvBinding> bindings = new HashMap<>();

    @BeforeEach
    void wireLookups() {
        when(packageService.selectTestPluginPackageOne(any())).thenAnswer(inv ->
                packages.get(((TestPluginPackageParams) inv.getArgument(0)).getPluginId()));
        when(manifestParser.parse(anyString())).thenAnswer(inv -> {
            PluginManifest m = manifests.get((String) inv.getArgument(0));
            if (m == null) {
                throw new IllegalStateException("bad json");
            }
            return m;
        });
        when(bindingService.selectTestPluginEnvBindingOne(any())).thenAnswer(inv ->
                bindings.get(((TestPluginEnvBindingParams) inv.getArgument(0)).getPluginId()));
    }

    /**
     * 前提：环境 4 条 enabled 绑定：正常、包未登记、说明书坏、hostVersion 不兼容。
     * 期望：listActive 只返回正常那条。
     */
    @Test
    @Order(1)
    @DisplayName("listActive 跳过未登记 / 说明书坏 / 宿主不兼容")
    void listActive_filtersUnavailable() {
        register("p.ok", 1, 0);
        register("p.incompatible", PluginHostVersion.CURRENT + 1, 0);
        packages.put("p.badjson", TestPluginPackage.builder().pluginId("p.badjson").manifestJson("{bad").delStatus(0).build());
        when(bindingService.selectTestPluginEnvBindingList(any())).thenReturn(List.of(
                binding("p.ok", 1, 0), binding("p.unregistered", 1, 0),
                binding("p.badjson", 1, 0), binding("p.incompatible", 1, 0)));

        List<PluginEnableService.ActivePlugin> active = enableService.listActive(ENV_ID);

        assertEquals(List.of("p.ok"), active.stream().map(PluginEnableService.ActivePlugin::pluginId).toList());
    }

    /**
     * 前提：包已软删。
     * 期望：listActive 跳过；requireActive 抛 PACKAGE_NOT_FOUND。
     */
    @Test
    @Order(2)
    @DisplayName("包软删后不可用")
    void softDeletedPackage_notActive() {
        register("p.gone", 1, 1);
        bindings.put("p.gone", binding("p.gone", 1, 0));
        when(bindingService.selectTestPluginEnvBindingList(any())).thenReturn(List.of(binding("p.gone", 1, 0)));

        assertTrue(enableService.listActive(ENV_ID).isEmpty());
        PluginException ex = assertThrows(PluginException.class, () -> enableService.requireActive(ENV_ID, "p.gone"));
        assertEquals(PluginErrorCode.PACKAGE_NOT_FOUND, ex.getErrorCode());
    }

    /**
     * 前提：绑定已停用 / 已软删 / 不存在。
     * 期望：requireActive 均抛 PROVIDER_NOT_FOUND。
     */
    @Test
    @Order(3)
    @DisplayName("绑定停用 / 软删 / 缺失 → PROVIDER_NOT_FOUND")
    void requireActive_rejectsInactiveBinding() {
        register("p.off", 1, 0);
        register("p.del", 1, 0);
        bindings.put("p.off", binding("p.off", 0, 0));
        bindings.put("p.del", binding("p.del", 1, 1));

        for (String id : List.of("p.off", "p.del", "p.none")) {
            PluginException ex = assertThrows(PluginException.class, () -> enableService.requireActive(ENV_ID, id));
            assertEquals(PluginErrorCode.PROVIDER_NOT_FOUND, ex.getErrorCode(), id);
        }
    }

    /**
     * 前提：绑定启用，但说明书 hostVersion 不兼容。
     * 期望：requireActive 抛 HOST_VERSION_MISMATCH。
     */
    @Test
    @Order(4)
    @DisplayName("宿主不兼容 → HOST_VERSION_MISMATCH")
    void requireActive_rejectsIncompatibleHost() {
        register("p.new", PluginHostVersion.CURRENT + 1, 0);
        bindings.put("p.new", binding("p.new", 1, 0));

        PluginException ex = assertThrows(PluginException.class, () -> enableService.requireActive(ENV_ID, "p.new"));
        assertEquals(PluginErrorCode.HOST_VERSION_MISMATCH, ex.getErrorCode());
    }

    /**
     * 前提：项目两个环境各启用 p.ok，其中环境 6 已软删。
     * 期望：listActiveOnProject 只返回环境 5 那条。
     */
    @Test
    @Order(5)
    @DisplayName("listActiveOnProject 排除已软删环境")
    void listActiveOnProject_skipsDeletedEnv() {
        register("p.ok", 1, 0);
        TestPluginEnvBinding inLive = binding("p.ok", 1, 0);
        TestPluginEnvBinding inDeleted = binding("p.ok", 1, 0);
        inDeleted.setTestProjectEnvId(6L);
        when(bindingService.selectTestPluginEnvBindingList(any())).thenReturn(List.of(inLive, inDeleted));
        when(envService.selectTestProjectEnvById(ENV_ID)).thenReturn(TestProjectEnv.builder()
                .testProjectEnvId(ENV_ID).delStatus(0).build());
        when(envService.selectTestProjectEnvById(6L)).thenReturn(TestProjectEnv.builder()
                .testProjectEnvId(6L).delStatus(1).build());

        List<PluginEnableService.ActivePlugin> active = enableService.listActiveOnProject(PROJECT_ID);

        assertEquals(1, active.size());
        assertEquals(ENV_ID, active.get(0).binding().getTestProjectEnvId());
    }

    /**
     * 前提：环境已启用执行通道插件 p.agent1，再启用另一个执行通道插件 p.agent2。
     * 期望：启用被拒（CONFIG_SCHEMA_INVALID），提示先停用 p.agent1，并记下失败的启用审计。
     */
    @Test
    @Order(6)
    @DisplayName("同环境拒绝第二个执行通道插件")
    void enable_rejectsSecondExecChannel() {
        registerChannel("p.agent1");
        registerChannel("p.agent2");
        when(envService.selectTestProjectEnvById(ENV_ID)).thenReturn(TestProjectEnv.builder()
                .testProjectEnvId(ENV_ID).testProjectId(PROJECT_ID).delStatus(0).build());
        when(bindingService.selectTestPluginEnvBindingList(any())).thenReturn(List.of(binding("p.agent1", 1, 0)));

        PluginException ex = assertThrows(PluginException.class,
                () -> enableService.enable(ENV_ID, "p.agent2", "{\"baseUrl\":\"http://x\"}"));
        assertEquals(PluginErrorCode.CONFIG_SCHEMA_INVALID, ex.getErrorCode());
        assertTrue(ex.getMessage().contains("p.agent1"));
        verify(auditRecorder).recordLifecycle(eq("enable"), eq(PROJECT_ID), eq(ENV_ID), eq("p.agent2"),
                any(), eq(false), eq("CONFIG_SCHEMA_INVALID"), any(), any(), anyLong());
    }

    /**
     * 前提：说明书 Prepare 挂点 Invoke clock.set，环境已开破坏性总闸，config 无 prepareAt。
     * 期望：启用失败 CONFIG_SCHEMA_INVALID。
     */
    @Test
    @Order(7)
    @DisplayName("Prepare 设钟缺 prepareAt 拒绝启用")
    void enable_clockPrepareRequiresPrepareAt() {
        registerClock("p.clock");
        when(envService.selectTestProjectEnvById(ENV_ID)).thenReturn(TestProjectEnv.builder()
                .testProjectEnvId(ENV_ID).testProjectId(PROJECT_ID).delStatus(0).allowDestructiveReset(1).build());
        when(bindingService.selectTestPluginEnvBindingList(any())).thenReturn(List.of());

        PluginException ex = assertThrows(PluginException.class,
                () -> enableService.enable(ENV_ID, "p.clock", "{\"resetPolicy\":\"restore\"}"));
        assertEquals(PluginErrorCode.CONFIG_SCHEMA_INVALID, ex.getErrorCode());
        assertTrue(ex.getMessage().contains("prepareAt"));
    }

    private void register(String pluginId, int hostMin, int delStatus) {
        String json = "{\"id\":\"" + pluginId + "\"}";
        packages.put(pluginId, TestPluginPackage.builder().pluginId(pluginId).manifestJson(json).delStatus(delStatus).build());
        manifests.put(json, PluginManifest.builder()
                .pluginId(pluginId)
                .pluginVersion("0.1.0")
                .hostVersion(PluginManifest.HostVersionSpec.builder().min(hostMin).build())
                .build());
    }

    /** 登记一个跑前会调用 clock.set 的拨钟说明书，供启用缺 prepareAt 用例使用。 */
    private void registerClock(String pluginId) {
        String json = "{\"id\":\"" + pluginId + "\",\"clock\":true}";
        packages.put(pluginId, TestPluginPackage.builder().pluginId(pluginId).manifestJson(json).delStatus(0).build());
        manifests.put(json, PluginManifest.builder()
                .pluginId(pluginId)
                .pluginVersion("0.1.0")
                .hostVersion(PluginManifest.HostVersionSpec.builder().min(1).build())
                .hooks(List.of(PluginManifest.Hook.builder()
                        .name("onRunPrepare")
                        .order(80)
                        .invoke(List.of("clock.set"))
                        .build()))
                .capabilities(List.of(PluginManifest.Capability.builder()
                        .name("clock.set")
                        .effect("write")
                        .gate("destructive")
                        .build()))
                .build());
    }

    private void registerChannel(String pluginId) {
        String json = "{\"id\":\"" + pluginId + "\",\"channel\":true}";
        packages.put(pluginId, TestPluginPackage.builder().pluginId(pluginId).manifestJson(json).delStatus(0).build());
        manifests.put(json, PluginManifest.builder()
                .pluginId(pluginId)
                .pluginVersion("0.1.0")
                .hostVersion(PluginManifest.HostVersionSpec.builder().min(1).build())
                .providesExecChannel(true)
                .build());
    }

    private static TestPluginEnvBinding binding(String pluginId, int enabled, int delStatus) {
        return TestPluginEnvBinding.builder()
                .testProjectId(PROJECT_ID)
                .testProjectEnvId(ENV_ID)
                .pluginId(pluginId)
                .enabled(enabled)
                .delStatus(delStatus)
                .configJson("{}")
                .build();
    }
}
