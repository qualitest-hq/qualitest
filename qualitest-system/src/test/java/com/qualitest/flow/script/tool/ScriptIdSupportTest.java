package com.qualitest.flow.script.tool;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 测 ScriptIdSupport：uuid / snowflake / 定长随机串形态与长度门禁。
 * 边界：纯 Java，无 Graal。
 * 单跑：mvn test -DskipTests=false -pl qualitest-system -am -Dtest=ScriptIdSupportTest
 */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class ScriptIdSupportTest {

    /**
     * 前提：调用 uuid。
     * 期望：符合 UUID 标准字符串形态（含横线）。
     */
    @Test
    @Order(1)
    @DisplayName("uuid：带横线标准形态")
    void uuid_standardForm() {
        String id = ScriptIdSupport.uuid();
        assertTrue(id.matches(
                "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}"));
    }

    /**
     * 前提：调用 snowflake。
     * 期望：纯十进制数字串。
     */
    @Test
    @Order(2)
    @DisplayName("snowflake：十进制数字串")
    void snowflake_digitsOnly() {
        String id = ScriptIdSupport.snowflake();
        assertTrue(id.matches("\\d+"), id);
    }

    /**
     * 前提：randomHex(16)。
     * 期望：长度 16，仅小写 hex。
     */
    @Test
    @Order(3)
    @DisplayName("randomHex：定长小写 hex")
    void randomHex_lowercaseFixedLength() {
        String s = ScriptIdSupport.randomHex(16);
        assertEquals(16, s.length());
        assertTrue(s.matches("[0-9a-f]{16}"));
    }

    /**
     * 前提：randomAlnum(24)。
     * 期望：长度 24，仅字母数字。
     */
    @Test
    @Order(4)
    @DisplayName("randomAlnum：定长字母数字")
    void randomAlnum_fixedCharset() {
        String s = ScriptIdSupport.randomAlnum(24);
        assertEquals(24, s.length());
        assertTrue(s.matches("[0-9A-Za-z]{24}"));
    }

    /**
     * 前提：长度为 0 或超过上限。
     * 期望：抛 IllegalArgumentException。
     */
    @Test
    @Order(5)
    @DisplayName("定长：越界抛错")
    void random_outOfRangeThrows() {
        assertThrows(IllegalArgumentException.class, () -> ScriptIdSupport.randomHex(0));
        assertThrows(IllegalArgumentException.class,
                () -> ScriptIdSupport.randomAlnum(ScriptIdSupport.MAX_LENGTH + 1));
    }
}
