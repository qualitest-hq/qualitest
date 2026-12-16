package com.qualitest.plugin.enable;

import com.qualitest.plugin.audit.PluginAuditRecorder;
import com.qualitest.plugin.channel.ExecAgentChannel;
import com.qualitest.plugin.manifest.PluginConfigSchemaValidator;
import com.qualitest.plugin.manifest.PluginManifestParser;
import com.qualitest.project.domain.TestPluginEnvBinding;
import com.qualitest.project.domain.TestPluginProjectMount;
import com.qualitest.project.service.ITestPluginEnvBindingService;
import com.qualitest.project.service.ITestPluginPackageService;
import com.qualitest.project.service.ITestPluginProjectMountService;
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 测 PluginEnableService 按插件 id 软删全部绑定与挂载。
 *
 * 边界：已软删行由查询条件 delStatus=0 排除（Mapper 层过滤）；无匹配返回 0 且不写库。
 *
 * 单跑：mvn test -DskipTests=false -pl qualitest-system -am -Dtest=PluginEnableServiceSoftDeleteTest
 */
@ExtendWith(MockitoExtension.class)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class PluginEnableServiceSoftDeleteTest {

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

    /**
     * 前提：查询返回一条未删已启用绑定。
     * 期望：查询条件带 pluginId 与 delStatus=0；该行改为 enabled=0、delStatus=1，返回 1。
     */
    @Test
    @Order(1)
    @DisplayName("软删绑定按 delStatus=0 查询并改写")
    void softDeleteAllBindings_queriesLiveOnly() {
        when(bindingService.selectTestPluginEnvBindingList(any())).thenReturn(List.of(
                TestPluginEnvBinding.builder()
                        .testPluginEnvBindingId(3L)
                        .pluginId("qualitest.x")
                        .enabled(1)
                        .delStatus(0)
                        .build()
        ));
        assertEquals(1, enableService.softDeleteAllBindings("qualitest.x"));

        ArgumentCaptor<TestPluginEnvBinding> probe = ArgumentCaptor.forClass(TestPluginEnvBinding.class);
        verify(bindingService).selectTestPluginEnvBindingList(probe.capture());
        assertEquals("qualitest.x", probe.getValue().getPluginId());
        assertEquals(0, probe.getValue().getDelStatus());

        ArgumentCaptor<TestPluginEnvBinding> captor = ArgumentCaptor.forClass(TestPluginEnvBinding.class);
        verify(bindingService).updateTestPluginEnvBinding(captor.capture());
        assertEquals(3L, captor.getValue().getTestPluginEnvBindingId());
        assertEquals(0, captor.getValue().getEnabled());
        assertEquals(1, captor.getValue().getDelStatus());
    }

    /**
     * 前提：无绑定。
     * 期望：返回 0，不写库。
     */
    @Test
    @Order(2)
    @DisplayName("无绑定返回 0")
    void softDeleteAllBindings_empty() {
        when(bindingService.selectTestPluginEnvBindingList(any())).thenReturn(List.of());
        assertEquals(0, enableService.softDeleteAllBindings("qualitest.none"));
        verify(bindingService, never()).updateTestPluginEnvBinding(any());
    }

    /**
     * 前提：查询返回一条未删挂载。
     * 期望：查询条件带 delStatus=0；该行改为 delStatus=1，返回 1。
     */
    @Test
    @Order(3)
    @DisplayName("软删挂载按 delStatus=0 查询并改写")
    void softDeleteAllMounts_queriesLiveOnly() {
        when(mountService.selectTestPluginProjectMountList(any())).thenReturn(List.of(
                TestPluginProjectMount.builder().pluginId("qualitest.x").delStatus(0).build()
        ));
        assertEquals(1, enableService.softDeleteAllMounts("qualitest.x"));

        ArgumentCaptor<TestPluginProjectMount> probe = ArgumentCaptor.forClass(TestPluginProjectMount.class);
        verify(mountService).selectTestPluginProjectMountList(probe.capture());
        assertEquals(0, probe.getValue().getDelStatus());

        ArgumentCaptor<TestPluginProjectMount> captor = ArgumentCaptor.forClass(TestPluginProjectMount.class);
        verify(mountService).updateTestPluginProjectMount(captor.capture());
        assertEquals(1, captor.getValue().getDelStatus());
    }
}
