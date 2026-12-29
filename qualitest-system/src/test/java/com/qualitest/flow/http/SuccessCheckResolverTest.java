package com.qualitest.flow.http;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 测 SuccessCheckResolver：status 门禁与 bizCode 解析。
 * 业务码 mode 只接受 inherit 或 off。
 * 单跑：mvn test -DskipTests=false -pl qualitest-system -am -Dtest=SuccessCheckResolverTest
 */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class SuccessCheckResolverTest {

    private static final String PROJECT_200 =
            "{\"codePath\":\"code\",\"successValues\":[200],\"messagePath\":\"msg\",\"dataPath\":\"data\"}";

    private static Map<String, Object> successCheck(Map<String, Object> status, Map<String, Object> bizCode) {
        Map<String, Object> sc = new LinkedHashMap<>();
        if (status != null) {
            sc.put("status", status);
        }
        if (bizCode != null) {
            sc.put("bizCode", bizCode);
        }
        return Map.of("successCheck", sc);
    }

    @Test
    @Order(1)
    @DisplayName("未配置 status：按 2xx 门禁")
    void resolveStatus_default2xx() {
        SuccessCheckResolver.ResolvedStatus r = SuccessCheckResolver.resolveStatus(Map.of());
        assertEquals(SuccessCheckResolver.STATUS_MODE_2XX, r.getMode());
        assertTrue(r.passes(200));
        assertFalse(r.passes(401));
    }

    @Test
    @Order(2)
    @DisplayName("status whitelist：仅 successValues 内通过")
    void resolveStatus_whitelist() {
        Map<String, Object> data = successCheck(
                Map.of("mode", "whitelist", "successValues", List.of(200, 401)), null);
        SuccessCheckResolver.ResolvedStatus r = SuccessCheckResolver.resolveStatus(data);
        assertEquals(SuccessCheckResolver.STATUS_MODE_WHITELIST, r.getMode());
        assertTrue(r.passes(401));
        assertFalse(r.passes(500));
    }

    @Test
    @Order(3)
    @DisplayName("status mode=off：任意状态通过")
    void resolveStatus_off() {
        Map<String, Object> data = successCheck(Map.of("mode", "off"), null);
        SuccessCheckResolver.ResolvedStatus r = SuccessCheckResolver.resolveStatus(data);
        assertTrue(r.passes(503));
    }

    @Test
    @Order(4)
    @DisplayName("whitelist 空 successValues 退回 2xx")
    void resolveStatus_whitelistEmpty_fallback2xx() {
        Map<String, Object> data = successCheck(
                Map.of("mode", "whitelist", "successValues", List.of()), null);
        SuccessCheckResolver.ResolvedStatus r = SuccessCheckResolver.resolveStatus(data);
        assertEquals(SuccessCheckResolver.STATUS_MODE_2XX, r.getMode());
        assertFalse(r.passes(401));
    }

    @Test
    @Order(5)
    @DisplayName("节点 successValues=[1] 优先于 Profile [200]")
    void nodeSuccessValues_overrideProject() {
        Map<String, Object> data = successCheck(null,
                Map.of("mode", "inherit", "successValues", List.of(1)));
        SuccessCheckResolver.ResolvedBizCode r = SuccessCheckResolver.resolveBizCode(
                data, false, PROJECT_200);

        assertTrue(r.shouldApply());
        assertTrue(r.isSuccess(1));
        assertFalse(r.isSuccess(200));
        assertEquals(List.of(1), r.successValuesForReport());
    }

    @Test
    @Order(6)
    @DisplayName("严格边界：无节点覆盖值时直接用项目 Profile")
    void noNodeValue_usesProjectConvention() {
        Map<String, Object> data = successCheck(null, Map.of("mode", "inherit"));
        SuccessCheckResolver.ResolvedBizCode r = SuccessCheckResolver.resolveBizCode(
                data, false, PROJECT_200);

        assertTrue(r.isSuccess(200));
        assertFalse(r.isSuccess(0));
    }

    @Test
    @Order(7)
    @DisplayName("节点值优先于项目 Profile")
    void node_overridesProject() {
        Map<String, Object> data = successCheck(null,
                Map.of("mode", "inherit", "successValues", List.of(1)));
        SuccessCheckResolver.ResolvedBizCode r = SuccessCheckResolver.resolveBizCode(
                data, false, PROJECT_200);

        assertTrue(r.isSuccess(1));
        assertFalse(r.isSuccess(0));
    }

    @Test
    @Order(8)
    @DisplayName("bizCode mode=off 不应用成功值")
    void bizModeOff_skips() {
        Map<String, Object> data = successCheck(null,
                Map.of("mode", "off", "successValues", List.of(1)));
        SuccessCheckResolver.ResolvedBizCode r = SuccessCheckResolver.resolveBizCode(
                data, false, PROJECT_200);

        assertFalse(r.shouldApply());
        assertTrue(SuccessCheckResolver.isOff(data));
    }

    @Test
    @Order(9)
    @DisplayName("字符串成功码：SUCCESS 精确匹配")
    void stringSuccessValues_exactMatch() {
        Map<String, Object> data = successCheck(null,
                Map.of("mode", "inherit", "successValues", List.of("SUCCESS")));
        SuccessCheckResolver.ResolvedBizCode r = SuccessCheckResolver.resolveBizCode(
                data, false, PROJECT_200);

        assertTrue(r.isSuccess("SUCCESS"));
        assertFalse(r.isSuccess("success"));
        assertFalse(r.isSuccess("FAIL"));
    }

    @Test
    @Order(10)
    @DisplayName("数字与数字字符串互比")
    void numericString_stillMatchesInteger() {
        Map<String, Object> data = successCheck(null,
                Map.of("mode", "inherit", "successValues", List.of(0)));
        SuccessCheckResolver.ResolvedBizCode r = SuccessCheckResolver.resolveBizCode(
                data, false, PROJECT_200);

        assertTrue(r.isSuccess("0"));
        assertTrue(r.isSuccess(0));
        assertFalse(r.isSuccess("FAIL"));
    }

    @Test
    @Order(11)
    @DisplayName("外联缺省 bizCode 为 off")
    void externalDefaultBizOff() {
        SuccessCheckResolver.ResolvedBizCode r = SuccessCheckResolver.resolveBizCode(
                Map.of(), true, PROJECT_200);
        assertFalse(r.shouldApply());
    }

    /**
     * 前提：successCheck.bizCode.mode=override。
     * 期望：抛 FlowExecutionException，mode 只允许 inherit 或 off。
     */
    @Test
    @Order(12)
    @DisplayName("bizCode mode=override 非法")
    void bizModeOverride_illegal() {
        Map<String, Object> data = successCheck(null, Map.of("mode", "override"));
        org.junit.jupiter.api.Assertions.assertThrows(
                com.qualitest.flow.exception.FlowExecutionException.class,
                () -> SuccessCheckResolver.resolveBizCode(data, false, PROJECT_200));
    }
}
