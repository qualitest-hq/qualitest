package com.qualitest.project.auth;

import com.alibaba.fastjson2.JSONObject;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 测造流摘要里的 auth / headerHint 拼装。
 * 覆盖：mode=none 只有 auth；缺 auth 桶标 modeMissing；非法 mode 标 modeInvalid；
 * inherit 按 path 命中客户端/管理端 Profile；override 用接口自定义头；compactAuth 回填 profileId。
 * 单跑：mvn test -DskipTests=false -pl qualitest-system -am -Dtest=AuthHeaderHintSupportTest
 */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class AuthHeaderHintSupportTest {

    private static final String PROJECT_AUTH = ProjectAuthConfigSupport.toJson(
            AuthProfileTestFixtures.adminThenClient());

    /**
     * 前提：接口 mode=none。
     * 期望：auth.mode=none，无 headerHint。
     */
    @Test
    @Order(1)
    @DisplayName("none 不加 headerHint")
    void putAuthFields_none_skipsHint() {
        JSONObject target = new JSONObject();
        AuthHeaderHintSupport.putAuthFields(
                target, "{\"mode\":\"none\"}", PROJECT_AUTH, "/api/catalog/list");
        assertEquals("none", target.getJSONObject("auth").getString("mode"));
        assertNull(target.get("headerHint"));
    }

    /**
     * 前提：/api 路径 inherit、项目双端模板。
     * 期望：headerHint 指向 clientBearer 与 asset.clientAuth.token。
     */
    @Test
    @Order(2)
    @DisplayName("client 路径回传 Bearer 模板")
    void putAuthFields_clientPath_returnsTokenHint() {
        JSONObject target = new JSONObject();
        AuthHeaderHintSupport.putAuthFields(
                target, "{\"mode\":\"inherit\"}", PROJECT_AUTH, "/api/account/auth/profile");
        assertEquals("inherit", target.getJSONObject("auth").getString("mode"));
        JSONObject hint = target.getJSONObject("headerHint");
        assertEquals("Authorization", hint.getString("name"));
        assertEquals("Bearer {{asset.clientAuth.token}}", hint.getString("valueTemplate"));
        assertEquals("clientBearer", hint.getString("profileId"));
        assertFalse(hint.containsKey("flowKey"));
        assertFalse(hint.containsKey("displayPath"));
        assertFalse(hint.containsKey("from"));
        assertFalse(hint.containsKey("expr"));
        JSONObject ct = hint.getJSONObject("credentialTarget");
        assertEquals("asset", ct.getString("scope"));
        assertEquals("asset.clientAuth.token", ct.getString("displayPath"));
        assertEquals("clientAuth", ct.getString("entryKey"));
        assertEquals("token", ct.getString("fieldPath"));
    }

    /**
     * 前提：compactAuth 对 inherit 客户端接口。
     * 期望：含 mode 与回填的 authProfileId。
     */
    @Test
    @Order(3)
    @DisplayName("compactAuth 含 profileId")
    void compactAuth_fillsProfileId() {
        JSONObject auth = AuthHeaderHintSupport.compactAuth(
                "{\"mode\":\"inherit\"}", PROJECT_AUTH, "/api/cart");
        assertEquals("inherit", auth.getString("mode"));
        assertEquals("clientBearer", auth.getString("authProfileId"));
        assertFalse(auth.containsKey("valueTemplate"));
    }

    /**
     * 前提：管理端路径。
     * 期望：adminBearer + asset.adminAuth.token。
     */
    @Test
    @Order(4)
    @DisplayName("admin 路径回传 asset 凭证目标")
    void putAuthFields_adminPath_returnsAdminAsset() {
        JSONObject target = new JSONObject();
        AuthHeaderHintSupport.putAuthFields(
                target, "{\"mode\":\"inherit\"}", PROJECT_AUTH, "/system/user/list");
        JSONObject hint = target.getJSONObject("headerHint");
        assertEquals("adminBearer", hint.getString("profileId"));
        assertFalse(hint.containsKey("displayPath"));
        assertTrue(hint.getString("valueTemplate").contains("asset.adminAuth.token"));
        assertEquals("asset.adminAuth.token", hint.getJSONObject("credentialTarget").getString("displayPath"));
        assertEquals("adminAuth", hint.getJSONObject("credentialTarget").getString("entryKey"));
    }

    /**
     * 前提：apiAuthJson 为 null / 空白（接口缺 requestValue.auth）。
     * 期望：不抛错；auth.modeMissing=true；无 headerHint。
     */
    @Test
    @Order(5)
    @DisplayName("缺 auth 桶标 modeMissing")
    void putAuthFields_blankAuth_modeMissing() {
        JSONObject target = new JSONObject();
        AuthHeaderHintSupport.putAuthFields(target, null, PROJECT_AUTH, "/api/orders");
        assertTrue(target.getJSONObject("auth").getBooleanValue("modeMissing"));
        assertNull(target.get("headerHint"));

        JSONObject compact = AuthHeaderHintSupport.compactAuth("  ", PROJECT_AUTH, "/api/orders");
        assertTrue(compact.getBooleanValue("modeMissing"));
    }

    /**
     * 前提：auth 缺 mode 或 mode 非法。
     * 期望：不抛错；auth.modeInvalid=true；无 headerHint。
     */
    @Test
    @Order(6)
    @DisplayName("非法 mode 标 modeInvalid")
    void putAuthFields_invalidMode_modeInvalid() {
        JSONObject target = new JSONObject();
        AuthHeaderHintSupport.putAuthFields(
                target, "{\"mode\":\"bearer\"}", PROJECT_AUTH, "/api/orders");
        assertTrue(target.getJSONObject("auth").getBooleanValue("modeInvalid"));
        assertEquals("bearer", target.getJSONObject("auth").getString("mode"));
        assertNull(target.get("headerHint"));

        JSONObject missingMode = new JSONObject();
        AuthHeaderHintSupport.putAuthFields(
                missingMode, "{\"authProfileId\":\"x\"}", PROJECT_AUTH, "/api/orders");
        assertTrue(missingMode.getJSONObject("auth").getBooleanValue("modeInvalid"));
        assertNull(missingMode.get("headerHint"));
    }

    /**
     * 前提：mode=override 自定义无效 Bearer。
     * 期望：headerHint 用接口模板；auth 含 header；无 profileId/credentialTarget。
     */
    @Test
    @Order(7)
    @DisplayName("override 回传自定义 headerHint")
    void putAuthFields_override_returnsCustomHeader() {
        String apiAuth = """
                {"mode":"override","header":{"name":"Authorization","valueTemplate":"Bearer invalid-token"}}
                """;
        JSONObject target = new JSONObject();
        AuthHeaderHintSupport.putAuthFields(target, apiAuth, PROJECT_AUTH, "/api/orders");
        assertEquals("override", target.getJSONObject("auth").getString("mode"));
        assertEquals("Authorization", target.getJSONObject("auth").getJSONObject("header").getString("name"));
        JSONObject hint = target.getJSONObject("headerHint");
        assertEquals("Authorization", hint.getString("name"));
        assertEquals("Bearer invalid-token", hint.getString("valueTemplate"));
        assertFalse(hint.containsKey("profileId"));
        assertFalse(hint.containsKey("flowKey"));
        assertFalse(hint.containsKey("credentialTarget"));
    }
}
