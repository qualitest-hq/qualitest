package com.qualitest.project.service.impl;

import com.qualitest.project.result.TestProjectApiResult;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 测从 requestValue 提取 auth JSON（纯提取，不裁决是否展示托管行）。
 * 覆盖：无 auth → null；有 auth（含 none）→ 返回该 JSON。
 * 单跑：{@code mvn test -DskipTests=false -pl qualitest-system -am -Dtest=TestProjectApiAuthTemplateTest}
 */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class TestProjectApiAuthTemplateTest {

    /**
     * 前提：无 requestValue.auth。
     * 期望：返回 null。
     */
    @Test
    @Order(1)
    @DisplayName("无测值 auth 返回 null")
    void extract_withoutRequestValueAuth_returnsNull() {
        TestProjectApiResult result = new TestProjectApiResult();
        result.setRequestValue("{\"headers\":{\"X-A\":\"1\"}}");
        assertEquals(null, TestProjectApiServiceImpl.authJsonFromRequestValue(result));
    }

    /**
     * 前提：requestValue.auth.mode=inherit 且指定 Profile。
     * 期望：返回测值 JSON。
     */
    @Test
    @Order(2)
    @DisplayName("测值 inherit 返回测值 JSON")
    void extract_returnsRequestValueAuth() {
        TestProjectApiResult result = new TestProjectApiResult();
        result.setRequestValue("{\"auth\":{\"mode\":\"inherit\",\"authProfileId\":\"adminBearer\"}}");
        String json = TestProjectApiServiceImpl.authJsonFromRequestValue(result);
        assertTrue(json.contains("\"mode\":\"inherit\""));
        assertTrue(json.contains("adminBearer"));
    }

    /**
     * 前提：requestValue.auth.mode=none。
     * 期望：仍返回 none JSON（展示裁决在 ManagedAuthHeaderSupport）。
     */
    @Test
    @Order(3)
    @DisplayName("测值 none 仍返回 auth JSON")
    void extract_modeNone_returnsJson() {
        TestProjectApiResult result = new TestProjectApiResult();
        result.setRequestValue("{\"auth\":{\"mode\":\"none\"}}");
        String json = TestProjectApiServiceImpl.authJsonFromRequestValue(result);
        assertTrue(json.contains("\"mode\":\"none\""));
    }
}
