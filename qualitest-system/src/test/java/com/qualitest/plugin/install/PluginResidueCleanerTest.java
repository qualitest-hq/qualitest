package com.qualitest.plugin.install;

import com.qualitest.flow.model.GraphJson;
import com.qualitest.plugin.enable.PluginEnableService;
import com.qualitest.plugin.manifest.PluginHookName;
import com.qualitest.project.domain.TestFlow;
import com.qualitest.project.domain.TestPluginPackage;
import com.qualitest.project.service.ITestFlowService;
import com.qualitest.project.service.ITestPluginPackageService;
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
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 测 PluginResidueCleaner.purge：经流服务改写引用插件的图，软删挂载、绑定与登记。
 *
 * 边界：粗筛不命中的流不加锁重读；仍有其它快照插件启用时不清 snapshotBefore。
 *
 * 单跑：mvn test -DskipTests=false -pl qualitest-system -am -Dtest=PluginResidueCleanerTest
 */
@ExtendWith(MockitoExtension.class)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class PluginResidueCleanerTest {

    private static final String PLUGIN_ID = "qualitest.demo";

    @Mock
    private ITestFlowService testFlowService;
    @Mock
    private PluginEnableService enableService;
    @Mock
    private ITestPluginPackageService packageService;

    @InjectMocks
    private PluginResidueCleaner cleaner;

    private static TestPluginPackage pkg() {
        return TestPluginPackage.builder().testPluginPackageId(1L).pluginId(PLUGIN_ID).delStatus(0).build();
    }

    /**
     * 前提：两条流，一条含该插件步骤、一条无关；本包不提供快照挂点；软删返回非零。
     * 期望：只对含插件的流调 rewriteGraph，回调删掉步骤；计数正确；登记 delStatus=1。
     */
    @Test
    @Order(1)
    @DisplayName("清图、软删挂载绑定与登记")
    void purge_rewritesReferencedFlowsOnly() {
        String graph = """
                {"nodes":[{"id":"n1","type":"pluginAction","name":"p","data":{"pluginId":"qualitest.demo"}}],"edges":[]}
                """;
        when(testFlowService.selectTestFlowList(any())).thenReturn(List.of(
                TestFlow.builder().testFlowId(11L).graphJson(graph).build(),
                TestFlow.builder().testFlowId(12L).graphJson("{\"nodes\":[],\"edges\":[]}").build()));
        when(testFlowService.rewriteGraph(eq(11L), any())).thenAnswer(inv -> {
            Predicate<GraphJson> rewriter = inv.getArgument(1);
            return rewriter.test(GraphJson.parse(graph));
        });
        when(enableService.softDeleteAllMounts(PLUGIN_ID)).thenReturn(1);
        when(enableService.softDeleteAllBindings(PLUGIN_ID)).thenReturn(2);

        TestPluginPackage pkg = pkg();
        PluginResidueCleaner.PurgeResult r = cleaner.purge(pkg, false);

        assertEquals(1, r.flowsTouched());
        assertEquals(1, r.removedPluginActions());
        assertEquals(0, r.clearedSnapshots());
        assertEquals(1, r.deletedMounts());
        assertEquals(2, r.deletedBindings());
        verify(testFlowService, never()).rewriteGraph(eq(12L), any());
        verify(enableService, never()).anyOtherEnabledHook(any(), any());
        ArgumentCaptor<TestPluginPackage> captor = ArgumentCaptor.forClass(TestPluginPackage.class);
        verify(packageService).updateTestPluginPackage(captor.capture());
        assertEquals(1, captor.getValue().getDelStatus());
    }

    /**
     * 前提：本包提供快照挂点，但仍有其它已启用插件提供；流只含 snapshotBefore 不含本插件。
     * 期望：不清快照，粗筛不命中，不调 rewriteGraph。
     */
    @Test
    @Order(2)
    @DisplayName("其它快照插件仍启用时不清 snapshotBefore")
    void purge_keepsSnapshotWhenOtherProvider() {
        when(enableService.anyOtherEnabledHook(PLUGIN_ID, PluginHookName.ON_CHECKPOINT)).thenReturn(true);
        when(testFlowService.selectTestFlowList(any())).thenReturn(List.of(
                TestFlow.builder().testFlowId(21L)
                        .graphJson("{\"nodes\":[{\"id\":\"h\",\"type\":\"http\",\"data\":{\"snapshotBefore\":true}}]}")
                        .build()));

        PluginResidueCleaner.PurgeResult r = cleaner.purge(pkg(), true);

        assertEquals(0, r.flowsTouched());
        verify(testFlowService, never()).rewriteGraph(anyLong(), any());
        assertFalse(r.clearedSnapshots() > 0);
    }
}
