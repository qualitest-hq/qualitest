package com.qualitest.project.support;

import cn.hutool.core.util.IdUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONUtil;
import com.alibaba.fastjson2.JSONObject;
import com.qualitest.api.model.ProjectAuthConfig;
import com.qualitest.api.model.ProjectAuthConfig.PrefabricatedApi;
import com.qualitest.api.model.ProjectAuthConfig.ProjectAuthProfile;
import com.qualitest.api.util.ApiImportMatchSupport;
import com.qualitest.project.auth.ProjectAuthConfigSupport;
import com.qualitest.api.util.ImportLegacyNameGuard;
import com.qualitest.api.util.RequestConfigImportNormalizer;
import com.qualitest.common.exception.ServiceException;
import com.qualitest.common.utils.DateUtils;
import com.qualitest.plugin.PluginException;
import com.qualitest.plugin.enable.PluginEnableService;
import com.qualitest.plugin.manifest.PluginManifest;
import com.qualitest.plugin.mount.ProjectMountSupport;
import com.qualitest.project.domain.TestFlow;
import com.qualitest.project.domain.TestPluginProjectMount;
import com.qualitest.project.domain.TestProject;
import com.qualitest.project.domain.TestProjectApi;
import com.qualitest.project.domain.TestProjectEnv;
import com.qualitest.project.constant.TestProjectConstants;
import com.qualitest.project.domain.TestProjectTemplate;
import com.qualitest.project.mapper.TestProjectMapper;
import com.qualitest.project.service.ITestFlowService;
import com.qualitest.project.service.ITestPluginProjectMountService;
import com.qualitest.project.service.ITestProjectApiGroupService;
import com.qualitest.project.service.ITestProjectApiService;
import com.qualitest.project.service.ITestProjectEnvService;
import com.qualitest.project.service.ITestProjectService;
import com.qualitest.project.service.ITestProjectTemplateService;
import com.qualitest.project.support.PrefabricatedTemplateExtrasSupport.DerivedCredential;
import com.qualitest.project.support.PrefabricatedTemplateExtrasSupport.PrefabEnv;
import com.qualitest.project.support.PrefabricatedTemplateExtrasSupport.PrefabFlow;
import com.qualitest.project.support.PrefabricatedTemplateExtrasSupport.PrefabParam;
import com.qualitest.project.support.PrefabricatedTemplateExtrasSupport.PrefabPluginMount;
import com.qualitest.project.support.PrefabricatedTemplateExtrasSupport.TemplateAuthProfile;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 把勾选的项目模板写入测试项目：鉴权端、预制接口、测试流、环境、素材、插件挂载。
 * <p>
 * 规则简述：
 * <ul>
 *   <li>一份模板可含多条 authProfiles；按勾选模板顺序遍历每条端配置；</li>
 *   <li>端名称：条目 name 优先，仅一条时可回落模板名，多条必须各有 name；</li>
 *   <li>项目里已有同名端则整条跳过（不覆盖已有 match / 托管头 / 响应约定）；</li>
 *   <li>新写入的 Profile 只带 match / 托管头 / 响应约定；预制接口只种子到接口表；</li>
 *   <li>预制接口按 method+path 去重，已有则不插入、不改已有行；鉴权只认 requestValue.auth；</li>
 *   <li>托管头按端派生：该条写全则直接用；否则 credential 捷径，再按 credential.asset 从登录流 extracts 派生
 *       （单端无 asset 时回落取流中首条）；仍不全则拒绝该条；</li>
 *   <li>预制素材写入项目素材库（端同名跳过时仍会补种子）；环境变量只取预制环境的 envVariables；</li>
 *   <li>预制测试流按 flowName 去重后写入项目测试流，并尽量绑定项目接口 id；</li>
 *   <li>预制插件挂载按 pluginId 写入项目挂载表：已有未删除行跳过，软删行复活，无行则新增；
 *       已登记插件会校验挂载字段，未登记仍写挂载并加入返回提示；不安装插件包、不打开环境启用。</li>
 * </ul>
 */
@Service
public class ProjectAuthTemplateApplyService {

    private static final Logger log = LoggerFactory.getLogger(ProjectAuthTemplateApplyService.class);

    /** 空响应配置，种子接口时写入 response_config。 */
    private static final String EMPTY_RESPONSE_CONFIG = "{\"responses\":[]}";

    private final ITestProjectTemplateService testProjectTemplateService;
    private final TestProjectMapper testProjectMapper;
    private final ITestProjectApiService testProjectApiService;
    private final ITestProjectApiGroupService testProjectApiGroupService;
    private final ITestProjectService testProjectService;
    private final ITestFlowService testFlowService;
    private final ITestProjectEnvService testProjectEnvService;
    /** 项目插件挂载表读写（种子 templatePluginMounts 时使用）。 */
    private final ITestPluginProjectMountService pluginProjectMountService;
    /** 查询宿主是否已登记插件包、读取说明书以校验挂载字段（不触发安装）。 */
    private final PluginEnableService pluginEnableService;

    public ProjectAuthTemplateApplyService(
            ITestProjectTemplateService testProjectTemplateService,
            TestProjectMapper testProjectMapper,
            ITestProjectApiService testProjectApiService,
            ITestProjectApiGroupService testProjectApiGroupService,
            @Lazy ITestProjectService testProjectService,
            @Lazy ITestFlowService testFlowService,
            ITestProjectEnvService testProjectEnvService,
            ITestPluginProjectMountService pluginProjectMountService,
            PluginEnableService pluginEnableService) {
        this.testProjectTemplateService = testProjectTemplateService;
        this.testProjectMapper = testProjectMapper;
        this.testProjectApiService = testProjectApiService;
        this.testProjectApiGroupService = testProjectApiGroupService;
        this.testProjectService = testProjectService;
        this.testFlowService = testFlowService;
        this.testProjectEnvService = testProjectEnvService;
        this.pluginProjectMountService = pluginProjectMountService;
        this.pluginEnableService = pluginEnableService;
    }

    /**
     * 按勾选顺序把模板写入项目。
     * 每套模板先解析全部 authProfiles：按端名跳过已有端、追加新端并派生托管头；
     * 再写项目 auth_profiles，然后依次种子接口、测试流、环境、素材、插件挂载
     * （流 / 环境 / 素材 / 挂载即使某端名已存在仍会补种子）。
     *
     * @return 非致命提示列表（例如某插件包未在宿主登记）；无提示时为空列表
     */
    @Transactional(rollbackFor = Exception.class)
    public List<String> apply(Long testProjectId, List<Long> templateIds) {
        if (testProjectId == null) {
            throw new ServiceException("项目不能为空");
        }
        List<Long> ids = uniqueKeepOrder(templateIds);
        if (ids.isEmpty()) {
            throw new ServiceException("须至少勾选一套项目模板");
        }
        TestProject project = testProjectMapper.selectTestProjectById(testProjectId);
        if (project == null) {
            throw new ServiceException("项目不存在");
        }
        ProjectAuthConfig current = ProjectAuthConfigSupport.parse(project.getAuthProfiles());
        current.setAuthProfiles(current.getAuthProfiles() == null
                ? new ArrayList<>()
                : new ArrayList<>(current.getAuthProfiles()));

        Set<String> existingNames = new HashSet<>();
        for (ProjectAuthProfile profile : current.getAuthProfiles()) {
            if (profile != null && StrUtil.isNotBlank(profile.getName())) {
                existingNames.add(profile.getName().trim());
            }
        }

        List<PrefabricatedApi> toSeed = new ArrayList<>();
        List<TestProjectTemplate> sourceTemplates = new ArrayList<>();
        for (Long templateId : ids) {
            TestProjectTemplate template = testProjectTemplateService.selectTestProjectTemplateById(templateId);
            if (template == null || (template.getDelStatus() != null && template.getDelStatus() == 1)) {
                throw new ServiceException("模板不存在: " + templateId);
            }
            if (template.getEnableStatus() != null && template.getEnableStatus() == 0) {
                throw new ServiceException("模板已禁用: " + template.getTemplateName());
            }
            ImportLegacyNameGuard.assertNoLegacyTemplateEntity(template);
            String templateName = StrUtil.trimToNull(template.getTemplateName());
            if (templateName == null) {
                throw new ServiceException("模板名称不能为空");
            }
            sourceTemplates.add(template);
            List<TemplateAuthProfile> sources = PrefabricatedTemplateExtrasSupport.parseTemplateAuthProfiles(
                    template.getAuthProfiles(), templateName);
            if (sources.isEmpty()) {
                throw new ServiceException("模板「" + templateName + "」authProfiles 不能为空");
            }
            for (TemplateAuthProfile source : sources) {
                String profileName = resolveProfileName(source, templateName, sources.size());
                if (existingNames.contains(profileName)) {
                    continue;
                }
                ProjectAuthProfile profile = toProfile(template, source, profileName);
                current.getAuthProfiles().add(profile);
                existingNames.add(profileName);
            }
            toSeed.addAll(parseApis(template));
        }

        ProjectAuthConfig normalized = ProjectAuthConfigSupport.normalize(current);
        if (ProjectAuthConfigSupport.isEmpty(normalized)) {
            throw new ServiceException("须至少勾选一套项目模板");
        }
        TestProject update = new TestProject();
        update.setTestProjectId(testProjectId);
        update.setAuthProfiles(ProjectAuthConfigSupport.toJson(normalized));
        update.setUpdateTime(DateUtils.getNowDate());
        testProjectMapper.updateTestProject(update);

        seedApis(testProjectId, toSeed);
        List<String> warnings = new ArrayList<>();
        for (TestProjectTemplate template : sourceTemplates) {
            seedFlows(testProjectId, template);
            seedProjectEnvFromTemplate(testProjectId, template);
            seedAssetParams(testProjectId, template);
            seedPluginMounts(testProjectId, template, warnings);
        }
        return warnings;
    }

    /**
     * 仅把给定预制接口插入项目接口表（已有 method+path 跳过）。
     * 不处理素材、不处理预制测试流。
     *
     * @param testProjectId 项目 id
     * @param apis          预制接口；每条须含 requestValue.auth.mode
     */
    @Transactional(rollbackFor = Exception.class)
    public void seedPrefabricatedApis(Long testProjectId, List<PrefabricatedApi> apis) {
        seedApis(testProjectId, ProjectAuthConfigSupport.normalizeTemplateApis(apis, "预制接口"));
    }

    /**
     * 把模板中的一条端配置转成项目鉴权 Profile。
     * 生成新 Profile id；名称用条目 name（单端可回落模板名）；
     * 托管头：该条写全直接用，否则 credential 捷径，再按 asset 从登录流 extracts 派生。
     */
    private ProjectAuthProfile toProfile(
            TestProjectTemplate template, TemplateAuthProfile source, String profileName) {
        String headerName;
        String headerValueTemplate;
        if (source != null && source.hasCompleteHeader()) {
            headerName = source.getHeaderName();
            headerValueTemplate = source.getHeaderValueTemplate();
        } else {
            DerivedCredential derived = null;
            if (source != null) {
                derived = PrefabricatedTemplateExtrasSupport.deriveCredentialFromShortcut(source.getCredential());
            }
            if (derived == null) {
                String assetKey = credentialAssetKey(source);
                derived = PrefabricatedTemplateExtrasSupport.deriveCredentialForAsset(
                        template.getTemplateFlows(), assetKey);
            }
            if (derived == null
                    || StrUtil.isBlank(derived.getHeaderName())
                    || StrUtil.isBlank(derived.getHeaderValueTemplate())) {
                throw new ServiceException(
                        "模板「" + template.getTemplateName()
                                + "」端「" + profileName
                                + "」未写全托管头，且缺登录流 extracts 与 credential，无法派生托管头；"
                                + "请写 headerName/headerValueTemplate，或补 credential / template_flows 登录 extracts");
            }
            headerName = derived.getHeaderName();
            headerValueTemplate = derived.getHeaderValueTemplate();
        }

        return ProjectAuthProfile.builder()
                .id(String.valueOf(IdUtil.getSnowflakeNextId()))
                .name(profileName)
                .match(source != null ? source.getMatch() : null)
                .headerName(headerName)
                .headerValueTemplate(headerValueTemplate)
                .responseConvention(source != null ? source.getResponseConvention() : null)
                .build();
    }

    /** 取本条端在项目中落库用的名称（委托 resolveTemplateProfileName）。 */
    private static String resolveProfileName(TemplateAuthProfile source, String templateName, int profileCount) {
        return PrefabricatedTemplateExtrasSupport.resolveTemplateProfileName(
                source != null ? source.getName() : null, templateName, profileCount);
    }

    /** 从 credential.asset 读素材入口；无则 null（单端回落取流中首条 extracts）。 */
    private static String credentialAssetKey(TemplateAuthProfile source) {
        if (source == null || source.getCredential() == null) {
            return null;
        }
        return StrUtil.trimToNull(source.getCredential().getString("asset"));
    }

    /** 解析并规范化模板预制接口；非法 JSON 或缺 requestValue.auth.mode 抛业务异常。 */
    private List<PrefabricatedApi> parseApis(TestProjectTemplate template) {
        if (StrUtil.isBlank(template.getTemplateApis())) {
            return List.of();
        }
        List<PrefabricatedApi> raw;
        try {
            raw = JSONUtil.toList(JSONUtil.parseArray(template.getTemplateApis()), PrefabricatedApi.class);
        } catch (Exception e) {
            throw new ServiceException("模板预制接口不是合法 JSON: " + template.getTemplateName());
        }
        return ProjectAuthConfigSupport.normalizeTemplateApis(raw, "模板「" + template.getTemplateName() + "」");
    }

    /** 把预制接口插入项目接口表；已有相同 method+path 则整条跳过。 */
    private void seedApis(Long testProjectId, List<PrefabricatedApi> toSeed) {
        if (toSeed == null || toSeed.isEmpty()) {
            return;
        }
        Map<String, TestProjectApi> existing = new HashMap<>();
        List<TestProjectApi> dbList = testProjectApiService.selectTestProjectApiList(
                TestProjectApi.builder().testProjectId(testProjectId).delStatus(0).build());
        if (dbList != null) {
            for (TestProjectApi api : dbList) {
                existing.putIfAbsent(ApiImportMatchSupport.buildIdentity(api), api);
            }
        }
        Map<String, Long> groupCache = new HashMap<>();
        List<TestProjectApi> inserts = new ArrayList<>();
        Date now = DateUtils.getNowDate();
        for (PrefabricatedApi prefab : toSeed) {
            if (prefab == null || StrUtil.isBlank(prefab.getApiPath())) {
                continue;
            }
            String requestJson = serializeRequestConfig(prefab);
            String identity = ApiImportMatchSupport.buildIdentity(requestJson, prefab.getApiPath());
            if (existing.containsKey(identity)) {
                continue;
            }
            TestProjectApi api = TestProjectApi.builder()
                    .testProjectApiId(IdUtil.getSnowflakeNextId())
                    .testProjectId(testProjectId)
                    .apiGroupId(TestProjectApiGroupResolveSupport.resolve(
                            testProjectApiGroupService, testProjectId, prefab.getApiGroup(), groupCache))
                    .apiStatus(StrUtil.blankToDefault(prefab.getApiStatus(), "normal"))
                    .apiGroup(StrUtil.blankToDefault(prefab.getApiGroup(),
                            TestProjectApiGroupResolveSupport.DEFAULT_API_GROUP))
                    .apiName(StrUtil.blankToDefault(prefab.getApiName(), prefab.getApiPath()))
                    .apiDescription(StrUtil.trimToNull(prefab.getApiDescription()))
                    .apiPath(ProjectAuthConfigSupport.normalizeApiPath(prefab.getApiPath()))
                    .protocolType(StrUtil.blankToDefault(prefab.getProtocolType(), "http"))
                    .requestConfig(requestJson)
                    .headers(serializeJsonColumn(prefab.getHeaders(), "{}"))
                    .cookies(serializeJsonColumn(prefab.getCookies(), "{}"))
                    .responseConfig(serializeJsonColumn(prefab.getResponseConfig(), EMPTY_RESPONSE_CONFIG))
                    .requestValue(serializeJsonObject(prefab.getRequestValue()))
                    .responseValue(serializeJsonObject(prefab.getResponseValue()))
                    .syncProtected(Integer.valueOf(1).equals(prefab.getSyncProtected()) ? 1 : 0)
                    .preRequestScript(StrUtil.trimToNull(prefab.getPreRequestScript()))
                    .postRequestScript(StrUtil.trimToNull(prefab.getPostRequestScript()))
                    .delStatus(0)
                    .build();
            api.setCreateTime(now);
            inserts.add(api);
            existing.put(identity, api);
        }
        if (!inserts.isEmpty()) {
            testProjectApiService.batchInsertTestProjectApi(inserts);
            testProjectService.refreshApiCount(testProjectId);
        }
    }

    /**
     * 按预制测试流种子项目测试流。
     * 已有同名 flowName 跳过；写入前将合成 testProjectApiId remap 为项目接口 id。
     */
    private void seedFlows(Long testProjectId, TestProjectTemplate template) {
        List<PrefabFlow> flows = PrefabricatedTemplateExtrasSupport.parseFlows(template.getTemplateFlows());
        if (flows.isEmpty()) {
            return;
        }
        Set<String> existingNames = new HashSet<>();
        List<TestFlow> existing = testFlowService.selectTestFlowList(
                TestFlow.builder().testProjectId(testProjectId).delStatus(0).build());
        if (existing != null) {
            for (TestFlow flow : existing) {
                if (flow != null && StrUtil.isNotBlank(flow.getFlowName())) {
                    existingNames.add(flow.getFlowName().trim());
                }
            }
        }
        Map<String, Long> apiIdByIdentity = loadApiIdIndex(testProjectId);
        Map<String, Long> synthToProjectId = buildSynthApiIdMap(template, apiIdByIdentity);
        Date now = DateUtils.getNowDate();
        for (PrefabFlow prefab : flows) {
            if (existingNames.contains(prefab.getFlowName())) {
                continue;
            }
            String graphJson = PrefabricatedTemplateExtrasSupport.bindGraphApis(
                    prefab.getGraphJson(),
                    synthToProjectId);
            TestFlow flow = new TestFlow();
            flow.setTestFlowId(IdUtil.getSnowflakeNextId());
            flow.setTestProjectId(testProjectId);
            flow.setFlowName(prefab.getFlowName());
            flow.setFlowDescription(prefab.getDescription());
            flow.setGraphJson(graphJson);
            flow.setDelStatus(0);
            flow.setCreateTime(now);
            testFlowService.insertTestFlow(flow);
            existingNames.add(prefab.getFlowName());
        }
    }

    /**
     * 模板作者期 apiId → 项目接口主键（按 method+path 在项目索引中解析）。
     * 凡非空 testProjectApiId 均入表。
     */
    private Map<String, Long> buildSynthApiIdMap(TestProjectTemplate template, Map<String, Long> apiIdByIdentity) {
        Map<String, Long> map = new LinkedHashMap<>();
        for (PrefabricatedApi api : parseApis(template)) {
            if (api == null || StrUtil.isBlank(api.getApiPath())) {
                continue;
            }
            String synth = StrUtil.trimToNull(api.getTestProjectApiId());
            if (synth == null) {
                continue;
            }
            Long projectId = apiIdByIdentity.get(prefabricatedIdentity(api));
            if (projectId != null) {
                map.put(synth, projectId);
            }
        }
        return map;
    }

    /**
     * 把模板预制环境写入项目第一条环境（仅用 parseEnvs 第一条）。
     * 占位 URL 才覆盖；变量同 key 不覆盖。
     * Profile 同名跳过仍会调用。不新建环境行，不改 allowDestructiveReset。
     * 建项须先有默认环境再 Apply（Controller：插项目 → 建成员/环境 → apply），否则此处无行可写。
     */
    private void seedProjectEnvFromTemplate(Long testProjectId, TestProjectTemplate template) {
        List<PrefabEnv> prefabEnvs = PrefabricatedTemplateExtrasSupport.parseEnvs(template.getTemplateEnvs());
        PrefabEnv prefab = prefabEnvs.isEmpty() ? null : prefabEnvs.get(0);
        if (prefab == null) {
            return;
        }
        TestProjectEnv target = firstProjectEnv(testProjectId);
        if (target == null) {
            log.warn("模板「{}」有预制环境但项目无环境，跳过（建项须先建默认环境再 Apply）",
                    template.getTemplateName());
            return;
        }
        List<PrefabParam> varParams = new ArrayList<>(PrefabricatedTemplateExtrasSupport.paramsFromEnvVariablesJson(
                prefab.getEnvVariablesJson()));
        String nextVars = PrefabricatedTemplateExtrasSupport.mergeEnvVariables(
                target.getEnvVariables(), varParams);
        boolean varsChanged = nextVars != null && !nextVars.equals(target.getEnvVariables());

        boolean urlChanged = false;
        String nextUrl = target.getEnvUrl();
        if (PrefabricatedTemplateExtrasSupport.isPlaceholderEnvUrl(target.getEnvUrl())
                && StrUtil.isNotBlank(prefab.getEnvUrl())) {
            nextUrl = prefab.getEnvUrl();
            urlChanged = true;
        }

        boolean nameChanged = false;
        String nextName = target.getEnvName();
        if (StrUtil.isNotBlank(prefab.getEnvName())
                && (StrUtil.isBlank(target.getEnvName())
                        || TestProjectConstants.DEFAULT_ENV_NAME.equals(target.getEnvName()))
                && !prefab.getEnvName().equals(StrUtil.trimToEmpty(target.getEnvName()))) {
            nextName = prefab.getEnvName();
            nameChanged = true;
        }
        if (!varsChanged && !urlChanged && !nameChanged) {
            return;
        }
        TestProjectEnv patch = new TestProjectEnv();
        patch.setTestProjectEnvId(target.getTestProjectEnvId());
        if (varsChanged) {
            patch.setEnvVariables(nextVars);
        }
        if (urlChanged) {
            patch.setEnvUrl(nextUrl);
        }
        if (nameChanged) {
            patch.setEnvName(nextName);
        }
        patch.setUpdateTime(DateUtils.getNowDate());
        testProjectEnvService.updateTestProjectEnv(patch);
    }

    /** 项目环境列表第一条（sort_num asc）；无则 null。 */
    private TestProjectEnv firstProjectEnv(Long testProjectId) {
        List<TestProjectEnv> envs = testProjectEnvService.selectTestProjectEnvList(
                TestProjectEnv.builder().testProjectId(testProjectId).delStatus(0).build());
        if (envs == null || envs.isEmpty()) {
            return null;
        }
        return envs.get(0);
    }

    /**
     * 把预制素材合并进项目 asset_variables（同 key 不覆盖）。
     * Profile 同名跳过仍会调用，便于存量项目补口令。
     */
    private void seedAssetParams(Long testProjectId, TestProjectTemplate template) {
        List<PrefabParam> assetParams = PrefabricatedTemplateExtrasSupport.parseParams(template.getTemplateAssets());
        if (assetParams.isEmpty()) {
            return;
        }
        String existing = testProjectMapper.selectAssetVariablesByTestProjectId(testProjectId);
        String next = PrefabricatedTemplateExtrasSupport.mergeAssetVariables(existing, assetParams);
        if (next == null || next.equals(existing)) {
            return;
        }
        TestProject patch = new TestProject();
        patch.setTestProjectId(testProjectId);
        patch.setAssetVariables(next);
        patch.setUpdateTime(DateUtils.getNowDate());
        testProjectMapper.updateAssetVariables(patch);
    }

    /**
     * 把模板中的预制插件挂载写入本项目挂载表。
     * 每个 pluginId 只查一次挂载行（含已软删）：未删除则跳过；已软删则复活并覆盖 mountJson；无行则新增。
     * 宿主已登记该插件时按说明书中的项目挂载字段声明校验 mountJson，不合格则加入提示并跳过该条；
     * 未登记时仍写入挂载行并加入「包未登记」提示，不会安装或发现插件包。
     *
     * @param testProjectId 目标项目
     * @param template      来源模板
     * @param warnings      可追加的提示列表（本方法只追加，不清空）
     */
    private void seedPluginMounts(Long testProjectId, TestProjectTemplate template, List<String> warnings) {
        List<PrefabPluginMount> mounts = PrefabricatedTemplateExtrasSupport.parsePluginMounts(
                template.getTemplatePluginMounts());
        if (mounts.isEmpty()) {
            return;
        }
        String templateLabel = StrUtil.blankToDefault(template.getTemplateName(), String.valueOf(template.getTestProjectTemplateId()));
        for (PrefabPluginMount mount : mounts) {
            if (mount == null || StrUtil.isBlank(mount.getPluginId())) {
                continue;
            }
            String pluginId = mount.getPluginId().trim();
            // 一次查出含软删：未删跳过；软删复活；无行新增
            List<TestPluginProjectMount> existingRows = pluginProjectMountService.selectTestPluginProjectMountList(
                    TestPluginProjectMount.builder()
                            .testProjectId(testProjectId)
                            .pluginId(pluginId)
                            .build());
            TestPluginProjectMount existing = (existingRows == null || existingRows.isEmpty())
                    ? null
                    : existingRows.get(0);
            if (existing != null && (existing.getDelStatus() == null || existing.getDelStatus() == 0)) {
                continue;
            }
            JSONObject mountObj = mount.getMountJson() == null
                    ? new JSONObject()
                    : new JSONObject(mount.getMountJson());
            var manifestOpt = pluginEnableService.findManifest(pluginId);
            if (manifestOpt.isPresent()) {
                try {
                    PluginManifest manifest = manifestOpt.get();
                    if (manifest.getProjectMount() != null) {
                        mountObj = ProjectMountSupport.requireValidMount(manifest.getProjectMount(), mountObj);
                    }
                } catch (PluginException e) {
                    warnings.add("模板「" + templateLabel + "」插件挂载 " + pluginId
                            + " 校验失败已跳过: " + e.getMessage());
                    continue;
                }
            } else {
                // 未登记：仍写入挂载，提示用户去装包后再启用
                warnings.add("pluginId=" + pluginId + " 包未登记，已写挂载；请先在插件管理安装后再启用");
            }
            String mountJsonStr = mountObj.toJSONString();
            if (existing != null) {
                // 软删行：复活并覆盖 mountJson
                existing.setMountJson(mountJsonStr);
                existing.setDelStatus(0);
                existing.setUpdateTime(DateUtils.getNowDate());
                pluginProjectMountService.updateTestPluginProjectMount(existing);
            } else {
                pluginProjectMountService.insertTestPluginProjectMount(TestPluginProjectMount.builder()
                        .testProjectId(testProjectId)
                        .pluginId(pluginId)
                        .mountJson(mountJsonStr)
                        .delStatus(0)
                        .build());
            }
        }
    }

    /** 构建项目内「METHOD 规范化路径 → 接口主键」索引，供种子流绑接口。 */
    private Map<String, Long> loadApiIdIndex(Long testProjectId) {
        Map<String, Long> index = new LinkedHashMap<>();
        List<TestProjectApi> dbList = testProjectApiService.selectTestProjectApiList(
                TestProjectApi.builder().testProjectId(testProjectId).delStatus(0).build());
        if (dbList == null) {
            return index;
        }
        for (TestProjectApi api : dbList) {
            if (api == null) {
                continue;
            }
            String identity = ApiImportMatchSupport.buildIdentity(api);
            index.putIfAbsent(identity, api.getTestProjectApiId());
        }
        return index;
    }

    /** 预制接口的 requestConfig 规范化后写成可落库 JSON。 */
    private String serializeRequestConfig(PrefabricatedApi prefab) {
        String raw;
        if (prefab.getRequestConfig() instanceof String s && StrUtil.isNotBlank(s)) {
            raw = s;
        } else if (prefab.getRequestConfig() != null) {
            raw = JSONUtil.toJsonStr(prefab.getRequestConfig());
        } else {
            raw = JSONUtil.toJsonStr(ProjectAuthConfigSupport.minimalRequestConfig("GET", null));
        }
        return RequestConfigImportNormalizer.normalize(raw);
    }

    /** 对象或 JSON 字符串转成可写库 JSON；空则用缺省值。 */
    private String serializeJsonColumn(Object value, String defaultJson) {
        String json = serializeJsonObject(value);
        return json != null ? json : defaultJson;
    }

    /** 对象或 JSON 字符串转成可写库 JSON；空则 null。 */
    private String serializeJsonObject(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof String s) {
            return StrUtil.isBlank(s) ? null : s;
        }
        return JSONUtil.toJsonStr(value);
    }

    /** 预制接口去重键：METHOD + 规范化路径；缺 method 按 GET。 */
    private String prefabricatedIdentity(PrefabricatedApi api) {
        String method = ProjectAuthConfigSupport.prefabricatedHttpMethod(api);
        String path = ProjectAuthConfigSupport.normalizeApiPath(api.getApiPath());
        return (method != null ? method : "GET") + " " + path;
    }

    /** 模板 id 去重并保持原顺序。 */
    private List<Long> uniqueKeepOrder(List<Long> templateIds) {
        List<Long> out = new ArrayList<>();
        if (templateIds == null) {
            return out;
        }
        Set<Long> seen = new HashSet<>();
        for (Long id : templateIds) {
            if (id != null && seen.add(id)) {
                out.add(id);
            }
        }
        return out;
    }
}
