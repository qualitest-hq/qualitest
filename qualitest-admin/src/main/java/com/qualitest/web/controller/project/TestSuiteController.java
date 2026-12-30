package com.qualitest.web.controller.project;

import com.qualitest.common.annotation.Log;
import com.qualitest.common.core.controller.BaseController;
import com.qualitest.common.core.domain.R;
import com.qualitest.common.core.page.TableDataInfo;
import com.qualitest.common.core.text.Convert;
import com.qualitest.common.enums.BusinessType;
import com.qualitest.common.exception.ServiceException;
import com.qualitest.project.enums.TestProjectMemberPerm;
import com.qualitest.project.params.TestSuiteParams;
import com.qualitest.project.params.TestSuiteSaveParams;
import com.qualitest.project.result.TestSuiteResult;
import com.qualitest.project.service.ITestProjectMemberService;
import com.qualitest.project.service.ITestSuiteService;
import lombok.AllArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 测试套件接口。
 * 列表须带项目 id，并要求该项目的 suite:view。
 * 按套件 id 访问时先查库所属项目再判定权限。
 * 新增要求 suite:add；修改按库中所属项目要求 suite:edit，并把项目 id 钉回库中值。
 * 批量删除在方法内按每条套件所属项目校验 suite:remove。
 *
 * @author qualitest
 * @date 2026-10-28
 */
@RestController
@RequestMapping("/project/testSuite")
@AllArgsConstructor
public class TestSuiteController extends BaseController {

    private final ITestSuiteService testSuiteService;
    private final ITestProjectMemberService testProjectMemberService;

    /**
     * 查询测试套件列表。须带项目 id，并具备该项目的 suite:view。
     */
    @PreAuthorize("@ss.hasPermi('project:testProject:list') and @ps.hasPermi(#params.testProjectId, 'suite:view')")
    @GetMapping("/list")
    public TableDataInfo list(TestSuiteParams params) {
        startPage();
        List<TestSuiteResult> list = testSuiteService.selectTestSuiteResultList(params);
        return getDataTable(list);
    }

    /**
     * 获取测试套件详细信息（含项）。按套件 id 查库所属项目，再要求该项目的 suite:view。
     */
    @PreAuthorize("@ss.hasPermi('project:testProject:query') and @ps.hasSuitePermi(#testSuiteId, 'suite:view')")
    @GetMapping("/{testSuiteId}")
    public R<TestSuiteResult> getInfo(@PathVariable Long testSuiteId) {
        return ok(testSuiteService.selectTestSuiteDetail(testSuiteId));
    }

    /**
     * 新增测试套件。须具备请求体项目的 suite:add。项目 id 为空时判定失败。
     */
    @PreAuthorize("@ss.hasPermi('project:testProject:add') and @ps.hasPermi(#params.testProjectId, 'suite:add')")
    @Log(title = "测试套件", businessType = BusinessType.INSERT)
    @PostMapping
    public R<String> add(@RequestBody TestSuiteSaveParams params) {
        Long id = testSuiteService.saveTestSuite(params);
        return ok(id != null ? String.valueOf(id) : null);
    }

    /**
     * 修改测试套件（项整表替换）。
     * 按套件 id 查库所属项目，再要求该项目的 suite:edit。
     * 写库前把项目 id 钉回库中值，禁止改挂项目。
     */
    @PreAuthorize("@ss.hasPermi('project:testProject:edit') and @ps.hasSuitePermi(#params.testSuiteId, 'suite:edit')")
    @Log(title = "测试套件", businessType = BusinessType.UPDATE)
    @PutMapping
    public R<String> edit(@RequestBody TestSuiteSaveParams params) {
        if (params.getTestSuiteId() == null) {
            throw new ServiceException("testSuiteId 不能为空");
        }
        TestSuiteResult existing = testSuiteService.selectTestSuiteDetail(params.getTestSuiteId());
        if (existing == null || existing.getTestProjectId() == null) {
            throw new ServiceException("套件不存在");
        }
        params.setTestProjectId(existing.getTestProjectId());
        Long id = testSuiteService.saveTestSuite(params);
        return ok(id != null ? String.valueOf(id) : null);
    }

    /**
     * 删除测试套件。批量 id 在方法内按每条套件所属项目校验 suite:remove。
     */
    @PreAuthorize("@ss.hasPermi('project:testProject:remove')")
    @Log(title = "测试套件", businessType = BusinessType.DELETE)
    @DeleteMapping("/{testSuiteIds}")
    public R<Void> remove(@PathVariable Long[] testSuiteIds) {
        List<Long> idList = Convert.toLongList(testSuiteIds);
        for (Long id : idList) {
            TestSuiteResult existing = testSuiteService.selectTestSuiteDetail(id);
            if (existing == null || existing.getTestProjectId() == null) {
                throw new ServiceException("套件不存在");
            }
            testProjectMemberService.requirePerm(existing.getTestProjectId(), TestProjectMemberPerm.SUITE_REMOVE);
        }
        return toR(testSuiteService.logicDeleteTestSuiteByIdList(idList));
    }
}
