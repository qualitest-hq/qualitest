package com.qualitest.web.controller.project;

import java.util.List;
import jakarta.servlet.http.HttpServletResponse;
import lombok.AllArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import com.qualitest.common.annotation.Log;
import com.qualitest.common.core.controller.BaseController;
import com.qualitest.common.core.domain.R;
import com.qualitest.common.enums.BusinessType;
import com.qualitest.project.domain.TestPluginAudit;
import com.qualitest.project.params.TestPluginAuditParams;
import com.qualitest.project.result.TestPluginAuditResult;
import com.qualitest.project.service.ITestPluginAuditService;
import com.qualitest.common.core.text.Convert;
import com.qualitest.common.utils.poi.ExcelUtil;
import com.qualitest.common.core.page.TableDataInfo;

/**
 * 平台插件审计Controller
 * 
 * @author qualitest
 * @date 2026-12-16
 */
@RestController
@RequestMapping("/project/testPluginAudit")
@AllArgsConstructor
public class TestPluginAuditController extends BaseController {

    private final ITestPluginAuditService testPluginAuditService;

    /**
     * 查询平台插件审计列表
     */
    @PreAuthorize("@ss.hasPermi('project:testPluginAudit:list')")
    @GetMapping("/list")
    public TableDataInfo list(TestPluginAuditParams params) {
        startPage();
        List<TestPluginAuditResult> list = testPluginAuditService.selectTestPluginAuditResultList(params);
        return getDataTable(list);
    }

    /**
     * 导出平台插件审计列表
     */
    @PreAuthorize("@ss.hasPermi('project:testPluginAudit:export')")
    @Log(title = "平台插件审计", businessType = BusinessType.EXPORT)
    @PostMapping("/export")
    public void export(HttpServletResponse response, TestPluginAuditParams params) {
        List<TestPluginAuditResult> list = testPluginAuditService.selectTestPluginAuditResultList(params);
        ExcelUtil<TestPluginAuditResult> util = new ExcelUtil<>(TestPluginAuditResult.class);
        util.exportExcel(response, list, "平台插件审计数据");
    }

    /**
     * 获取平台插件审计详细信息
     */
    @PreAuthorize("@ss.hasPermi('project:testPluginAudit:query')")
    @GetMapping(value = "/{testPluginAuditId}")
    public R<TestPluginAuditResult> getInfo(@PathVariable("testPluginAuditId") Long testPluginAuditId) {
        return ok(testPluginAuditService.selectTestPluginAuditResult(testPluginAuditId));
    }

    /**
     * 新增平台插件审计
     */
    @PreAuthorize("@ss.hasPermi('project:testPluginAudit:add')")
    @Log(title = "平台插件审计", businessType = BusinessType.INSERT)
    @PostMapping
    public R<Void> add(@RequestBody TestPluginAudit testPluginAudit) {
        return toR(testPluginAuditService.insertTestPluginAudit(testPluginAudit));
    }

    /**
     * 修改平台插件审计
     */
    @PreAuthorize("@ss.hasPermi('project:testPluginAudit:edit')")
    @Log(title = "平台插件审计", businessType = BusinessType.UPDATE)
    @PutMapping
    public R<Void> edit(@RequestBody TestPluginAudit testPluginAudit) {
        return toR(testPluginAuditService.updateTestPluginAudit(testPluginAudit));
    }

    /**
     * 删除平台插件审计
     */
    @PreAuthorize("@ss.hasPermi('project:testPluginAudit:remove')")
    @Log(title = "平台插件审计", businessType = BusinessType.DELETE)
    @DeleteMapping("/{testPluginAuditIds}")
    public R<Void> remove(@PathVariable Long[] testPluginAuditIds) {
        List<Long> idList = Convert.toLongList(testPluginAuditIds);
        return toR(testPluginAuditService.deleteTestPluginAuditByIdList(idList));
    }
}
