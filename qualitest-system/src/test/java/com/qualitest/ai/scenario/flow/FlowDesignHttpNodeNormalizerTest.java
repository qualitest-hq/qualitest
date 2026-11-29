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
    @DisplayName("requestBody 写入 requestValue.body，不落 requestConfig")
    void normalize_writesRequestBodyToRequestValue() {
        TestProjectApi api = TestProjectApi.builder()
                .testProjectApiId(2001L)
                .apiName("客户端用户登录")
                .apiPath("/api/account/auth/login")
                .requestConfig("""
                        {"configVersion":1,"body":{"mode":"json","json":{"example":{"mobile":"","password":""}}},"method":"POST","queryParams":[],"pathParams":[],"declaredHeaders":[]}
                        """)
                .build();

        Map<String, Object> data = new HashMap<>();
        data.put("callMode", "project");
        data.put("testProjectApiId", "2001");
        data.put("apiPath", "/api/account/auth/login");
        data.put("requestBody", "{\"mobile\":\"13800000001\",\"password\":\"Test@123456\"}");

        FlowDesignHttpNodeNormalizer.normalize(data, api);

        assertNull(data.get("requestBody"));
        assertNull(data.get("requestConfig"));
        assertNull(data.get("apiPath"));
        assertEquals("POST", data.get("httpMethod"));
        @SuppressWarnings("unchecked")
        Map<String, Object> rv = (Map<String, Object>) data.get("requestValue");
        assertTrue(rv.containsKey("body"));
        @SuppressWarnings("unchecked")
        Map<String, Object> successCheck = (Map<String, Object>) data.get("successCheck");
        assertEquals("inherit", successCheck.get("mode"));
    }

    @Test
    @Order(2)
    @DisplayName("requestValue.query 原样保留")
    void normalize_keepsRequestValueQuery() {
        TestProjectApi api = TestProjectApi.builder()
                .testProjectApiId(1L)
                .apiPath("/api/demo")
                .requestConfig("""
                        {"configVersion":1,"method":"GET","queryParams":[{"name":"mobile","type":"string"}],"pathParams":[],"declaredHeaders":[],"body":{"mode":"none"}}
                        """)
                .testValueConfig("""
                        {"request":{"query":{"mobile":"13900000000"}}}
                        """)
                .build();

        Map<String, Object> data = new HashMap<>();
        data.put("callMode", "project");
        data.put("testProjectApiId", "1");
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
                        {"configVersion":1,"method":"GET","queryParams":[{"name":"q","type":"string"}],"pathParams":[],"declaredHeaders":[],"body":{"mode":"none"}}
                        """)
                .testValueConfig("""
                        {"request":{"query":{"q":"hello"}}}
                        """)
                .build();

        Map<String, Object> data = new HashMap<>();
        data.put("callMode", "project");
        data.put("requestValue", Map.of("query", Map.of("q", "hello")));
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
    @DisplayName("extracts expr 转为 $. 表达式且不补 data")
    void normalize_extractsExprConvertedToJsonPathWithoutDataPrefix() {
        Map<String, Object> data = new HashMap<>();
        data.put("callMode", "project");
        data.put("extracts", List.of(Map.of("name", "mobile", "expr", "responses.mobile")));

        FlowDesignHttpNodeNormalizer.normalize(data, null);

        JSONArray extracts = (JSONArray) data.get("extracts");
        assertEquals(1, extracts.size());
        JSONObject row = extracts.getJSONObject(0);
        assertEquals("$.mobile", row.getString("expr"));
        assertEquals("body", row.getString("from"));
        assertEquals("flow", row.getString("scope"));
        assertEquals("mobile", row.getString("name"));
    }

    @Test
    @Order(5)
    @DisplayName("旧式提取表达式统一为 $. 路径")
    void normalizeExtractExprPath_handlesCommonPrefixes() {
        assertEquals("$.mobile", FlowDesignHttpNodeNormalizer.normalizeExtractExprPath("responses.mobile"));
        assertEquals("$.data.token", FlowDesignHttpNodeNormalizer.normalizeExtractExprPath("http.body.data.token"));
        assertEquals("$.token", FlowDesignHttpNodeNormalizer.normalizeExtractExprPath("$.token"));
    }

    @Test
    @Order(6)
    @DisplayName("提取路径保持原样不补 data")
    void normalizeExtracts_keepsExprUnchanged() {
        Map<String, Object> data = new HashMap<>();
        data.put("callMode", "project");
        data.put("extracts", List.of(
                Map.of("name", "adminToken", "expr", "$.token"),
                Map.of("name", "token", "expr", "$.data.token"),
                Map.of("name", "mobile", "expr", "$.mobile")
        ));

        FlowDesignHttpNodeNormalizer.normalizeExtracts(data);

        JSONArray extracts = (JSONArray) data.get("extracts");
        assertEquals("$.token", extracts.getJSONObject(0).getString("expr"));
        assertEquals("$.data.token", extracts.getJSONObject(1).getString("expr"));
        assertEquals("$.mobile", extracts.getJSONObject(2).getString("expr"));
    }

    @Test
    @Order(8)
    @DisplayName("normalizeExtracts 拆 dotted asset name")
    void normalizeExtracts_splitsDottedAssetName() {
        Map<String, Object> data = new HashMap<>();
        data.put("extracts", List.of(
                Map.of("scope", "asset", "name", "adminAuth.token", "from", "body", "expr", "$.data")
        ));

        FlowDesignHttpNodeNormalizer.normalizeExtracts(data);

        JSONArray extracts = (JSONArray) data.get("extracts");
        JSONObject row = extracts.getJSONObject(0);
        assertEquals("asset", row.getString("scope"));
        assertEquals("adminAuth", row.getString("entryKey"));
        assertEquals("token", row.getString("fieldPath"));
        assertEquals("token", row.getString("name"));
        assertEquals("$.data", row.getString("expr"));
    }

    @Test
    @Order(9)
    @DisplayName("external 模式默认 successCheck 为 off")
    void normalize_external_defaultsSuccessCheckOff() {
        Map<String, Object> data = new HashMap<>();
        data.put("callMode", "external");
        data.put("externalUrl", "https://example.com");

        FlowDesignHttpNodeNormalizer.normalize(data, null);

        @SuppressWarnings("unchecked")
        Map<String, Object> successCheck = (Map<String, Object>) data.get("successCheck");
        assertEquals("off", successCheck.get("mode"));
    }
}
