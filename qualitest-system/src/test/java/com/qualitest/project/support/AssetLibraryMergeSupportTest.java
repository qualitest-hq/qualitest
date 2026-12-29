package com.qualitest.project.support;

import com.qualitest.project.domain.TestProjectAsset;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * 测 AssetLibraryMergeSupport：SKIP / MERGE_FIELDS / REPLACE_ENTRY。
 * 边界：纯函数，无 DB。
 * 单跑：mvn test -DskipTests=false -pl qualitest-system -am -Dtest=AssetLibraryMergeSupportTest
 */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class AssetLibraryMergeSupportTest {

    /**
     * 前提：已有 adminAuth.token=old，incoming 同 key 且 token=new。
     * 期望：SKIP 后仍为 old，条数不变。
     */
    @Test
    @Order(1)
    @DisplayName("SKIP 同名不覆盖")
    void skipExisting() {
        List<TestProjectAsset> existing = new ArrayList<>();
        existing.add(TestProjectAsset.builder().id(1L).key("adminAuth").value(Map.of("token", "old")).build());
        List<TestProjectAsset> merged = AssetLibraryMergeSupport.merge(
                existing,
                List.of(TestProjectAsset.builder().key("adminAuth").value(Map.of("token", "new")).build()),
                AssetLibraryMergeSupport.Strategy.SKIP_EXISTING_KEY);
        assertEquals("old", ((Map<?, ?>) merged.get(0).getValue()).get("token"));
        assertEquals(1, merged.size());
    }

    /**
     * 前提：已有 username 与 token，incoming 只带 token。
     * 期望：MERGE 后 username 保留，token 换成 new。
     */
    @Test
    @Order(2)
    @DisplayName("MERGE 保留未改字段")
    void mergeFields() {
        List<TestProjectAsset> existing = new ArrayList<>();
        existing.add(TestProjectAsset.builder().id(1L).key("adminAuth")
                .value(Map.of("username", "admin", "token", "old")).build());
        AssetLibraryMergeSupport.applyOne(
                existing,
                TestProjectAsset.builder().key("adminAuth").value(Map.of("token", "new")).build(),
                AssetLibraryMergeSupport.Strategy.MERGE_FIELDS);
        Map<?, ?> value = (Map<?, ?>) existing.get(0).getValue();
        assertEquals("admin", value.get("username"));
        assertEquals("new", value.get("token"));
    }

    /**
     * 前提：已有 username 与 token，incoming value 只有 token。
     * 期望：REPLACE 后只剩 token。
     */
    @Test
    @Order(3)
    @DisplayName("REPLACE 整段换 value")
    void replaceEntry() {
        List<TestProjectAsset> existing = new ArrayList<>();
        existing.add(TestProjectAsset.builder().id(1L).key("adminAuth")
                .value(Map.of("username", "admin", "token", "old")).build());
        AssetLibraryMergeSupport.applyOne(
                existing,
                TestProjectAsset.builder().id(1L).key("adminAuth").value(Map.of("token", "only")).build(),
                AssetLibraryMergeSupport.Strategy.REPLACE_ENTRY);
        Map<?, ?> value = (Map<?, ?>) existing.get(0).getValue();
        assertEquals("only", value.get("token"));
        assertFalse(value.containsKey("username"));
    }
}
