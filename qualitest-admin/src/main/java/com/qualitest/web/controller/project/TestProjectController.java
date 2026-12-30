package com.qualitest.web.controller.project;

import com.qualitest.common.annotation.Log;
import com.qualitest.common.core.controller.BaseController;
import com.qualitest.common.core.domain.R;
import com.qualitest.common.core.page.TableDataInfo;
import com.qualitest.common.core.text.Convert;
import com.qualitest.common.enums.BusinessType;
import com.qualitest.common.utils.SecurityUtils;
import com.qualitest.common.utils.poi.ExcelUtil;
import com.qualitest.project.domain.TestProject;
import com.qualitest.project.domain.TestProjectMember;
import com.qualitest.project.domain.TestProjectUserSetting;
import com.qualitest.project.enums.TestProjectMemberPerm;
import com.qualitest.project.enums.TestProjectMemberRole;
import com.qualitest.flow.inspect.FlowInspectionCatalogItem;
import com.qualitest.flow.inspect.FlowInspectionCatalogService;
import com.qualitest.flow.inspect.InspectionConfiguredSeverity;
import com.qualitest.flow.inspect.InspectionProfileSupport;
import com.qualitest.project.params.ApplyAuthTemplatesParams;
import com.qualitest.project.params.InspectionProfileSaveParams;
import com.qualitest.project.params.SaveAsAuthTemplateParams;
import com.qualitest.project.params.TestProjectParams;
import com.qualitest.project.result.ProjectRunHubResult;
import com.qualitest.project.result.TestProjectResult;
import com.qualitest.project.result.TestProjectUserContextResult;
import com.qualitest.project.result.TestProjectUserSettingResult;
import com.qualitest.project.service.IProjectRunHubService;
import com.qualitest.project.service.ITestProjectMemberService;
import com.qualitest.project.service.ITestProjectService;
import com.qualitest.project.service.ITestProjectUserSettingService;
import com.qualitest.common.exception.ServiceException;
import com.qualitest.project.support.ProjectAuthTemplateApplyService;
import com.qualitest.project.support.templatepack.ProjectTemplateFromProjectService;
import com.qualitest.project.support.templatepack.ProjectTemplatePackModels.PackOpResult;
import jakarta.servlet.http.HttpServletResponse;
import lombok.AllArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 测试项目接口。
 * 项目列表和导出按登录用户可见范围查询，不在入口再验单个项目权限。
 * 查看项目详情和当前用户项目上下文只要求是该项目成员。
 * 运行中心、流检查读取要求 flow:view；取消排队要求 flow:run。
 * 改项目、流检查保存、套用模板、另存模板要求 project:edit。
 * 批量删除在方法内逐项校验 project:delete。
 *
 * @author qualitest
 * @date 2026-02-05
 */
@RestController
@RequestMapping("/project/testProject")
@AllArgsConstructor
public class TestProjectController extends BaseController {

    private final ITestProjectService testProjectService;
    private final ITestProjectMemberService testProjectMemberService;
    private final ITestProjectUserSettingService testProjectUserSettingService;
    private final ProjectAuthTemplateApplyService projectAuthTemplateApplyService;
    private final ProjectTemplateFromProjectService projectTemplateFromProjectService;
    private final IProjectRunHubService projectRunHubService;
    private final FlowInspectionCatalogService flowInspectionCatalogService;

    /**
     * 查询测试项目列表
     */
    @PreAuthorize("@ss.hasPermi('project:testProject:list')")
    @GetMapping("/list")
    public TableDataInfo list(TestProjectParams params) {
        // 非管理员时，只能查看自己加入的项目
        if (!isAdmin()) {
            params.setMemberUserId(getUserId());
        }
        startPage();
        List<TestProjectResult> list = testProjectService.selectTestProjectResultList(params);
        return getDataTable(list);
    }

    /**
     * 导出测试项目列表
     */
    @PreAuthorize("@ss.hasPermi('project:testProject:export')")
    @Log(title = "测试项目", businessType = BusinessType.EXPORT)
    @PostMapping("/export")
    public void export(HttpServletResponse response, TestProjectParams params) {
        // 非管理员时，只能查看自己加入的项目
        if (!isAdmin()) {
            params.setMemberUserId(getUserId());
        }
        List<TestProjectResult> list = testProjectService.selectTestProjectResultList(params);
        ExcelUtil<TestProjectResult> util = new ExcelUtil<>(TestProjectResult.class);
        util.exportExcel(response, list, "测试项目数据");
    }

    /**
     * 获取测试项目详细信息。
     * 须具备平台查询权限，且当前用户是该项目成员。
     */
    @PreAuthorize("@ss.hasPermi('project:testProject:query') and @ps.isMember(#testProjectId)")
    @GetMapping(value = "/{testProjectId}")
    public R<TestProjectResult> getInfo(@PathVariable("testProjectId") Long testProjectId) {
        return ok(testProjectService.selectTestProjectResult(testProjectId));
    }

    /**
     * 项目运行中心总览。
     * 返回当前并发模式、缓存中的排队/执行中活动项，以及库表最近正式 Run。
     * 须具备该项目的 flow:view。
     */
    @PreAuthorize("@ss.hasPermi('project:testProject:query') and @ps.hasPermi(#testProjectId, 'flow:view')")
    @GetMapping("/{testProjectId}/runHub")
    public R<ProjectRunHubResult> runHub(
            @PathVariable Long testProjectId,
            @RequestParam(value = "recentLimit", required = false) Integer recentLimit) {
        return ok(projectRunHubService.getProjectRunHub(testProjectId, recentLimit));
    }

    /**
     * 取消仍在排队、尚未开跑的项。
     * 从环境队列移除，并打断对该 queueItemId 的等待轮询。
     * 须具备该项目的 flow:run。
     */
    @PreAuthorize("@ss.hasPermi('project:testProject:query') and @ps.hasPermi(#testProjectId, 'flow:run')")
    @DeleteMapping("/{testProjectId}/runHub/queue/{queueItemId}")
    public R<Void> cancelQueuedRun(
            @PathVariable Long testProjectId, @PathVariable String queueItemId) {
        return toR(projectRunHubService.cancelQueuedRun(testProjectId, queueItemId) ? 1 : 0);
    }

    /**
     * 非阻塞查询排队项是否已开跑。
     * data 为 runId 字符串；尚未开跑或已取消时 data 为空。
     * 须具备该项目的 flow:view。
     */
    @PreAuthorize("@ss.hasPermi('project:testProject:query') and @ps.hasPermi(#testProjectId, 'flow:view')")
    @GetMapping("/{testProjectId}/runHub/queue/{queueItemId}/runId")
    public R<String> peekQueuedRunId(
            @PathVariable Long testProjectId, @PathVariable String queueItemId) {
        Long runId = projectRunHubService.peekQueuedRunId(queueItemId);
        return ok(runId != null ? String.valueOf(runId) : null);
    }

    /**
     * 从运行中心活动列表移除一行。
     * 排队行等价于取消排队；执行中行只清缓存展示，不删库表正式报告、不中止后台 Run。
     * 须具备该项目的 flow:view。
     */
    @PreAuthorize("@ss.hasPermi('project:testProject:query') and @ps.hasPermi(#testProjectId, 'flow:view')")
    @DeleteMapping("/{testProjectId}/runHub/active/{itemId}")
    public R<Void> dismissHubActive(
            @PathVariable Long testProjectId, @PathVariable String itemId) {
        projectRunHubService.dismissHubActiveItem(testProjectId, itemId);
        return ok();
    }

    /**
     * 新增测试项目。
     * 顺序：插项目 → 建 Owner/默认环境 → 再 Apply 模板（预制环境依赖已有环境行，才能把占位 URL 写成 demo）。
     */
    @PreAuthorize("@ss.hasPermi('project:testProject:add')")
    @Log(title = "测试项目", businessType = BusinessType.INSERT)
    @PostMapping
    @Transactional(rollbackFor = Exception.class)
    public R<Void> add(@RequestBody TestProject testProject) {
        Long userId = getUserId();
        testProject.setOwnerId(userId);
        int projectFlag = testProjectService.insertTestProject(testProject);
        if (projectFlag <= 0) {
            throw new RuntimeException("新增项目失败");
        }
        int ownerFlag = testProjectMemberService.insertTestProjectMember(TestProjectMember.builder()
                .testProjectId(testProject.getTestProjectId())
                .userId(userId)
                .memberRole(TestProjectMemberRole.OWNER.getCode())
                .build());
        if (ownerFlag <= 0) {
            throw new RuntimeException("新增项目成员失败");
        }
        List<Long> templateIds = testProject.getTemplateIds();
        if (templateIds != null && !templateIds.isEmpty()) {
            projectAuthTemplateApplyService.apply(testProject.getTestProjectId(), templateIds);
        }
        return ok();
    }

    /**
     * 修改测试项目。
     * 须具备请求体项目下的 project:edit。项目 id 为空时判定失败。
     */
    @PreAuthorize("@ss.hasPermi('project:testProject:edit') and @ps.hasPermi(#testProject.testProjectId, 'project:edit')")
    @Log(title = "测试项目", businessType = BusinessType.UPDATE)
    @PutMapping
    public R<Void> edit(@RequestBody TestProject testProject) {
        return toR(testProjectService.updateTestProject(testProject));
    }

    /**
     * 列出流检查目录（平台内置 + 已安装插件），并带上本项目生效后的严重性。
     * 须具备该项目的 flow:view。
     */
    @PreAuthorize("@ss.hasPermi('project:testProject:query') and @ps.hasPermi(#testProjectId, 'flow:view')")
    @GetMapping("/{testProjectId}/flowInspections")
    public R<List<FlowInspectionCatalogItem>> listFlowInspections(@PathVariable Long testProjectId) {
        return ok(flowInspectionCatalogService.listCatalogForProject(testProjectId));
    }

    /**
     * 保存本项目的流检查严重性覆盖。
     * 空覆盖对象表示恢复目录默认；未知码、非法严重性、对锁定项降级或关闭都会直接拒绝。
     * 须具备该项目的 project:edit。
     */
    @PreAuthorize("@ss.hasPermi('project:testProject:edit') and @ps.hasPermi(#testProjectId, 'project:edit')")
    @Log(title = "流检查配置", businessType = BusinessType.UPDATE)
    @PutMapping("/{testProjectId}/flowInspections/profile")
    public R<Void> saveFlowInspectionProfile(
            @PathVariable Long testProjectId,
            @RequestBody InspectionProfileSaveParams params) {
        if (params == null || params.getOverrides() == null) {
            throw new ServiceException("overrides 不能为空（传 {} 表示恢复目录默认）");
        }
        TestProject existing = testProjectService.selectTestProjectById(testProjectId);
        if (existing == null) {
            throw new ServiceException("项目不存在");
        }
        Map<String, InspectionConfiguredSeverity> overrides = new LinkedHashMap<>();
        var defs = flowInspectionCatalogService.defsByCode();
        for (Map.Entry<String, String> e : params.getOverrides().entrySet()) {
            if (e.getKey() == null || e.getKey().isBlank()) {
                throw new ServiceException("检查码不能为空");
            }
            String code = e.getKey().trim();
            var def = defs.get(code);
            if (def == null) {
                throw new ServiceException("未知检查项: " + code);
            }
            InspectionConfiguredSeverity sev = InspectionConfiguredSeverity.fromCode(e.getValue());
            if (sev == null) {
                throw new ServiceException("非法严重性: " + e.getValue() + "（码 " + code + "）");
            }
            if (def.isLocked() && sev != InspectionConfiguredSeverity.ERROR) {
                throw new ServiceException("检查项「" + code + "」不可关闭或降级");
            }
            overrides.put(code, sev);
        }
        TestProject patch = new TestProject();
        patch.setTestProjectId(testProjectId);
        patch.setInspectionProfile(InspectionProfileSupport.toJson(overrides));
        return toR(testProjectService.updateTestProject(patch));
    }

    /**
     * 从项目模板写入本项目：追加鉴权端（按端名跳过已有）、种子预制接口 / 流 / 环境 / 素材 / 插件挂载。
     * 成功时 data 为提示列表（可空），例如某插件包未登记仍已写挂载。
     * 须具备该项目的 project:edit。
     */
    @PreAuthorize("@ss.hasPermi('project:testProject:edit') and @ps.hasPermi(#testProjectId, 'project:edit')")
    @Log(title = "测试项目模板", businessType = BusinessType.UPDATE)
    @PostMapping("/{testProjectId}/applyAuthTemplates")
    public R<List<String>> applyAuthTemplates(
            @PathVariable Long testProjectId,
            @RequestBody ApplyAuthTemplatesParams params) {
        List<String> warnings = projectAuthTemplateApplyService.apply(
                testProjectId, params != null ? params.getTemplateIds() : null);
        return R.ok(warnings);
    }

    /**
     * 从本项目另存为自定义项目模板。
     * 请求体须含 templateName 与 profileIds（至少一个端，可多选写入多条 authProfiles）；
     * 所选测试流绑定的接口与引用素材必须打进包；可追加接口 / 素材，并可选择是否带走首环境与项目插件挂载。
     * 须同时具备平台「新增项目模板」权限，以及该项目的 project:edit。
     */
    @PreAuthorize("@ss.hasPermi('project:testProjectTemplate:add') and @ps.hasPermi(#testProjectId, 'project:edit')")
    @Log(title = "另存项目模板", businessType = BusinessType.INSERT)
    @PostMapping("/{testProjectId}/saveAsAuthTemplate")
    public R<PackOpResult> saveAsAuthTemplate(
            @PathVariable Long testProjectId,
            @RequestBody SaveAsAuthTemplateParams params) {
        return ok(projectTemplateFromProjectService.saveAsAuthTemplate(testProjectId, params));
    }

    /**
     * 删除测试项目。
     * 批量 id 在方法内逐项校验 project:delete。
     */
    @PreAuthorize("@ss.hasPermi('project:testProject:remove')")
    @Log(title = "测试项目", businessType = BusinessType.DELETE)
    @DeleteMapping("/{testProjectIds}")
    public R<Void> remove(@PathVariable Long[] testProjectIds) {
        List<Long> idList = Convert.toLongList(testProjectIds);
        for (Long id : idList) {
            testProjectMemberService.requirePerm(id, TestProjectMemberPerm.PROJECT_DELETE);
        }
        return toR(testProjectService.logicDeleteTestProjectByIdList(idList));
    }

    /**
     * 返回当前用户在项目下的角色、权限列表与个人设置。
     * 须是该项目成员。权限列表字段名为 perms。
     */
    @PreAuthorize("@ss.hasPermi('project:testProject:query') and @ps.isMember(#testProjectId)")
    @GetMapping("/myProjectContext")
    public R<TestProjectUserContextResult> myProjectContext(@RequestParam("testProjectId") Long testProjectId) {
        // 登录用户ID
        Long userId = SecurityUtils.getUserId();
        // 项目成员
        String memberRole = testProjectMemberService.getCheckProjectMemberRole(testProjectId);
        java.util.Set<String> perms = testProjectMemberService.listPerms(testProjectId);
        TestProjectUserSetting ensured =
                testProjectUserSettingService.getUserSettingForProjectSetting(testProjectId, userId);
        TestProjectUserSettingResult setting = testProjectUserSettingService.selectTestProjectUserSettingResult(
                ensured.getTestProjectUserSettingId());
        return ok(TestProjectUserContextResult.builder()
                .testProjectId(testProjectId)
                .userId(userId)
                .memberRole(memberRole)
                .perms(new ArrayList<>(perms))
                .setting(setting)
                .build());
    }

}
