package com.qualitest.web.controller.project;

import com.qualitest.common.annotation.Log;
import com.qualitest.common.core.controller.BaseController;
import com.qualitest.common.core.domain.R;
import com.qualitest.common.core.page.TableDataInfo;
import com.qualitest.common.enums.BusinessType;
import com.qualitest.project.params.BindTestSuiteRunItemParams;
import com.qualitest.project.params.FinishTestSuiteRunItemParams;
import com.qualitest.project.params.StartTestSuiteRunParams;
import com.qualitest.project.params.TestSuiteRunParams;
import com.qualitest.project.result.TestSuiteRunResult;
import com.qualitest.project.service.ITestSuiteRunService;
import lombok.AllArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 测试套件运行接口。
 * 列表须带项目 id，并要求该项目的 suite:view。
 * 按运行 id 访问时先查库所属项目再判定权限。
 * 开始运行要求请求体项目具备 suite:run；绑定、完成、中止按运行记录所属项目要求 suite:run。
 *
 * @author qualitest
 * @date 2026-10-28
 */
@RestController
@RequestMapping("/project/testSuiteRun")
@AllArgsConstructor
public class TestSuiteRunController extends BaseController {

    private final ITestSuiteRunService testSuiteRunService;

    /**
     * 查询测试套件运行列表。须带项目 id，并具备该项目的 suite:view。
     */
    @PreAuthorize("@ss.hasPermi('project:testProject:list') and @ps.hasPermi(#params.testProjectId, 'suite:view')")
    @GetMapping("/list")
    public TableDataInfo list(TestSuiteRunParams params) {
        startPage();
        List<TestSuiteRunResult> list = testSuiteRunService.selectTestSuiteRunResultList(params);
        return getDataTable(list);
    }

    /**
     * 获取测试套件运行详细信息（含项）。按运行 id 查库所属项目，再要求该项目的 suite:view。
     */
    @PreAuthorize("@ss.hasPermi('project:testProject:query') and @ps.hasSuiteRunPermi(#testSuiteRunId, 'suite:view')")
    @GetMapping("/{testSuiteRunId}")
    public R<TestSuiteRunResult> getInfo(@PathVariable Long testSuiteRunId) {
        return ok(testSuiteRunService.selectTestSuiteRunResult(testSuiteRunId));
    }

    /**
     * 开始套件运行：写入 running 头与 pending 项，随即后台串行 trigger 各项。
     * 须具备请求体项目的 suite:run。项目 id 为空时判定失败。
     * 客户端轮询 GET /{id} 看进度即可，不必再逐条 trigger。
     */
    @PreAuthorize("@ss.hasPermi('project:testProject:edit') and @ps.hasPermi(#params.testProjectId, 'suite:run')")
    @Log(title = "测试套件运行", businessType = BusinessType.OTHER)
    @PostMapping("/start")
    public R<TestSuiteRunResult> start(@RequestBody StartTestSuiteRunParams params) {
        TestSuiteRunResult result = testSuiteRunService.start(params);
        if (result != null && result.getTestSuiteRunId() != null) {
            testSuiteRunService.executeAsync(result.getTestSuiteRunId());
        }
        return ok(result);
    }

    /**
     * 运行项绑定正式 RunId。按运行 id 查库所属项目，再要求该项目的 suite:run。
     */
    @PreAuthorize("@ss.hasPermi('project:testProject:edit') and @ps.hasSuiteRunPermi(#testSuiteRunId, 'suite:run')")
    @PostMapping("/{testSuiteRunId}/items/{testSuiteRunItemId}/bindRun")
    public R<Void> bindRun(@PathVariable Long testSuiteRunId,
                           @PathVariable Long testSuiteRunItemId,
                           @RequestBody BindTestSuiteRunItemParams params) {
        testSuiteRunService.bindRun(testSuiteRunId, testSuiteRunItemId, params);
        return ok();
    }

    /**
     * 运行项写入终态并刷新汇总。按运行 id 查库所属项目，再要求该项目的 suite:run。
     */
    @PreAuthorize("@ss.hasPermi('project:testProject:edit') and @ps.hasSuiteRunPermi(#testSuiteRunId, 'suite:run')")
    @PostMapping("/{testSuiteRunId}/items/{testSuiteRunItemId}/finish")
    public R<TestSuiteRunResult> finishItem(@PathVariable Long testSuiteRunId,
                                            @PathVariable Long testSuiteRunItemId,
                                            @RequestBody FinishTestSuiteRunItemParams params) {
        return ok(testSuiteRunService.finishItem(testSuiteRunId, testSuiteRunItemId, params));
    }

    /**
     * 中止队列：未跑项标 skipped。按运行 id 查库所属项目，再要求该项目的 suite:run。
     */
    @PreAuthorize("@ss.hasPermi('project:testProject:edit') and @ps.hasSuiteRunPermi(#testSuiteRunId, 'suite:run')")
    @Log(title = "测试套件运行", businessType = BusinessType.OTHER)
    @PostMapping("/{testSuiteRunId}/abort")
    public R<TestSuiteRunResult> abort(@PathVariable Long testSuiteRunId) {
        return ok(testSuiteRunService.abort(testSuiteRunId));
    }
}
