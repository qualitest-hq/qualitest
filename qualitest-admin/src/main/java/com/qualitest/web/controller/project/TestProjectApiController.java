package com.qualitest.web.controller.project;

import com.qualitest.common.annotation.Log;
import com.qualitest.common.core.controller.BaseController;
import com.qualitest.common.core.domain.R;
import com.qualitest.common.core.page.TableDataInfo;
import com.qualitest.common.core.text.Convert;
import com.qualitest.common.enums.BusinessType;
import com.qualitest.common.utils.poi.ExcelUtil;
import com.qualitest.project.domain.TestProjectApi;
import com.qualitest.project.enums.TestProjectMemberPerm;
import com.qualitest.project.params.TestProjectApiGroupParams;
import com.qualitest.project.params.TestProjectApiParams;
import com.qualitest.project.result.TestProjectApiGroupResult;
import com.qualitest.project.result.TestProjectApiResult;
import com.qualitest.project.result.TestProjectApiTreeResult;
import com.qualitest.project.service.ITestProjectApiGroupService;
import com.qualitest.project.service.ITestProjectApiService;
import com.qualitest.project.service.ITestProjectMemberService;
import com.qualitest.flow.diagnose.ApiFlowHealthPersistService;
import com.qualitest.flow.diagnose.ApiFlowReferenceItem;
import com.qualitest.flow.diagnose.ApiFlowReferenceScanService;
import jakarta.servlet.http.HttpServletResponse;
import lombok.AllArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 测试项目接口库。
 * 列表、树、导出须带项目 id，并要求该项目的 api:view。
 * 按接口 id 访问时先查库所属项目再判定权限。
 * 新增要求 api:add；修改要求按库中所属项目校验 api:edit，并把项目 id 钉回库中值。
 * 批量删除在方法内按每条接口所属项目校验 api:remove。
 *
 * @author qualitest
 * @date 2026-02-05
 */
@RestController
@RequestMapping("/project/testProjectApi")
@AllArgsConstructor
public class TestProjectApiController extends BaseController {

    private final ITestProjectApiService testProjectApiService;

    private final ITestProjectApiGroupService testProjectApiGroupService;

    private final ApiFlowReferenceScanService apiFlowReferenceScanService;

    /** Web 保存 API 后回写引用流的 api_health_* */
    private final ApiFlowHealthPersistService apiFlowHealthPersistService;

    private final ITestProjectMemberService testProjectMemberService;

    /**
     * 侧边栏 API 树。须具备该项目的 api:view。项目 id 为空时判定失败。
     */
    @PreAuthorize("@ss.hasPermi('project:testProject:list') and @ps.hasPermi(#testProjectId, 'api:view')")
    @GetMapping("/apiTree")
    public R<List<TestProjectApiTreeResult>> apiTree(@RequestParam Long testProjectId) {
        List<TestProjectApiGroupResult> groups = testProjectApiGroupService.selectTestProjectApiGroupResultList(TestProjectApiGroupParams.builder()
                .testProjectId(testProjectId)
                .build());
        List<TestProjectApiResult> apis = testProjectApiService.selectTestProjectApiResultList(TestProjectApiParams.builder()
                .testProjectId(testProjectId)
                .build());
        return ok(TestProjectApiTreeResult.buildTree(groups, apis));
    }

    /**
     * 查询测试项目 API 列表。须带项目 id，并具备该项目的 api:view。
     */
    @PreAuthorize("@ss.hasPermi('project:testProject:list') and @ps.hasPermi(#params.testProjectId, 'api:view')")
    @GetMapping("/list")
    public TableDataInfo list(TestProjectApiParams params) {
        startPage();
        List<TestProjectApiResult> list = testProjectApiService.selectTestProjectApiResultList(params);
        return getDataTable(list);
    }

    /**
     * 导出测试项目 API 列表。须带项目 id，并具备该项目的 api:view。
     */
    @PreAuthorize("@ss.hasPermi('project:testProject:export') and @ps.hasPermi(#params.testProjectId, 'api:view')")
    @Log(title = "测试项目API", businessType = BusinessType.EXPORT)
    @PostMapping("/export")
    public void export(HttpServletResponse response, TestProjectApiParams params) {
        List<TestProjectApiResult> list = testProjectApiService.selectTestProjectApiResultList(params);
        ExcelUtil<TestProjectApiResult> util = new ExcelUtil<>(TestProjectApiResult.class);
        util.exportExcel(response, list, "测试项目API数据");
    }

    /**
     * 获取测试项目 API 详细信息。按接口 id 查库所属项目，再要求该项目的 api:view。
     */
    @PreAuthorize("@ss.hasPermi('project:testProject:query') and @ps.hasApiPermi(#testProjectApiId, 'api:view')")
    @GetMapping(value = "/{testProjectApiId}")
    public R<TestProjectApiResult> getInfo(@PathVariable("testProjectApiId") Long testProjectApiId) {
        return ok(testProjectApiService.selectTestProjectApiResult(testProjectApiId));
    }

    /**
     * 列出绑定了该 API 的测试流 HTTP 节点（反向引用）。按接口 id 查库所属项目，再要求 api:view。
     */
    @PreAuthorize("@ss.hasPermi('project:testProject:query') and @ps.hasApiPermi(#testProjectApiId, 'api:view')")
    @GetMapping("/{testProjectApiId}/flowReferences")
    public R<List<ApiFlowReferenceItem>> flowReferences(@PathVariable Long testProjectApiId) {
        return ok(apiFlowReferenceScanService.listReferences(testProjectApiId));
    }

    /**
     * 列出该 API 的测试流引用并做语义健康检查。按接口 id 查库所属项目，再要求 api:view。
     */
    @PreAuthorize("@ss.hasPermi('project:testProject:query') and @ps.hasApiPermi(#testProjectApiId, 'api:view')")
    @GetMapping("/{testProjectApiId}/diagnoseImpacts")
    public R<ApiFlowReferenceScanService.DiagnoseImpactsResult> diagnoseImpacts(
            @PathVariable Long testProjectApiId) {
        return ok(apiFlowReferenceScanService.diagnoseImpacts(testProjectApiId));
    }

    /**
     * 新增测试项目 API。须具备请求体项目的 api:add。项目 id 为空时判定失败。
     */
    @PreAuthorize("@ss.hasPermi('project:testProject:add') and @ps.hasPermi(#testProjectApi.testProjectId, 'api:add')")
    @Log(title = "测试项目API", businessType = BusinessType.INSERT)
    @PostMapping
    public R<Void> add(@RequestBody TestProjectApi testProjectApi) {
        return toR(testProjectApiService.insertTestProjectApi(testProjectApi));
    }

    /**
     * 修改测试项目 API。
     * 按接口 id 查库所属项目，再要求该项目的 api:edit。
     * 写库前把项目 id 钉回库中值，禁止改挂项目。
     * 保存成功后，对该 API 在图中的全部引用流重新体检并回写 api_health_*。
     */
    @PreAuthorize("@ss.hasPermi('project:testProject:edit') and @ps.hasApiPermi(#testProjectApi.testProjectApiId, 'api:edit')")
    @Log(title = "测试项目API", businessType = BusinessType.UPDATE)
    @PutMapping
    public R<Void> edit(@RequestBody TestProjectApi testProjectApi) {
        if (testProjectApi.getTestProjectApiId() == null) {
            throw new com.qualitest.common.exception.ServiceException("testProjectApiId 不能为空");
        }
        TestProjectApiResult existing = testProjectApiService.selectTestProjectApiResult(
                testProjectApi.getTestProjectApiId());
        if (existing == null) {
            throw new com.qualitest.common.exception.ServiceException("接口不存在");
        }
        testProjectApi.setTestProjectId(existing.getTestProjectId());
        int rows = testProjectApiService.updateTestProjectApi(testProjectApi);
        if (rows > 0 && testProjectApi.getTestProjectApiId() != null) {
            apiFlowHealthPersistService.refreshByApiId(testProjectApi.getTestProjectApiId());
        }
        return toR(rows);
    }

    /**
     * 删除测试项目 API。
     * 批量 id 在方法内按每条接口所属项目校验 api:remove。
     */
    @PreAuthorize("@ss.hasPermi('project:testProject:remove')")
    @Log(title = "测试项目API", businessType = BusinessType.DELETE)
    @DeleteMapping("/{testProjectApiIds}")
    public R<Void> remove(@PathVariable Long[] testProjectApiIds) {
        List<Long> idList = Convert.toLongList(testProjectApiIds);
        for (Long id : idList) {
            TestProjectApiResult api = testProjectApiService.selectTestProjectApiResult(id);
            if (api == null || api.getTestProjectId() == null) {
                throw new com.qualitest.common.exception.ServiceException("接口不存在");
            }
            testProjectMemberService.requirePerm(api.getTestProjectId(), TestProjectMemberPerm.API_REMOVE);
        }
        return toR(testProjectApiService.logicDeleteTestProjectApiByIdList(idList));
    }
}
