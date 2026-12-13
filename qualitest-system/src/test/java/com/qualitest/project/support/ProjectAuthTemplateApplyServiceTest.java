package com.qualitest.project.support;

import com.qualitest.api.model.ProjectAuthConfig;
import com.qualitest.project.auth.ProjectAuthConfigSupport;
import com.qualitest.project.domain.TestPluginProjectMount;
import com.qualitest.project.domain.TestProject;
import com.qualitest.project.domain.TestProjectApi;
import com.qualitest.project.domain.TestProjectApiGroup;
import com.qualitest.project.domain.TestProjectEnv;
import com.qualitest.project.domain.TestProjectTemplate;
import com.qualitest.project.mapper.TestProjectMapper;
import com.qualitest.plugin.enable.PluginEnableService;
import com.qualitest.project.service.ITestFlowService;
import com.qualitest.project.service.ITestPluginProjectMountService;
import com.qualitest.project.service.ITestProjectApiGroupService;
import com.qualitest.project.service.ITestProjectApiService;
import com.qualitest.project.service.ITestProjectEnvService;
import com.qualitest.project.service.ITestProjectService;
import com.qualitest.project.service.ITestProjectTemplateService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 测 ProjectAuthTemplateApplyService：勾选模板写入项目鉴权端，并种子接口 / 素材 / 测试流 / 环境 / 插件挂载。
 * 插件挂载覆盖：包未登记仍写入并返回提示；已有同 pluginId 未删除行则跳过。
 * 边界：Mock 模板与项目仓储，无真实 DB。
 */
@ExtendWith(MockitoExtension.class)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class ProjectAuthTemplateApplyServiceTest {

    private static final Long PROJECT_ID = 1L;
    private static final Long TPL_ADMIN = 2100000000000000004L;
    private static final Long TPL_DEFAULT = 2100000000000000001L;

    @Mock
    private ITestProjectTemplateService templateService;
    @Mock
    private TestProjectMapper testProjectMapper;
    @Mock
    private ITestProjectApiService testProjectApiService;
    @Mock
    private ITestProjectApiGroupService testProjectApiGroupService;
    @Mock
    private ITestProjectService testProjectService;
    @Mock
    private ITestFlowService testFlowService;
    @Mock
    private ITestProjectEnvService testProjectEnvService;
    @Mock
    private ITestPluginProjectMountService pluginProjectMountService;
    @Mock
    private PluginEnableService pluginEnableService;

    private ProjectAuthTemplateApplyService service;

    @BeforeEach
    void setUp() {
        service = new ProjectAuthTemplateApplyService(
                templateService,
                testProjectMapper,
                testProjectApiService,
                testProjectApiGroupService,
                testProjectService,
                testFlowService,
                testProjectEnvService,
                pluginProjectMountService,
                pluginEnableService);
    }

    /**
     * 前提：项目已有同名 Profile；接口库为空。
     * 期望：不追加同名端；仍可按 method+path 种子接口。
     */
    @Test
    @Order(1)
    @DisplayName("同名 Profile 跳过仍可种子接口")
    void apply_skipsSameNameProfile() {
        TestProject project = new TestProject();
        project.setTestProjectId(PROJECT_ID);
        project.setAuthProfiles(ProjectAuthConfigSupport.toJson(
                ProjectAuthConfigSupport.ruoyiBearerTemplate()));
        when(testProjectMapper.selectTestProjectById(PROJECT_ID)).thenReturn(project);
        when(templateService.selectTestProjectTemplateById(TPL_DEFAULT)).thenReturn(
                template(TPL_DEFAULT, "RuoYi Bearer", loginAndCaptchaApis()));
        when(testProjectApiService.selectTestProjectApiList(any())).thenReturn(List.of());
        when(testProjectApiService.batchInsertTestProjectApi(any())).thenReturn(1);
        stubGroupCreate();

        service.apply(PROJECT_ID, List.of(TPL_DEFAULT));

        ArgumentCaptor<TestProject> update = ArgumentCaptor.forClass(TestProject.class);
        verify(testProjectMapper).updateTestProject(update.capture());
        ProjectAuthConfig stored = ProjectAuthConfigSupport.parse(update.getValue().getAuthProfiles());
        assertEquals(1, stored.getAuthProfiles().size());
        assertEquals("RuoYi Bearer", stored.getAuthProfiles().get(0).getName());
        verify(testProjectApiService).batchInsertTestProjectApi(any());
    }

    /**
     * 前提：先勾管理端（POST /login），再勾 RuoYi Bearer（同 path 的登录 + captcha）。
     * 期望：两条 Profile；后勾登录口跳过；只种子 login + captcha。
     */
    @Test
    @Order(2)
    @DisplayName("method+path 跨条去重")
    void apply_dedupsMethodAndPathAcrossProfiles() {
        stubEmptyProject();
        stubGroupCreate();
        when(testProjectApiService.selectTestProjectApiList(any())).thenReturn(List.of());
        when(testProjectApiService.batchInsertTestProjectApi(any())).thenReturn(1);
        when(templateService.selectTestProjectTemplateById(TPL_ADMIN)).thenReturn(
                template(TPL_ADMIN, "管理端 Bearer", loginOnlyApis()));
        when(templateService.selectTestProjectTemplateById(TPL_DEFAULT)).thenReturn(
                template(TPL_DEFAULT, "RuoYi Bearer", loginAndCaptchaApis()));

        service.apply(PROJECT_ID, List.of(TPL_ADMIN, TPL_DEFAULT));

        ArgumentCaptor<TestProject> update = ArgumentCaptor.forClass(TestProject.class);
        verify(testProjectMapper).updateTestProject(update.capture());
        ProjectAuthConfig stored = ProjectAuthConfigSupport.parse(update.getValue().getAuthProfiles());
        assertEquals(2, stored.getAuthProfiles().size());
        assertEquals("管理端 Bearer", stored.getAuthProfiles().get(0).getName());
        assertEquals("RuoYi Bearer", stored.getAuthProfiles().get(1).getName());

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<TestProjectApi>> inserts = ArgumentCaptor.forClass(List.class);
        verify(testProjectApiService).batchInsertTestProjectApi(inserts.capture());
        Set<String> paths = inserts.getValue().stream()
                .map(TestProjectApi::getApiPath)
                .collect(Collectors.toSet());
        assertEquals(Set.of("/login", "/captchaImage"), paths);
    }

    /**
     * 前提：库内已有 POST /login。
     * 期望：Profile 仍写入；不 insert 已有接口。
     */
    @Test
    @Order(3)
    @DisplayName("库内已有 method+path 不覆盖")
    void apply_skipsExistingDbApi() {
        stubEmptyProject();
        when(templateService.selectTestProjectTemplateById(TPL_DEFAULT)).thenReturn(
                template(TPL_DEFAULT, "RuoYi Bearer", loginOnlyApis()));
        TestProjectApi existing = TestProjectApi.builder()
                .apiPath("/login")
                .requestConfig("{\"method\":\"POST\"}")
                .delStatus(0)
                .build();
        when(testProjectApiService.selectTestProjectApiList(any())).thenReturn(List.of(existing));

        service.apply(PROJECT_ID, List.of(TPL_DEFAULT));

        ArgumentCaptor<TestProject> update = ArgumentCaptor.forClass(TestProject.class);
        verify(testProjectMapper).updateTestProject(update.capture());
        assertEquals(1, ProjectAuthConfigSupport.parse(update.getValue().getAuthProfiles())
                .getAuthProfiles().size());
        verify(testProjectApiService, never()).batchInsertTestProjectApi(any());
    }

    /**
     * 前提：模板预制口带描述、头、响应、测值、脚本等同名字段。
     * 期望：insert 行这些列与模板一致，而不是写死空 JSON。
     */
    @Test
    @Order(4)
    @DisplayName("全字段预制口按同名字段 insert")
    void apply_copiesFullPrefabFields() {
        stubEmptyProject();
        stubGroupCreate();
        when(testProjectApiService.selectTestProjectApiList(any())).thenReturn(List.of());
        when(testProjectApiService.batchInsertTestProjectApi(any())).thenReturn(1);
        when(templateService.selectTestProjectTemplateById(TPL_DEFAULT)).thenReturn(
                template(TPL_DEFAULT, "RuoYi Bearer", fullLoginPrefabApis()));

        service.apply(PROJECT_ID, List.of(TPL_DEFAULT));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<TestProjectApi>> inserts = ArgumentCaptor.forClass(List.class);
        verify(testProjectApiService).batchInsertTestProjectApi(inserts.capture());
        assertEquals(1, inserts.getValue().size());
        TestProjectApi row = inserts.getValue().get(0);
        assertEquals("登录", row.getApiName());
        assertEquals("/login", row.getApiPath());
        assertEquals("管理端登录", row.getApiDescription());
        assertTrue(row.getHeaders().contains("X-Client"));
        assertTrue(row.getCookies().contains("sid"));
        assertTrue(row.getResponseConfig().contains("\"ok\""));
        assertTrue(row.getRequestValue().contains("admin"));
        assertTrue(row.getRequestValue().contains("\"mode\":\"none\""));
        assertEquals("pre()", row.getPreRequestScript());
        assertEquals("post()", row.getPostRequestScript());
    }

    /**
     * 前提：预制口仅有 requestValue.auth.mode，无 headers/response/描述/脚本。
     * 期望：headers/cookies 为 {}，responseConfig 为空 responses；可选列为空。
     */
    @Test
    @Order(5)
    @DisplayName("最小预制口填缺省列")
    void apply_fillsDefaultJsonColumnsForMinimalPrefab() {
        stubEmptyProject();
        stubGroupCreate();
        when(testProjectApiService.selectTestProjectApiList(any())).thenReturn(List.of());
        when(testProjectApiService.batchInsertTestProjectApi(any())).thenReturn(1);
        when(templateService.selectTestProjectTemplateById(TPL_DEFAULT)).thenReturn(
                template(TPL_DEFAULT, "RuoYi Bearer", loginApisJson()));

        service.apply(PROJECT_ID, List.of(TPL_DEFAULT));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<TestProjectApi>> inserts = ArgumentCaptor.forClass(List.class);
        verify(testProjectApiService).batchInsertTestProjectApi(inserts.capture());
        TestProjectApi row = inserts.getValue().get(0);
        assertEquals("{}", row.getHeaders());
        assertEquals("{}", row.getCookies());
        assertEquals("{\"responses\":[]}", row.getResponseConfig());
        assertNull(row.getApiDescription());
        assertTrue(row.getRequestValue().contains("\"auth\""));
        assertTrue(row.getRequestValue().contains("\"mode\":\"none\""));
        assertNull(row.getPreRequestScript());
        assertNull(row.getPostRequestScript());
    }

    /**
     * 前提：authProfiles 仅有 match，无托管头、credential，且无 templateFlows。
     * 期望：拒绝 Apply，不写项目。
     */
    @Test
    @Order(6)
    @DisplayName("无 flows 且无 credential 时拒绝 Apply")
    void apply_rejectsWhenCannotDeriveHeader() {
        stubEmptyProject();
        TestProjectTemplate bare = TestProjectTemplate.builder()
                .testProjectTemplateId(TPL_DEFAULT)
                .templateName("残缺模板")
                .templateApis(loginOnlyApis())
                .authProfiles("[{\"match\":{\"pathPrefix\":[\"/api/\"]}}]")
                .enableStatus(1)
                .delStatus(0)
                .build();
        when(templateService.selectTestProjectTemplateById(TPL_DEFAULT)).thenReturn(bare);

        com.qualitest.common.exception.ServiceException ex = assertThrows(
                com.qualitest.common.exception.ServiceException.class,
                () -> service.apply(PROJECT_ID, List.of(TPL_DEFAULT)));
        assertTrue(ex.getMessage().contains("无法派生托管头"));
        verify(testProjectMapper, never()).updateTestProject(any());
    }

    /**
     * 前提：空 flows，authProfiles 条目 credential 为客户端 header token。
     * 期望：Profile 头为 token + {{asset.clientAuth.data}}。
     */
    @Test
    @Order(7)
    @DisplayName("种子：authProfiles credential 派生客户端托管头")
    void apply_derivesHeaderFromAuthProfilesCredential() {
        stubEmptyProject();
        stubGroupCreate();
        when(testProjectApiService.selectTestProjectApiList(any())).thenReturn(List.of());
        when(testProjectApiService.batchInsertTestProjectApi(any())).thenReturn(1);
        String clientApis = "[{\"apiName\":\"登录\",\"apiPath\":\"/api/login/login\",\"apiGroup\":\"客户端\","
                + "\"protocolType\":\"http\",\"apiStatus\":\"normal\","
                + "\"requestConfig\":{\"method\":\"POST\"},"
                + "\"requestValue\":{\"auth\":{\"mode\":\"none\"}}}]";
        String authProfiles = "[{\"match\":{\"pathPrefix\":[\"/api/\"]},\"credential\":{"
                + "\"asset\":\"clientAuth\",\"extract\":\"$.data\","
                + "\"headerName\":\"token\",\"headerValueTemplate\":\"{{token}}\"}}]";
        when(templateService.selectTestProjectTemplateById(TPL_DEFAULT)).thenReturn(
                templateWithAuthProfiles(TPL_DEFAULT, "老虎充电 · 客户端 Header token", clientApis, authProfiles));

        service.apply(PROJECT_ID, List.of(TPL_DEFAULT));

        ArgumentCaptor<TestProject> update = ArgumentCaptor.forClass(TestProject.class);
        verify(testProjectMapper).updateTestProject(update.capture());
        ProjectAuthConfig stored = ProjectAuthConfigSupport.parse(update.getValue().getAuthProfiles());
        assertEquals("token", stored.getAuthProfiles().get(0).getHeaderName());
        assertEquals("{{asset.clientAuth.data}}",
                stored.getAuthProfiles().get(0).getHeaderValueTemplate());
    }

    /**
     * 前提：模板带 flows 登录流。
     * 期望：从 extracts 派生 asset 头；插入同名测试流一次。
     */
    @Test
    @Order(8)
    @DisplayName("种子：flows 派生 asset 头并插入登录流")
    void apply_seedsFlowAndDerivesAssetHeader() {
        stubEmptyProject();
        stubGroupCreate();
        when(testProjectApiService.selectTestProjectApiList(any())).thenReturn(List.of());
        when(testProjectApiService.batchInsertTestProjectApi(any())).thenReturn(1);
        when(testFlowService.selectTestFlowList(any())).thenReturn(List.of());
        when(testFlowService.insertTestFlow(any())).thenReturn(1);
        String flows = PrefabricatedTemplateExtrasSupport.builtinLoginFlowJson(
                "RuoYi Bearer 登录", "POST", "/login", "adminAuth", "token", "body", "$.token");
        TestProjectTemplate tpl = template(TPL_DEFAULT, "RuoYi Bearer", loginApisJson());
        tpl.setAuthProfiles("[{\"match\":{\"pathPrefix\":[\"/api/\"]}}]");
        tpl.setTemplateFlows(flows);
        when(templateService.selectTestProjectTemplateById(TPL_DEFAULT)).thenReturn(tpl);

        service.apply(PROJECT_ID, List.of(TPL_DEFAULT));

        ArgumentCaptor<TestProject> update = ArgumentCaptor.forClass(TestProject.class);
        verify(testProjectMapper).updateTestProject(update.capture());
        ProjectAuthConfig stored = ProjectAuthConfigSupport.parse(update.getValue().getAuthProfiles());
        assertEquals("Bearer {{asset.adminAuth.token}}",
                stored.getAuthProfiles().get(0).getHeaderValueTemplate());

        ArgumentCaptor<com.qualitest.project.domain.TestFlow> flowCap =
                ArgumentCaptor.forClass(com.qualitest.project.domain.TestFlow.class);
        verify(testFlowService).insertTestFlow(flowCap.capture());
        assertEquals("RuoYi Bearer 登录", flowCap.getValue().getFlowName());
        assertTrue(flowCap.getValue().getGraphJson().contains("$.token"));
        assertTrue(flowCap.getValue().getGraphJson().contains("adminAuth"));
        assertTrue(flowCap.getValue().getGraphJson().contains("probe_http")
                || flowCap.getValue().getGraphJson().contains("successValues"));
    }

    /**
     * 前提：项目 auth_profiles 为空（新建勾选模板后先插入再 apply）。
     * 期望：能写入 Profile，不因不可变空列表抛 UnsupportedOperationException。
     */
    @Test
    @Order(9)
    @DisplayName("空 auth_profiles 可追加 Profile")
    void apply_blankAuthConfig_addsProfile() {
        stubEmptyProject();
        stubGroupCreate();
        when(testProjectApiService.selectTestProjectApiList(any())).thenReturn(List.of());
        when(testProjectApiService.batchInsertTestProjectApi(any())).thenReturn(1);
        when(templateService.selectTestProjectTemplateById(TPL_DEFAULT)).thenReturn(
                template(TPL_DEFAULT, "RuoYi Bearer", loginApisJson()));

        service.apply(PROJECT_ID, List.of(TPL_DEFAULT));

        ArgumentCaptor<TestProject> update = ArgumentCaptor.forClass(TestProject.class);
        verify(testProjectMapper).updateTestProject(update.capture());
        ProjectAuthConfig stored = ProjectAuthConfigSupport.parse(update.getValue().getAuthProfiles());
        assertEquals(1, stored.getAuthProfiles().size());
        assertEquals("RuoYi Bearer", stored.getAuthProfiles().get(0).getName());
    }

    /**
     * 前提：authProfiles 条目带完整 responseConvention。
     * 期望：写入项目的 Profile 保留约定四字段中的自定义值。
     */
    @Test
    @Order(10)
    @DisplayName("responseConvention 原样写入 Profile")
    void apply_carriesResponseConventionFromAuthProfiles() {
        stubEmptyProject();
        stubGroupCreate();
        when(testProjectApiService.selectTestProjectApiList(any())).thenReturn(List.of());
        when(testProjectApiService.batchInsertTestProjectApi(any())).thenReturn(1);
        String authProfiles = """
                [{"headerName":"Authorization","headerValueTemplate":"Bearer {{asset.adminAuth.token}}",
                  "responseConvention":{"codePath":"errno","successValues":[0,1],"messagePath":"errmsg","dataPath":"result"}}]
                """;
        TestProjectTemplate tpl = templateWithAuthProfiles(
                TPL_DEFAULT, "RuoYi Bearer", loginApisJson(), authProfiles);
        when(templateService.selectTestProjectTemplateById(TPL_DEFAULT)).thenReturn(tpl);

        service.apply(PROJECT_ID, List.of(TPL_DEFAULT));

        ArgumentCaptor<TestProject> update = ArgumentCaptor.forClass(TestProject.class);
        verify(testProjectMapper).updateTestProject(update.capture());
        Map<String, Object> convention = ProjectAuthConfigSupport.parse(update.getValue().getAuthProfiles())
                .getAuthProfiles().get(0).getResponseConvention();
        assertEquals("errno", convention.get("codePath"));
        assertEquals(List.of(0, 1), convention.get("successValues"));
        assertEquals("errmsg", convention.get("messagePath"));
        assertEquals("result", convention.get("dataPath"));
    }

    /**
     * 前提：预制口 requestValue 缺 auth.mode。
     * 期望：拒绝 Apply。
     */
    @Test
    @Order(11)
    @DisplayName("预制口缺 auth.mode 拒绝 Apply")
    void apply_rejectsMissingAuthMode() {
        stubEmptyProject();
        String apis = "[{\"apiName\":\"登录\",\"apiPath\":\"/login\",\"apiGroup\":\"登录\","
                + "\"protocolType\":\"http\",\"apiStatus\":\"normal\","
                + "\"requestConfig\":{\"method\":\"POST\"},"
                + "\"requestValue\":{\"body\":{\"username\":\"admin\"}}}]";
        when(templateService.selectTestProjectTemplateById(TPL_DEFAULT)).thenReturn(
                template(TPL_DEFAULT, "RuoYi Bearer", apis));

        com.qualitest.common.exception.ServiceException ex = assertThrows(
                com.qualitest.common.exception.ServiceException.class,
                () -> service.apply(PROJECT_ID, List.of(TPL_DEFAULT)));
        assertTrue(ex.getMessage().contains("requestValue.auth.mode"));
        verify(testProjectMapper, never()).updateTestProject(any());
    }

    /**
     * 前提：预制口含契约外字段 authConfig。
     * 期望：整批拒绝 Apply。
     */
    @Test
    @Order(12)
    @DisplayName("契约外字段 authConfig 拒绝 Apply")
    void apply_rejectsUnknownPrefabField() {
        stubEmptyProject();
        String apis = "[{\"apiName\":\"登录\",\"apiPath\":\"/login\","
                + "\"requestConfig\":{\"method\":\"POST\"},"
                + "\"requestValue\":{\"auth\":{\"mode\":\"none\"}},"
                + "\"authConfig\":{\"mode\":\"none\"}}]";
        when(templateService.selectTestProjectTemplateById(TPL_DEFAULT)).thenReturn(
                template(TPL_DEFAULT, "RuoYi Bearer", apis));

        com.qualitest.common.exception.ServiceException ex = assertThrows(
                com.qualitest.common.exception.ServiceException.class,
                () -> service.apply(PROJECT_ID, List.of(TPL_DEFAULT)));
        assertTrue(ex.getMessage().contains("authConfig"));
        assertTrue(ex.getMessage().contains("不支持字段"));
        verify(testProjectMapper, never()).updateTestProject(any());
    }

    /**
     * 前提：空项目；模板带 adminAuth 口令。
     * 期望：素材库写入 adminAuth。
     */
    @Test
    @Order(14)
    @DisplayName("种子：templateAssets 写入素材库")
    void apply_seedsAssetParams() {
        stubEmptyProject();
        stubGroupCreate();
        when(testProjectApiService.selectTestProjectApiList(any())).thenReturn(List.of());
        when(testProjectApiService.batchInsertTestProjectApi(any())).thenReturn(1);
        when(testProjectMapper.selectAssetVariablesByTestProjectId(PROJECT_ID)).thenReturn("[]");
        TestProjectTemplate tpl = template(TPL_DEFAULT, "RuoYi Bearer", loginApisJson());
        tpl.setTemplateAssets(
                "[{\"key\":\"adminAuth\",\"value\":{\"username\":\"admin\",\"password\":\"admin123\"},\"remark\":\"管理端\"}]");
        when(templateService.selectTestProjectTemplateById(TPL_DEFAULT)).thenReturn(tpl);

        service.apply(PROJECT_ID, List.of(TPL_DEFAULT));

        ArgumentCaptor<TestProject> patch = ArgumentCaptor.forClass(TestProject.class);
        verify(testProjectMapper).updateAssetVariables(patch.capture());
        assertTrue(patch.getValue().getAssetVariables().contains("adminAuth"));
        assertTrue(patch.getValue().getAssetVariables().contains("admin123"));
    }

    /**
     * 前提：项目已有同名 Profile；模板带 asset 口令，素材库为空。
     * 期望：不插接口；仍把 adminAuth 写入素材库。
     */
    @Test
    @Order(15)
    @DisplayName("Profile 同名跳过仍种子 asset 口令")
    void apply_seedsAssetParamsEvenWhenProfileSkipped() {
        TestProject project = new TestProject();
        project.setTestProjectId(PROJECT_ID);
        project.setAuthProfiles(ProjectAuthConfigSupport.toJson(
                ProjectAuthConfigSupport.ruoyiBearerTemplate()));
        when(testProjectMapper.selectTestProjectById(PROJECT_ID)).thenReturn(project);
        when(testProjectMapper.selectAssetVariablesByTestProjectId(PROJECT_ID)).thenReturn("[]");
        TestProjectTemplate tpl = template(TPL_DEFAULT, "RuoYi Bearer", loginApisJson());
        tpl.setTemplateAssets(
                "[{\"key\":\"adminAuth\",\"value\":{\"username\":\"admin\",\"password\":\"admin123\"}}]");
        when(templateService.selectTestProjectTemplateById(TPL_DEFAULT)).thenReturn(tpl);

        service.apply(PROJECT_ID, List.of(TPL_DEFAULT));

        ArgumentCaptor<TestProject> patch = ArgumentCaptor.forClass(TestProject.class);
        verify(testProjectMapper).updateAssetVariables(patch.capture());
        assertTrue(patch.getValue().getAssetVariables().contains("adminAuth"));
        assertTrue(patch.getValue().getAssetVariables().contains("admin123"));
    }

    /**
     * 前提：建项占位 URL；模板预制环境 8801。
     * 期望：第一条环境 envUrl 写成 localhost:8801。
     */
    @Test
    @Order(16)
    @DisplayName("预制环境：占位 URL 写成 8801")
    void apply_seedsEnvUrlWhenPlaceholder() {
        stubEmptyProject();
        stubGroupCreate();
        when(testProjectApiService.selectTestProjectApiList(any())).thenReturn(List.of());
        when(testProjectApiService.batchInsertTestProjectApi(any())).thenReturn(1);
        when(testProjectEnvService.selectTestProjectEnvList(any())).thenReturn(List.of(placeholderEnv()));
        TestProjectTemplate tpl = template(TPL_DEFAULT, "RuoYi Bearer", loginApisJson());
        tpl.setTemplateEnvs(demoEnvsJson());
        when(templateService.selectTestProjectTemplateById(TPL_DEFAULT)).thenReturn(tpl);

        service.apply(PROJECT_ID, List.of(TPL_DEFAULT));

        ArgumentCaptor<TestProjectEnv> patch = ArgumentCaptor.forClass(TestProjectEnv.class);
        verify(testProjectEnvService).updateTestProjectEnv(patch.capture());
        assertEquals("http://localhost:8801", patch.getValue().getEnvUrl());
        assertNull(patch.getValue().getAllowDestructiveReset());
    }

    /**
     * 前提：环境 URL 已定制；模板再给 8801 与同 key 变量。
     * 期望：URL 不改；timeout 不覆盖；补新 key。
     */
    @Test
    @Order(17)
    @DisplayName("预制环境：已定制 URL 不覆盖，变量同 key 不覆盖")
    void apply_keepsCustomEnvUrlAndMergesVars() {
        stubEmptyProject();
        stubGroupCreate();
        when(testProjectApiService.selectTestProjectApiList(any())).thenReturn(List.of());
        when(testProjectApiService.batchInsertTestProjectApi(any())).thenReturn(1);
        TestProjectEnv env = TestProjectEnv.builder()
                .testProjectEnvId(10L)
                .envName("默认环境")
                .envUrl("http://custom:9")
                .envVariables("[{\"key\":\"timeout\",\"value\":1000,\"remark\":\"\"}]")
                .build();
        when(testProjectEnvService.selectTestProjectEnvList(any())).thenReturn(List.of(env));
        TestProjectTemplate tpl = template(TPL_DEFAULT, "RuoYi Bearer", loginApisJson());
        tpl.setTemplateEnvs(
                "[{\"envName\":\"默认环境\",\"envUrl\":\"http://localhost:8801\","
                        + "\"envVariables\":[{\"key\":\"timeout\",\"value\":9999},"
                        + "{\"key\":\"region\",\"value\":\"cn\",\"remark\":\"区域\"}]}]");
        when(templateService.selectTestProjectTemplateById(TPL_DEFAULT)).thenReturn(tpl);

        service.apply(PROJECT_ID, List.of(TPL_DEFAULT));

        ArgumentCaptor<TestProjectEnv> patch = ArgumentCaptor.forClass(TestProjectEnv.class);
        verify(testProjectEnvService).updateTestProjectEnv(patch.capture());
        assertNull(patch.getValue().getEnvUrl());
        assertTrue(patch.getValue().getEnvVariables().contains("timeout"));
        assertTrue(patch.getValue().getEnvVariables().contains("1000"));
        assertTrue(patch.getValue().getEnvVariables().contains("region"));
        assertFalse(patch.getValue().getEnvVariables().contains("9999"));
    }

    /**
     * 前提：两套模板都带 8801；第二套多一个变量。
     * 期望：URL 只在占位时写一次；变量按 key 去重合并。
     */
    @Test
    @Order(18)
    @DisplayName("双模板共用第一条环境：URL 一次、变量去重")
    void apply_twoTemplatesShareFirstEnv() {
        stubEmptyProject();
        stubGroupCreate();
        when(testProjectApiService.selectTestProjectApiList(any())).thenReturn(List.of());
        when(testProjectApiService.batchInsertTestProjectApi(any())).thenReturn(1);
        TestProjectEnv afterFirst = TestProjectEnv.builder()
                .testProjectEnvId(10L)
                .envName("默认环境")
                .envUrl("http://localhost:8801")
                .envVariables("[{\"key\":\"timeout\",\"value\":\"5000\"}]")
                .build();
        when(testProjectEnvService.selectTestProjectEnvList(any()))
                .thenReturn(List.of(placeholderEnv()))
                .thenReturn(List.of(afterFirst));
        TestProjectTemplate admin = template(TPL_ADMIN, "管理端 Bearer", loginApisJson());
        admin.setTemplateEnvs(
                "[{\"envName\":\"默认环境\",\"envUrl\":\"http://localhost:8801\","
                        + "\"envVariables\":[{\"key\":\"timeout\",\"value\":\"5000\"}]}]");
        TestProjectTemplate ruoyi = template(TPL_DEFAULT, "RuoYi Bearer", loginApisJson());
        ruoyi.setTemplateEnvs(
                "[{\"envName\":\"默认环境\",\"envUrl\":\"http://localhost:8801\","
                        + "\"envVariables\":[{\"key\":\"timeout\",\"value\":\"9999\"},"
                        + "{\"key\":\"region\",\"value\":\"cn\"}]}]");
        when(templateService.selectTestProjectTemplateById(TPL_ADMIN)).thenReturn(admin);
        when(templateService.selectTestProjectTemplateById(TPL_DEFAULT)).thenReturn(ruoyi);

        service.apply(PROJECT_ID, List.of(TPL_ADMIN, TPL_DEFAULT));

        ArgumentCaptor<TestProjectEnv> patch = ArgumentCaptor.forClass(TestProjectEnv.class);
        verify(testProjectEnvService, times(2)).updateTestProjectEnv(patch.capture());
        List<TestProjectEnv> patches = patch.getAllValues();
        assertEquals("http://localhost:8801", patches.get(0).getEnvUrl());
        assertNull(patches.get(1).getEnvUrl());
        assertTrue(patches.get(1).getEnvVariables().contains("region"));
        assertFalse(patches.get(1).getEnvVariables().contains("9999"));
    }

    /**
     * 前提：项目已有同名 Profile；环境仍是占位。
     * 期望：不插接口；仍把 URL 写成 8801。
     */
    @Test
    @Order(19)
    @DisplayName("Profile 同名跳过仍补环境 URL")
    void apply_seedsEnvEvenWhenProfileSkipped() {
        TestProject project = new TestProject();
        project.setTestProjectId(PROJECT_ID);
        project.setAuthProfiles(ProjectAuthConfigSupport.toJson(
                ProjectAuthConfigSupport.ruoyiBearerTemplate()));
        when(testProjectMapper.selectTestProjectById(PROJECT_ID)).thenReturn(project);
        when(testProjectEnvService.selectTestProjectEnvList(any())).thenReturn(List.of(placeholderEnv()));
        TestProjectTemplate tpl = template(TPL_DEFAULT, "RuoYi Bearer", loginApisJson());
        tpl.setTemplateEnvs(demoEnvsJson());
        when(templateService.selectTestProjectTemplateById(TPL_DEFAULT)).thenReturn(tpl);

        service.apply(PROJECT_ID, List.of(TPL_DEFAULT));

        ArgumentCaptor<TestProjectEnv> patch = ArgumentCaptor.forClass(TestProjectEnv.class);
        verify(testProjectEnvService).updateTestProjectEnv(patch.capture());
        assertEquals("http://localhost:8801", patch.getValue().getEnvUrl());
    }

    /**
     * 前提：环境 URL 已定制；templateEnvs 再给 URL。
     * 期望：不改 URL，且名称/变量无变化时不写库。
     */
    @Test
    @Order(20)
    @DisplayName("预制环境：已定制 URL 不覆盖")
    void apply_prefabEnvSkipsCustomUrl() {
        stubEmptyProject();
        stubGroupCreate();
        when(testProjectApiService.selectTestProjectApiList(any())).thenReturn(List.of());
        when(testProjectApiService.batchInsertTestProjectApi(any())).thenReturn(1);
        TestProjectEnv env = TestProjectEnv.builder()
                .testProjectEnvId(10L)
                .envName("默认环境")
                .envUrl("http://custom:9")
                .envVariables("[]")
                .build();
        when(testProjectEnvService.selectTestProjectEnvList(any())).thenReturn(List.of(env));
        TestProjectTemplate tpl = template(TPL_DEFAULT, "RuoYi Bearer", loginApisJson());
        tpl.setTemplateEnvs(
                "[{\"envName\":\"默认环境\",\"envUrl\":\"http://localhost:8801\",\"envVariables\":[]}]");
        when(templateService.selectTestProjectTemplateById(TPL_DEFAULT)).thenReturn(tpl);

        service.apply(PROJECT_ID, List.of(TPL_DEFAULT));

        verify(testProjectEnvService, never()).updateTestProjectEnv(any());
    }

    /**
     * 前提：项目尚无环境行；模板带 8801。
     * 期望：不 update 环境（契约：须先建默认环境再 Apply，否则预制 URL 写不进）。
     */
    @Test
    @Order(21)
    @DisplayName("预制环境：无环境行则跳过（建项须先建环境再 Apply）")
    void apply_skipsEnvSeedWhenNoProjectEnv() {
        stubEmptyProject();
        stubGroupCreate();
        when(testProjectApiService.selectTestProjectApiList(any())).thenReturn(List.of());
        when(testProjectApiService.batchInsertTestProjectApi(any())).thenReturn(1);
        when(testProjectEnvService.selectTestProjectEnvList(any())).thenReturn(List.of());
        TestProjectTemplate tpl = template(TPL_DEFAULT, "RuoYi Bearer", loginApisJson());
        tpl.setTemplateEnvs(demoEnvsJson());
        when(templateService.selectTestProjectTemplateById(TPL_DEFAULT)).thenReturn(tpl);

        service.apply(PROJECT_ID, List.of(TPL_DEFAULT));

        verify(testProjectEnvService, never()).updateTestProjectEnv(any());
    }

    /**
     * 前提：一模板含管理端+客户端两条 authProfiles（头写全）；项目已有「管理端 Bearer」。
     * 期望：只追加客户端；托管头各绑 adminAuth / clientAuth。
     */
    @Test
    @Order(22)
    @DisplayName("一模板多端：按 Profile 名跳过并追加另一端")
    void apply_oneTemplateTwoProfiles_skipsExistingName() {
        TestProject project = new TestProject();
        project.setTestProjectId(PROJECT_ID);
        ProjectAuthConfig existing = ProjectAuthConfig.builder()
                .authProfiles(List.of(ProjectAuthConfig.ProjectAuthProfile.builder()
                        .id("adminBearer")
                        .name("管理端 Bearer")
                        .headerName("Authorization")
                        .headerValueTemplate("Bearer {{asset.adminAuth.token}}")
                        .build()))
                .build();
        project.setAuthProfiles(ProjectAuthConfigSupport.toJson(existing));
        when(testProjectMapper.selectTestProjectById(PROJECT_ID)).thenReturn(project);
        when(testProjectApiService.selectTestProjectApiList(any())).thenReturn(List.of());
        when(testProjectApiService.batchInsertTestProjectApi(any())).thenReturn(1);
        stubGroupCreate();
        TestProjectTemplate dual = templateWithAuthProfiles(
                TPL_DEFAULT,
                "商城双端 Bearer",
                loginApisJson(),
                dualAuthProfilesJson());
        when(templateService.selectTestProjectTemplateById(TPL_DEFAULT)).thenReturn(dual);

        service.apply(PROJECT_ID, List.of(TPL_DEFAULT));

        ArgumentCaptor<TestProject> update = ArgumentCaptor.forClass(TestProject.class);
        verify(testProjectMapper).updateTestProject(update.capture());
        ProjectAuthConfig stored = ProjectAuthConfigSupport.parse(update.getValue().getAuthProfiles());
        assertEquals(2, stored.getAuthProfiles().size());
        assertEquals("管理端 Bearer", stored.getAuthProfiles().get(0).getName());
        assertEquals("客户端 Bearer", stored.getAuthProfiles().get(1).getName());
        assertTrue(stored.getAuthProfiles().get(1).getHeaderValueTemplate().contains("clientAuth"));
    }

    /**
     * 前提：模板含预制插件挂载；宿主 findManifest 为空（包未登记）；项目尚无该 pluginId 挂载。
     * 期望：仍 insert 挂载行并写入 mountJson；返回「包未登记」提示；不会安装插件包。
     */
    @Test
    @Order(23)
    @DisplayName("预制插件挂载：包未登记仍写入并 warning")
    void apply_pluginMounts_unregisteredPackage_writesWithWarning() {
        stubEmptyProject();
        stubGroupCreate();
        when(testProjectApiService.selectTestProjectApiList(any())).thenReturn(List.of());
        when(testProjectApiService.batchInsertTestProjectApi(any())).thenReturn(1);
        when(pluginEnableService.findManifest("qualitest.sut-db-archive-point")).thenReturn(Optional.empty());
        when(pluginProjectMountService.selectTestPluginProjectMountList(any())).thenReturn(List.of());

        TestProjectTemplate tpl = template(TPL_DEFAULT, "RuoYi Bearer", loginApisJson());
        tpl.setAuthProfiles("[{\"name\":\"RuoYi Bearer\",\"headerName\":\"Authorization\","
                + "\"headerValueTemplate\":\"Bearer {{asset.adminAuth.token}}\"}]");
        tpl.setTemplatePluginMounts(
                "[{\"pluginId\":\"qualitest.sut-db-archive-point\",\"mountJson\":{\"bindAlias\":\"demo\"}}]");
        when(templateService.selectTestProjectTemplateById(TPL_DEFAULT)).thenReturn(tpl);

        List<String> warnings = service.apply(PROJECT_ID, List.of(TPL_DEFAULT));

        ArgumentCaptor<TestPluginProjectMount> insert = ArgumentCaptor.forClass(TestPluginProjectMount.class);
        verify(pluginProjectMountService).insertTestPluginProjectMount(insert.capture());
        assertEquals("qualitest.sut-db-archive-point", insert.getValue().getPluginId());
        assertTrue(insert.getValue().getMountJson().contains("demo"));
        assertFalse(warnings.isEmpty());
        assertTrue(warnings.get(0).contains("包未登记"));
    }

    /**
     * 前提：项目已有未删除的同 pluginId 挂载行。
     * 期望：本条挂载种子跳过，不 insert、不 update，提示列表为空。
     */
    @Test
    @Order(24)
    @DisplayName("预制插件挂载：已有同 pluginId 跳过")
    void apply_pluginMounts_skipsExisting() {
        stubEmptyProject();
        stubGroupCreate();
        when(testProjectApiService.selectTestProjectApiList(any())).thenReturn(List.of());
        when(testProjectApiService.batchInsertTestProjectApi(any())).thenReturn(1);
        when(pluginProjectMountService.selectTestPluginProjectMountList(any())).thenReturn(List.of(
                TestPluginProjectMount.builder()
                        .testPluginProjectMountId(1L)
                        .testProjectId(PROJECT_ID)
                        .pluginId("qualitest.sut-db-archive-point")
                        .mountJson("{\"bindAlias\":\"old\"}")
                        .delStatus(0)
                        .build()));

        TestProjectTemplate tpl = template(TPL_DEFAULT, "RuoYi Bearer", loginApisJson());
        tpl.setAuthProfiles("[{\"name\":\"RuoYi Bearer\",\"headerName\":\"Authorization\","
                + "\"headerValueTemplate\":\"Bearer {{asset.adminAuth.token}}\"}]");
        tpl.setTemplatePluginMounts(
                "[{\"pluginId\":\"qualitest.sut-db-archive-point\",\"mountJson\":{\"bindAlias\":\"new\"}}]");
        when(templateService.selectTestProjectTemplateById(TPL_DEFAULT)).thenReturn(tpl);

        List<String> warnings = service.apply(PROJECT_ID, List.of(TPL_DEFAULT));

        verify(pluginProjectMountService, never()).insertTestPluginProjectMount(any());
        verify(pluginProjectMountService, never()).updateTestPluginProjectMount(any());
        assertTrue(warnings.isEmpty());
    }

    private void stubEmptyProject() {
        TestProject project = new TestProject();
        project.setTestProjectId(PROJECT_ID);
        project.setAuthProfiles(null);
        when(testProjectMapper.selectTestProjectById(PROJECT_ID)).thenReturn(project);
    }

    private void stubGroupCreate() {
        when(testProjectApiGroupService.selectTestProjectApiGroupList(any())).thenReturn(List.of());
        when(testProjectApiGroupService.insertTestProjectApiGroup(any())).thenAnswer(invocation -> {
            TestProjectApiGroup group = invocation.getArgument(0);
            group.setApiGroupId(100L);
            return 1;
        });
    }

    private static String demoEnvsJson() {
        return "[{\"envName\":\"默认环境\",\"envUrl\":\"http://localhost:8801\",\"envVariables\":[]}]";
    }

    private static TestProjectEnv placeholderEnv() {
        return TestProjectEnv.builder()
                .testProjectEnvId(10L)
                .testProjectId(PROJECT_ID)
                .envName("默认环境")
                .envUrl("http://127.0.0.1")
                .envVariables("[]")
                .build();
    }

    private static String defaultAuthProfilesJson() {
        return "[{\"credential\":{\"asset\":\"adminAuth\",\"extract\":\"$.token\","
                + "\"headerName\":\"Authorization\","
                + "\"headerValueTemplate\":\"Bearer {{asset.adminAuth.token}}\"}}]";
    }

    private static String dualAuthProfilesJson() {
        return "["
                + "{\"name\":\"管理端 Bearer\",\"match\":{\"pathPrefix\":[\"/system/\"]},"
                + "\"headerName\":\"Authorization\","
                + "\"headerValueTemplate\":\"Bearer {{asset.adminAuth.token}}\"},"
                + "{\"name\":\"客户端 Bearer\",\"match\":{\"pathPrefix\":[\"/api/\"]},"
                + "\"headerName\":\"Authorization\","
                + "\"headerValueTemplate\":\"Bearer {{asset.clientAuth.token}}\"}"
                + "]";
    }

    private static TestProjectTemplate template(Long id, String name, String apis) {
        return templateWithAuthProfiles(id, name, apis, defaultAuthProfilesJson());
    }

    private static TestProjectTemplate templateWithAuthProfiles(
            Long id, String name, String apis, String authProfilesJson) {
        return TestProjectTemplate.builder()
                .testProjectTemplateId(id)
                .templateName(name)
                .templateApis(apis)
                .authProfiles(authProfilesJson)
                .enableStatus(1)
                .delStatus(0)
                .build();
    }

    private static String loginApisJson() {
        return "[{\"apiName\":\"登录\",\"apiPath\":\"/login\",\"apiGroup\":\"登录\","
                + "\"protocolType\":\"http\",\"apiStatus\":\"normal\","
                + "\"requestConfig\":{\"method\":\"POST\"},"
                + "\"requestValue\":{\"auth\":{\"mode\":\"none\"}}}]";
    }

    private static String loginOnlyApis() {
        return "[{\"apiName\":\"登录\",\"apiPath\":\"/login\",\"apiGroup\":\"登录\","
                + "\"protocolType\":\"http\",\"apiStatus\":\"normal\","
                + "\"requestConfig\":{\"method\":\"POST\"},"
                + "\"requestValue\":{\"auth\":{\"mode\":\"none\"},"
                + "\"body\":{\"username\":\"admin\",\"password\":\"admin123\"}},"
                + "\"responseConfig\":{\"responses\":[{\"id\":\"ok\",\"httpStatus\":200}]}}]";
    }

    private static String loginAndCaptchaApis() {
        return "[{\"apiName\":\"登录\",\"apiPath\":\"/login\",\"apiGroup\":\"登录\","
                + "\"protocolType\":\"http\",\"apiStatus\":\"normal\","
                + "\"requestConfig\":{\"method\":\"POST\"},"
                + "\"requestValue\":{\"auth\":{\"mode\":\"none\"}}},"
                + "{\"apiName\":\"验证码\",\"apiPath\":\"/captchaImage\",\"apiGroup\":\"登录\","
                + "\"protocolType\":\"http\",\"apiStatus\":\"normal\","
                + "\"requestConfig\":{\"method\":\"GET\"},"
                + "\"requestValue\":{\"auth\":{\"mode\":\"none\"}}}]";
    }

    private static String fullLoginPrefabApis() {
        return """
                [{"apiName":"登录","apiPath":"/login","apiGroup":"管理端.系统.登录",
                  "protocolType":"http","apiStatus":"normal",
                  "apiDescription":"管理端登录",
                  "requestConfig":{"method":"POST"},
                  "headers":{"X-Client":"qualitest"},
                  "cookies":{"sid":"1"},
                  "responseConfig":{"responses":[{"id":"ok"}]},
                  "requestValue":{"auth":{"mode":"none"},"body":{"username":"admin"}},
                  "preRequestScript":"pre()","postRequestScript":"post()"}]
                """;
    }
}