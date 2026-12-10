package com.qualitest.flow.context;

import com.alibaba.fastjson2.JSONObject;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 测 ExtractTargetPath：只认 name 完整路径。
 * 边界：合法 flow/env/asset、花括号、非完整路径无效。
 * 单跑：mvn test -DskipTests=false -pl qualitest-system -am -Dtest=ExtractTargetPathTest
 */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class ExtractTargetPathTest {

    /**
     * 前提：name 为 asset.adminAuth.token。
     * 期望：scope/relative/display 齐全且有效。
     */
    @Test
    @Order(1)
    @DisplayName("完整 name 路径可解析")
    void resolve_fullName_ok() {
        JSONObject row = new JSONObject();
        row.put("name", "asset.adminAuth.token");
        ExtractTargetPath.Resolved target = ExtractTargetPath.resolve(row);
        assertTrue(target.isValid());
        assertEquals("asset", target.scope());
        assertEquals("adminAuth.token", target.relativePath());
        assertEquals("asset.adminAuth.token", target.displayPath());
    }

    /**
     * 前提：name 缺少作用域前缀（如 token）。
     * 期望：解析无效。
     */
    @Test
    @Order(2)
    @DisplayName("非完整路径无效")
    void resolve_incompleteName_invalid() {
        JSONObject row = new JSONObject();
        row.put("name", "token");
        assertFalse(ExtractTargetPath.resolve(row).isValid());
    }

    /**
     * 前提：name 带一层 {{…}}。
     * 期望：剥括号后按完整路径解析。
     */
    @Test
    @Order(3)
    @DisplayName("花括号完整路径可解析")
    void parse_mustache_ok() {
        ExtractTargetPath.Resolved target = ExtractTargetPath.parse("{{flow.order.id}}");
        assertTrue(target.isValid());
        assertEquals("flow", target.scope());
        assertEquals("order.id", target.relativePath());
    }
}
