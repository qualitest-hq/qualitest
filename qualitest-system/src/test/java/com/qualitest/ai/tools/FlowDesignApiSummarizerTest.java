package com.qualitest.ai.tools;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.qualitest.api.util.ApiConfigTestFixtures;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.TestMethodOrder;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 测 FlowDesignApiSummarizer：把 API request/response/测值配置压成 LLM 可读摘要，并建议 extracts。
 * 请求摘要含 query/path/header/cookieParams。
 * 边界：纯函数，不访问 DB。
 * 单跑：mvn test -DskipTests=false -pl qualitest-system -am -Dtest=FlowDesignApiSummarizerTest
 */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class FlowDesignApiSummarizerTest {

    /**
     * 前提：当前 requestConfig 含 queryParams 与 headerParams。
     * 期望：摘要含 page query 与声明头名称。
     */
    @Test
    @Order(1)
    @DisplayName("摘要含 query 与 headerParams")
    void summarizeRequest_readsQueryAndHeaderParams() {
        var out = FlowDesignApiSummarizer.summarizeRequest(
                "{\"method\":\"POST\",\"queryParams\":[{\"name\":\"page\"}],\"headerParams\":[{\"name\":\"Authorization\"}]}");
        assertEquals(1, out.getJSONArray("queryParams").size());
        assertEquals("page", out.getJSONArray("queryParams").getJSONObject(0).getString("name"));
        assertEquals(1, out.getJSONArray("headerParams").size());
        assertEquals("Authorization", out.getJSONArray("headerParams").getJSONObject(0).getString("name"));
        assertEquals(0, out.getJSONArray("cookieParams").size());
    }

    /**
     * 前提：query 带 type/pattern/maxLength/valuePreview。
     * 期望：摘要保留类型与约束，不含 enum。
     */
    @Test
    @Order(2)
    @DisplayName("保留类型与约束不含 enum")
    void summarizeRequest_includesTypeAndConstraints() {
        String requestConfig = """
                {"method":"GET","queryParams":[{"name":"mobile","type":"string","required":true,"pattern":"^1\\\\d{10}$","maxLength":11,"value":"{{asset.demo.mobile}}"}],"pathParams":[],"headerParams":[],"body":{"mode":"none","json":{"schema":null,"example":null}}}
                """;
        var out = FlowDesignApiSummarizer.summarizeRequest(requestConfig);
        JSONObject mobile = out.getJSONArray("queryParams").getJSONObject(0);
        assertEquals("string", mobile.getString("type"));
        assertEquals("^1\\d{10}$", mobile.getString("pattern"));
        assertEquals(11, mobile.getIntValue("maxLength"));
        assertEquals("{{asset.demo.mobile}}", mobile.getString("valuePreview"));
        assertFalse(mobile.containsKey("enum"));
    }

    /**
     * 前提：body 为 x-www-form-urlencoded，含 page。
     * 期望：bodyParams 含 page。
     */
    @Test
    @Order(3)
    @DisplayName("读出 urlencoded bodyParams")
    void summarizeRequest_readsUrlencodedBodyParams() {
        String requestConfig = """
                {"method":"POST","queryParams":[],"pathParams":[],"headerParams":[],"body":{"mode":"x-www-form-urlencoded","urlencoded":[{"name":"page","required":true}]}}
                """;
        var out = FlowDesignApiSummarizer.summarizeRequest(requestConfig);
        assertEquals(1, out.getJSONArray("bodyParams").size());
        assertEquals("page", out.getJSONArray("bodyParams").getJSONObject(0).getString("name"));
    }

    /**
     * 前提：json body schema 含嵌套 user.mobile。
     * 期望：bodySchemaLeaves 压成 path=user.mobile。
     */
    @Test
    @Order(4)
    @DisplayName("body schema 压成叶子路径")
    void summarizeRequest_bodySchemaLeaves() {
        String requestConfig = """
                {"method":"POST","queryParams":[],"pathParams":[],"headerParams":[],"body":{"mode":"json","json":{"schema":{"type":"object","properties":{"user":{"type":"object","properties":{"mobile":{"type":"string","pattern":"^1"}}}}},"example":null}}}
                """;
        var out = FlowDesignApiSummarizer.summarizeRequest(requestConfig);
        JSONArray leaves = out.getJSONArray("bodySchemaLeaves");
        assertEquals(1, leaves.size());
        assertEquals("user.mobile", leaves.getJSONObject(0).getString("path"));
        assertEquals("string", leaves.getJSONObject(0).getString("type"));
        assertEquals("^1", leaves.getJSONObject(0).getString("pattern"));
    }

    /**
     * 前提：当前 responseConfig 含 code schema。
     * 期望：优先读出 code=integer。
     */
    @Test
    @Order(5)
    @DisplayName("responseConfig 优先读 schema leaves")
    void summarizeResponse_prefersResponsesSchemaLeaves() {
        var out = FlowDesignApiSummarizer.summarizeResponse(ApiConfigTestFixtures.RESPONSE_WITH_CODE_SCHEMA);
        assertFalse(out.isEmpty());
        assertEquals("integer", out.getString("code"));
    }

    /**
     * 前提：非当前 responseConfig 形状的裸 JSON Schema。
     * 期望：摘要为空。
     */
    @Test
    @Order(6)
    @DisplayName("非当前形状摘要为空")
    void summarizeResponse_ignoresNonCurrentShape() {
        var out = FlowDesignApiSummarizer.summarizeResponse("{\"type\":\"object\",\"properties\":{\"code\":{\"type\":\"integer\"}}}");
        assertTrue(out.isEmpty());
    }

    /**
     * 前提：测值配置含 query / body / response examples。
     * 期望：摘要带出 mobile 默认值、body 预览、exampleId。
     */
    @Test
    @Order(7)
    @DisplayName("测值配置带出默认值与示例")
    void summarizeRequestValue_readsFourBuckets() {
        String rv = """
                {"query":{"mobile":"{{asset.demo.mobile}}"},"body":"{\\"a\\":1}"}
                """;
        String respV = """
                {"examples":{"resp-1":{"ok":true}}}
                """;
        var out = FlowDesignApiSummarizer.summarizeRequestValue(rv);
        assertEquals(1, out.getJSONArray("params").size());
        assertEquals("mobile", out.getJSONArray("params").getJSONObject(0).getString("name"));
        assertEquals("query", out.getJSONArray("params").getJSONObject(0).getString("bucket"));
        assertTrue(out.getString("body").contains("a"));
        assertEquals("resp-1",
                FlowDesignApiSummarizer.summarizeResponseExampleIds(respV).getString(0));
    }

    /**
     * data 为 array 时，叶路径写成 data[*].quantity，不会出现 data.items.quantity。
     */
    @Test
    @Order(8)
    @DisplayName("数组响应用 data[*] 叶路径")
    void summarizeResponse_arrayUsesStarIndexNotItemsKeyword() {
        String responseConfig = """
                {"responses":[{"schema":{"type":"object","properties":{
                  "code":{"type":"integer"},
                  "data":{"type":"array","items":{"type":"object","properties":{
                    "cartId":{"type":"string"},
                    "quantity":{"type":"integer"}
                  }}}
                }}}]}
                """;
        var out = FlowDesignApiSummarizer.summarizeResponse(responseConfig);
        assertEquals("integer", out.getString("data[*].quantity"));
        assertEquals("string", out.getString("data[*].cartId"));
        assertFalse(out.containsKey("data.items.quantity"));
        assertFalse(out.containsKey("data.items.cartId"));
    }

    /**
     * 前提：schema 在对象级 required 数组标了 name，字段节点上没有 required 布尔。
     * 期望：叶子 path=name 带 required=true；note 不标必填。
     */
    @Test
    @Order(9)
    @DisplayName("对象级 required 数组标到叶子")
    void summarizeRequest_objectRequiredArrayMarksLeaf() {
        String requestConfig = """
                {"method":"POST","queryParams":[],"pathParams":[],"headerParams":[],"body":{"mode":"json","json":{"schema":{"type":"object","required":["name"],"properties":{"name":{"type":"string"},"note":{"type":"string"}}},"example":null}}}
                """;
        var out = FlowDesignApiSummarizer.summarizeRequest(requestConfig);
        JSONArray leaves = out.getJSONArray("bodySchemaLeaves");
        assertEquals(2, leaves.size());
        JSONObject name = null;
        JSONObject note = null;
        for (int i = 0; i < leaves.size(); i++) {
            JSONObject leaf = leaves.getJSONObject(i);
            if ("name".equals(leaf.getString("path"))) {
                name = leaf;
            }
            if ("note".equals(leaf.getString("path"))) {
                note = leaf;
            }
        }
        assertNotNull(name);
        assertNotNull(note);
        assertTrue(Boolean.TRUE.equals(name.getBoolean("required")));
        assertFalse(Boolean.TRUE.equals(note.getBoolean("required")));
    }

    /**
     * 前提：requestConfig 含 cookieParams。
     * 期望：摘要 cookieParams 含 SESSION。
     */
    @Test
    @Order(10)
    @DisplayName("摘要含 cookieParams")
    void summarizeRequest_readsCookieParams() {
        var out = FlowDesignApiSummarizer.summarizeRequest(
                "{\"method\":\"GET\",\"queryParams\":[],\"pathParams\":[],\"headerParams\":[],\"cookieParams\":[{\"name\":\"SESSION\"}]}");
        assertEquals(1, out.getJSONArray("cookieParams").size());
        assertEquals("SESSION", out.getJSONArray("cookieParams").getJSONObject(0).getString("name"));
    }
}
