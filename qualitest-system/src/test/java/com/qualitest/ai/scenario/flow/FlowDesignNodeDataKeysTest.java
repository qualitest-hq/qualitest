package com.qualitest.ai.scenario.flow;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 测节点 data 白名单剔除未知键。
 * 边界：http/assert/subflow 合法键保留；臆造键剔除；alwaysRun 与子流 inputs 可保留。
 * 单跑：mvn test -DskipTests=false -pl qualitest-system -am -Dtest=FlowDesignNodeDataKeysTest
 */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class FlowDesignNodeDataKeysTest {

    /**
     * 前提：http data 含 testProjectApiId 与 requestConfig。
     * 期望：剔除 requestConfig，保留 testProjectApiId。
     */
    @Test
    @Order(1)
    @DisplayName("http 剔除未知键 requestConfig")
    void stripUnknown_http_removesRequestConfig() {
        Map<String, Object> data = new HashMap<>();
        data.put("testProjectApiId", "1");
        data.put("requestConfig", Map.of("method", "POST"));
        List<String> removed = FlowDesignNodeDataKeys.stripUnknown("http", data);
        assertEquals(List.of("requestConfig"), removed);
        assertTrue(data.containsKey("testProjectApiId"));
        assertFalse(data.containsKey("requestConfig"));
    }

    /**
     * 前提：assert data 含 rules 与多余 foo。
     * 期望：剔除 foo。
     */
    @Test
    @Order(2)
    @DisplayName("assert 剔除未知键")
    void stripUnknown_assert_removesExtra() {
        Map<String, Object> data = new HashMap<>();
        data.put("rules", List.of());
        data.put("foo", 1);
        List<String> removed = FlowDesignNodeDataKeys.stripUnknown("assert", data);
        assertEquals(List.of("foo"), removed);
        assertTrue(data.containsKey("rules"));
    }

    /**
     * 前提：http data 含嵌套 successCheck 与顶层废弃 statusCheck、无关 requestConfig。
     * 期望：保留 successCheck，剔除 statusCheck 与 requestConfig；二者均属 LEGACY_FORBIDDEN。
     */
    @Test
    @Order(3)
    @DisplayName("http 剔除顶层 statusCheck 与未知键")
    void stripUnknown_http_dropsLegacyStatusCheck() {
        Map<String, Object> data = new HashMap<>();
        data.put("testProjectApiId", "1");
        data.put("statusCheck", Map.of("mode", "whitelist", "values", List.of(200, 401)));
        data.put("successCheck", Map.of(
                "status", Map.of("mode", "whitelist", "successValues", List.of(200, 401)),
                "bizCode", Map.of("mode", "off")));
        data.put("requestConfig", Map.of("method", "GET"));
        List<String> removed = FlowDesignNodeDataKeys.stripUnknown("http", data);
        assertEquals(List.of("requestConfig", "statusCheck"), removed);
        assertTrue(FlowDesignNodeDataKeys.isLegacyForbidden("statusCheck"));
        assertTrue(FlowDesignNodeDataKeys.isLegacyForbidden("requestConfig"));
        assertTrue(data.containsKey("successCheck"));
        assertFalse(data.containsKey("statusCheck"));
        assertFalse(data.containsKey("requestConfig"));
    }

    /**
     * 前提：subflow data 含 inputs/alwaysRun，以及臆造键与内嵌 graphJson。
     * 期望：保留 inputs/alwaysRun/subflowId，剔除未知键与 graphJson。
     */
    @Test
    @Order(4)
    @DisplayName("subflow 保留 inputs/alwaysRun，剔除未知键与 graphJson")
    void stripUnknown_subflow_keepsInputsAndAlwaysRun_stripsUnknown() {
        Map<String, Object> data = new HashMap<>();
        data.put("subflowId", "100");
        data.put("inputs", List.of(Map.of("name", "orderId", "value", "{{flow.orderId}}")));
        data.put("legacyFoo", List.of(Map.of("name", "token")));
        data.put("alwaysRun", true);
        data.put("legacyBar", List.of(Map.of("name", "token")));
        data.put("graphJson", "{\"nodes\":[]}");
        List<String> removed = FlowDesignNodeDataKeys.stripUnknown("subflow", data);
        assertTrue(removed.contains("legacyFoo"));
        assertTrue(removed.contains("legacyBar"));
        assertTrue(removed.contains("graphJson"));
        assertTrue(data.containsKey("inputs"));
        assertTrue(data.containsKey("subflowId"));
        assertFalse(data.containsKey("legacyFoo"));
        assertTrue(data.containsKey("alwaysRun"));
        assertFalse(data.containsKey("legacyBar"));
        assertFalse(data.containsKey("graphJson"));
    }

    /**
     * 前提：http data 含 alwaysRun。
     * 期望：保留 alwaysRun。
     */
    @Test
    @Order(5)
    @DisplayName("http 保留 alwaysRun")
    void stripUnknown_http_keepsAlwaysRun() {
        Map<String, Object> data = new HashMap<>();
        data.put("url", "https://example.com");
        data.put("alwaysRun", true);
        List<String> removed = FlowDesignNodeDataKeys.stripUnknown("http-external", data);
        assertTrue(removed.isEmpty());
        assertTrue(data.containsKey("alwaysRun"));
    }

    /**
     * 前提：http data 含废弃 requestBody。
     * 期望：不在白名单被剔除，且标记为 LEGACY_FORBIDDEN。
     */
    @Test
    @Order(6)
    @DisplayName("http 剔除废弃 requestBody")
    void stripUnknown_http_stripsRequestBody() {
        Map<String, Object> data = new HashMap<>();
        data.put("testProjectApiId", "1");
        data.put("requestBody", "{\"a\":1}");
        List<String> removed = FlowDesignNodeDataKeys.stripUnknown("http", data);
        assertEquals(List.of("requestBody"), removed);
        assertTrue(FlowDesignNodeDataKeys.isLegacyForbidden("requestBody"));
        assertFalse(data.containsKey("requestBody"));
    }

    /**
     * 前提：http data 含 apiName。
     * 期望：apiName 不在白名单，被剔除。
     */
    @Test
    @Order(7)
    @DisplayName("http 剔除历史 apiName")
    void stripUnknown_http_stripsApiName() {
        Map<String, Object> data = new HashMap<>();
        data.put("testProjectApiId", "1");
        data.put("apiName", "登录");
        List<String> removed = FlowDesignNodeDataKeys.stripUnknown("http", data);
        assertEquals(List.of("apiName"), removed);
        assertTrue(FlowDesignNodeDataKeys.isLegacyForbidden("apiName"));
        assertFalse(data.containsKey("apiName"));
    }

    /**
     * 前提：http data 含 cookies 与 snapshotBefore（画布可配）。
     * 期望：白名单保留，不被 strip。
     */
    @Test
    @Order(7)
    @DisplayName("http 剔除 cookies 并保留 snapshotBefore")
    void stripUnknown_http_stripsCookiesKeepsSnapshotBefore() {
        Map<String, Object> data = new HashMap<>();
        data.put("testProjectApiId", "1");
        data.put("cookies", List.of(Map.of("name", "sid", "value", "1")));
        data.put("snapshotBefore", true);
        List<String> removed = FlowDesignNodeDataKeys.stripUnknown("http", data);
        assertEquals(List.of("cookies"), removed);
        assertFalse(data.containsKey("cookies"));
        assertTrue(data.containsKey("snapshotBefore"));
    }

    /**
     * 前提：assert / delay 带 alwaysRun。
     * 期望：与 BooleanFieldRules 对齐，保留 alwaysRun。
     */
    @Test
    @Order(8)
    @DisplayName("assert/delay 保留 alwaysRun")
    void stripUnknown_assertAndDelay_keepAlwaysRun() {
        Map<String, Object> assertData = new HashMap<>();
        assertData.put("rules", List.of());
        assertData.put("alwaysRun", true);
        assertTrue(FlowDesignNodeDataKeys.stripUnknown("assert", assertData).isEmpty());
        assertTrue(assertData.containsKey("alwaysRun"));

        Map<String, Object> delayData = new HashMap<>();
        delayData.put("ms", 100);
        delayData.put("alwaysRun", true);
        assertTrue(FlowDesignNodeDataKeys.stripUnknown("delay", delayData).isEmpty());
        assertTrue(delayData.containsKey("alwaysRun"));
    }

    /**
     * 前提：input data 同时含现行键 hintText 与历史键 prompt。
     * 期望：白名单保留 hintText；prompt 不在白名单被剔除。
     */
    @Test
    @Order(9)
    @DisplayName("input 保留 hintText、剔除旧 prompt")
    void stripUnknown_input_keepsHintText_stripsPrompt() {
        Map<String, Object> data = new HashMap<>();
        data.put("fields", List.of());
        data.put("hintText", "请填写");
        data.put("prompt", "旧键");
        List<String> removed = FlowDesignNodeDataKeys.stripUnknown("input", data);
        assertTrue(removed.contains("prompt"));
        assertTrue(data.containsKey("hintText"));
        assertFalse(data.containsKey("prompt"));
    }

    /**
     * 前提：script data 含 timeoutMs。
     * 期望：AI 白名单不含 timeoutMs，该键被剔除（AI 提交路径不收脚本超时字段）。
     */
    @Test
    @Order(10)
    @DisplayName("script.timeoutMs 不在白名单被剔除")
    void stripUnknown_script_stripsTimeoutMs_intentional() {
        Map<String, Object> data = new HashMap<>();
        data.put("language", "js");
        data.put("source", "1");
        data.put("timeoutMs", 3000);
        List<String> removed = FlowDesignNodeDataKeys.stripUnknown("script", data);
        assertTrue(removed.contains("timeoutMs"));
        assertFalse(data.containsKey("timeoutMs"));
    }
}
