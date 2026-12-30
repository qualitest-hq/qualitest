package com.qualitest.web.controller.project;

import com.qualitest.common.annotation.Log;
import com.qualitest.common.core.controller.BaseController;
import com.qualitest.common.core.domain.R;
import com.qualitest.common.core.page.TableDataInfo;
import com.qualitest.common.core.text.Convert;
import com.qualitest.common.enums.BusinessType;
import com.qualitest.project.params.TestProjectAssetParams;
import com.qualitest.project.params.TestProjectAssetSaveParams;
import com.qualitest.project.result.TestProjectAssetResult;
import com.qualitest.project.service.ITestProjectAssetService;
import lombok.AllArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 项目素材库接口。
 * 查询要求对应项目的 asset:view；新增、修改、删除要求 asset:edit。
 * 单条查询和删除都要同时带项目 id，按该项目判定权限。
 *
 * @author qualitest
 */
@RestController
@RequestMapping("/project/testProjectAsset")
@AllArgsConstructor
public class TestProjectAssetController extends BaseController {

    private final ITestProjectAssetService testProjectAssetService;

    /**
     * 查询项目下素材列表（不分页）。须带项目 id，并具备该项目的 asset:view。项目 id 为空时判定失败。
     */
    @PreAuthorize("@ss.hasPermi('project:testProject:query') and @ps.hasPermi(#params.testProjectId, 'asset:view')")
    @GetMapping("/list")
    public TableDataInfo list(TestProjectAssetParams params) {
        List<TestProjectAssetResult> list = testProjectAssetService.selectTestProjectAssetResultList(params);
        return getDataTable(list);
    }

    /**
     * 按条目 id 查询单条。须同时带项目 id，并具备该项目的 asset:view。
     */
    @PreAuthorize("@ss.hasPermi('project:testProject:query') and @ps.hasPermi(#testProjectId, 'asset:view')")
    @GetMapping("/{id}")
    public R<TestProjectAssetResult> getInfo(
            @PathVariable("id") Long id,
            @RequestParam("testProjectId") Long testProjectId) {
        return ok(testProjectAssetService.selectTestProjectAssetResult(testProjectId, id));
    }

    /**
     * 按 key 查询单条。须同时带项目 id，并具备该项目的 asset:view。
     */
    @PreAuthorize("@ss.hasPermi('project:testProject:query') and @ps.hasPermi(#testProjectId, 'asset:view')")
    @GetMapping("/byKey")
    public R<TestProjectAssetResult> getByKey(
            @RequestParam("testProjectId") Long testProjectId,
            @RequestParam("key") String key) {
        return ok(testProjectAssetService.selectTestProjectAssetResultByKey(testProjectId, key));
    }

    /**
     * 新增素材条目。须具备请求体项目的 asset:edit。项目 id 为空时判定失败。
     */
    @PreAuthorize("@ss.hasPermi('project:testProject:add') and @ps.hasPermi(#params.testProjectId, 'asset:edit')")
    @Log(title = "项目素材库", businessType = BusinessType.INSERT)
    @PostMapping
    public R<TestProjectAssetResult> add(@RequestBody TestProjectAssetSaveParams params) {
        return ok(testProjectAssetService.insertTestProjectAsset(params));
    }

    /**
     * 修改素材条目。须具备请求体项目的 asset:edit。项目 id 为空时判定失败。
     */
    @PreAuthorize("@ss.hasPermi('project:testProject:edit') and @ps.hasPermi(#params.testProjectId, 'asset:edit')")
    @Log(title = "项目素材库", businessType = BusinessType.UPDATE)
    @PutMapping
    public R<TestProjectAssetResult> edit(@RequestBody TestProjectAssetSaveParams params) {
        return ok(testProjectAssetService.updateTestProjectAsset(params));
    }

    /**
     * 批量删除素材条目。须同时带项目 id，并具备该项目的 asset:edit。
     */
    @PreAuthorize("@ss.hasPermi('project:testProject:remove') and @ps.hasPermi(#testProjectId, 'asset:edit')")
    @Log(title = "项目素材库", businessType = BusinessType.DELETE)
    @DeleteMapping("/{ids}")
    public R<Void> remove(
            @PathVariable Long[] ids,
            @RequestParam("testProjectId") Long testProjectId) {
        List<Long> idList = Convert.toLongList(ids);
        return toR(testProjectAssetService.deleteTestProjectAssetByIds(testProjectId, idList));
    }

}
