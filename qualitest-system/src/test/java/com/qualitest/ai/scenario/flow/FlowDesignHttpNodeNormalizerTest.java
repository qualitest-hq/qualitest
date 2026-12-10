package com.qualitest.ai.scenario.flow;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.qualitest.project.domain.TestProjectApi;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 测 FlowDesignHttpNodeNormalizer：HTTP 节点测值落 requestValue、extracts 规范化。
 * 边界：requestBody、四桶、提取路径、external。
 * 单跑：mvn test -DskipTests=false -pl qualitest-system -am -Dtest=FlowDesignHttpNodeNormalizerTest
 */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class FlowDesignHttpNodeNormalizerTest {

    @Test
    @Order(1)
    @DisplayName("requestBody 不并入 requestValue，规范后剔除")
    void normalize_dropsRequestBodyWithoutMerge() {
        TestProjectApi api = TestProjectApi.builder()
                .testProjectApiId(2001L)
                .apiName("客户端用户登录")
                .apiPath("/api/account/auth/login")
                .requestConfig("""
                        {"body":{"mode":"json","json":{"example":{"mobile":"","password":""}}},"method":"POST","queryParams":[],"pathParams":[],"headerParams":[]}
                        """)
                .build();

        Map<String, Object> data = new HashMap<>();        data.put("testProjectApiId", "2001");
        data.put("apiName", "客户端用户登录");
        data.put("apiPath", "/api/account/auth/login");
        data.put("requestBody", "{\"mobile\":\"13800000001\",\"password\":\"Test@123456\"}");

        FlowDesignHttpNodeNormalizer.normalize(data, api);

        assertNull(data.get("requestBody"));
        assertNull(data.get("requestConfig"));
        assertNull(data.get("apiName"));
        assertNull(data.get("apiPath"));
        assertNull(data.get("httpMethod"));
        @SuppressWarnings("unchecked")
        Map<String, Object> rv = (Map<String, Object>) data.get("requestValue");
        assertTrue(rv == null || !String.valueOf(rv.get("body")).contains("Test@123456"));
        @SuppressWarnings("unchecked")
        Map<String, Object> successCheck = (Map<String, Object>) data.get("successCheck");
        Map<String, Object> bizCode = (Map<String, Object>) successCheck.get("bizCode");
        assertEquals("inherit", bizCode.get("mode"));
    }

    @Test
    @Order(2)
    @DisplayName("requestValue.query 原样保留")
    void normalize_keepsRequestValueQuery() {
        TestProjectApi api = TestProjectApi.builder()
                .testProjectApiId(1L)
                .apiPath("/api/demo")
                .requestConfig("""
                        {"method":"GET","queryParams":[{"name":"mobile","type":"string"}],"pathParams":[],"headerParams":[],"body":{"mode":"none"}}
                        """)
                .requestValue("""
                        {"query":{"mobile":"13900000000"}}
                        """)
                .build();

        Map<String, Object> data = new HashMap<>();        data.put("testProjectApiId", "1");
        data.put("requestValue", Map.of("query", Map.of("mobile", "{{flow.mobile}}")));
        data.put("requestConfig", Map.of("method", "GET"));

        FlowDesignHttpNodeNormalizer.normalize(data, api);

        assertNull(data.get("requestConfig"));
        @SuppressWarnings("unchecked")
        Map<String, Object> rv = (Map<String, Object>) data.get("requestValue");
        @SuppressWarnings("unchecked")
        Map<String, Object> query = (Map<String, Object>) rv.get("query");
        assertEquals("{{flow.mobile}}", query.get("mobile"));
    }

    @Test
    @Order(3)
    @DisplayName("与资产默认相同仍落整份 requestValue")
    void normalize_sameAsAssetDefaults_keepsFullRequestValue() {
        TestProjectApi api = TestProjectApi.builder()
                .testProjectApiId(1L)
                .apiPath("/api/demo")
                .requestConfig("""
                        {"method":"GET","queryParams":[{"name":"q","type":"string"}],"pathParams":[],"headerParams":[],"body":{"mode":"none"}}
                        """)
                .requestValue("""
                        {"query":{"q":"hello"}}
                        """)
                .build();

        Map<String, Object> data = new HashMap<>();        data.put("requestValue", Map.of("query", Map.of("q", "hello")));
        data.put("requestConfig", Map.of("queryParams", List.of(Map.of("name", "q", "value", "hello"))));

        FlowDesignHttpNodeNormalizer.normalize(data, api);

        assertNull(data.get("requestConfig"));
        @SuppressWarnings("unchecked")
        Map<String, Object> rv = (Map<String, Object>) data.get("requestValue");
        @SuppressWarnings("unchecked")
        Map<String, Object> query = (Map<String, Object>) rv.get("query");
        assertEquals("hello", query.get("q"));
    }

    @Test
    @Order(4)
    @DisplayName("extracts expr 原样保留，非 $ 开头交给图校验报错")
    void normalize_extractsKeepsNonJsonPathExpr() {
        Map<String, Object> data = new HashMap<>();        data.put("extracts", List.of(Map.of("name", "flow.mobile", "expr", "responses.mobile")));

        FlowDesignHttpNodeNormalizer.normalize(data, null);

        JSONArray extracts = (JSONArray) data.get("extracts");
        assertEquals(1, extracts.size());
        JSONObject row = extracts.getJSONObject(0);
        assertEquals("responses.mobile", row.getString("expr"));
        assertEquals("body", row.getString("from"));
        assertEquals("flow.mobile", row.getString("name"));
        assertEquals(3, row.size());
    }

    @Test
    @Order(6)
    @DisplayName("提取路径保持原样不补 data")
    void normalizeExtracts_keepsExprUnchanged() {
        Map<String, Object> data = new HashMap<>();        data.put("extracts", List.of(
                Map.of("name", "flow.adminToken", "expr", "$.token"),
                Map.of("name", "flow.token", "expr", "$.data.token"),
                Map.of("name", "flow.mobile", "expr", "$.mobile")
        ));

        FlowDesignHttpNodeNormalizer.normalizeExtracts(data);

        JSONArray extracts = (JSONArray) data.get("extracts");
        assertEquals(3, extracts.size());
        assertEquals("$.token", extracts.getJSONObject(0).getString("expr"));
        assertEquals("$.data.token", extracts.getJSONObject(1).getString("expr"));
        assertEquals("$.mobile", extracts.getJSONObject(2).getString("expr"));
    }

    @Test
    @Order(8)
    @DisplayName("normalizeExtracts 仅保留完整路径 name")
    void normalizeExtracts_keepsFullAssetPath() {
        Map<String, Object> data = new HashMap<>();
        data.put("extracts", List.of(
                Map.of("name", "asset.adminAuth.token", "from", "body", "expr", "$.data")
        ));

        FlowDesignHttpNodeNormalizer.normalizeExtracts(data);

        JSONArray extracts = (JSONArray) data.get("extracts");
        JSONObject row = extracts.getJSONObject(0);
        assertEquals("asset.adminAuth.token", row.getString("name"));
        assertEquals("$.data", row.getString("expr"));
        assertEquals("body", row.getString("from"));
        assertEquals(3, row.size());
    }

    /**
     * 前提：extract 的 name 不是完整路径。
     * 期望：整行丢弃。
     */
    @Test
    @Order(10)
    @DisplayName("normalizeExtracts 丢弃非完整路径行")
    void normalizeExtracts_dropsIncompleteName() {
        Map<String, Object> data = new HashMap<>();
        data.put("extracts", List.of(
                Map.of("name", "token", "from", "body", "expr", "$.data.token")
        ));

        FlowDesignHttpNodeNormalizer.normalizeExtracts(data);

        JSONArray extracts = (JSONArray) data.get("extracts");
        assertEquals(0, extracts.size());
    }

    @Test
    @Order(9)
    @DisplayName("http-external 默认 successCheck 为 off")
    void normalize_httpExternal_defaultsSuccessCheckOff() {
        Map<String, Object> data = new HashMap<>();
        data.put("url", "https://example.com");
        data.put("method", "GET");

        FlowDesignHttpNodeNormalizer.normalize("http-external", data, null, null);

        @SuppressWarnings("unchecked")
        Map<String, Object> successCheck = (Map<String, Object>) data.get("successCheck");
        Map<String, Object> bizCode = (Map<String, Object>) successCheck.get("bizCode");
        assertEquals("off", bizCode.get("mode"));
    }
}
