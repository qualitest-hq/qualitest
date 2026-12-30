package com.qualitest.web.controller.project;

import com.qualitest.common.annotation.Log;
import com.qualitest.common.core.controller.BaseController;
import com.qualitest.common.core.domain.R;
import com.qualitest.common.enums.BusinessType;
import com.qualitest.common.exception.ServiceException;
import com.qualitest.common.utils.DateUtils;
import com.qualitest.project.domain.TestProjectUserSetting;
import com.qualitest.project.params.TestProjectUserSettingSubmitParams;
import com.qualitest.project.service.ITestProjectUserSettingService;
import lombok.AllArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/**
 * 测试项目用户设置接口。
 * 编辑个人设置、切换环境要求当前用户是该项目成员。
 * 刷新项目 Token 要求该项目的 token:use。
 * 写库前仍校验设置行属于当前登录用户。
 *
 * @author qualitest
 * @date 2026-02-09
 */
@RestController
@RequestMapping("/project/testProjectUserSetting")
@AllArgsConstructor
public class TestProjectUserSettingController extends BaseController {

    private final ITestProjectUserSettingService testProjectUserSettingService;

    /**
     * 编辑测试项目用户设置。当前用户须是该项目成员。项目 id 为空时判定失败。写库前仍校验设置行属于当前登录用户。
     */
    @PreAuthorize("@ss.hasAnyPermi('project:testProject:query,project:testProject:edit') and @ps.isMember(#submitParams.testProjectId)")
    @Log(title = "编辑测试项目用户设置", businessType = BusinessType.UPDATE)
    @PostMapping("/edit")
    public R<Void> edit(@RequestBody TestProjectUserSettingSubmitParams submitParams) {
        Long userId = getUserId();
        Long testProjectId = submitParams.getTestProjectId();

        TestProjectUserSetting existing = testProjectUserSettingService.getUserSettingForProjectSetting(testProjectId, userId);
        if (!userId.equals(existing.getUserId())) {
            throw new ServiceException("无权修改该数据");
        }
        existing.setTestProjectEnvId(submitParams.getTestProjectEnvId());
        existing.setUpdateTime(DateUtils.getNowDate());
        return toR(testProjectUserSettingService.updateTestProjectUserSetting(existing));
    }

    /**
     * 更新测试项目用户设置的环境ID。当前用户须是该项目成员。项目 id 为空时判定失败。写库前仍校验设置行属于当前登录用户。
     */
    @PreAuthorize("@ss.hasAnyPermi('project:testProject:query,project:testProject:edit') and @ps.isMember(#submitParams.testProjectId)")
    @Log(title = "更新测试环境", businessType = BusinessType.UPDATE)
    @PutMapping("/updateEnv")
    public R<Void> updateEnv(@RequestBody TestProjectUserSettingSubmitParams submitParams) {
        Long userId = getUserId();
        Long testProjectId = submitParams.getTestProjectId();

        TestProjectUserSetting existing = testProjectUserSettingService.getUserSettingForProjectSetting(testProjectId, userId);
        if (!userId.equals(existing.getUserId())) {
            throw new ServiceException("无权修改该数据");
        }

        existing.setTestProjectEnvId(submitParams.getTestProjectEnvId());
        existing.setUpdateTime(DateUtils.getNowDate());
        return toR(testProjectUserSettingService.updateTestProjectUserSetting(existing));
    }

    /**
     * 根据项目 ID 刷新项目 Token。须具备该项目的 token:use。项目 id 为空时判定失败。写库前仍校验设置行属于当前登录用户。
     */
    @PreAuthorize("@ss.hasAnyPermi('project:testProject:query,project:testProject:edit') and @ps.hasPermi(#testProjectId, 'token:use')")
    @Log(title = "刷新项目Token", businessType = BusinessType.UPDATE)
    @PostMapping("/refreshToken/project/{testProjectId}")
    public R<String> refreshTokenByProjectId(@PathVariable("testProjectId") Long testProjectId) {
        Long userId = getUserId();

        TestProjectUserSetting setting = testProjectUserSettingService.getUserSettingForProjectSetting(testProjectId, userId);
        if (!userId.equals(setting.getUserId())) {
            throw new ServiceException("无权刷新该Token");
        }

        String newToken = testProjectUserSettingService.refreshProjectToken(setting.getTestProjectUserSettingId());
        return ok(newToken);
    }
}
