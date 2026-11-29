package com.qualitest.flow.http;

import com.alibaba.fastjson2.JSONObject;
import com.qualitest.project.domain.TestProjectApi;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 测 RequestValueSupport：四桶规范化、节点读取、合并。
 * 边界：顶层杂项抬桶、空测值。
 * 单跑：mvn test -DskipTests=false -pl qualitest-system -am -Dtest=RequestValueSupportTest
 */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class RequestValueSupportTest {

    @Test
    @Order(1)
    @DisplayName("顶层杂项按结构拆到 query/headers")
    void normalizeSplitsStrayByLocation() {
        // 前提：四桶外把 page、Authorization 写在根上；结构声明了对应部位
        String rc = """
                {"queryParams":[{"name":"page"}],"declaredHeaders":[{"name":"Authorization"}],"pathParams":[]}
                """;
        JSONObject raw = new JSONObject();
        raw.put("page", "1");
        raw.put("Authorization", "Bearer x");
        raw.put("body", Map.of("a", 1));

        JSONObject four = RequestValueSupport.fromRequestObject(raw, rc);
        assertEquals("1", four.getJSONObject("query").getString("page"));
        assertEquals("Bearer x", four.getJSONObject("headers").getString("Authorization"));
        assertEquals(1, four.getJSONObject("body").getIntValue("a"));
    }

    @Test
    @Order(2)
    @DisplayName("从节点 requestValue 读取四桶")
    void fromNodeDataReadsRequestValue() {
        TestProjectApi api = TestProjectApi.builder()
                .requestConfig("{\"body\":{\"mode\":\"json\"}}")
                .build();
        JSONObject node = new JSONObject();
        node.put("requestValue", Map.of("body", Map.of("username", "u", "password", "p1")));

        JSONObject rv = RequestValueSupport.fromNodeData(node, api);
        assertEquals("u", rv.getJSONObject("body").getString("username"));
        assertEquals("p1", rv.getJSONObject("body").getString("password"));
    }

    @Test
    @Order(3)
    @DisplayName("requestValue 优先")
    void requestValuePreferred() {
        JSONObject node = new JSONObject();
        node.put("requestValue", Map.of("query", Map.of("q", "new")));
        JSONObject rv = RequestValueSupport.fromNodeData(node, null);
        assertEquals("new", rv.getJSONObject("query").getString("q"));
    }

    @Test
    @Order(4)
    @DisplayName("toPersistMap 空测值返回 null")
    void persistEmptyIsNull() {
        assertTrue(RequestValueSupport.toPersistMap(new JSONObject()) == null);
        JSONObject rv = new JSONObject();
        rv.put("query", Map.of("a", "1"));
        Map<String, Object> persist = RequestValueSupport.toPersistMap(rv);
        assertNotNull(persist);
        assertFalse(persist.isEmpty());
    }
}
