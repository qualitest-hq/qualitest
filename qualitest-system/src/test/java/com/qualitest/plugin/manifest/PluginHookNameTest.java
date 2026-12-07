package com.qualitest.plugin.manifest;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 测 PluginHookName：挂点名与说明书字面量的双向对应。
 *
 * 边界：未知名 / null 返回 null；前后空白容忍；大小写敏感。
 *
 * 单跑：mvn test -DskipTests=false -pl qualitest-system -am -Dtest=PluginHookNameTest
 */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class PluginHookNameTest {

    /**
     * 前提：每个枚举值的 code。
     * 期望：fromCode(code) 回到同一枚举值。
     */
    @Test
    @Order(1)
    @DisplayName("code 与枚举往返一致")
    void fromCode_roundTrip() {
        for (PluginHookName h : PluginHookName.values()) {
            assertEquals(h, PluginHookName.fromCode(h.code()));
        }
        assertEquals(PluginHookName.ON_CHECKPOINT, PluginHookName.fromCode(" onCheckpoint "));
    }

    /**
     * 前提：null、未知名、大小写不符。
     * 期望：均返回 null。
     */
    @Test
    @Order(2)
    @DisplayName("未知名返回 null")
    void fromCode_unknown() {
        assertNull(PluginHookName.fromCode(null));
        assertNull(PluginHookName.fromCode("onSomething"));
        assertNull(PluginHookName.fromCode("OnRunPrepare"));
    }

    /**
     * 前提：报错文案。
     * 期望：包含全部挂点名。
     */
    @Test
    @Order(3)
    @DisplayName("allowedLabel 列出全部挂点")
    void allowedLabel_listsAll() {
        String label = PluginHookName.allowedLabel();
        for (PluginHookName h : PluginHookName.values()) {
            assertTrue(label.contains(h.code()), h.code());
        }
    }
}
