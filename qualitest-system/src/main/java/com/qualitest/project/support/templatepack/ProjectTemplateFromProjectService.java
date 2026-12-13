package com.qualitest.project.support.templatepack;

import cn.hutool.core.util.IdUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONUtil;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.qualitest.api.model.ProjectAuthConfig;
import com.qualitest.api.model.ProjectAuthConfig.Match;
import com.qualitest.api.model.ProjectAuthConfig.ProjectAuthProfile;
import com.qualitest.project.auth.ProjectAuthConfigSupport;
import com.qualitest.common.exception.ServiceException;
import com.qualitest.project.domain.TestFlow;
import com.qualitest.project.domain.TestPluginProjectMount;
import com.qualitest.project.domain.TestProject;
import com.qualitest.project.domain.TestProjectApi;
import com.qualitest.project.domain.TestProjectAsset;
import com.qualitest.project.domain.TestProjectEnv;
import com.qualitest.project.mapper.TestProjectMapper;
import com.qualitest.project.params.SaveAsAuthTemplateParams;
import com.qualitest.project.service.ITestFlowService;
import com.qualitest.project.service.ITestPluginProjectMountService;
import com.qualitest.project.service.ITestProjectApiService;
import com.qualitest.project.service.ITestProjectEnvService;
import com.qualitest.project.service.ITestProjectService;
import com.qualitest.project.support.PrefabricatedTemplateExtrasSupport;
import com.qualitest.project.support.ResponseConventionSupport;
import com.qualitest.project.support.TestProjectApiGroupResolveSupport;
import com.qualitest.project.support.TestProjectAssetSupport;
import com.qualitest.project.support.templatepack.ProjectTemplatePackModels.ImportRequest;
import com.qualitest.project.support.templatepack.ProjectTemplatePackModels.PackOpResult;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 从已配置鉴权的测试项目另存为自定义项目模板。
 * 以所选测试流为主轴：流内 HTTP 绑定的接口与引用到的素材必须打进包；
 * 还可经 extra 参数追加更多接口与素材，并可选择是否带走首环境与项目插件挂载。
 * 通过 profileIds 勾选一个或多个项目端：路径匹配、托管头与响应约定写入模板 authProfiles（可多条）；
 * 多端时每个端必须已有非空 name，单端且 name 为空时用模板名作为端名称。
 * 插件挂载只导出 pluginId 与 mountJson，不导出插件包文件。
 */
@Service
public class ProjectTemplateFromProjectService {

    private final ITestProjectService testProjectService;
    private final ITestProjectApiService testProjectApiService;
    private final ITestFlowService testFlowService;
    private final ITestProjectEnvService testProjectEnvService;
    /** 读取本项目未删除的插件挂载，供另存写入 templatePluginMounts。 */
    private final ITestPluginProjectMountService pluginProjectMountService;
    private final TestProjectMapper testProjectMapper;
    private final ProjectTemplatePackService packService;
    private final ObjectMapper objectMapper;

    public ProjectTemplateFromProjectService(
            ITestProjectService testProjectService,
            ITestProjectApiService testProjectApiService,
            ITestFlowService testFlowService,
            ITestProjectEnvService testProjectEnvService,
            ITestPluginProjectMountService pluginProjectMountService,
            TestProjectMapper testProjectMapper,
            ProjectTemplatePackService packService,
            ObjectMapper objectMapper) {
        this.testProjectService = testProjectService;
        this.testProjectApiService = testProjectApiService;
        this.testFlowService = testFlowService;
        this.testProjectEnvService = testProjectEnvService;
        this.pluginProjectMountService = pluginProjectMountService;
        this.testProjectMapper = testProjectMapper;
        this.packService = packService;
        this.objectMapper = objectMapper;
    }

    /**
     * 按请求从项目组装模板包并导入为自定义模板。
     * 须提供 templateName 与至少一条 profileIds；先解析并校验端名称，再收集流绑定接口与素材；
     * includeEnv / includePluginMounts 未传或为 true 时分别带走首环境与项目挂载；
     * dryRun 时只预览不写库；流关联接口不可被 extra 剔除。
     */
    @Transactional(rollbackFor = Exception.class)
    public PackOpResult saveAsAuthTemplate(Long testProjectId, SaveAsAuthTemplateParams params) {
        if (testProjectId == null) {
            throw new ServiceException("请指定测试项目");
        }
        if (params == null || StrUtil.isBlank(params.getTemplateName())) {
            throw new ServiceException("templateName 不能为空");
        }

        TestProject project = testProjectService.selectTestProjectById(testProjectId);
        if (project == null || (project.getDelStatus() != null && project.getDelStatus() == 1)) {
            throw new ServiceException("测试项目不存在");
        }

        ProjectAuthConfig authConfig = ProjectAuthConfigSupport.parse(project.getAuthProfiles());
        List<ProjectAuthProfile> profiles = resolveProfiles(authConfig, params);
        if (profiles.isEmpty()) {
            throw new ServiceException("须至少选择一个 Auth Profile（profileIds）");
        }
        String templateName = params.getTemplateName().trim();
        // 先校验端名称：多端缺 name 立即失败，避免先凑接口再报错
        for (ProjectAuthProfile selected : profiles) {
            PrefabricatedTemplateExtrasSupport.resolveTemplateProfileName(
                    selected.getName(), templateName, profiles.size());
        }

        List<String> warnings = new ArrayList<>();
        List<TestFlow> selectedFlows = loadSelectedFlows(testProjectId, params.getFlowIds(), warnings);
        Map<Long, TestProjectApi> apiById = loadProjectApis(testProjectId);

        Set<Long> lockedApiIds = new LinkedHashSet<>();
        for (TestFlow flow : selectedFlows) {
            for (String rawId : PrefabricatedTemplateExtrasSupport.collectGraphHttpApiIds(flow.getGraphJson())) {
                Long id = parseLongId(rawId);
                if (id != null && apiById.containsKey(id)) {
                    lockedApiIds.add(id);
                } else if (id != null) {
                    warnings.add("流「" + flow.getFlowName() + "」绑定的接口 id=" + rawId + " 在项目中不存在，已跳过");
                }
            }
        }
        if (!selectedFlows.isEmpty() && lockedApiIds.isEmpty()) {
            warnings.add("所选测试流未解析到有效项目接口绑定");
        }
        boolean anyExtract = selectedFlows.stream()
                .anyMatch(f -> PrefabricatedTemplateExtrasSupport.graphHasHttpExtracts(f.getGraphJson()));
        if (!selectedFlows.isEmpty() && !anyExtract) {
            warnings.add("所选测试流均无 HTTP extracts：再 Apply 时可能无法派生托管头");
        }
        if (selectedFlows.isEmpty()) {
            warnings.add("未选择测试流：模板将不含登录流");
        }

        Set<Long> allApiIds = new LinkedHashSet<>(lockedApiIds);
        if (params.getExtraApiIds() != null) {
            for (Long extraId : params.getExtraApiIds()) {
                if (extraId != null && apiById.containsKey(extraId)) {
                    allApiIds.add(extraId);
                }
            }
        }
        if (allApiIds.isEmpty()) {
            throw new ServiceException("没有可打包的接口：请选择含 HTTP 绑定的测试流，或追加项目接口");
        }

        Map<String, String> projectIdStrToSynth = new LinkedHashMap<>();
        List<Map<String, Object>> templateApis = new ArrayList<>();
        for (Long apiId : allApiIds) {
            TestProjectApi api = apiById.get(apiId);
            if (api == null) {
                continue;
            }
            String synthId = String.valueOf(IdUtil.getSnowflakeNextId());
            projectIdStrToSynth.put(String.valueOf(apiId), synthId);
            templateApis.add(toPrefabApiMap(api, synthId));
        }

        List<Map<String, Object>> templateFlows = new ArrayList<>();
        for (TestFlow flow : selectedFlows) {
            String unbound = PrefabricatedTemplateExtrasSupport.unbindGraphApis(
                    flow.getGraphJson(), projectIdStrToSynth);
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("flowName", flow.getFlowName());
            if (StrUtil.isNotBlank(flow.getFlowDescription())) {
                row.put("description", flow.getFlowDescription());
            }
            row.put("graphJson", parseGraphObject(unbound));
            templateFlows.add(row);
        }

        Set<String> lockedAssetKeys = new LinkedHashSet<>();
        for (TestFlow flow : selectedFlows) {
            PrefabricatedTemplateExtrasSupport.collectAssetKeys(flow.getGraphJson(), lockedAssetKeys);
        }
        for (Long apiId : allApiIds) {
            TestProjectApi api = apiById.get(apiId);
            if (api != null) {
                collectAssetKeysFromApi(api, lockedAssetKeys);
            }
        }
        for (ProjectAuthProfile selected : profiles) {
            PrefabricatedTemplateExtrasSupport.collectAssetKeys(selected.getHeaderValueTemplate(), lockedAssetKeys);
        }

        Set<String> allAssetKeys = new LinkedHashSet<>(lockedAssetKeys);
        if (params.getExtraAssetKeys() != null) {
            for (String key : params.getExtraAssetKeys()) {
                if (StrUtil.isNotBlank(key)) {
                    allAssetKeys.add(key.trim());
                }
            }
        }

        Map<String, TestProjectAsset> assetsByKey = loadAssetsByKey(testProjectId);
        List<Map<String, Object>> templateAssets = new ArrayList<>();
        for (String key : allAssetKeys) {
            TestProjectAsset entry = assetsByKey.get(key);
            if (entry == null) {
                warnings.add("素材 key「" + key + "」在项目中不存在，已跳过");
                continue;
            }
            Map<String, Object> asset = new LinkedHashMap<>();
            asset.put("key", key);
            asset.put("value", entry.getValue() != null ? entry.getValue() : "");
            if (StrUtil.isNotBlank(entry.getRemark())) {
                asset.put("remark", entry.getRemark());
            }
            templateAssets.add(asset);
        }

        List<Map<String, Object>> templateEnvs = new ArrayList<>();
        boolean includeEnv = params.getIncludeEnv() == null || Boolean.TRUE.equals(params.getIncludeEnv());
        if (includeEnv) {
            TestProjectEnv first = firstEnv(testProjectId);
            if (first != null) {
                Map<String, Object> env = new LinkedHashMap<>();
                env.put("envName", StrUtil.blankToDefault(first.getEnvName(), "默认环境"));
                env.put("envUrl", StrUtil.blankToDefault(first.getEnvUrl(), ""));
                env.put("envVariables", parseEnvVariables(first.getEnvVariables()));
                templateEnvs.add(env);
            } else {
                warnings.add("项目无环境，未写入 templateEnvs");
            }
        }

        // 可选：导出本项目未删除挂载为 templatePluginMounts（仅 pluginId + mountJson）
        List<Map<String, Object>> templatePluginMounts = new ArrayList<>();
        boolean includePluginMounts = params.getIncludePluginMounts() == null
                || Boolean.TRUE.equals(params.getIncludePluginMounts());
        if (includePluginMounts) {
            List<TestPluginProjectMount> mounts = pluginProjectMountService.selectTestPluginProjectMountList(
                    TestPluginProjectMount.builder().testProjectId(testProjectId).delStatus(0).build());
            if (mounts != null) {
                for (TestPluginProjectMount row : mounts) {
                    if (row == null || StrUtil.isBlank(row.getPluginId())) {
                        continue;
                    }
                    Map<String, Object> entry = new LinkedHashMap<>();
                    entry.put("pluginId", row.getPluginId().trim());
                    entry.put("mountJson", parseMountJsonObject(row.getMountJson()));
                    templatePluginMounts.add(entry);
                }
            }
        }

        List<Map<String, Object>> authProfilesOut = new ArrayList<>();
        for (ProjectAuthProfile selected : profiles) {
            String profileName = PrefabricatedTemplateExtrasSupport.resolveTemplateProfileName(
                    selected.getName(), templateName, profiles.size());
            authProfilesOut.add(authProfileOf(profileName, selected));
        }

        Map<String, Object> pack = new LinkedHashMap<>();
        pack.put("templateName", templateName);
        pack.put("enableStatus", 1);
        pack.put("sortNum", 0);
        pack.put("authProfiles", authProfilesOut);
        pack.put("templateApis", templateApis);
        pack.put("templateAssets", templateAssets);
        pack.put("templateEnvs", templateEnvs);
        pack.put("templateFlows", templateFlows);
        pack.put("templatePluginMounts", templatePluginMounts);

        Map<String, Object> lockedSummary = new LinkedHashMap<>();
        lockedSummary.put("apiIds", lockedApiIds.stream().map(String::valueOf).toList());
        lockedSummary.put("assetKeys", new ArrayList<>(lockedAssetKeys));

        ImportRequest importRequest = new ImportRequest();
        importRequest.setDryRun(Boolean.TRUE.equals(params.getDryRun()));
        importRequest.setOverwriteByName(Boolean.TRUE.equals(params.getOverwriteByName()));
        try {
            importRequest.setTemplate(objectMapper.valueToTree(pack));
        } catch (Exception e) {
            throw new ServiceException("组装模板包失败: " + e.getMessage());
        }

        PackOpResult result = packService.importTemplate(importRequest);
        List<String> merged = new ArrayList<>();
        if (result.getWarnings() != null) {
            merged.addAll(result.getWarnings());
        }
        merged.addAll(warnings);
        result.setWarnings(merged);
        Map<String, Object> summary = result.getExpandedSummary();
        if (summary == null) {
            summary = new LinkedHashMap<>();
            result.setExpandedSummary(summary);
        }
        summary.put("locked", lockedSummary);
        summary.put("sourceTestProjectId", String.valueOf(testProjectId));
        summary.put("sourceProfileIds", profiles.stream().map(ProjectAuthProfile::getId).toList());
        return result;
    }

    /**
     * 按 profileIds 请求顺序解析项目端（去重保序）；任一 id 找不到则抛业务异常。
     * 未传或全空白时返回空列表，由调用方提示须至少选一端。
     */
    private static List<ProjectAuthProfile> resolveProfiles(ProjectAuthConfig config, SaveAsAuthTemplateParams params) {
        LinkedHashSet<String> ids = new LinkedHashSet<>();
        if (params.getProfileIds() != null) {
            for (String id : params.getProfileIds()) {
                if (StrUtil.isNotBlank(id)) {
                    ids.add(id.trim());
                }
            }
        }
        List<ProjectAuthProfile> out = new ArrayList<>();
        for (String id : ids) {
            ProjectAuthProfile profile = ProjectAuthConfigSupport.findProfile(config, id);
            if (profile == null) {
                throw new ServiceException("未找到 Auth Profile: " + id);
            }
            out.add(profile);
        }
        return out;
    }

    private List<TestFlow> loadSelectedFlows(Long testProjectId, List<Long> flowIds, List<String> warnings) {
        List<TestFlow> out = new ArrayList<>();
        if (flowIds == null || flowIds.isEmpty()) {
            return out;
        }
        Set<Long> seen = new LinkedHashSet<>();
        for (Long flowId : flowIds) {
            if (flowId == null || !seen.add(flowId)) {
                continue;
            }
            TestFlow flow = testFlowService.selectTestFlowById(flowId);
            if (flow == null
                    || (flow.getDelStatus() != null && flow.getDelStatus() == 1)
                    || !Objects.equals(testProjectId, flow.getTestProjectId())) {
                warnings.add("测试流 id=" + flowId + " 不属于本项目或不存在，已跳过");
                continue;
            }
            out.add(flow);
        }
        return out;
    }

    private Map<Long, TestProjectApi> loadProjectApis(Long testProjectId) {
        Map<Long, TestProjectApi> map = new LinkedHashMap<>();
        List<TestProjectApi> list = testProjectApiService.selectTestProjectApiList(
                TestProjectApi.builder().testProjectId(testProjectId).delStatus(0).build());
        if (list == null) {
            return map;
        }
        for (TestProjectApi api : list) {
            if (api != null && api.getTestProjectApiId() != null) {
                map.put(api.getTestProjectApiId(), api);
            }
        }
        return map;
    }

    private Map<String, TestProjectAsset> loadAssetsByKey(Long testProjectId) {
        Map<String, TestProjectAsset> map = new LinkedHashMap<>();
        String json = testProjectMapper.selectAssetVariablesByTestProjectId(testProjectId);
        for (TestProjectAsset entry : TestProjectAssetSupport.parseEntries(json)) {
            if (entry != null && StrUtil.isNotBlank(entry.getKey())) {
                map.put(entry.getKey().trim(), entry);
            }
        }
        return map;
    }

    private TestProjectEnv firstEnv(Long testProjectId) {
        List<TestProjectEnv> envs = testProjectEnvService.selectTestProjectEnvList(
                TestProjectEnv.builder().testProjectId(testProjectId).delStatus(0).build());
        if (envs == null || envs.isEmpty()) {
            return null;
        }
        return envs.get(0);
    }

    private static Map<String, Object> toPrefabApiMap(TestProjectApi api, String synthId) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("testProjectApiId", synthId);
        row.put("apiName", StrUtil.blankToDefault(api.getApiName(), api.getApiPath()));
        row.put("apiPath", ProjectAuthConfigSupport.normalizeApiPath(api.getApiPath()));
        row.put("apiGroup", StrUtil.blankToDefault(api.getApiGroup(),
                TestProjectApiGroupResolveSupport.DEFAULT_API_GROUP));
        row.put("protocolType", StrUtil.blankToDefault(api.getProtocolType(), "http"));
        row.put("apiStatus", StrUtil.blankToDefault(api.getApiStatus(), "normal"));
        if (StrUtil.isNotBlank(api.getApiDescription())) {
            row.put("apiDescription", api.getApiDescription());
        }
        row.put("requestConfig", parseJsonOrRaw(api.getRequestConfig()));
        row.put("headers", parseJsonOrRaw(api.getHeaders()));
        row.put("cookies", parseJsonOrRaw(api.getCookies()));
        row.put("responseConfig", parseJsonOrRaw(api.getResponseConfig()));
        if (StrUtil.isNotBlank(api.getRequestValue())) {
            row.put("requestValue", parseJsonOrRaw(api.getRequestValue()));
        }
        if (StrUtil.isNotBlank(api.getResponseValue())) {
            row.put("responseValue", parseJsonOrRaw(api.getResponseValue()));
        }
        row.put("syncProtected", api.getSyncProtected() != null ? api.getSyncProtected() : 1);
        if (StrUtil.isNotBlank(api.getPreRequestScript())) {
            row.put("preRequestScript", api.getPreRequestScript());
        }
        if (StrUtil.isNotBlank(api.getPostRequestScript())) {
            row.put("postRequestScript", api.getPostRequestScript());
        }
        return row;
    }

    private static Object parseJsonOrRaw(String raw) {
        if (StrUtil.isBlank(raw)) {
            return null;
        }
        String text = raw.trim();
        try {
            return JSONUtil.parse(text);
        } catch (Exception e) {
            return text;
        }
    }

    private static Object parseGraphObject(String graphJson) {
        if (StrUtil.isBlank(graphJson)) {
            return Map.of("nodes", List.of(), "edges", List.of());
        }
        try {
            return JSONUtil.parse(graphJson);
        } catch (Exception e) {
            return graphJson;
        }
    }

    private static Object parseEnvVariables(String raw) {
        if (StrUtil.isBlank(raw)) {
            return List.of();
        }
        try {
            return JSONUtil.parse(raw.trim());
        } catch (Exception e) {
            return List.of();
        }
    }

    /**
     * 项目挂载表 mount_json 文本 → Map，写入模板条目的 mountJson。
     * 空白、非对象或解析失败时返回空 Map。
     */
    private static Map<String, Object> parseMountJsonObject(String raw) {
        if (StrUtil.isBlank(raw)) {
            return new LinkedHashMap<>();
        }
        try {
            Object parsed = JSONUtil.parse(raw.trim());
            if (parsed instanceof Map<?, ?> map) {
                Map<String, Object> out = new LinkedHashMap<>();
                for (Map.Entry<?, ?> e : map.entrySet()) {
                    if (e.getKey() != null) {
                        out.put(String.valueOf(e.getKey()), e.getValue());
                    }
                }
                return out;
            }
        } catch (Exception ignored) {
            // fall through
        }
        return new LinkedHashMap<>();
    }

    /**
     * 项目端 → 模板 authProfiles 一条。
     * 写出 name、match.pathPrefix、headerName、headerValueTemplate、responseConvention；
     * 不写项目侧端 id，也不写 credential。
     *
     * @param profileName 写入条目的端名称
     * @param profile     项目中被另存的那一端
     */
    private static Map<String, Object> authProfileOf(String profileName, ProjectAuthProfile profile) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("name", profileName);
        Match match = profile.getMatch();
        if (match != null && match.getPathPrefix() != null && !match.getPathPrefix().isEmpty()) {
            Map<String, Object> matchOut = new LinkedHashMap<>();
            matchOut.put("pathPrefix", new ArrayList<>(match.getPathPrefix()));
            out.put("match", matchOut);
        }
        out.put("headerName", profile.getHeaderName());
        out.put("headerValueTemplate", profile.getHeaderValueTemplate());
        out.put("responseConvention", ResponseConventionSupport.toMap(profile.getResponseConvention()));
        return out;
    }

    private static void collectAssetKeysFromApi(TestProjectApi api, Set<String> keys) {
        if (api == null) {
            return;
        }
        PrefabricatedTemplateExtrasSupport.collectAssetKeys(api.getRequestConfig(), keys);
        PrefabricatedTemplateExtrasSupport.collectAssetKeys(api.getHeaders(), keys);
        PrefabricatedTemplateExtrasSupport.collectAssetKeys(api.getRequestValue(), keys);
        PrefabricatedTemplateExtrasSupport.collectAssetKeys(api.getResponseValue(), keys);
        PrefabricatedTemplateExtrasSupport.collectAssetKeys(api.getPreRequestScript(), keys);
        PrefabricatedTemplateExtrasSupport.collectAssetKeys(api.getPostRequestScript(), keys);
    }

    private static Long parseLongId(String raw) {
        if (StrUtil.isBlank(raw)) {
            return null;
        }
        try {
            return Long.parseLong(raw.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
