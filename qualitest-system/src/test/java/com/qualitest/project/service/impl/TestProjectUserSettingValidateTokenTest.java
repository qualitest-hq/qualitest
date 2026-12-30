package com.qualitest.project.service.impl;

import com.qualitest.common.exception.ServiceException;
import com.qualitest.project.domain.TestProjectUserSetting;
import com.qualitest.project.enums.TestProjectMemberPerm;
import com.qualitest.project.mapper.TestProjectUserSettingMapper;
import com.qualitest.project.service.ITestProjectMemberService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 测谁：项目 Token 校验。
 * 边界：Token 行存在后仍复核该用户仍是成员且仍具备 token:use；退项或失权则失败。
 * 单跑：mvn test -DskipTests=false -pl qualitest-system -am -Dtest=TestProjectUserSettingValidateTokenTest
 */
@ExtendWith(MockitoExtension.class)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class TestProjectUserSettingValidateTokenTest {

    @Mock
    private TestProjectUserSettingMapper testProjectUserSettingMapper;
    @Mock
    private ITestProjectMemberService testProjectMemberService;

    @InjectMocks
    private TestProjectUserSettingServiceImpl settingService;

    /**
     * 前提：Token 行存在，用户仍是成员且有 token:use。
     * 期望：返回该设置行。
     */
    @Test
    @Order(1)
    @DisplayName("成员且有 token:use 时 Token 通过")
    void validate_okWhenMemberHasTokenUse() {
        TestProjectUserSetting setting = TestProjectUserSetting.builder()
                .testProjectId(1L)
                .userId(9L)
                .projectToken("tok")
                .build();
        when(testProjectUserSettingMapper.selectByProjectToken("tok")).thenReturn(setting);

        TestProjectUserSetting got = settingService.validateProjectToken("tok");

        assertEquals(9L, got.getUserId());
        verify(testProjectMemberService).requirePerm(1L, 9L, TestProjectMemberPerm.TOKEN_USE);
    }

    /**
     * 前提：Token 行仍在，但角色已失去 token:use。
     * 期望：校验失败。
     */
    @Test
    @Order(2)
    @DisplayName("失去 token:use 后旧 Token 失败")
    void validate_failsWhenTokenUseLost() {
        TestProjectUserSetting setting = TestProjectUserSetting.builder()
                .testProjectId(1L)
                .userId(9L)
                .projectToken("tok")
                .build();
        when(testProjectUserSettingMapper.selectByProjectToken("tok")).thenReturn(setting);
        doThrow(new ServiceException("当前角色无权限：使用项目 Token"))
                .when(testProjectMemberService)
                .requirePerm(1L, 9L, TestProjectMemberPerm.TOKEN_USE);

        assertThrows(ServiceException.class, () -> settingService.validateProjectToken("tok"));
    }

    /**
     * 前提：Token 行仍在，但用户已不是项目成员。
     * 期望：校验失败。
     */
    @Test
    @Order(3)
    @DisplayName("已退项后旧 Token 失败")
    void validate_failsWhenLeftProject() {
        TestProjectUserSetting setting = TestProjectUserSetting.builder()
                .testProjectId(1L)
                .userId(9L)
                .projectToken("tok")
                .build();
        when(testProjectUserSettingMapper.selectByProjectToken("tok")).thenReturn(setting);
        doThrow(new ServiceException("您不是该项目成员，无权限访问"))
                .when(testProjectMemberService)
                .requirePerm(1L, 9L, TestProjectMemberPerm.TOKEN_USE);

        assertThrows(ServiceException.class, () -> settingService.validateProjectToken("tok"));
    }
}
