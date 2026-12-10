package com.qualitest.project.auth;

import com.qualitest.api.model.ProjectAuthConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 测 ManagedAuthHeaderApplier：占位路径收集与 extracts 路径比对。
 * 单跑：mvn test -DskipTests=false -pl qualitest-system -am -Dtest=ManagedAuthHeaderApplierTest
 */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class ManagedAuthHeaderApplierTest {

    /**
     * 前提：extract 写出 asset.adminAuth.token。
     * 期望：与模板占位路径命中。
     */
    @Test
    @Order(1)
    @DisplayName("extracts 写出托管占位路径")
    void extractsWriteAnyOf_matches() {
        Set<String> paths = Set.of("asset.adminauth.token");
        List<Map<String, Object>> extracts = List.of(
                Map.of("name", "asset.adminAuth.token", "from", "body", "expr", "$.token"));
        assertTrue(ManagedAuthHeaderApplier.extractsWriteAnyOf(extracts, paths));
        assertFalse(ManagedAuthHeaderApplier.extractsWriteAnyOf(List.of(), paths));
    }

    /**
     * 前提：项目 Profile 头模板含 asset 占位。
     * 期望：placeholderPathsInProjectAuth 非空。
     */
    @Test
    @Order(2)
    @DisplayName("收集项目 Profile 占位路径")
    void placeholderPathsInProjectAuth_nonEmpty() {
        ProjectAuthConfig config = new ProjectAuthConfig();
        ProjectAuthConfig.ProjectAuthProfile profile = new ProjectAuthConfig.ProjectAuthProfile();
        profile.setHeaderValueTemplate("Bearer {{asset.clientAuth.token}}");
        config.setAuthProfiles(List.of(profile));
        assertFalse(ManagedAuthHeaderApplier.placeholderPathsInProjectAuth(config).isEmpty());
    }
}