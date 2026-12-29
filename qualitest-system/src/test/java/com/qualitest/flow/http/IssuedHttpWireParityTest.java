package com.qualitest.flow.http;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.qualitest.api.params.DebugHttpForwardParams;
import com.qualitest.flow.context.FlowRunContext;
import com.qualitest.project.domain.TestProjectApi;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 测跑流发出前的装箱：参数行拼成 Cookie 头、path 与 query。
 * 边界：内存 API/节点；装箱用例来自 http-wire-cases.json；无网络。
 * 单跑：mvn test -DskipTests=false -pl qualitest-system -am -Dtest=IssuedHttpWireParityTest
 */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class IssuedHttpWireParityTest {

    /**
     * 前提：节点 requestValue.cookies 含两行。
     * 期望：合成单条 Cookie 头（name=value; …），不出现以 cookie 名为名的独立头。
     */
    @Test
    @Order(1)
    @DisplayName("Cookie 行合成单条 Cookie 头")
    void build_packsCookiesIntoCookieHeader() {
        TestProjectApi api = TestProjectApi.builder()
                .testProjectApiId(1L)
                .testProjectId(1L)
                .apiPath("/api/me")
                .requestConfig("""
                        {"method":"GET","queryParams":[],"pathParams":[],
                         "headerParams":[],"body":{"mode":"none"}}
                        """)
                .build();

        Map<String, Object> nodeData = new HashMap<>();
        nodeData.put("testProjectApiId", "1");
        nodeData.put("requestValue", Map.of(
                "cookies", Map.of("sid", "from-asset", "token", "abc"),
                "auth", Map.of("mode", "none")
        ));

        BuiltHttpRequest built = FlowHttpRequestBuilder.buildFromProject(
                FlowRunContext.builder().env(Map.of("baseUrl", "http://localhost:8801")).build(),
                api,
                nodeData);

        Map<String, String> headers = headerMap(built);
        assertTrue(headers.containsKey("Cookie") || headers.keySet().stream()
                .anyMatch(k -> k != null && k.equalsIgnoreCase("Cookie")));
        String cookie = headers.entrySet().stream()
                .filter(e -> e.getKey() != null && e.getKey().equalsIgnoreCase("Cookie"))
                .map(Map.Entry::getValue)
                .findFirst()
                .orElse("");
        assertTrue(cookie.contains("sid=from-asset"));
        assertTrue(cookie.contains("token=abc"));
        assertFalse(headers.containsKey("sid"));
        assertFalse(headers.containsKey("token"));
    }

    /**
     * 前提：path 参数值为含空格字符串。
     * 期望：URL path 使用 %20，不出现 +。
     */
    @Test
    @Order(2)
    @DisplayName("path 空格编码为 %20")
    void build_encodesPathSpaceAsPercent20() {
        TestProjectApi api = TestProjectApi.builder()
                .testProjectApiId(2L)
                .testProjectId(1L)
                .apiPath("/files/{name}")
                .requestConfig("""
                        {
                          "method":"GET",
                          "queryParams":[],
                          "pathParams":[{"name":"name","value":"a b","_enabled":true}],
                          "headerParams":[],
                          "body":{"mode":"none"}
                        }
                        """)
                .build();

        Map<String, Object> nodeData = new HashMap<>();
        nodeData.put("testProjectApiId", "2");
        nodeData.put("requestValue", Map.of("auth", Map.of("mode", "none")));

        BuiltHttpRequest built = FlowHttpRequestBuilder.buildFromProject(
                FlowRunContext.builder().env(Map.of("baseUrl", "http://localhost:8801")).build(),
                api,
                nodeData);

        assertTrue(built.getUrl().contains("/files/a%20b"));
        assertFalse(built.getUrl().contains("/files/a+b"));
    }

    /**
     * 前提：query 含有值与空值行。
     * 期望：仅发出有值参数。
     */
    @Test
    @Order(3)
    @DisplayName("空 query 不发出")
    void build_skipsBlankQueryLikeDebug() {
        TestProjectApi api = TestProjectApi.builder()
                .testProjectApiId(3L)
                .testProjectId(1L)
                .apiPath("/list")
                .requestConfig("""
                        {
                          "method":"GET",
                          "queryParams":[
                            {"name":"q","value":"hello world","_enabled":true},
                            {"name":"empty","value":"","_enabled":true}
                          ],
                          "pathParams":[],
                          "headerParams":[],
                          "body":{"mode":"none"}
                        }
                        """)
                .build();

        Map<String, Object> nodeData = new HashMap<>();
        nodeData.put("testProjectApiId", "3");
        nodeData.put("requestValue", Map.of("auth", Map.of("mode", "none")));

        BuiltHttpRequest built = FlowHttpRequestBuilder.buildFromProject(
                FlowRunContext.builder().env(Map.of("baseUrl", "http://localhost:8801")).build(),
                api,
                nodeData);

        assertTrue(built.getUrl().contains("q=hello%20world"));
        assertFalse(built.getUrl().contains("empty="));
    }

    /**
     * 前提：query 含结构中不存在的 extra，且禁用行 page。
     * 期望：issued 后 page 启用有值、extra 追加。
     */
    @Test
    @Order(4)
    @DisplayName("叠层：query 追加并重开禁用行")
    void overlay_appendsAndReenablesQuery() {
        TestProjectApi api = TestProjectApi.builder()
                .testProjectApiId(4L)
                .testProjectId(1L)
                .apiPath("/search")
                .requestConfig("""
                        {
                          "method":"GET",
                          "queryParams":[
                            {"name":"page","value":"","_enabled":false}
                          ],
                          "pathParams":[],
                          "headerParams":[],
                          "body":{"mode":"none"}
                        }
                        """)
                .build();

        Map<String, Object> nodeData = new HashMap<>();
        nodeData.put("testProjectApiId", "4");
        nodeData.put("requestValue", Map.of(
                "query", Map.of("page", "2", "extra", "x"),
                "auth", Map.of("mode", "none")
        ));

        BuiltHttpRequest built = FlowHttpRequestBuilder.buildFromProject(
                FlowRunContext.builder().env(Map.of("baseUrl", "http://localhost:8801")).build(),
                api,
                nodeData);

        assertTrue(built.getUrl().contains("page=2"));
        assertTrue(built.getUrl().contains("extra=x"));
    }

    /**
     * 前提：http-wire-cases.json 列出 Cookie / path / query 装箱用例。
     * 期望：跑流发出的 URL 含期望 query，Cookie 头等于该用例标明的合成结果。
     */
    @Test
    @Order(5)
    @DisplayName("装箱用例：URL 与 Cookie 头")
    void build_fixtureWireCases() throws Exception {
        JSONArray cases;
        try (InputStream in = getClass().getResourceAsStream("/flow/http-wire-cases.json")) {
            assertNotNull(in, "fixture /flow/http-wire-cases.json");
            JSONObject root = JSON.parseObject(new String(in.readAllBytes(), StandardCharsets.UTF_8));
            cases = root.getJSONArray("wireCases");
        }
        assertNotNull(cases);
        assertFalse(cases.isEmpty());

        for (int i = 0; i < cases.size(); i++) {
            JSONObject c = cases.getJSONObject(i);
            String id = c.getString("id");
            String baseUrl = c.getString("baseUrl");
            String apiPath = c.getString("apiPath");

            JSONObject requestConfig = new JSONObject();
            requestConfig.put("method", "GET");
            requestConfig.put("queryParams", c.getJSONArray("queryParams"));
            requestConfig.put("pathParams", c.getJSONArray("pathParams"));
            requestConfig.put("headerParams", new JSONArray());
            JSONObject body = new JSONObject();
            body.put("mode", "none");
            requestConfig.put("body", body);

            TestProjectApi api = TestProjectApi.builder()
                    .testProjectApiId(100L + i)
                    .testProjectId(1L)
                    .apiPath(apiPath)
                    .requestConfig(requestConfig.toJSONString())
                    .build();

            Map<String, Object> nodeData = new HashMap<>();
            nodeData.put("testProjectApiId", String.valueOf(100L + i));
            Map<String, Object> rv = new HashMap<>();
            rv.put("auth", Map.of("mode", "none"));
            JSONArray cookieRows = c.getJSONArray("cookieRows");
            if (cookieRows != null && !cookieRows.isEmpty()) {
                Map<String, Object> cookieBucket = new LinkedHashMap<>();
                for (int r = 0; r < cookieRows.size(); r++) {
                    JSONObject row = cookieRows.getJSONObject(r);
                    String name = row.getString("name");
                    if (name == null || name.isBlank()) {
                        continue;
                    }
                    cookieBucket.put(name, row.getString("value"));
                }
                if (!cookieBucket.isEmpty()) {
                    rv.put("cookies", cookieBucket);
                }
            }
            JSONArray pathParams = c.getJSONArray("pathParams");
            if (pathParams != null && !pathParams.isEmpty()) {
                Map<String, Object> pathBucket = new LinkedHashMap<>();
                for (int r = 0; r < pathParams.size(); r++) {
                    JSONObject row = pathParams.getJSONObject(r);
                    String name = row.getString("name");
                    if (name == null || name.isBlank()) {
                        continue;
                    }
                    pathBucket.put(name, row.getString("value"));
                }
                if (!pathBucket.isEmpty()) {
                    rv.put("path", pathBucket);
                }
            }
            JSONArray queryParams = c.getJSONArray("queryParams");
            if (queryParams != null && !queryParams.isEmpty()) {
                Map<String, Object> queryBucket = new LinkedHashMap<>();
                for (int r = 0; r < queryParams.size(); r++) {
                    JSONObject row = queryParams.getJSONObject(r);
                    String name = row.getString("name");
                    if (name == null || name.isBlank()) {
                        continue;
                    }
                    queryBucket.put(name, row.getString("value"));
                }
                if (!queryBucket.isEmpty()) {
                    rv.put("query", queryBucket);
                }
            }
            nodeData.put("requestValue", rv);

            BuiltHttpRequest built = FlowHttpRequestBuilder.buildFromProject(
                    FlowRunContext.builder().env(Map.of("baseUrl", baseUrl)).build(),
                    api,
                    nodeData);

            JSONObject expect = c.getJSONObject("expect");
            JSONArray urlContains = expect.getJSONArray("urlContains");
            if (urlContains != null) {
                for (int u = 0; u < urlContains.size(); u++) {
                    String frag = urlContains.getString(u);
                    assertTrue(built.getUrl().contains(frag),
                            "case " + id + ": url should contain " + frag + " actual=" + built.getUrl());
                }
            }
            JSONArray urlNotContains = expect.getJSONArray("urlNotContains");
            if (urlNotContains != null) {
                for (int u = 0; u < urlNotContains.size(); u++) {
                    String frag = urlNotContains.getString(u);
                    assertFalse(built.getUrl().contains(frag),
                            "case " + id + ": url should not contain " + frag + " actual=" + built.getUrl());
                }
            }

            Map<String, String> headers = headerMap(built);
            JSONArray cookieParts = expect.getJSONArray("cookieHeaderContains");
            if (cookieParts != null) {
                String cookie = headers.entrySet().stream()
                        .filter(e -> e.getKey() != null && e.getKey().equalsIgnoreCase("Cookie"))
                        .map(Map.Entry::getValue)
                        .findFirst()
                        .orElse("");
                for (int p = 0; p < cookieParts.size(); p++) {
                    String part = cookieParts.getString(p);
                    assertTrue(cookie.contains(part),
                            "case " + id + ": Cookie should contain " + part + " actual=" + cookie);
                }
            }
            JSONArray absent = expect.getJSONArray("headerKeysAbsent");
            if (absent != null) {
                for (int a = 0; a < absent.size(); a++) {
                    String key = absent.getString(a);
                    assertFalse(headers.containsKey(key),
                            "case " + id + ": header key should be absent: " + key);
                }
            }
        }
    }

    private static Map<String, String> headerMap(BuiltHttpRequest built) {
        assertNotNull(built.getForwardParams());
        List<DebugHttpForwardParams.HeaderPair> pairs = built.getForwardParams().getHeaders();
        Map<String, String> out = new HashMap<>();
        if (pairs == null) {
            return out;
        }
        for (DebugHttpForwardParams.HeaderPair p : pairs) {
            if (p != null && p.getName() != null) {
                out.put(p.getName(), p.getValue());
            }
        }
        return out;
    }
}
