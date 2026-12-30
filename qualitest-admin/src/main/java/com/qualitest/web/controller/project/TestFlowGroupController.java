package com.qualitest.web.controller.project;

import com.qualitest.common.annotation.Log;
import com.qualitest.common.core.controller.BaseController;
import com.qualitest.common.core.domain.R;
import com.qualitest.common.core.page.TableDataInfo;
import com.qualitest.common.core.text.Convert;
import com.qualitest.common.enums.BusinessType;
import com.qualitest.common.exception.ServiceException;
import com.qualitest.project.domain.TestFlowGroup;
import com.qualitest.project.enums.TestProjectMemberPerm;
import com.qualitest.project.params.TestFlowGroupParams;
import com.qualitest.project.result.TestFlowGroupResult;
import com.qualitest.project.service.ITestFlowGroupService;
import com.qualitest.project.service.ITestProjectMemberService;
import lombok.AllArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 测试流分组接口。
 * 列表、树须带项目 id，并要求该项目的 flow:view。
 * 按分组 id 访问时先查库所属项目再判定权限。
 * 新增要求请求体项目具备 flow:edit。
 * 修改按库中所属项目校验 flow:edit，并把项目 id 钉回库中值。
 * 批量删除在方法内按每条分组所属项目校验 flow:edit。
 *
 * @author qualitest
 * @date 2026-09-24
 */
@RestController
@RequestMapping("/project/testFlowGroup")
@AllArgsConstructor
public class TestFlowGroupController extends BaseController {

    private final ITestFlowGroupService testFlowGroupService;
    private final ITestProjectMemberService testProjectMemberService;

    /**
     * 查询测试流分组列表。须带项目 id，并具备该项目的 flow:view。
     */
    @PreAuthorize("@ss.hasPermi('project:testProject:list') and @ps.hasPermi(#params.testProjectId, 'flow:view')")
    @GetMapping("/list")
    public TableDataInfo list(TestFlowGroupParams params) {
        List<TestFlowGroupResult> list = testFlowGroupService.selectTestFlowGroupResultList(params);
        return getDataTable(list);
    }

    /**
     * 查询测试流分组树。须带项目 id，并具备该项目的 flow:view。项目 id 为空时判定失败。
     */
    @PreAuthorize("@ss.hasPermi('project:testProject:list') and @ps.hasPermi(#testProjectId, 'flow:view')")
    @GetMapping("/tree")
    public R<List<TestFlowGroupResult>> tree(@RequestParam("testProjectId") Long testProjectId) {
        return ok(testFlowGroupService.selectTestFlowGroupTree(testProjectId));
    }

    /**
     * 获取测试流分组详细信息。按分组 id 查库所属项目，再要求该项目的 flow:view。
     */
    @PreAuthorize("@ss.hasPermi('project:testProject:query') and @ps.hasFlowGroupPermi(#flowGroupId, 'flow:view')")
    @GetMapping("/{flowGroupId}")
    public R<TestFlowGroupResult> getInfo(@PathVariable("flowGroupId") Long flowGroupId) {
        return ok(testFlowGroupService.selectTestFlowGroupResult(flowGroupId));
    }

    /**
     * 新增测试流分组。须具备请求体项目的 flow:edit。项目 id 为空时判定失败。
     */
    @PreAuthorize("@ss.hasPermi('project:testProject:add') and @ps.hasPermi(#testFlowGroup.testProjectId, 'flow:edit')")
    @Log(title = "测试流分组", businessType = BusinessType.INSERT)
    @PostMapping
    public R<Void> add(@RequestBody TestFlowGroup testFlowGroup) {
        return toR(testFlowGroupService.insertTestFlowGroup(testFlowGroup));
    }

    /**
     * 修改测试流分组。
     * 按分组 id 查库所属项目，再要求该项目的 flow:edit。
     * 写库前把项目 id 钉回库中值，禁止改挂项目。
     */
    @PreAuthorize("@ss.hasPermi('project:testProject:edit') and @ps.hasFlowGroupPermi(#testFlowGroup.flowGroupId, 'flow:edit')")
    @Log(title = "测试流分组", businessType = BusinessType.UPDATE)
    @PutMapping
    public R<Void> edit(@RequestBody TestFlowGroup testFlowGroup) {
        if (testFlowGroup.getFlowGroupId() == null) {
            throw new ServiceException("flowGroupId 不能为空");
        }
        TestFlowGroup existing = testFlowGroupService.selectTestFlowGroupById(testFlowGroup.getFlowGroupId());
        if (existing == null || (existing.getDelStatus() != null && existing.getDelStatus() != 0)) {
            throw new ServiceException("分组不存在");
        }
        testFlowGroup.setTestProjectId(existing.getTestProjectId());
        return toR(testFlowGroupService.updateTestFlowGroup(testFlowGroup));
    }

    /**
     * 删除测试流分组。批量 id 在方法内按每条分组所属项目校验 flow:edit。
     */
    @PreAuthorize("@ss.hasPermi('project:testProject:remove')")
    @Log(title = "测试流分组", businessType = BusinessType.DELETE)
    @DeleteMapping("/{flowGroupIds}")
    public R<Void> remove(@PathVariable Long[] flowGroupIds) {
        List<Long> idList = Convert.toLongList(flowGroupIds);
        for (Long id : idList) {
            TestFlowGroupResult existing = testFlowGroupService.selectTestFlowGroupResult(id);
            if (existing == null || existing.getTestProjectId() == null) {
                throw new ServiceException("分组不存在");
            }
            testProjectMemberService.requirePerm(existing.getTestProjectId(), TestProjectMemberPerm.FLOW_EDIT);
        }
        return toR(testFlowGroupService.logicDeleteTestFlowGroupByIdList(idList));
    }
}
