package com.qualitest.project.support;

import com.qualitest.project.domain.TestProjectApiGroup;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 测 ApiGroupPathSupport：分组点号路径与子孙 id。
 * 边界：纯函数，无 DB。
 * 单跑：mvn test -DskipTests=false -pl qualitest-system -am -Dtest=ApiGroupPathSupportTest
 */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class ApiGroupPathSupportTest {

    /**
     * 前提：三级分组 管理端 / 系统 / 登录。
     * 期望：叶子点号路径为「管理端.系统.登录」；根分组子孙含自身与两级子节点。
     */
    @Test
    @Order(1)
    @DisplayName("点号路径按父链拼接")
    void dottedPath_joinsParents() {
        List<TestProjectApiGroup> groups = List.of(
                TestProjectApiGroup.builder().apiGroupId(1L).parentId(0L).groupName("管理端").build(),
                TestProjectApiGroup.builder().apiGroupId(2L).parentId(1L).groupName("系统").build(),
                TestProjectApiGroup.builder().apiGroupId(3L).parentId(2L).groupName("登录").build()
        );
        assertEquals("管理端.系统.登录", ApiGroupPathSupport.dottedPath(groups, 3L));
        assertTrue(ApiGroupPathSupport.selfAndDescendantIds(groups, 1L).containsAll(List.of(1L, 2L, 3L)));
    }
}
