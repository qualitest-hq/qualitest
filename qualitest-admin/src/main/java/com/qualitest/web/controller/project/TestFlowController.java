package com.qualitest.web.controller.project;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import com.qualitest.common.annotation.Log;
import com.qualitest.common.exception.ServiceException;
import com.qualitest.common.core.controller.BaseController;
import com.qualitest.common.core.domain.R;
import com.qualitest.common.enums.BusinessType;
import com.qualitest.common.utils.SecurityUtils;
import com.qualitest.project.domain.TestFlow;
import com.qualitest.project.enums.TestProjectMemberPerm;
import com.qualitest.project.params.CreateSubflowFromTemplateParams;
import com.qualitest.project.params.FlowGraphValidateParams;
import com.qualitest.project.params.TestFlowApiHealthPreviewParams;
import com.qualitest.project.params.TestFlowParams;
import com.qualitest.project.result.TestFlowResult;
import com.qualitest.project.service.ITestFlowService;
import com.qualitest.project.service.ITestProjectMemberService;
import com.qualitest.flow.diagnose.ApiFlowHealthPersistService;
import com.qualitest.flow.diagnose.ApiFlowReferenceScanService;
import com.qualitest.flow.subflow.SubflowTemplateCatalog;
import com.qualitest.flow.sync.FlowEditLeaseService;
import com.qualitest.flow.validate.FlowGraphValidateResult;
import com.qualitest.flow.validate.FlowIssue;
import com.qualitest.flow.validate.OpenHttpRouteCollisionGate;
import com.alibaba.fastjson2.JSONObject;
import com.qualitest.common.core.text.Convert;
import com.qualitest.common.utils.poi.ExcelUtil;
import com.qualitest.common.core.page.TableDataInfo;

/**
 * 测试流接口。
 * 列表、导出须带项目 id，并同时具备平台菜单权限与该项目的 flow:view。
 * 按流 id 访问时，先查库所属项目再判定项目权限。
 * 批量删除在方法内按每条流所属项目校验 flow:remove。
 * 改流、改分组时把请求体项目 id 改回库中值，禁止改挂项目。
 * 图校验在带了流 id 时以库中项目为准；项目画布带了项目 id 时校验 flow:view；模板预制流可以没有项目 id。
 *
 * @author qualitest
 * @date 2026-06-05
 */
@RestController
@RequestMapping("/project/testFlow")
@AllArgsConstructor
public class TestFlowController extends BaseController {

    private final ITestFlowService testFlowService;
    private final ITestProjectMemberService testProjectMemberService;
    /** 按入参 graphJson 做语义体检，不写库（画布预检用） */
    private final ApiFlowReferenceScanService apiFlowReferenceScanService;
    /** 保存流或主动刷新时，把语义告警条数写回 test_flow.api_health_* */
    private final ApiFlowHealthPersistService apiFlowHealthPersistService;
    /** 画布写锁：脏稿占用 / 心跳 / 释放 */
    private final FlowEditLeaseService flowEditLeaseService;

    /**
     * 查询测试流列表。
     * 须同时具备平台菜单「测试项目列表」权限，以及目标项目的 flow:view。
     * 未传项目 id 时项目权限判定失败。
     */
    @PreAuthorize("@ss.hasPermi('project:testProject:list') and @ps.hasPermi(#params.testProjectId, 'flow:view')")
    @GetMapping("/list")
    public TableDataInfo list(TestFlowParams params) {
        startPage();
        List<TestFlowResult> list = testFlowService.selectTestFlowResultList(params);
        return getDataTable(list);
    }

    /**
     * 导出测试流列表。
     * 须同时具备平台菜单导出权限，以及目标项目的 flow:view。
     * 未传项目 id 时项目权限判定失败。
     */
    @PreAuthorize("@ss.hasPermi('project:testProject:export') and @ps.hasPermi(#params.testProjectId, 'flow:view')")
    @Log(title = "测试流", businessType = BusinessType.EXPORT)
    @PostMapping("/export")
    public void export(HttpServletResponse response, TestFlowParams params) {
        List<TestFlowResult> list = testFlowService.selectTestFlowResultList(params);
        ExcelUtil<TestFlowResult> util = new ExcelUtil<>(TestFlowResult.class);
        util.exportExcel(response, list, "测试流数据");
    }

    /**
     * 列出全站已占用的开放 HTTP 路由，供画布检查 method + path 是否冲突。
     * 须同时具备平台查询权限，以及该项目的 flow:view。
     */
    @PreAuthorize("@ss.hasPermi('project:testProject:query') and @ps.hasPermi(#testProjectId, 'flow:view')")
    @GetMapping("/openHttpRoutes")
    public R<List<OpenHttpRouteCollisionGate.PeerRoute>> listOpenHttpRoutes(
            @RequestParam("testProjectId") Long testProjectId) {
        return ok(testFlowService.listOpenHttpPeerRoutes(testProjectId));
    }

    /**
     * 按 stage 校验图，返回统一 issues（code / severity / stage / nodeId / message）。
     * stage=canvas 供画布展示；stage=run 等价开跑门禁；stage=save 仅验 JSON 可解析。
     * 带了流 id 时以库中所属项目为准。项目画布带了项目 id 时校验 flow:view；没有项目 id 的模板预制流不走项目权限。
     */
    @PreAuthorize("@ss.hasPermi('project:testProject:query')")
    @PostMapping("/validate")
    public R<FlowGraphValidateResult> validateGraph(
            @RequestParam("stage") String stage,
            @RequestBody FlowGraphValidateParams params) {
        FlowIssue.Stage parsed = FlowIssue.Stage.fromQuery(stage);
        if (parsed == null) {
            throw new ServiceException("stage 须为 canvas|save|run|ingress|subflow");
        }
        if (params == null) {
            throw new ServiceException("请求体不能为空");
        }
        Long projectId = params.getTestProjectId();
        if (params.getTestFlowId() != null) {
            TestFlowResult existing = testFlowService.selectTestFlowResult(params.getTestFlowId());
            if (existing == null || existing.getTestProjectId() == null) {
                throw new ServiceException("测试流不存在");
            }
            projectId = existing.getTestProjectId();
        }
        if (projectId != null) {
            testProjectMemberService.requirePerm(projectId, TestProjectMemberPerm.FLOW_VIEW);
        }
        boolean deferTopology = Boolean.TRUE.equals(params.getDeferTopology());
        return ok(testFlowService.validateGraph(
                params.getGraphJson(),
                parsed,
                projectId,
                params.getTestFlowId(),
                deferTopology,
                params.getTestProjectEnvId()));
    }

    /**
     * 获取测试流详细信息。
     * 按流 id 查库所属项目，再要求该项目的 flow:view。
     */
    @PreAuthorize("@ss.hasPermi('project:testProject:query') and @ps.hasFlowPermi(#testFlowId, 'flow:view')")
    @GetMapping(value = "/{testFlowId}")
    public R<TestFlowResult> getInfo(@PathVariable("testFlowId") Long testFlowId) {
        return ok(testFlowService.selectTestFlowResult(testFlowId));
    }

    /**
     * 按库中已保存的图检查本测试流 HTTP 节点的 API 语义告警，并回写 api_health_*。
     * <p>
     * 告警包括：绑定的 API 不存在、测值参数已从接口中移除、抽取路径对不上响应结构等。
     * 仅提示，不拦截保存或执行。写回字段供仪表盘「接口变更待关注」列表使用。
     * 按流 id 查库所属项目，再要求该项目的 flow:view。
     */
    @PreAuthorize("@ss.hasPermi('project:testProject:query') and @ps.hasFlowPermi(#testFlowId, 'flow:view')")
    @GetMapping("/{testFlowId}/apiHealth")
    public R<ApiFlowReferenceScanService.FlowApiHealthResult> apiHealth(
            @PathVariable("testFlowId") Long testFlowId) {
        requireAccessibleFlow(testFlowId);
        return ok(apiFlowHealthPersistService.refreshAndGet(testFlowId));
    }

    /**
     * 按请求体里的画布草稿 graphJson 做 API 语义预检，不回写 api_health_*。
     * <p>
     * 用于画布未保存时：左上角校验条、节点属性面板按「页面上当前图」展示告警，
     * 换绑修好后无需先点保存即可看到告警消失。
     * 按流 id 查库所属项目，再要求该项目的 flow:view。
     */
    @PreAuthorize("@ss.hasPermi('project:testProject:query') and @ps.hasFlowPermi(#testFlowId, 'flow:view')")
    @PostMapping("/{testFlowId}/apiHealth/preview")
    public R<ApiFlowReferenceScanService.FlowApiHealthResult> apiHealthPreview(
            @PathVariable("testFlowId") Long testFlowId,
            @RequestBody(required = false) TestFlowApiHealthPreviewParams params) {
        TestFlow flow = requireAccessibleFlow(testFlowId);
        String graphJson = params != null ? params.getGraphJson() : null;
        return ok(apiFlowReferenceScanService.checkGraphHealth(flow, graphJson));
    }

    /**
     * 加载未删除的测试流。
     * 查看权限已在接口入口按库中所属项目判定。
     *
     * @return 通过校验的测试流实体
     */
    private TestFlow requireAccessibleFlow(Long testFlowId) {
        TestFlow flow = testFlowService.selectTestFlowById(testFlowId);
        if (flow == null || (flow.getDelStatus() != null && flow.getDelStatus() != 0)) {
            throw new ServiceException("测试流不存在");
        }
        return flow;
    }

    /**
     * 列举平台内置子流模板元数据（templateId、名称、inputs / outBodyKeys），不含 graphJson 全文。
     */
    @PreAuthorize("@ss.hasPermi('project:testProject:list')")
    @GetMapping("/subflowTemplates")
    public R<List<JSONObject>> listSubflowTemplates() {
        return ok(SubflowTemplateCatalog.listTemplates());
    }

    /**
     * 按 templateId 复制平台模板为当前项目的测试流。
     * 须具备目标项目的 flow:add。
     */
    @PreAuthorize("@ss.hasPermi('project:testProject:add') and @ps.hasPermi(#params.testProjectId, 'flow:add')")
    @Log(title = "测试流", businessType = BusinessType.INSERT)
    @PostMapping("/fromSubflowTemplate")
    public R<TestFlowResult> createFromSubflowTemplate(@RequestBody CreateSubflowFromTemplateParams params) {
        Long testFlowId = testFlowService.createFromSubflowTemplate(params);
        TestFlowResult created = testFlowService.selectTestFlowResult(testFlowId);
        return ok(created);
    }

    /**
     * 新增测试流。
     * 须具备请求体项目下的 flow:add。项目 id 为空时判定失败。
     */
    @PreAuthorize("@ss.hasPermi('project:testProject:add') and @ps.hasPermi(#testFlow.testProjectId, 'flow:add')")
    @Log(title = "测试流", businessType = BusinessType.INSERT)
    @PostMapping
    public R<Void> add(@RequestBody TestFlow testFlow) {
        return toR(testFlowService.insertTestFlow(testFlow));
    }

    /**
     * 修改测试流。
     * 按流 id 查库所属项目，再要求该项目的 flow:edit。
     * 写库前把项目 id 钉回库中值，禁止改挂项目。
     * 写图成功后重新做接口语义体检并回写 api_health_*。
     */
    @PreAuthorize("@ss.hasPermi('project:testProject:edit') and @ps.hasFlowPermi(#testFlow.testFlowId, 'flow:edit')")
    @Log(title = "测试流", businessType = BusinessType.UPDATE)
    @PutMapping
    public R<Map<String, Object>> edit(@RequestBody TestFlow testFlow) {
        if (testFlow.getTestFlowId() == null) {
            throw new ServiceException("testFlowId 不能为空");
        }
        TestFlow existing = testFlowService.selectTestFlowById(testFlow.getTestFlowId());
        if (existing == null || (existing.getDelStatus() != null && existing.getDelStatus() != 0)) {
            throw new ServiceException("测试流不存在");
        }
        // 改流只认库中所属项目，禁止用请求体改挂项目
        testFlow.setTestProjectId(existing.getTestProjectId());
        boolean writingGraph = testFlow.getGraphJson() != null && !testFlow.getGraphJson().isBlank();
        int rows = testFlowService.updateTestFlow(testFlow);
        if (rows <= 0) {
            return R.fail();
        }
        // 写图成功时回传新版本号，供前端更新本地图版本
        if (writingGraph && testFlow.getGraphRevision() != null) {
            Map<String, Object> data = new HashMap<>(2);
            data.put("graphRevision", testFlow.getGraphRevision());
            return R.ok(data);
        }
        return R.ok();
    }

    /**
     * 清空测试流所属目录（变为未分组）。
     * 按流 id 查库所属项目，再要求该项目的 flow:edit。
     */
    @PreAuthorize("@ss.hasPermi('project:testProject:edit') and @ps.hasFlowPermi(#testFlowId, 'flow:edit')")
    @Log(title = "测试流", businessType = BusinessType.UPDATE)
    @DeleteMapping("/{testFlowId}/flowGroup")
    public R<Void> clearFlowGroup(@PathVariable("testFlowId") Long testFlowId) {
        TestFlowResult existing = testFlowService.selectTestFlowResult(testFlowId);
        if (existing == null || (existing.getDelStatus() != null && existing.getDelStatus() != 0)) {
            throw new ServiceException("测试流不存在");
        }
        return toR(testFlowService.clearFlowGroupId(testFlowId));
    }

    /**
     * 删除测试流。
     * 批量 id 可能跨多行，因此在方法内按每条流所属项目校验 flow:remove。
     */
    @PreAuthorize("@ss.hasPermi('project:testProject:remove')")
    @Log(title = "测试流", businessType = BusinessType.DELETE)
    @DeleteMapping("/{testFlowIds}")
    public R<Void> remove(@PathVariable Long[] testFlowIds) {
        List<Long> idList = Convert.toLongList(testFlowIds);
        for (Long id : idList) {
            TestFlowResult existing = testFlowService.selectTestFlowResult(id);
            if (existing == null || existing.getTestProjectId() == null) {
                throw new ServiceException("测试流不存在");
            }
            testProjectMemberService.requirePerm(existing.getTestProjectId(), TestProjectMemberPerm.FLOW_REMOVE);
        }
        return toR(testFlowService.logicDeleteTestFlowByIdList(idList));
    }

    /**
     * 占用测试流写锁。
     * 画布有未保存修改时调用；返回 token 供后续心跳与保存携带，
     * 并回传当前库中 graphRevision，供前端记下已落库的图版本。
     * 按流 id 查库所属项目，再要求该项目的 flow:edit。
     */
    @PreAuthorize("@ss.hasPermi('project:testProject:edit') and @ps.hasFlowPermi(#testFlowId, 'flow:edit')")
    @PostMapping("/{testFlowId}/editLease")
    public R<Map<String, String>> acquireEditLease(@PathVariable("testFlowId") Long testFlowId) {
        assertFlowEditable(testFlowId);
        String holder = "web:" + SecurityUtils.getUsername();
        String token = flowEditLeaseService.tryAcquire(testFlowId, holder);
        Map<String, String> data = new HashMap<>(4);
        data.put("token", token);
        TestFlowResult flow = testFlowService.selectTestFlowResult(testFlowId);
        if (flow != null && flow.getGraphRevision() != null) {
            data.put("graphRevision", String.valueOf(flow.getGraphRevision()));
        }
        return R.ok(data);
    }

    /**
     * 查询测试流写锁占用状态（只读）。
     * 无长租约时 lockHeldBy 为空。
     * 按流 id 查库所属项目，再要求该项目的 flow:view。
     */
    @PreAuthorize("(@ss.hasPermi('project:testProject:query') or @ss.hasPermi('project:testProject:edit')) and @ps.hasFlowPermi(#testFlowId, 'flow:view')")
    @GetMapping("/{testFlowId}/editLease")
    public R<Map<String, String>> getEditLeaseStatus(@PathVariable("testFlowId") Long testFlowId) {
        assertFlowViewable(testFlowId);
        String held = flowEditLeaseService.peekHolder(testFlowId);
        Map<String, String> data = new HashMap<>(2);
        if (held != null && !held.isBlank()) {
            data.put("lockHeldBy", held);
        }
        return R.ok(data);
    }

    /**
     * 写锁心跳续期。
     * 用请求体中的 token 延长该流写锁存活时间；token 无效或已过期则报错。
     * 按流 id 查库所属项目，再要求该项目的 flow:edit。
     */
    @PreAuthorize("@ss.hasPermi('project:testProject:edit') and @ps.hasFlowPermi(#testFlowId, 'flow:edit')")
    @PostMapping("/{testFlowId}/editLease/heartbeat")
    public R<Void> heartbeatEditLease(@PathVariable("testFlowId") Long testFlowId,
                                      @RequestBody Map<String, String> body) {
        assertFlowEditable(testFlowId);
        String token = body != null ? body.get("token") : null;
        if (token == null || token.isBlank()) {
            throw new ServiceException("缺少租约 token");
        }
        if (!flowEditLeaseService.heartbeat(testFlowId, token.trim())) {
            throw new ServiceException("租约无效或已过期，请重新占用写锁");
        }
        return R.ok();
    }

    /**
     * 释放测试流写锁。
     * 保存成功、离开画布或放弃本地修改时调用；仅本方 token 仍有效时删除。
     * 按流 id 查库所属项目，再要求该项目的 flow:edit。
     */
    @PreAuthorize("@ss.hasPermi('project:testProject:edit') and @ps.hasFlowPermi(#testFlowId, 'flow:edit')")
    @DeleteMapping("/{testFlowId}/editLease")
    public R<Void> releaseEditLease(@PathVariable("testFlowId") Long testFlowId,
                                    @RequestParam("token") String token) {
        assertFlowEditable(testFlowId);
        flowEditLeaseService.release(testFlowId, token);
        return R.ok();
    }

    /**
     * 校验测试流可查看：流存在且未删除。
     * 查看权限已在接口入口按库中所属项目判定。
     */
    private void assertFlowViewable(Long testFlowId) {
        TestFlowResult existing = testFlowService.selectTestFlowResult(testFlowId);
        if (existing == null || (existing.getDelStatus() != null && existing.getDelStatus() != 0)) {
            throw new ServiceException("测试流不存在");
        }
    }

    /**
     * 校验测试流可编辑：流存在且未删除。
     * 编辑权限已在接口入口按库中所属项目判定。
     */
    private void assertFlowEditable(Long testFlowId) {
        TestFlowResult existing = testFlowService.selectTestFlowResult(testFlowId);
        if (existing == null || (existing.getDelStatus() != null && existing.getDelStatus() != 0)) {
            throw new ServiceException("测试流不存在");
        }
    }
}
