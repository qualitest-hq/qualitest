package com.qualitest.plugin.manifest;

import com.qualitest.plugin.enable.PluginEnableService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 测 PluginActionArgsSchemaSupport.resolve 与 appendGraphConfigErrors：保存校验与运行执行共用同一解析。
 * 边界：缺 pluginId / 缺 paletteNodeId 不查说明书；插件未登记、步骤不存在各有原因；
 * 图校验时缺 pluginId 交给图校验器，不重复报。
 * 单跑：mvn test -DskipTests=false -pl qualitest-system -am -Dtest=PluginActionArgsSchemaSupportTest
 */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class PluginActionArgsSchemaSupportTest {

    private static final String CLOCK = "qualitest.sut-sys-clock-dial";

    private final PluginEnableService enableService = mock(PluginEnableService.class);
    private final PluginActionArgsSchemaSupport support =
            new PluginActionArgsSchemaSupport(enableService, mock(PluginConfigSchemaValidator.class));

    /**
     * 前提：data 缺 pluginId，或有 pluginId 但缺 paletteNodeId。
     * 期望：分别报「缺少 pluginId」「缺少 paletteNodeId」，且不查说明书。
     */
    @Test
    @Order(1)
    @DisplayName("缺 id 时给出具体原因且不查说明书")
    void resolve_missingIds() {
        assertEquals("缺少 pluginId", support.resolve(Map.of("paletteNodeId", "clock-advance")).error());
        assertEquals("缺少 paletteNodeId", support.resolve(Map.of("pluginId", CLOCK)).error());
        verify(enableService, never()).findManifest(anyString());
    }

    /**
     * 前提：插件未登记；或已登记但说明书里没有该调色板步骤。
     * 期望：分别报「未登记」「中不存在」，node 为空。
     */
    @Test
    @Order(2)
    @DisplayName("插件未登记与步骤不存在各有原因")
    void resolve_unregisteredOrMissingNode() {
        when(enableService.findManifest("ghost")).thenReturn(Optional.empty());
        when(enableService.findManifest(CLOCK)).thenReturn(Optional.of(clockManifest()));

        PluginActionArgsSchemaSupport.Resolved ghost =
                support.resolve(Map.of("pluginId", "ghost", "paletteNodeId", "x"));
        assertEquals("插件 ghost 未登记", ghost.error());
        assertNull(ghost.node());

        PluginActionArgsSchemaSupport.Resolved missing =
                support.resolve(Map.of("pluginId", CLOCK, "paletteNodeId", "clock-reset"));
        assertFalse(missing.ok());
        assertTrue(missing.error().contains("clock-reset"));
        assertTrue(missing.error().endsWith("中不存在"));
    }

    /**
     * 前提：id 前后带空白，插件已登记且有该步骤。
     * 期望：解析成功，id 已 trim，node 的 capability 取说明书声明。
     */
    @Test
    @Order(3)
    @DisplayName("解析成功时返回步骤与 trim 后的 id")
    void resolve_success() {
        when(enableService.findManifest(CLOCK)).thenReturn(Optional.of(clockManifest()));

        PluginActionArgsSchemaSupport.Resolved ok =
                support.resolve(Map.of("pluginId", " " + CLOCK + " ", "paletteNodeId", " clock-advance "));
        assertTrue(ok.ok());
        assertEquals(CLOCK, ok.pluginId());
        assertEquals("clock-advance", ok.paletteNodeId());
        assertEquals("clock.advance", ok.node().getCapability());
    }

    /**
     * 前提：图校验时一颗节点缺 pluginId，另一颗步骤不存在。
     * 期望：前者不报（图校验器统一报缺 pluginId）；后者带节点前缀报原因。
     */
    @Test
    @Order(4)
    @DisplayName("图校验：缺 pluginId 不重复报，解析失败带节点前缀")
    void appendGraphConfigErrors_usesResolveReason() {
        when(enableService.findManifest(CLOCK)).thenReturn(Optional.of(clockManifest()));
        List<String> errors = new ArrayList<>();

        support.appendGraphConfigErrors("nodes[0]", "快进", Map.of("paletteNodeId", "clock-advance"), errors);
        assertTrue(errors.isEmpty());

        support.appendGraphConfigErrors("nodes[1]", "重置",
                Map.of("pluginId", CLOCK, "paletteNodeId", "clock-reset"), errors);
        assertEquals(1, errors.size());
        assertTrue(errors.get(0).startsWith("nodes[1] 插件步骤「重置」调色板步骤 clock-reset"));
    }

    private static PluginManifest clockManifest() {
        return PluginManifest.builder()
                .pluginId(CLOCK)
                .capabilities(List.of(PluginManifest.Capability.builder().name("clock.advance").effect("write").build()))
                .ui(Map.of("palette", Map.of("nodes", List.of(
                        Map.of("id", "clock-advance", "label", "快进", "capability", "clock.advance")))))
                .build();
    }
}
