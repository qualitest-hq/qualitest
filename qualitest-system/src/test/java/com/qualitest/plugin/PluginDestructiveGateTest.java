package com.qualitest.plugin;

import com.qualitest.project.domain.TestProjectEnv;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 测 PluginDestructiveGate：环境破坏性总闸，是快照与破坏性能力共用的唯一判定。
 * 边界：allowDestructiveReset=1/0。
 * 单跑：mvn test -DskipTests=false -pl qualitest-system -am -Dtest=PluginDestructiveGateTest
 */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class PluginDestructiveGateTest {

    /**
     * 前提：allowDestructiveReset=1。
     * 期望：isAllowed=true。
     */
    @Test
    @Order(1)
    @DisplayName("总闸开启时允许")
    void isAllowed_flagEnabled() {
        TestProjectEnv env = TestProjectEnv.builder()
                .envUrl("http://localhost:8801")
                .allowDestructiveReset(1)
                .build();
        assertTrue(PluginDestructiveGate.isAllowed(env), "allowDestructiveReset=1 时应允许");
    }

    /**
     * 前提：allowDestructiveReset=0。
     * 期望：isAllowed=false。
     */
    @Test
    @Order(2)
    @DisplayName("总闸关闭时禁止")
    void isAllowed_flagDisabled() {
        TestProjectEnv env = TestProjectEnv.builder().allowDestructiveReset(0).build();
        assertFalse(PluginDestructiveGate.isAllowed(env), "allowDestructiveReset=0 时应禁止");
    }
}
