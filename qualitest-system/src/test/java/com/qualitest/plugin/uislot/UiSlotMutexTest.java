package com.qualitest.plugin.uislot;

import com.qualitest.plugin.PluginErrorCode;
import com.qualitest.plugin.PluginException;
import com.qualitest.plugin.manifest.PluginManifest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * UI 槽互斥单测：同槽不同插件拒启用、同插件重开通过、不同槽可同开、slotsOf 读 uiSlots。
 */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class UiSlotMutexTest {

    private static final String SLOT_A = "flow.badge.a";
    private static final String SLOT_B = "flow.badge.b";

    /**
     * 前提：两插件声明同一槽。
     * 期望：拒启用并带槽名。
     */
    @Test
    @Order(1)
    @DisplayName("同槽异 pluginId 拒启用")
    void requireFree_sameSlotDifferentPlugin_throws() {
        PluginException ex = assertThrows(PluginException.class, () ->
                UiSlotMutex.requireFree(
                        "qualitest.p2",
                        List.of(SLOT_A),
                        Map.of("qualitest.p1", List.of(SLOT_A))));
        assertEquals(PluginErrorCode.UI_SLOT_MUTEX, ex.getErrorCode());
        assertTrue(ex.getMessage().contains(SLOT_A));
        assertTrue(ex.getMessage().contains("qualitest.p1"));
    }

    /**
     * 前提：同一 pluginId 重开。
     * 期望：不冲突。
     */
    @Test
    @Order(2)
    @DisplayName("同 pluginId 重开不冲突")
    void requireFree_samePluginId_ok() {
        assertDoesNotThrow(() ->
                UiSlotMutex.requireFree(
                        "qualitest.p1",
                        List.of(SLOT_A),
                        Map.of("qualitest.p1", List.of(SLOT_A))));
    }

    /**
     * 前提：不同槽。
     * 期望：可同开。
     */
    @Test
    @Order(3)
    @DisplayName("不同槽可同开")
    void requireFree_differentSlots_ok() {
        assertDoesNotThrow(() ->
                UiSlotMutex.requireFree(
                        "qualitest.p2",
                        List.of(SLOT_B),
                        Map.of("qualitest.p1", List.of(SLOT_A))));
    }

    /**
     * 前提：说明书 uiSlots 含有效槽名。
     * 期望：slotsOf 原样返回。
     */
    @Test
    @Order(4)
    @DisplayName("slotsOf 读取 uiSlots")
    void slotsOf_readsUiSlots() {
        PluginManifest m = PluginManifest.builder()
                .pluginId("qualitest.x")
                .pluginVersion("0.1.0")
                .displayName("x")
                .uiSlots(List.of(SLOT_A))
                .build();
        assertEquals(List.of(SLOT_A), UiSlotMutex.slotsOf(m));
    }
}
