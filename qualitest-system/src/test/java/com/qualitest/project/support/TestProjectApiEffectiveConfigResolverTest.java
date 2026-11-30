package com.qualitest.project.support;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.qualitest.project.domain.TestProjectApi;
import com.qualitest.project.result.TestProjectApiResult;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 测 TestProjectApiEffectiveConfigResolver：test_value 四桶叠回请求/响应有效配置。
 * 边界：null 安全、Result 就地替换、配置字段副本；共享夹具 http-overlay-cases.json；无 DB。
 * 单跑：mvn test -DskipTests=false -pl qualitest-system -am -Dtest=TestProjectApiEffectiveConfigResolverTest
 */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class TestProjectApiEffectiveConfigResolverTest {

    /**
     * 前提：API 含 query 参数与 body，test_value_config 提供 query/body。
     * 期望：有效 requestConfig 含覆盖后的 mobile 与 username body。
     */
    @Test
    @Order(1)
    @DisplayName("resolve：叠回 query 与 body")
    void resolve_overlaysQueryAndBody() {
        TestProjectApi api = TestProjectApi.builder()
                .requestConfig("""
                        {
                          "configVersion": 1,
                          "method": "POST",
                          "queryParams": [{"name": "mobile", "type": "string"}],
                          "pathParams": [],
                          "declaredHeaders": [],
                          "body": {"mode": "json", "json": {"schema": null, "example": "{\\"a\\":1}"}}
                        }
                        """)
                .testValueConfig("""
                        {
                          "request": {
                            "query": {"mobile": "13900000002"},
                            "body": "{\\"username\\":\\"admin\\"}"
                          }
                        }
                        """)
                .build();

        var effective = TestProjectApiEffectiveConfigResolver.resolve(api);
        assertTrue(effective.getRequestConfig().contains("13900000002"));
        assertTrue(effective.getRequestConfig().contains("admin"));
    }

    /**
     * 前提：response id 匹配，test_value_config 含 examplesById 示例。
     * 期望：有效 responseConfig 含覆盖后的 code:14 示例内容。
     */
    @Test
    @Order(2)
    @DisplayName("resolve：按 response id 叠回 example")
    void resolve_overlaysResponseExampleById() {
        String respId = "resp-001";
        TestProjectApi api = TestProjectApi.builder()
                .requestConfig("""
                        {"configVersion":1,"method":"GET","queryParams":[],"pathParams":[],
                         "declaredHeaders":[],"body":{"mode":"none"}}
                        """)
                .responseConfig(String.format("""
                        {
                          "configVersion": 1,
                          "responses": [
                            {"id": "%s", "name": "成功", "httpStatus": 200, "contentType": "json", "schema": null}
                          ]
                        }
                        """, respId))
                .testValueConfig(String.format("""
                        {
                          "response": {
                            "examplesById": {
                              "%s": {"code": 14, "msg": "ok"}
                            }
                          }
                        }
                        """, respId))
                .build();

        var effective = TestProjectApiEffectiveConfigResolver.resolve(api);
        assertTrue(effective.getResponseConfig().contains("\"code\":14"));
    }

    /**
     * 前提：resolve 入参 api 为 null。
     * 期望：request/response 均返回空 JSON 占位 {}，不抛异常。
     */
    @Test
    @Order(3)
    @DisplayName("resolve：api 为 null 时返回空 JSON")
    void resolve_nullApi_returnsEmptyJson() {
        var effective = TestProjectApiEffectiveConfigResolver.resolve(null);
        assertEquals("{}", effective.getRequestConfig());
        assertEquals("{}", effective.getResponseConfig());
    }

    /**
     * 前提：Result 含 request/response 与 testValueConfig 默认值。
     * 期望：overlay 后 request 含默认值，testValueConfig 列保持原值不变。
     */
    @Test
    @Order(4)
    @DisplayName("overlayResult：替换 request/response，保留 testValueConfig")
    void overlayResultConfigs_replacesRequestAndResponse() {
        TestProjectApiResult result = TestProjectApiResult.builder()
                .requestConfig("""
                        {
                          "configVersion": 1,
                          "method": "GET",
                          "queryParams": [{"name": "id", "type": "string"}],
                          "pathParams": [],
                          "declaredHeaders": [],
                          "body": {"mode": "none"}
                        }
                        """)
                .responseConfig("""
                        {"configVersion":1,"responses":[
                          {"id":"r1","name":"成功","httpStatus":200,"contentType":"json","schema":null}
                        ]}
                        """)
                .testValueConfig("""
                        {"request":{"query":{"id":"999"}}}
                        """)
                .build();
        String rawTestValue = result.getTestValueConfig();

        TestProjectApiEffectiveConfigResolver.overlayResultConfigs(result);

        assertTrue(result.getRequestConfig().contains("999"));
        assertEquals(rawTestValue, result.getTestValueConfig());
    }

    /**
     * 前提：四桶把 body 字段写在 body 桶；结构声明了 cartIds。
     * 期望：叠层后请求体 example 含这些字段。
     */
    @Test
    @Order(5)
    @DisplayName("overlay：body 桶叠进请求体")
    void overlayRequestValue_appliesBodyBucket() {
        String base = """
                {
                  "configVersion": 1,
                  "method": "POST",
                  "queryParams": [],
                  "pathParams": [],
                  "declaredHeaders": [],
                  "body": {"mode": "json", "json": {"example": {"items":[{"skuId":0}],"cartIds":[0]}}}
                }
                """;
        JSONObject rv = new JSONObject();
        rv.put("body", Map.of(
                "cartIds", java.util.List.of(5001, 5002),
                "addressId", 4001
        ));

        String overlaid = TestProjectApiEffectiveConfigResolver.overlayRequestValue(base, rv);

        assertTrue(overlaid.contains("5001"));
        assertTrue(overlaid.contains("4001"));
        assertTrue(overlaid.contains("addressId"));
    }

    /**
     * 前提：base 含必填 query classroomId；四桶 query 写 classroomId。
     * 期望：叠层后 queryParams 行上有该测值。
     */
    @Test
    @Order(55)
    @DisplayName("overlay：query 桶叠进 queryParams.value")
    void overlayRequestValue_routesQueryParam() {
        String base = """
                {
                  "configVersion": 1,
                  "method": "GET",
                  "queryParams": [{"name": "classroomId", "required": true, "type": "string"}],
                  "pathParams": [],
                  "declaredHeaders": [],
                  "body": {"mode": "none"}
                }
                """;
        JSONObject rv = new JSONObject();
        rv.put("query", Map.of("classroomId", "{{flow.classroomId}}"));

        String overlaid = TestProjectApiEffectiveConfigResolver.overlayRequestValue(base, rv);

        assertTrue(overlaid.contains("{{flow.classroomId}}"));
        assertTrue(overlaid.contains("classroomId"));
    }

    /**
     * 前提：request 含 body.json.example 脏默认。
     * 期望：stripBodyExample 后 example 被移除；resolve 仍叠回 TV body（调试路径不变）。
     */
    @Test
    @Order(6)
    @DisplayName("stripBodyExample：剥掉 example；resolve 仍叠 TV body")
    void stripBodyExample_removesExample_resolveStillOverlaysTvBody() {
        String withExample = """
                {
                  "configVersion": 1,
                  "method": "POST",
                  "queryParams": [],
                  "pathParams": [],
                  "declaredHeaders": [],
                  "body": {"mode": "json", "json": {"example": {"items":[{"skuId":0}],"cartIds":[0]}}}
                }
                """;
        String stripped = TestProjectApiEffectiveConfigResolver.stripBodyExample(withExample);
        assertFalse(stripped.contains("items"));
        assertFalse(stripped.contains("cartIds"));
        assertFalse(stripped.contains("\"example\""));

        TestProjectApi api = TestProjectApi.builder()
                .requestConfig("""
                        {
                          "configVersion": 1,
                          "method": "POST",
                          "queryParams": [],
                          "pathParams": [],
                          "declaredHeaders": [],
                          "body": {"mode": "json", "json": {"schema": null, "example": "{}"}}
                        }
                        """)
                .testValueConfig("""
                        {"request":{"body":{"addressId":4001,"cartIds":[5001],"items":[{"skuId":0}]}}}
                        """)
                .build();
        var effective = TestProjectApiEffectiveConfigResolver.resolve(api);
        assertTrue(effective.getRequestConfig().contains("cartIds"));
        assertTrue(effective.getRequestConfig().contains("items"));
    }

    /**
     * 前提：源 API 含身份字段、鉴权标签 none 与 testValueConfig 默认值。
     * 期望：toApiView 保留 id/path/headers/authConfig，requestConfig 为有效配置（含 hello）。
     */
    @Test
    @Order(7)
    @DisplayName("toApiView：保留身份字段并用有效配置")
    void toApiView_usesEffectiveRequestAndResponse() {
        TestProjectApi source = TestProjectApi.builder()
                .testProjectApiId(100L)
                .testProjectId(200L)
                .apiPath("/api/demo")
                .authConfig("{\"mode\":\"none\"}")
                .requestConfig("""
                        {
                          "configVersion": 1,
                          "method": "GET",
                          "queryParams": [{"name": "q", "type": "string"}],
                          "pathParams": [],
                          "declaredHeaders": [],
                          "body": {"mode": "none"}
                        }
                        """)
                .testValueConfig("{\"request\":{\"query\":{\"q\":\"hello\"}}}")
                .headers("{\"H\":\"1\"}")
                .build();

        var effective = TestProjectApiEffectiveConfigResolver.resolve(source);
        TestProjectApi view = effective.toApiView(source);

        assertEquals(100L, view.getTestProjectApiId());
        assertEquals("/api/demo", view.getApiPath());
        assertEquals("{\"mode\":\"none\"}", view.getAuthConfig());
        assertTrue(view.getRequestConfig().contains("hello"));
        assertEquals("{\"H\":\"1\"}", view.getHeaders());
    }

    /**
     * 前提：请求体为 form-data，含空 value 的 bizType、file 行；
     * body 桶提供这两项测值。
     * 期望：叠层后 formData 行的 value 被写入对应测值。
     */
    @Test
    @Order(8)
    @DisplayName("overlay：body 桶写入 formData.value")
    void overlay_appliesBodyBucketToFormData() {
        String raw = """
                {
                  "configVersion": 1,
                  "method": "POST",
                  "queryParams": [],
                  "pathParams": [],
                  "declaredHeaders": [],
                  "body": {
                    "mode": "form-data",
                    "formData": [
                      {"name": "bizType", "type": "string", "value": ""},
                      {"name": "file", "type": "file", "value": ""}
                    ]
                  }
                }
                """;
        JSONObject rv = new JSONObject();
        rv.put("body", Map.of(
                "bizType", "product-image",
                "file", "{{asset.cover.storagePath}}"
        ));
        String overlaid = TestProjectApiEffectiveConfigResolver.overlayRequestValue(raw, rv);
        assertTrue(overlaid.contains("product-image"));
        assertTrue(overlaid.contains("{{asset.cover.storagePath}}"));
    }

    /**
     * 前提：接口资产 body.example 带默认对象，无 test_value_config，节点没写 requestValue。
     * 期望：issued 结构不带 example；四桶 body 为空。
     */
    @Test
    @Order(9)
    @DisplayName("issuedRequestConfig：无 TV、无节点时不发结构 example")
    void issuedRequestConfig_stripsAssetExampleWithoutNodeValue() {
        TestProjectApi api = TestProjectApi.builder()
                .requestConfig("""
                        {"configVersion":1,"method":"POST","queryParams":[],"pathParams":[],"declaredHeaders":[],
                         "body":{"mode":"json","json":{"example":{"items":[{"skuId":0}]},"schema":{"type":"object"}}}}
                        """)
                .build();

        var issued = TestProjectApiEffectiveConfigResolver.issuedRequestConfig(api, Map.of());
        var rv = TestProjectApiEffectiveConfigResolver.resolveIssuedRequestValue(api, Map.of());

        var json = issued.getJSONObject("body").getJSONObject("json");
        assertFalse(json.containsKey("example"));
        assertFalse(json.containsKey("wire"));
        assertTrue(com.qualitest.flow.http.RequestValueSupport.isEmpty(rv));
    }

    /**
     * 前提：接口 test_value_config 含登录 body，节点没写 requestValue。
     * 期望：测值只在四桶 body，不写进结构 example/wire。
     */
    @Test
    @Order(10)
    @DisplayName("issuedRequestConfig：无节点测值时四桶带接口 body")
    void issuedRequestConfig_withoutNodeValue_usesApiBody() {
        TestProjectApi api = TestProjectApi.builder()
                .requestConfig("""
                        {"configVersion":1,"method":"POST","queryParams":[],"pathParams":[],"declaredHeaders":[],
                         "body":{"mode":"json","json":{"schema":{"type":"object"}}}}
                        """)
                .testValueConfig("""
                        {"request":{"body":{"mobile":"{{asset.clientAuth.mobile}}","password":"{{asset.clientAuth.password}}"}}}
                        """)
                .build();

        var issued = TestProjectApiEffectiveConfigResolver.issuedRequestConfig(api, Map.of());
        var rv = TestProjectApiEffectiveConfigResolver.resolveIssuedRequestValue(api, Map.of());

        var json = issued.getJSONObject("body").getJSONObject("json");
        assertFalse(json.containsKey("example"));
        assertFalse(json.containsKey("wire"));
        var body = rv.getJSONObject("body");
        assertNotNull(body);
        assertTrue(body.toJSONString().contains("asset.clientAuth.mobile"));
        assertTrue(body.toJSONString().contains("asset.clientAuth.password"));
    }

    /**
     * 前提：先 resolve 烤进 example，再 issued；节点无 requestValue。
     * 期望：四桶仍是 TV body，结构不带回 openapi 样例。
     */
    @Test
    @Order(11)
    @DisplayName("issuedRequestConfig：传入 resolve 视图仍取 TV 四桶")
    void issuedRequestConfig_resolvedView_stillUsesTvBody() {
        TestProjectApi source = TestProjectApi.builder()
                .requestConfig("""
                        {"configVersion":1,"method":"POST","queryParams":[],"pathParams":[],"declaredHeaders":[],
                         "body":{"mode":"json","json":{"example":{"username":"openapi"},"schema":{"type":"object"}}}}
                        """)
                .testValueConfig("""
                        {"request":{"body":{"mobile":"{{asset.clientAuth.mobile}}"}}}
                        """)
                .build();
        TestProjectApi view = TestProjectApiEffectiveConfigResolver.resolve(source).toApiView(source);

        var issued = TestProjectApiEffectiveConfigResolver.issuedRequestConfig(view, Map.of());
        var rv = TestProjectApiEffectiveConfigResolver.resolveIssuedRequestValue(view, Map.of());

        var json = issued.getJSONObject("body").getJSONObject("json");
        assertFalse(json.containsKey("example"));
        assertFalse(json.containsKey("wire"));
        var body = rv.getJSONObject("body");
        assertNotNull(body);
        assertTrue(body.toJSONString().contains("asset.clientAuth.mobile"));
        assertFalse(body.toJSONString().contains("openapi"));
    }

    /**
     * 前提：body.mode=urlencoded，行仅有 name；test_value body 提供 phone/code。
     * 期望：有效配置 urlencoded 行写入对应 value，不进 json.example。
     */
    @Test
    @Order(12)
    @DisplayName("resolve：urlencoded 的 body 落到行 value")
    void resolve_urlencoded_body_writesRowValues() {
        TestProjectApi api = TestProjectApi.builder()
                .requestConfig("""
                        {
                          "configVersion": 1,
                          "method": "POST",
                          "queryParams": [],
                          "pathParams": [],
                          "declaredHeaders": [],
                          "body": {
                            "mode": "x-www-form-urlencoded",
                            "urlencoded": [
                              {"name": "phone", "example": ""},
                              {"name": "code", "example": ""}
                            ]
                          }
                        }
                        """)
                .testValueConfig("""
                        {
                          "request": {
                            "body": {
                              "phone": "{{asset.clientAuth.phone}}",
                              "code": "{{asset.clientAuth.code}}"
                            }
                          }
                        }
                        """)
                .build();

        var effective = TestProjectApiEffectiveConfigResolver.resolve(api);
        String rc = effective.getRequestConfig();

        assertTrue(rc.contains("{{asset.clientAuth.phone}}"));
        assertTrue(rc.contains("{{asset.clientAuth.code}}"));
        assertTrue(rc.contains("urlencoded"));
        assertFalse(rc.contains("\"json\""));
    }

    /**
     * 前提：fixture http-overlay-cases.json 含 mode/body 叠层用例。
     * 期望：overlayRequestValue 结果与 expect（mode、example、urlencoded 行）一致。
     */
    @Test
    @Order(13)
    @DisplayName("overlay：fixture mode/body 叠层与 expect 一致")
    void overlayRequestValue_fixtureOverlayCases() throws Exception {
        JSONArray cases;
        try (InputStream in = getClass().getResourceAsStream("/flow/http-overlay-cases.json")) {
            assertNotNull(in, "fixture /flow/http-overlay-cases.json");
            JSONObject root = JSON.parseObject(new String(in.readAllBytes(), StandardCharsets.UTF_8));
            cases = root.getJSONArray("overlayCases");
        }
        assertNotNull(cases);
        assertFalse(cases.isEmpty());

        for (int i = 0; i < cases.size(); i++) {
            JSONObject c = cases.getJSONObject(i);
            String id = c.getString("id");
            String base = c.getJSONObject("requestConfig").toJSONString();
            JSONObject requestValue = c.getJSONObject("requestValue");
            JSONObject expect = c.getJSONObject("expect");

            String overlaid = TestProjectApiEffectiveConfigResolver.overlayRequestValue(base, requestValue);
            JSONObject rc = JSON.parseObject(overlaid);
            JSONObject body = rc.getJSONObject("body");
            assertNotNull(body, "case " + id + ": body");
            assertEquals(expect.getString("bodyMode"), body.getString("mode"), "case " + id + ": mode");

            if (expect.containsKey("hasJsonExample")) {
                JSONObject json = body.getJSONObject("json");
                boolean hasExample = json != null && json.containsKey("example");
                assertEquals(expect.getBooleanValue("hasJsonExample"), hasExample,
                        "case " + id + ": hasJsonExample");
            }
            if (expect.containsKey("jsonExample")) {
                JSONObject json = body.getJSONObject("json");
                assertNotNull(json, "case " + id + ": json");
                assertEquals(expect.get("jsonExample"), json.get("example"),
                        "case " + id + ": jsonExample");
            }
            if (expect.containsKey("urlencoded")) {
                JSONArray actualRows = body.getJSONArray("urlencoded");
                assertNotNull(actualRows, "case " + id + ": urlencoded");
                JSONArray expectedRows = expect.getJSONArray("urlencoded");
                for (int r = 0; r < expectedRows.size(); r++) {
                    JSONObject want = expectedRows.getJSONObject(r);
                    String name = want.getString("name");
                    JSONObject row = findRowByName(actualRows, name);
                    assertNotNull(row, "case " + id + ": missing urlencoded row " + name);
                    assertEquals(want.getString("value"), row.getString("value"),
                            "case " + id + ": urlencoded " + name + " value");
                    if (want.containsKey("_enabled")) {
                        assertEquals(want.getBooleanValue("_enabled"), row.getBooleanValue("_enabled"),
                                "case " + id + ": urlencoded " + name + " _enabled");
                    }
                }
            }
        }
    }

    private static JSONObject findRowByName(JSONArray rows, String name) {
        if (rows == null || name == null) {
            return null;
        }
        for (int i = 0; i < rows.size(); i++) {
            JSONObject row = rows.getJSONObject(i);
            if (row != null && name.equals(row.getString("name"))) {
                return row;
            }
        }
        return null;
    }
}
