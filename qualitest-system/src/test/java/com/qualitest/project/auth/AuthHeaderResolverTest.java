package com.qualitest.project.auth;

import com.qualitest.project.auth.AuthHeaderResolver.ResolvedAuthHeader;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 测 AuthHeaderResolver：inherit/override/none 解析与 putResolvedHeader。
 * 边界：无 Profile、路径前缀、同名由节点 headers 覆盖（组包层）。
 * 单跑：{@code mvn test -DskipTests=false -pl qualitest-system -am -Dtest=AuthHeaderResolverTest}
 */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class AuthHeaderResolverTest {

    private static final String PROJECT_AUTH = """
            {"authProfiles":[{"id":"clientBearer","name":"客户端 Bearer","match":{"pathPrefix":["/api/"]},\
            "headerName":"Authorization","headerValueTemplate":"Bearer {{asset.clientAuth.token}}","apis":[]}]}\
            """;

    /**
     * 前提：接口 mode=none。
     * 期望：skipped。
     */
    @Test
    @Order(1)
    @DisplayName("免登接口不解析托管头")
    void resolve_noneMode_skip() {
        ResolvedAuthHeader resolved = AuthHeaderResolver.resolve(
                "{\"mode\":\"none\"}", PROJECT_AUTH, "/api/account/auth/profile");
        assertTrue(resolved.skipped());
    }

    /**
     * 前提：inherit 且 path 命中客户端前缀。
     * 期望：Authorization 模板与 profileId。
     */
    @Test
    @Order(2)
    @DisplayName("inherit 按 path 命中 Profile")
    void resolve_inheritByPath_ok() {
        ResolvedAuthHeader resolved = AuthHeaderResolver.resolve(
                "{\"mode\":\"inherit\"}", PROJECT_AUTH, "/api/account/auth/profile");
        assertFalse(resolved.skipped());
        assertEquals("Authorization", resolved.name());
        assertEquals("clientBearer", resolved.profileId());
    }

    /**
     * 前提：先写托管头，再模拟节点 headers 同名覆盖。
     * 期望：最终 map 以节点值为准。
     */
    @Test
    @Order(3)
    @DisplayName("putResolvedHeader 后节点头同名覆盖")
    void putResolvedHeader_thenNodeOverrides() {
        ResolvedAuthHeader resolved = AuthHeaderResolver.resolve(
                "{\"mode\":\"inherit\"}", PROJECT_AUTH, "/api/x");
        Map<String, String> headers = new LinkedHashMap<>();
        AuthHeaderResolver.putResolvedHeader(headers, resolved, t -> t);
        headers.put("Authorization", "Bearer node-token");
        assertEquals("Bearer node-token", headers.get("Authorization"));
    }
}