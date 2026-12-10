package com.qualitest.api.util;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 测值剥离：结构里的 value / example 应进测值列，结构侧不再保留。
 */
class ApiTestValuePeelSupportTest {

    @Test
    @DisplayName("参数 value 与 body example 进 request_value，结构侧删掉")
    void peelRequestValues() throws Exception {
        String request = """
                {"method":"POST",
                 "queryParams":[{"name":"q","value":"hello","type":"string"}],
                 "body":{"mode":"json","json":{"schema":{"type":"object"},"example":{"u":"a"}}}}
                """;
        ApiTestValuePeelSupport.PeelResult r = ApiTestValuePeelSupport.peel(request, "{}", null, null);
        JsonNode req = ApiConfigJsonSupport.readTree(r.getRequestConfig());
        assertFalse(req.path("queryParams").path(0).has("value"));
        assertFalse(req.path("body").path("json").has("example"));
        JsonNode rv = ApiConfigJsonSupport.readTree(r.getRequestValue());
        assertEquals("hello", rv.path("query").path("q").asText());
        assertEquals("a", rv.path("body").path("u").asText());
    }

    @Test
    @DisplayName("模板预制口带值结构拆进 requestValue")
    void peelTemplateApisKeepsStructureClean() throws Exception {
        String raw = """
                [{"apiName":"列表","apiPath":"/list","requestConfig":
                  {"queryParams":[{"name":"q","value":"1","type":"string"}]}}]
                """;
        String out = ApiTestValuePeelSupport.peelTemplateApisJson(raw);
        JsonNode api = ApiConfigJsonSupport.readTree(out).get(0);
        assertFalse(api.path("requestConfig").path("queryParams").path(0).has("value"));
        assertEquals("1", api.path("requestValue").path("query").path("q").asText());
    }

    @Test
    @DisplayName("响应 example 进 response_value.examples，结构侧删掉")
    void peelResponseExamples() throws Exception {
        String response = """
                {"responses":[
                  {"id":"resp-ok","name":"成功","httpStatus":200,"contentType":"json",
                   "schema":{"type":"object"},"example":{"code":200}}
                ]}
                """;
        ApiTestValuePeelSupport.PeelResult r = ApiTestValuePeelSupport.peel("{}", response, null, null);
        JsonNode resp = ApiConfigJsonSupport.readTree(r.getResponseConfig());
        assertFalse(resp.path("responses").path(0).has("example"));
        JsonNode respVal = ApiConfigJsonSupport.readTree(r.getResponseValue());
        assertEquals(200, respVal.path("examples").path("resp-ok").path("code").asInt());
        assertTrue(r.getRequestConfig().equals("{}") || r.getRequestConfig().contains("{"));
    }
}