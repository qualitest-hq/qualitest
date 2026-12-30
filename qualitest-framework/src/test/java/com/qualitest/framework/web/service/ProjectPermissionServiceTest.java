package com.qualitest.framework.web.service;

import com.qualitest.common.constant.ProjectConstants;
import com.qualitest.common.exception.ServiceException;
import com.qualitest.common.utils.SecurityUtils;
import com.qualitest.project.domain.TestFlow;
import com.qualitest.project.domain.TestProjectUserSetting;
import com.qualitest.project.enums.TestProjectMemberPerm;
import com.qualitest.project.service.ITestFlowService;
import com.qualitest.project.service.ITestProjectMemberService;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/**
 * 测谁：项目权限判定服务。登录用户和项目 Token 用户都能作为操作者。
 * 边界：按流 id 先查库再验所属项目；非成员返回 false 而不是抛错。
 * 单跑：mvn test -DskipTests=false -pl qualitest-framework -am -Dtest=ProjectPermissionServiceTest
 */
@ExtendWith(MockitoExtension.class)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class ProjectPermissionServiceTest {

    @Mock
    private ITestProjectMemberService testProjectMemberService;
    @Mock
    private ITestFlowService testFlowService;

    @InjectMocks
    private ProjectPermissionService permissionService;

    private MockedStatic<SecurityUtils> securityUtils;

    @BeforeEach
    void setUp() {
        securityUtils = mockStatic(SecurityUtils.class);
    }

    @AfterEach
    void tearDown() {
        securityUtils.close();
        RequestContextHolder.resetRequestAttributes();
    }

    /**
     * 前提：JWT 用户 9 在项目 1 具备 flow:view。
     * 期望：hasPermi 为 true。
     */
    @Test
    @Order(1)
    @DisplayName("JWT 用户具备权限时 hasPermi 为 true")
    void hasPermi_jwtUserWithPerm() {
        securityUtils.when(SecurityUtils::getUserId).thenReturn(9L);
        when(testProjectMemberService.hasPerm(1L, 9L, TestProjectMemberPerm.FLOW_VIEW)).thenReturn(true);

        assertTrue(permissionService.hasPermi(1L, "flow:view"));
    }

    /**
     * 前提：无 JWT，请求属性带 Token 用户 8、项目 2，且具备 api:view。
     * 期望：按 Token 用户判定为 true。
     */
    @Test
    @Order(2)
    @DisplayName("Project Token 用户具备权限时 hasPermi 为 true")
    void hasPermi_tokenUserWithPerm() {
        securityUtils.when(SecurityUtils::getUserId).thenThrow(new ServiceException("未登录"));
        bindTokenSetting(2L, 8L);
        when(testProjectMemberService.hasPerm(2L, 8L, TestProjectMemberPerm.API_VIEW)).thenReturn(true);

        assertTrue(permissionService.hasPermi(2L, "api:view"));
        assertTrue(permissionService.hasTokenPermi("api:view"));
    }

    /**
     * 前提：流 11 属于项目 3；JWT 用户对该项目有 flow:edit。
     * 期望：hasFlowPermi 先查库再验项目权限，返回 true。
     */
    @Test
    @Order(3)
    @DisplayName("按 flowId 查库所属项目后再验权限")
    void hasFlowPermi_usesStoredProject() {
        securityUtils.when(SecurityUtils::getUserId).thenReturn(9L);
        when(testFlowService.selectTestFlowById(11L)).thenReturn(TestFlow.builder()
                .testFlowId(11L)
                .testProjectId(3L)
                .delStatus(0)
                .build());
        when(testProjectMemberService.hasPerm(3L, 9L, TestProjectMemberPerm.FLOW_EDIT)).thenReturn(true);

        assertTrue(permissionService.hasFlowPermi(11L, "flow:edit"));
    }

    /**
     * 前提：成员解析抛「不是该项目成员」。
     * 期望：判定结果为 false，不向外抛。
     */
    @Test
    @Order(4)
    @DisplayName("非成员时 hasPermi 返回 false")
    void hasPermi_nonMemberReturnsFalse() {
        securityUtils.when(SecurityUtils::getUserId).thenReturn(9L);
        when(testProjectMemberService.hasPerm(1L, 9L, TestProjectMemberPerm.FLOW_VIEW))
                .thenThrow(new ServiceException("您不是该项目成员，无权限访问"));
        when(testProjectMemberService.getCheckProjectMemberRole(1L, 9L))
                .thenThrow(new ServiceException("您不是该项目成员，无权限访问"));

        assertFalse(permissionService.hasPermi(1L, "flow:view"));
        assertFalse(permissionService.isMember(1L));
    }

    private void bindTokenSetting(Long projectId, Long userId) {
        HttpServletRequest request = mock(HttpServletRequest.class);
        TestProjectUserSetting setting = TestProjectUserSetting.builder()
                .testProjectId(projectId)
                .userId(userId)
                .build();
        when(request.getAttribute(ProjectConstants.PROJECT_SETTING_ATTR)).thenReturn(setting);
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        securityUtils.when(SecurityUtils::getUserId).thenThrow(new ServiceException("未登录"));
    }
}
