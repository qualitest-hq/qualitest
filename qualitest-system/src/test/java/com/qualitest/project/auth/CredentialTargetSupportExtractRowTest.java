package com.qualitest.project.auth;

import com.qualitest.project.auth.CredentialTargetSupport.CredentialTarget;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * 测 CredentialTargetSupport.targetFromExtractRow：只认 name 完整路径。
 * 边界：asset 合法路径；非完整路径无效。
 * 单跑：mvn test -DskipTests=false -pl qualitest-system -am -Dtest=CredentialTargetSupportExtractRowTest
 */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class CredentialTargetSupportExtractRowTest {

    /**
     * 前提：name=asset.clientAuth.token。
     * 期望：解析为 asset 凭证目标。
     */
    @Test
    @Order(1)
    @DisplayName("完整 asset 路径可解析")
    void targetFromExtractRow_fullAssetPath_ok() {
        CredentialTarget target = CredentialTargetSupport.targetFromExtractRow(
                Map.of("name", "asset.clientAuth.token", "from", "body", "expr", "$.data.token"));
        assertNotNull(target);
        assertEquals("asset", target.scope());
        assertEquals("clientAuth", target.entryKey());
        assertEquals("token", target.fieldPath());
    }

    /**
     * 前提：name 缺少作用域前缀。
     * 期望：返回 null。
     */
    @Test
    @Order(2)
    @DisplayName("非完整路径无效")
    void targetFromExtractRow_incompleteName_null() {
        assertNull(CredentialTargetSupport.targetFromExtractRow(
                Map.of("name", "token", "from", "body", "expr", "$.data.token")));
    }
}
