package com.qualitest.web.controller.project;

import com.qualitest.common.annotation.Log;
import com.qualitest.common.core.controller.BaseController;
import com.qualitest.common.core.domain.R;
import com.qualitest.common.core.page.TableDataInfo;
import com.qualitest.common.core.text.Convert;
import com.qualitest.common.enums.BusinessType;
import com.qualitest.common.utils.poi.ExcelUtil;
import com.qualitest.project.domain.TestProjectApiGroup;
import com.qualitest.project.enums.TestProjectMemberPerm;
import com.qualitest.project.params.TestProjectApiGroupParams;
import com.qualitest.project.result.TestProjectApiGroupResult;
import com.qualitest.project.service.ITestProjectApiGroupService;
import com.qualitest.project.service.ITestProjectMemberService;
import jakarta.servlet.http.HttpServletResponse;
import lombok.AllArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 测试项目接口分组。
 * 列表、导出须带项目 id，并要求该项目的 api:view。
 * 按分组 id 访问时先查库所属项目再判定权限。
 * 新增要求请求体项目具备 api:edit。
 * 修改按库中所属项目校验 api:edit，并把项目 id 钉回库中值。
 * 批量删除在方法内按每条分组所属项目校验 api:edit。
 *
 * @author qualitest
 * @date 2026-02-05
 */
@RestController
@RequestMapping("/project/testProjectApiGroup")
@AllArgsConstructor
public class TestProjectApiGroupController extends BaseController {

    private final ITestProjectApiGroupService testProjectApiGroupService;
    private final ITestProjectMemberService testProjectMemberService;

    /**
     * 查询测试项目 API 分组列表。须带项目 id，并具备该项目的 api:view。
     */
    @PreAuthorize("@ss.hasPermi('project:testProject:list') and @ps.hasPermi(#params.testProjectId, 'api:view')")
    @GetMapping("/list")
    public TableDataInfo list(TestProjectApiGroupParams params) {
        startPage();
        List<TestProjectApiGroupResult> list = testProjectApiGroupService.selectTestProjectApiGroupResultList(params);
        return getDataTable(list);
    }

    /**
     * 导出测试项目 API 分组列表。须带项目 id，并具备该项目的 api:view。
     */
    @PreAuthorize("@ss.hasPermi('project:testProject:export') and @ps.hasPermi(#params.testProjectId, 'api:view')")
    @Log(title = "测试项目API分组", businessType = BusinessType.EXPORT)
    @PostMapping("/export")
    public void export(HttpServletResponse response, TestProjectApiGroupParams params) {
        List<TestProjectApiGroupResult> list = testProjectApiGroupService.selectTestProjectApiGroupResultList(params);
        ExcelUtil<TestProjectApiGroupResult> util = new ExcelUtil<>(TestProjectApiGroupResult.class);
        util.exportExcel(response, list, "测试项目API分组数据");
    }

    /**
     * 获取测试项目 API 分组详细信息。按分组 id 查库所属项目，再要求该项目的 api:view。
     */
    @PreAuthorize("@ss.hasPermi('project:testProject:query') and @ps.hasApiGroupPermi(#apiGroupId, 'api:view')")
    @GetMapping(value = "/{apiGroupId}")
    public R<TestProjectApiGroupResult> getInfo(@PathVariable("apiGroupId") Long apiGroupId) {
        return ok(testProjectApiGroupService.selectTestProjectApiGroupResult(apiGroupId));
    }

    /**
     * 新增测试项目 API 分组。须具备请求体项目的 api:edit。项目 id 为空时判定失败。
     */
    @PreAuthorize("@ss.hasPermi('project:testProject:add') and @ps.hasPermi(#testProjectApiGroup.testProjectId, 'api:edit')")
    @Log(title = "测试项目API分组", businessType = BusinessType.INSERT)
    @PostMapping
    public R<Void> add(@RequestBody TestProjectApiGroup testProjectApiGroup) {
        return toR(testProjectApiGroupService.insertTestProjectApiGroup(testProjectApiGroup));
    }

    /**
     * 修改测试项目 API 分组。
     * 按分组 id 查库所属项目，再要求该项目的 api:edit。
     * 写库前把项目 id 钉回库中值，禁止改挂项目。
     */
    @PreAuthorize("@ss.hasPermi('project:testProject:edit') and @ps.hasApiGroupPermi(#testProjectApiGroup.apiGroupId, 'api:edit')")
    @Log(title = "测试项目API分组", businessType = BusinessType.UPDATE)
    @PutMapping
    public R<Void> edit(@RequestBody TestProjectApiGroup testProjectApiGroup) {
        if (testProjectApiGroup.getApiGroupId() == null) {
            throw new com.qualitest.common.exception.ServiceException("apiGroupId 不能为空");
        }
        TestProjectApiGroupResult existing = testProjectApiGroupService.selectTestProjectApiGroupResult(
                testProjectApiGroup.getApiGroupId());
        if (existing == null) {
            throw new com.qualitest.common.exception.ServiceException("分组不存在");
        }
        testProjectApiGroup.setTestProjectId(existing.getTestProjectId());
        return toR(testProjectApiGroupService.updateTestProjectApiGroup(testProjectApiGroup));
    }

    /**
     * 删除测试项目 API 分组。批量 id 在方法内按每条分组所属项目校验 api:edit。
     */
    @PreAuthorize("@ss.hasPermi('project:testProject:remove')")
    @Log(title = "测试项目API分组", businessType = BusinessType.DELETE)
    @DeleteMapping("/{apiGroupIds}")
    public R<Void> remove(@PathVariable Long[] apiGroupIds) {
        List<Long> idList = Convert.toLongList(apiGroupIds);
        for (Long id : idList) {
            TestProjectApiGroupResult existing = testProjectApiGroupService.selectTestProjectApiGroupResult(id);
            if (existing == null || existing.getTestProjectId() == null) {
                throw new com.qualitest.common.exception.ServiceException("分组不存在");
            }
            testProjectMemberService.requirePerm(
                    existing.getTestProjectId(), TestProjectMemberPerm.API_EDIT);
        }
        return toR(testProjectApiGroupService.logicDeleteTestProjectApiGroupByIdList(idList));
    }
}
