package com.qualitest.web.controller.project;

import com.qualitest.common.annotation.Log;
import com.qualitest.common.core.controller.BaseController;
import com.qualitest.common.core.domain.R;
import com.qualitest.common.core.page.TableDataInfo;
import com.qualitest.common.core.text.Convert;
import com.qualitest.common.enums.BusinessType;
import com.qualitest.common.utils.SecurityUtils;
import com.qualitest.common.utils.poi.ExcelUtil;
import com.qualitest.project.domain.TestProjectEnv;
import com.qualitest.project.enums.TestProjectMemberPerm;
import com.qualitest.project.params.TestProjectEnvParams;
import com.qualitest.project.params.TestProjectEnvReorderParams;
import com.qualitest.project.result.TestProjectEnvResult;
import com.qualitest.project.service.ITestProjectEnvService;
import com.qualitest.project.service.ITestProjectMemberService;
import jakarta.servlet.http.HttpServletResponse;
import lombok.AllArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Objects;

/**
 * 测试项目环境接口。
 * 列表、导出须带项目 id，并要求该项目的 env:view。
 * 按环境 id 访问时先查库所属项目再判定权限。
 * 新增、排序要求请求中的项目具备 env:edit。
 * 修改按库中所属项目校验 env:edit，并把项目 id 钉回库中值。
 * 批量删除在方法内按每条环境所属项目校验 env:edit。
 *
 * @author qualitest
 * @date 2026-02-05
 */
@RestController
@RequestMapping("/project/testProjectEnv")
@AllArgsConstructor
public class TestProjectEnvController extends BaseController {

    private final ITestProjectEnvService testProjectEnvService;
    private final ITestProjectMemberService testProjectMemberService;

    /**
     * 查询测试项目环境列表。须带项目 id，并具备该项目的 env:view。
     */
    @PreAuthorize("@ss.hasPermi('project:testProject:list') and @ps.hasPermi(#params.testProjectId, 'env:view')")
    @GetMapping("/list")
    public TableDataInfo list(TestProjectEnvParams params) {
        params.setUserId(SecurityUtils.getUserId());
        startPage();
        List<TestProjectEnvResult> list = testProjectEnvService.selectTestProjectEnvResultList(params);
        return getDataTable(list);
    }

    /**
     * 导出测试项目环境列表。须带项目 id，并具备该项目的 env:view。
     */
    @PreAuthorize("@ss.hasPermi('project:testProject:export') and @ps.hasPermi(#params.testProjectId, 'env:view')")
    @Log(title = "测试项目环境", businessType = BusinessType.EXPORT)
    @PostMapping("/export")
    public void export(HttpServletResponse response, TestProjectEnvParams params) {
        params.setUserId(SecurityUtils.getUserId());
        List<TestProjectEnvResult> list = testProjectEnvService.selectTestProjectEnvResultList(params);
        ExcelUtil<TestProjectEnvResult> util = new ExcelUtil<>(TestProjectEnvResult.class);
        util.exportExcel(response, list, "测试项目环境数据");
    }

    /**
     * 获取测试项目环境详细信息。按环境 id 查库所属项目，再要求该项目的 env:view。
     */
    @PreAuthorize("@ss.hasPermi('project:testProject:query') and @ps.hasEnvPermi(#testProjectEnvId, 'env:view')")
    @GetMapping(value = "/{testProjectEnvId}")
    public R<TestProjectEnvResult> getInfo(@PathVariable("testProjectEnvId") Long testProjectEnvId) {
        return ok(testProjectEnvService.selectTestProjectEnvResult(testProjectEnvId));
    }

    /**
     * 新增测试项目环境。须具备请求体项目的 env:edit。项目 id 为空时判定失败。
     */
    @PreAuthorize("@ss.hasPermi('project:testProject:add') and @ps.hasPermi(#testProjectEnv.testProjectId, 'env:edit')")
    @Log(title = "测试项目环境", businessType = BusinessType.INSERT)
    @PostMapping
    public R<Void> add(@RequestBody TestProjectEnv testProjectEnv) {
        if (Objects.isNull(testProjectEnv.getUserId())) {
            testProjectEnv.setUserId(SecurityUtils.getUserId());
        }
        return toR(testProjectEnvService.insertTestProjectEnv(testProjectEnv));
    }

    /**
     * 修改测试项目环境。
     * 按环境 id 查库所属项目，再要求该项目的 env:edit。
     * 写库前把项目 id 钉回库中值，禁止改挂项目。
     */
    @PreAuthorize("@ss.hasPermi('project:testProject:edit') and @ps.hasEnvPermi(#testProjectEnv.testProjectEnvId, 'env:edit')")
    @Log(title = "测试项目环境", businessType = BusinessType.UPDATE)
    @PutMapping
    public R<Void> edit(@RequestBody TestProjectEnv testProjectEnv) {
        if (testProjectEnv.getTestProjectEnvId() == null) {
            throw new com.qualitest.common.exception.ServiceException("testProjectEnvId 不能为空");
        }
        TestProjectEnvResult existing = testProjectEnvService.selectTestProjectEnvResult(
                testProjectEnv.getTestProjectEnvId());
        if (existing == null) {
            throw new com.qualitest.common.exception.ServiceException("环境不存在");
        }
        testProjectEnv.setTestProjectId(existing.getTestProjectId());
        return toR(testProjectEnvService.updateTestProjectEnv(testProjectEnv));
    }

    /**
     * 拖动排序（批量更新 sort_num）。须具备请求体项目的 env:edit。
     */
    @PreAuthorize("@ss.hasPermi('project:testProject:edit') and @ps.hasPermi(#params.testProjectId, 'env:edit')")
    @Log(title = "测试项目环境排序", businessType = BusinessType.UPDATE)
    @PutMapping("/reorder")
    public R<Void> reorder(@RequestBody TestProjectEnvReorderParams params) {
        testProjectEnvService.reorderTestProjectEnvs(
                params.getTestProjectId(),
                params.getOrderedEnvIds(),
                SecurityUtils.getUserId());
        return ok();
    }

    /**
     * 删除测试项目环境。批量 id 在方法内按每条环境所属项目校验 env:edit。
     */
    @PreAuthorize("@ss.hasPermi('project:testProject:remove')")
    @Log(title = "测试项目环境", businessType = BusinessType.DELETE)
    @DeleteMapping("/{testProjectEnvIds}")
    public R<Void> remove(@PathVariable Long[] testProjectEnvIds) {
        List<Long> idList = Convert.toLongList(testProjectEnvIds);
        for (Long id : idList) {
            TestProjectEnvResult existing = testProjectEnvService.selectTestProjectEnvResult(id);
            if (existing == null || existing.getTestProjectId() == null) {
                throw new com.qualitest.common.exception.ServiceException("环境不存在");
            }
            testProjectMemberService.requirePerm(existing.getTestProjectId(), TestProjectMemberPerm.ENV_EDIT);
        }
        return toR(testProjectEnvService.logicDeleteTestProjectEnvByIdList(idList));
    }
}
