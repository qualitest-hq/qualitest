package com.qualitest.flow.openhttp;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 检查开放路由的保留 path 判断。
 * 登录口、管理接口、文档口和根路径应视为保留；普通业务 path 不应视为保留。
 * 单跑：mvn test -DskipTests=false -pl qualitest-system -am -Dtest=OpenHttpRouteCatalogRulesTest
 */
class OpenHttpRouteCatalogRulesTest {

    /**
     * 前提：分别给出登录口、管理接口、文档相关路径、根路径和普通业务 path。
     * 期望：平台路径判定为保留，/v3/refund 与 /projects 不判定为保留。
     */
    @Test
    @DisplayName("管理面与文档口视为保留，业务 path 不保留")
    void reserved_platformVsBusiness() {
        assertTrue(OpenHttpRouteCatalog.reserved("/login"));
        assertTrue(OpenHttpRouteCatalog.reserved("/project/testProject"));
        assertTrue(OpenHttpRouteCatalog.reserved("/api/project/mcp"));
        assertTrue(OpenHttpRouteCatalog.reserved("/"));
        assertFalse(OpenHttpRouteCatalog.reserved("/v3/refund"));
        assertFalse(OpenHttpRouteCatalog.reserved("/projects"));
    }
}
