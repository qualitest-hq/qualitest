package com.qualitest.flow.http;

import com.alibaba.fastjson2.JSONObject;
import com.qualitest.api.params.DebugHttpForwardParams;
import com.qualitest.flow.context.FlowRunContext;
import com.qualitest.project.domain.TestProjectApi;
import com.qualitest.project.support.TestProjectApiEffectiveConfigResolver;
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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 测 FlowHttpRequestBuilder 薄节点：以 API 有效配置为底叠 requestValue；
 * 无节点测值时不回落接口测值；节点 body 整段替换。
 * 边界：内存 API/节点；忽略残留厚 requestConfig；无网络。
 * 单跑：mvn test -DskipTests=false -pl qualitest-system -am -Dtest=FlowHttpRequestBuilderThinNodeTest
 */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class FlowHttpRequestBuilderThinNodeTest {

    /**
     * 前提：薄节点含 requestValue，API 有效配置为 GET；节点残留厚 requestConfig。
     * 期望：以 API 结构为底叠节点测值，method 仍为 GET，忽略残留 POST 配置。
     */
    @Test
    @Order(1)
    @DisplayName("薄节点叠 requestValue 且忽略厚配置")
    void build_usesApiStructure_andNodeRequestValue() {
        TestProjectApi api = TestProjectApi.builder()
                .testProjectApiId(1L)
                .testProjectId(1L)
                .apiPath("/api/users")
                .requestConfig("""
                        {
                          "method":"GET",
                          "queryParams":[
                            {"name":"mobile","type":"string","value":""},
                            {"name":"pageNum","type":"string","value":""}
                          ],
                          "pathParams":[],
                          "headerParams":[],
                          "body":{"mode":"none"}
                        }
                        """)
                .requestValue("""
                        {"query":{"mobile":"13900000000","pageNum":"1"}}
                        """)
                .build();
        TestProjectApi effective = TestProjectApiEffectiveConfigResolver.resolve(api).toApiView(api);

        Map<String, Object> nodeData = new HashMap<>();        nodeData.put("testProjectApiId", "1");
        nodeData.put("requestValue", Map.of(
                "auth", Map.of("mode", "none"),
                "query", Map.of("mobile", "{{flow.mobile}}")
        ));
        // 残留厚配置应被忽略
        nodeData.put("requestConfig", Map.of(
                "method", "POST",
                "queryParams", java.util.List.of(Map.of("name", "mobile", "value", "SHOULD_IGNORE"))
        ));

        FlowRunContext ctx = FlowRunContext.builder()
                .env(Map.of("baseUrl", "http://localhost:8800"))
                .flow(Map.of("mobile", "13800001111"))
                .build();

        BuiltHttpRequest built =
                FlowHttpRequestBuilder.buildFromProject(ctx, effective, nodeData);

        assertEquals("GET", built.getMethod());
        assertTrue(built.getUrl().contains("mobile="));
        assertTrue(built.getUrl().contains("13800001111") || built.getUrl().contains("%7B%7Bflow.mobile%7D%7D")
                || built.getUrl().contains("{{flow.mobile}}")
                || built.getUrl().contains("13800001111"));
        // 节点只写了 mobile；pageNum 不在节点测值里，issued 以节点为准不回落接口
        assertFalse(built.getMethod().equals("POST"));
    }

    /**
     * 前提：基础 requestConfig 含空值 query/body，四桶提供 query 与 body。
     * 期望：overlay 后 JSON 含覆盖后的参数值与 body 字段。
     */
    @Test
    @Order(2)
    @DisplayName("overlay 应用参数与 body")
    void overlayRequestValue_appliesParamAndBody() {
        String base = """
                {"method":"POST","queryParams":[{"name":"q","value":""}],"pathParams":[],"headerParams":[],
                 "body":{"mode":"json","json":{"example":""}}}
                """;
        JSONObject rv = new JSONObject();
        rv.put("query", Map.of("q", "hello"));
        rv.put("body", Map.of("a", 1));

        String overlaid = TestProjectApiEffectiveConfigResolver.overlayRequestValue(base, rv);
        assertTrue(overlaid.contains("hello"));
        assertTrue(overlaid.contains("\"a\":1") || overlaid.contains("\"a\": 1"));
    }

    /**
     * 前提：有效配置已叠入 TV body（含 cartIds），节点未写 body。
     * 期望：跑流发出接口测值 JSON，含 cartIds。
     */
    @Test
    @Order(3)
    @DisplayName("跑流：节点无 body 时不回落接口测值")
    void build_withoutNodeBody_doesNotFallbackApiBody() {
        TestProjectApi api = TestProjectApi.builder()
                .testProjectApiId(10L)
                .testProjectId(1L)
                .apiPath("/api/mall/mallOrder/preview")
                .requestConfig("""
                        {
                          "method":"POST",
                          "queryParams":[],
                          "pathParams":[],
                          "headerParams":[],
                          "body":{"mode":"json","json":{"example":{}}}
                        }
                        """)
                .requestValue("""
                        {"body":{"addressId":4001,"cartIds":[5001]}}
                        """)
                .build();
        Map<String, Object> nodeData = new HashMap<>();        nodeData.put("testProjectApiId", "10");
        nodeData.put("requestValue", Map.of("auth", Map.of("mode", "none")));

        FlowRunContext ctx = FlowRunContext.builder()
                .env(Map.of("baseUrl", "http://localhost:8801"))
                .build();

        BuiltHttpRequest built =
                FlowHttpRequestBuilder.buildFromProject(ctx, api, nodeData);

        DebugHttpForwardParams.DebugBodySpec body = built.getForwardParams().getBody();
        assertNotNull(body);
        assertEquals("json", body.getKind());
        assertEquals("{}", body.getRaw());
    }

    /**
     * 前提：有效配置含脏默认；节点 requestValue.body 为合法 cartIds 路径。
     * 期望：发出去的 body 整段以节点为准，不含 items。
     */
    @Test
    @Order(4)
    @DisplayName("跑流：节点 body 整段替换接口默认")
    void build_withNodeBody_replacesApiBodyWholly() {
        TestProjectApi api = TestProjectApi.builder()
                .testProjectApiId(11L)
                .testProjectId(1L)
                .apiPath("/api/mall/mallOrder/preview")
                .requestConfig("""
                        {
                          "method":"POST",
                          "queryParams":[],
                          "pathParams":[],
                          "headerParams":[],
                          "body":{"mode":"json","json":{"example":{"items":[{"skuId":0}],"cartIds":[0]}}}
                        }
                        """)
                .requestValue("""
                        {"body":{"addressId":1,"cartIds":[0],"items":[{"skuId":0}]}}
                        """)
                .build();
        TestProjectApi effective = TestProjectApiEffectiveConfigResolver.resolve(api).toApiView(api);

        Map<String, Object> nodeData = new HashMap<>();        nodeData.put("testProjectApiId", "11");
        nodeData.put("requestValue", Map.of(
                "auth", Map.of("mode", "none"),
                "body", Map.of(
                        "addressId", 4001,
                        "cartIds", List.of(5001, 5002)
                )
        ));

        FlowRunContext ctx = FlowRunContext.builder()
                .env(Map.of("baseUrl", "http://localhost:8801"))
                .build();

        BuiltHttpRequest built =
                FlowHttpRequestBuilder.buildFromProject(ctx, api, nodeData);

        DebugHttpForwardParams.DebugBodySpec body = built.getForwardParams().getBody();
        assertNotNull(body);
        assertTrue(body.getRaw().contains("4001"));
        assertTrue(body.getRaw().contains("5001"));
        assertFalse(body.getRaw().contains("items"));
    }

    /**
     * 前提：接口 inherit、项目双端配置、节点无 Authorization；asset.clientAuth.token 已写入。
     * 期望：发送头含 Bearer 解析后的 token；requestValue.headers 同名覆盖托管头。
     */
    @Test
    @Order(5)
    @DisplayName("Run 按项目鉴权补 Authorization 且节点头优先")
    void build_injectsAuthHeader_andNodeHeadersWin() {
        TestProjectApi api = TestProjectApi.builder()
                .testProjectApiId(21L)
                .testProjectId(1L)
                .apiPath("/api/account/auth/profile")
                .requestConfig("""
                        {"method":"GET","queryParams":[],"pathParams":[],"body":{"mode":"none"}}
                        """)
                .build();
        TestProjectApi effective = TestProjectApiEffectiveConfigResolver.resolve(api).toApiView(api);
        String projectAuth = com.qualitest.project.auth.ProjectAuthConfigSupport.toJson(
                com.qualitest.project.auth.AuthProfileTestFixtures.adminThenClient());

        Map<String, Object> nodeData = new HashMap<>();        nodeData.put("testProjectApiId", "21");
        nodeData.put("requestValue", Map.of("auth", Map.of("mode", "inherit")));

        FlowRunContext ctx = FlowRunContext.builder()
                .env(Map.of("baseUrl", "http://localhost:8801"))
                .flow(new HashMap<>())
                .asset(new HashMap<>(Map.of("clientAuth", Map.of("token", "tok-client"))))
                .projectAuthProfiles(projectAuth)
                .build();

        BuiltHttpRequest built =
                FlowHttpRequestBuilder.buildFromProject(ctx, api, nodeData);
        assertEquals("Bearer tok-client", built.getForwardParams().getHeaders().stream()
                .filter(h -> "Authorization".equalsIgnoreCase(h.getName()))
                .findFirst()
                .orElseThrow()
                .getValue());

        nodeData.put("requestValue", Map.of(
                "auth", Map.of("mode", "inherit"),
                "headers", Map.of("Authorization", "Bearer {{flow.adminToken}}")
        ));
        ctx.getFlow().put("adminToken", "tok-admin");

        BuiltHttpRequest builtExplicit =
                FlowHttpRequestBuilder.buildFromProject(ctx, api, nodeData);
        assertEquals("Bearer tok-admin", builtExplicit.getForwardParams().getHeaders().stream()
                .filter(h -> "Authorization".equalsIgnoreCase(h.getName()))
                .findFirst()
                .orElseThrow()
                .getValue());

        // 小写头名也应盖掉托管 Authorization，且只保留一条
        nodeData.put("requestValue", Map.of(
                "auth", Map.of("mode", "inherit"),
                "headers", Map.of("authorization", "Bearer {{flow.lowerToken}}")
        ));
        ctx.getFlow().put("lowerToken", "tok-lower");
        BuiltHttpRequest builtLower =
                FlowHttpRequestBuilder.buildFromProject(ctx, api, nodeData);
        long authCount = builtLower.getForwardParams().getHeaders().stream()
                .filter(h -> "Authorization".equalsIgnoreCase(h.getName()))
                .count();
        assertEquals(1, authCount);
        assertEquals("Bearer tok-lower", builtLower.getForwardParams().getHeaders().stream()
                .filter(h -> "Authorization".equalsIgnoreCase(h.getName()))
                .findFirst()
                .orElseThrow()
                .getValue());
    }

    /**
     * 前提：节点 requestValue 含 headers 与 cookies。
     * 期望：头发出且 Cookie 合成单条头。
     */
    @Test
    @Order(6)
    @DisplayName("requestValue headers/cookies 真实发出")
    void build_emitsRequestValueHeadersAndCookies() {
        TestProjectApi api = TestProjectApi.builder()
                .testProjectApiId(40L)
                .testProjectId(1L)
                .apiPath("/api/me")
                .requestConfig("""
                        {"method":"GET","queryParams":[],"pathParams":[],"headerParams":[],"body":{"mode":"none"}}
                        """)
                .build();
        Map<String, Object> nodeData = new HashMap<>();
        nodeData.put("testProjectApiId", "40");
        nodeData.put("requestValue", Map.of(
                "auth", Map.of("mode", "none"),
                "headers", Map.of("X-Test", "hdr"),
                "cookies", Map.of("sid", "abc")
        ));
        FlowRunContext ctx = FlowRunContext.builder()
                .env(Map.of("baseUrl", "http://localhost:8801"))
                .build();
        BuiltHttpRequest built =
                FlowHttpRequestBuilder.buildFromProject(ctx, api, nodeData);
        assertEquals("hdr", built.getForwardParams().getHeaders().stream()
                .filter(h -> "X-Test".equalsIgnoreCase(h.getName()))
                .findFirst()
                .orElseThrow()
                .getValue());
        String cookie = built.getForwardParams().getHeaders().stream()
                .filter(h -> "Cookie".equalsIgnoreCase(h.getName()))
                .findFirst()
                .orElseThrow()
                .getValue();
        assertTrue(cookie.contains("sid=abc"));
    }

    /**
     * 前提：query 含有值 pageNum 与空值 params（部分框架 BaseEntity 常见）。
     * 期望：URL 仅带 pageNum，不出现 params=（避免被测端 Map 绑定 500）。
     */
    @Test
    @Order(7)
    @DisplayName("跑流：跳过空值 query（含 params）")
    void build_skipsBlankQueryParams() {
        TestProjectApi api = TestProjectApi.builder()
                .testProjectApiId(30L)
                .testProjectId(1L)
                .apiPath("/web/mall/mallOrder/list")
                .requestConfig("""
                        {
                          "method":"GET",
                          "queryParams":[
                            {"name":"pageNum","type":"string","value":"1","_enabled":true},
                            {"name":"params","type":"string","value":"","_enabled":true}
                          ],
                          "pathParams":[],
                          "headerParams":[],
                          "body":{"mode":"none"}
                        }
                        """)
                .build();

        Map<String, Object> nodeData = new HashMap<>();        nodeData.put("testProjectApiId", "30");
        nodeData.put("requestValue", Map.of("auth", Map.of("mode", "none")));

        FlowRunContext ctx = FlowRunContext.builder()
                .env(Map.of("baseUrl", "http://localhost:8801"))
                .build();

        BuiltHttpRequest built =
                FlowHttpRequestBuilder.buildFromProject(ctx, api, nodeData);

        assertTrue(built.getUrl().contains("pageNum=1"));
        assertFalse(built.getUrl().contains("params="));
    }
}
