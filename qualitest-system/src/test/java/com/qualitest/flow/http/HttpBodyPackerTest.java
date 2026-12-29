package com.qualitest.flow.http;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 测 HttpBodyPacker：json / urlencoded 装箱与缺省 Content-Type。
 * 边界：GET 不装箱；urlencoded 禁用行跳过；调试装箱保留 {{…}}；无网络。
 * 单跑：mvn test -DskipTests=false -pl qualitest-system -am -Dtest=HttpBodyPackerTest
 */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class HttpBodyPackerTest {

    /**
     * 前提：POST urlencoded，一行含空格，一行禁用。
     * 期望：空格编成 +，禁用行不出现，Content-Type 为表单类型。
     */
    @Test
    @Order(1)
    @DisplayName("urlencoded 空格编成 +，禁用行跳过")
    void urlencoded_spaceAsPlus_skipDisabled() {
        HttpBodyPacker.PackedBody packed = HttpBodyPacker.pack(
                "POST",
                "x-www-form-urlencoded",
                null,
                List.of(
                        Map.of("name", "q", "value", "hello world", "_enabled", true),
                        Map.of("name", "skip", "value", "x", "_enabled", false)
                ),
                null,
                false);
        assertEquals("urlencoded", packed.kind());
        assertEquals("q=hello+world", packed.raw());
        assertEquals("application/x-www-form-urlencoded", packed.contentType());
    }

    /**
     * 前提：urlencoded 值含 {{asset.mobile}}，keepPlaceholders 为 true。
     * 期望：花括号片段原样保留。
     */
    @Test
    @Order(2)
    @DisplayName("调试装箱保留 urlencoded 占位符")
    void urlencoded_keepPlaceholders() {
        HttpBodyPacker.PackedBody packed = HttpBodyPacker.pack(
                "POST",
                "urlencoded",
                null,
                List.of(Map.of("name", "mobile", "value", "{{asset.mobile}}")),
                null,
                true);
        assertTrue(packed.raw().contains("{{asset.mobile}}"));
    }

    /**
     * 前提：GET 且 body.mode=json。
     * 期望：不装箱正文。
     */
    @Test
    @Order(3)
    @DisplayName("GET 不装箱正文")
    void get_skipsBody() {
        assertNull(HttpBodyPacker.pack("GET", "json", Map.of("a", 1), null, null, false));
    }

    /**
     * 前提：头里还没有 Content-Type，正文为 json。
     * 期望：写入 application/json。
     */
    @Test
    @Order(4)
    @DisplayName("缺 Content-Type 时写入缺省")
    void putDefaultContentType() {
        Map<String, String> headers = new LinkedHashMap<>();
        HttpBodyPacker.putDefaultContentType(headers, HttpBodyPacker.pack("POST", "json", Map.of("a", 1), null, null, false));
        assertEquals("application/json", headers.get("Content-Type"));
    }
}
