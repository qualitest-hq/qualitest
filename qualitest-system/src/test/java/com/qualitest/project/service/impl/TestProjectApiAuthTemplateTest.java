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
 * 测调试台托管头模板鉴权 JSON 选取。
 * 覆盖：无测值用 authConfig、测值 inherit/override 覆盖、测值 none 回落 authConfig。
 * 单跑：{@code mvn test -DskipTests=false -pl qualitest-system -am -Dtest=TestProjectApiAuthTemplateTest}
 */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class TestProjectApiAuthTemplateTest {

    /**
     * 前提：无 requestValue.auth。
     * 期望：返回接口 authConfig。
     */
    @Test
    @Order(1)
    @DisplayName("无测值 auth 用 authConfig")
    void template_fallsBackToAuthConfig() {
        TestProjectApiResult result = new TestProjectApiResult();
        result.setAuthConfig("{\"mode\":\"inherit\"}");
        result.setRequestValue("{\"headers\":{\"X-A\":\"1\"}}");
        assertEquals("{\"mode\":\"inherit\"}",
                TestProjectApiServiceImpl.authJsonForManagedHeaderTemplate(result));
    }

    /**
     * 前提：requestValue.auth.mode=inherit 且指定 Profile。
     * 期望：返回测值 JSON。
     */
    @Test
    @Order(2)
    @DisplayName("测值 inherit 覆盖 authConfig")
    void template_usesRequestValueAuthWhenNotNone() {
        TestProjectApiResult result = new TestProjectApiResult();
        result.setAuthConfig("{\"mode\":\"none\"}");
        result.setRequestValue("{\"auth\":{\"mode\":\"inherit\",\"authProfileId\":\"adminBearer\"}}");
        String json = TestProjectApiServiceImpl.authJsonForManagedHeaderTemplate(result);
        assertTrue(json.contains("\"mode\":\"inherit\""));
        assertTrue(json.contains("adminBearer"));
    }

    /**
     * 前提：requestValue.auth.mode=none，接口 authConfig 为 inherit。
     * 期望：仍回落 authConfig，便于调试台展示可勾回的托管头模板。
     */
    @Test
    @Order(3)
    @DisplayName("测值 none 仍回落 authConfig 作模板")
    void template_modeNone_fallsBackToAuthConfig() {
        TestProjectApiResult result = new TestProjectApiResult();
        result.setAuthConfig("{\"mode\":\"inherit\"}");
        result.setRequestValue("{\"auth\":{\"mode\":\"none\"}}");
        assertEquals("{\"mode\":\"inherit\"}",
                TestProjectApiServiceImpl.authJsonForManagedHeaderTemplate(result));
    }
}
