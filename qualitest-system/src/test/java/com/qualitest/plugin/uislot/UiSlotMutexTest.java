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
 * UI 槽互斥单测：同槽不同插件拒启用、同插件重开通过、不同槽可同开；
 * slotsOf 优先读手写 uiSlots，空 uiSlots 时按横幅 id 自动生成 flow.banner.{id}。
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
     * 前提：说明书已手写 uiSlots，同时 chrome.banner 也有 id。
     * 期望：slotsOf 只返回手写槽，不改用横幅自动槽。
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
                .ui(Map.of("chrome", Map.of("banner", Map.of("id", "ignored"))))
                .build();
        assertEquals(List.of(SLOT_A), UiSlotMutex.slotsOf(m));
    }

    /**
     * 前提：uiSlots 为空列表，chrome.banner 为单个对象且含 id。
     * 期望：自动生成 flow.banner.{id}。
     */
    @Test
    @Order(5)
    @DisplayName("slotsOf 空 uiSlots 时按 banner.id 自动补槽")
    void slotsOf_autoBannerWhenUiSlotsEmpty() {
        PluginManifest m = PluginManifest.builder()
                .pluginId("qualitest.x")
                .pluginVersion("0.1.0")
                .displayName("x")
                .uiSlots(List.of())
                .ui(Map.of("chrome", Map.of("banner", Map.of("id", "clock"))))
                .build();
        assertEquals(List.of("flow.banner.clock"), UiSlotMutex.slotsOf(m));
    }

    /**
     * 前提：未写 uiSlots，chrome.banner 为对象数组。
     * 期望：每个非空 banner.id 各生成一个 flow.banner.{id}。
     */
    @Test
    @Order(6)
    @DisplayName("slotsOf 支持 banner 数组")
    void slotsOf_autoBannerArray() {
        PluginManifest m = PluginManifest.builder()
                .pluginId("qualitest.x")
                .pluginVersion("0.1.0")
                .displayName("x")
                .ui(Map.of("chrome", Map.of("banner", List.of(
                        Map.of("id", "a"),
                        Map.of("id", "b")))))
                .build();
        assertEquals(List.of("flow.banner.a", "flow.banner.b"), UiSlotMutex.slotsOf(m));
    }
}
