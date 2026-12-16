package com.qualitest.web.controller.project;

import com.qualitest.common.core.controller.BaseController;
import com.qualitest.common.core.domain.R;
import com.qualitest.common.core.page.TableDataInfo;
import com.qualitest.project.params.TestPluginAuditParams;
import com.qualitest.project.result.TestPluginAuditResult;
import com.qualitest.project.service.ITestPluginAuditService;
import lombok.AllArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 平台插件审计只读接口：分页列表和单条详情。
 * 审计行由能力调用和生命周期写操作自动追加，本接口不提供人工增删改。
 * 访问权限复用插件包列表权限。
 */
@RestController
@RequestMapping("/project/testPluginAudit")
@AllArgsConstructor
public class TestPluginAuditController extends BaseController {

    private final ITestPluginAuditService testPluginAuditService;

    /**
     * 分页查询插件审计。可按范围、种类、环境、插件、能力、成败、时间窗筛选。
     * 列表行带人话主句，供页面直接展示。
     */
    @PreAuthorize("@ss.hasPermi('project:testPluginPackage:list')")
    @GetMapping("/list")
    public TableDataInfo list(TestPluginAuditParams params) {
        startPage();
        List<TestPluginAuditResult> list = testPluginAuditService.selectTestPluginAuditResultList(params);
        return getDataTable(list);
    }

    /**
     * 单条审计详情，含底稿四块：平台记录、CLI 回包、插件说明、原始输出。
     */
    @PreAuthorize("@ss.hasPermi('project:testPluginPackage:list')")
    @GetMapping(value = "/{testPluginAuditId}")
    public R<TestPluginAuditResult> getInfo(@PathVariable("testPluginAuditId") Long testPluginAuditId) {
        return ok(testPluginAuditService.selectTestPluginAuditResult(testPluginAuditId));
    }
}
