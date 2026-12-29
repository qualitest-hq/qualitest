package com.qualitest.project.support;

import com.qualitest.api.model.ProjectAuthConfig.ProjectAuthProfile;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * 测 AuthProfileLibraryMergeSupport：SKIP_EXISTING_NAME / MERGE_BY_ID / REPLACE_ALL。
 * 边界：纯函数，无 DB。
 * 单跑：mvn test -DskipTests=false -pl qualitest-system -am -Dtest=AuthProfileLibraryMergeSupportTest
 */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class AuthProfileLibraryMergeSupportTest {

    /**
     * 前提：已有端名「管理端」，incoming 同名不同头。
     * 期望：SKIP 后仍保留原头。
     */
    @Test
    @Order(1)
    @DisplayName("SKIP 同名端不覆盖")
    void skipExistingName() {
        ProjectAuthProfile existing = ProjectAuthProfile.builder().id("a").name("管理端").headerName("H").build();
        ProjectAuthProfile incoming = ProjectAuthProfile.builder().id("b").name("管理端").headerName("X").build();
        List<ProjectAuthProfile> merged = AuthProfileLibraryMergeSupport.merge(
                List.of(existing), List.of(incoming), AuthProfileLibraryMergeSupport.Strategy.SKIP_EXISTING_NAME);
        assertEquals(1, merged.size());
        assertEquals("H", merged.get(0).getHeaderName());
    }

    /**
     * 前提：已有 id=a，incoming 同 id 改名改头。
     * 期望：MERGE_BY_ID 整条换成 incoming。
     */
    @Test
    @Order(2)
    @DisplayName("MERGE_BY_ID 替换同 id")
    void mergeById() {
        ProjectAuthProfile existing = ProjectAuthProfile.builder().id("a").name("管理端").headerName("H").build();
        ProjectAuthProfile incoming = ProjectAuthProfile.builder().id("a").name("管理端2").headerName("X").build();
        List<ProjectAuthProfile> merged = AuthProfileLibraryMergeSupport.merge(
                List.of(existing), List.of(incoming), AuthProfileLibraryMergeSupport.Strategy.MERGE_BY_ID);
        assertEquals("X", merged.get(0).getHeaderName());
        assertEquals("管理端2", merged.get(0).getName());
    }

    /**
     * 前提：旧表一端，incoming 另一端。
     * 期望：REPLACE_ALL 丢掉旧表。
     */
    @Test
    @Order(3)
    @DisplayName("REPLACE_ALL 丢掉旧表")
    void replaceAll() {
        ProjectAuthProfile existing = ProjectAuthProfile.builder().id("a").name("旧").build();
        ProjectAuthProfile incoming = ProjectAuthProfile.builder().id("b").name("新").build();
        List<ProjectAuthProfile> merged = AuthProfileLibraryMergeSupport.merge(
                List.of(existing), List.of(incoming), AuthProfileLibraryMergeSupport.Strategy.REPLACE_ALL);
        assertEquals(1, merged.size());
        assertEquals("b", merged.get(0).getId());
        assertNull(AuthProfileLibraryMergeSupport.findByName(merged, "旧"));
    }
}
