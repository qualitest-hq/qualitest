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
    @DisplayName("无测值 auth 返回 null")
    void template_withoutRequestValueAuth_returnsNull() {
        TestProjectApiResult result = new TestProjectApiResult();
        result.setRequestValue("{\"headers\":{\"X-A\":\"1\"}}");
        assertEquals(null,
                TestProjectApiServiceImpl.authJsonForManagedHeaderTemplate(result));
    }

    /**
     * 前提：requestValue.auth.mode=inherit 且指定 Profile。
     * 期望：返回测值 JSON。
     */
    @Test
    @Order(2)
    @DisplayName("测值 inherit 返回测值 JSON")
    void template_usesRequestValueAuthWhenNotNone() {
        TestProjectApiResult result = new TestProjectApiResult();
        result.setRequestValue("{\"auth\":{\"mode\":\"inherit\",\"authProfileId\":\"adminBearer\"}}");
        String json = TestProjectApiServiceImpl.authJsonForManagedHeaderTemplate(result);
        assertTrue(json.contains("\"mode\":\"inherit\""));
        assertTrue(json.contains("adminBearer"));
    }

    /**
     * 前提：requestValue.auth.mode=none。
     * 期望：返回 null（不回落已删除的接口 authConfig）。
     */
    @Test
    @Order(3)
    @DisplayName("测值 none 返回 null")
    void template_modeNone_returnsNull() {
        TestProjectApiResult result = new TestProjectApiResult();
        result.setRequestValue("{\"auth\":{\"mode\":\"none\"}}");
        assertEquals(null,
                TestProjectApiServiceImpl.authJsonForManagedHeaderTemplate(result));
    }
}
