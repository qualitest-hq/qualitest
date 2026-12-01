package com.qualitest.project.enums;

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
 * 测谁：TestProjectMemberRole 角色 code 解析与身份判定。
 * 边界：owner/admin/sysAdmin、自定义 code、null。
 * 单跑：mvn test -DskipTests=false -pl qualitest-system -am -Dtest=TestProjectMemberRoleTest
 */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class TestProjectMemberRoleTest {

    /**
     * 前提：种子角色与未知自定义 code。
     * 期望：已知可解析；未知自定义返回 null；空值返回 null。
     */
    @Test
    @Order(1)
    @DisplayName("getByCodeOrNull 保留已知并拒绝未知 code")
    void getByCodeOrNull_keepsKnownAndRejectsUnknown() {
        assertEquals(TestProjectMemberRole.OWNER, TestProjectMemberRole.getByCodeOrNull("owner"));
        assertEquals(TestProjectMemberRole.BACKEND, TestProjectMemberRole.getByCodeOrNull("backend"));
        assertEquals(TestProjectMemberRole.FRONTEND, TestProjectMemberRole.getByCodeOrNull("frontend"));
        assertNull(TestProjectMemberRole.getByCodeOrNull("custom_role"));
        assertNull(TestProjectMemberRole.getByCodeOrNull(null));
        assertNull(TestProjectMemberRole.getByCodeOrNull(""));
    }

    /**
     * 前提：所有者与管理员角色 code。
     * 期望：isOwner / isAdmin 为 true。
     */
    @Test
    @Order(3)
    @DisplayName("isOwner 与 isAdmin 识别种子角色")
    void isOwnerAndAdmin() {
        assertTrue(TestProjectMemberRole.isOwner(TestProjectMemberRole.OWNER.getCode()));
        assertTrue(TestProjectMemberRole.isAdmin(TestProjectMemberRole.ADMIN.getCode()));
        assertFalse(TestProjectMemberRole.isOwner(TestProjectMemberRole.ADMIN.getCode()));
        assertFalse(TestProjectMemberRole.isAdmin(TestProjectMemberRole.OWNER.getCode()));
        assertFalse(TestProjectMemberRole.isOwner(TestProjectMemberRole.BACKEND.getCode()));
        assertFalse(TestProjectMemberRole.isAdmin(TestProjectMemberRole.FRONTEND.getCode()));
    }

    /**
     * 前提：虚拟超管 sysAdmin。
     * 期望：isSysAdmin 为 true；其它种子角色为 false。
     */
    @Test
    @Order(4)
    @DisplayName("isSysAdmin 识别虚拟超管")
    void isSysAdmin() {
        assertTrue(TestProjectMemberRole.isSysAdmin(TestProjectMemberRole.SYS_ADMIN.getCode()));
        assertFalse(TestProjectMemberRole.isSysAdmin(TestProjectMemberRole.OWNER.getCode()));
        assertFalse(TestProjectMemberRole.isSysAdmin(null));
    }

    /**
     * 前提：backend / frontend 种子角色存在。
     * 期望：getByCodeOrNull 可解析。
     */
    @Test
    @Order(5)
    @DisplayName("BACKEND 与 FRONTEND 可按 code 解析")
    void backendAndFrontendResolvable() {
        assertEquals(TestProjectMemberRole.BACKEND,
                TestProjectMemberRole.getByCodeOrNull(TestProjectMemberRole.BACKEND.getCode()));
        assertEquals(TestProjectMemberRole.FRONTEND,
                TestProjectMemberRole.getByCodeOrNull(TestProjectMemberRole.FRONTEND.getCode()));
        assertNull(TestProjectMemberRole.getByCodeOrNull("unknown_custom"));
    }
}
