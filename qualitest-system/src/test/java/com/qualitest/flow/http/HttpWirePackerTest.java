package com.qualitest.flow.http;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * HttpWirePacker 只做形态：不解析占位符。
 */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class HttpWirePackerTest {

    @Test
    @Order(1)
    @DisplayName("夹具里的 path、query、Cookie 形态")
    void packFixtureShapes() throws Exception {
        // 前提：http-wire-cases.json 的三则用例不含占位符
        JSONArray cases;
        try (InputStream in = getClass().getResourceAsStream("/flow/http-wire-cases.json")) {
            assertNotNull(in);
            cases = JSON.parseObject(new String(in.readAllBytes(), StandardCharsets.UTF_8)).getJSONArray("wireCases");
        }
        for (int i = 0; i < cases.size(); i++) {
            JSONObject c = cases.getJSONObject(i);
            JSONObject expect = c.getJSONObject("expect");
            HttpWirePacker.PackedHttpWire packed = HttpWirePacker.pack(
                    c.getString("baseUrl"),
                    c.getString("apiPath"),
                    toRows(c.getJSONArray("pathParams")),
                    toRows(c.getJSONArray("queryParams")),
                    new LinkedHashMap<>(),
                    toRows(c.getJSONArray("cookieRows")));
            String url = packed.fullUrl();
            for (Object part : expect.getJSONArray("urlContains")) {
                assertTrue(url.contains(String.valueOf(part)), c.getString("id") + " " + url);
            }
            JSONArray absent = expect.getJSONArray("urlNotContains");
            if (absent != null) {
                for (Object part : absent) {
                    assertFalse(url.contains(String.valueOf(part)), c.getString("id"));
                }
            }
            String cookie = packed.headers().get("Cookie");
            JSONArray cookieParts = expect.getJSONArray("cookieHeaderContains");
            if (cookieParts != null) {
                assertNotNull(cookie);
                for (Object part : cookieParts) {
                    assertTrue(cookie.contains(String.valueOf(part)));
                }
            }
        }
    }

    @Test
    @Order(2)
    @DisplayName("花括号原样留在 URL 里")
    void leavesPlaceholdersUntouched() {
        // 前提：path 值是未解析的占位符
        List<Map<String, Object>> path = List.of(Map.of("name", "id", "value", "{{orderId}}", "_enabled", true));
        // 期望：装箱不把花括号换成空，只做百分号编码
        HttpWirePacker.PackedHttpWire packed = HttpWirePacker.pack(
                "http://localhost:8801", "/orders/{id}", path, List.of(), Map.of(), List.of());
        assertTrue(packed.fullUrl().contains("%7B%7BorderId%7D%7D"));
    }

    private static List<Map<String, Object>> toRows(JSONArray array) {
        List<Map<String, Object>> rows = new ArrayList<>();
        if (array == null) {
            return rows;
        }
        for (int i = 0; i < array.size(); i++) {
            rows.add(new LinkedHashMap<>(array.getJSONObject(i)));
        }
        return rows;
    }
}
