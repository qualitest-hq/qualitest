package com.qualitest.project.support;

import cn.hutool.core.util.IdUtil;
import cn.hutool.core.util.StrUtil;
import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.qualitest.api.model.ProjectAuthConfig.Match;
import com.qualitest.common.exception.ServiceException;
import com.qualitest.project.auth.CredentialTargetSupport;
import com.qualitest.project.auth.CredentialTargetSupport.CredentialExtract;
import com.qualitest.project.auth.CredentialTargetSupport.ManagedHeaderTemplate;
import com.qualitest.project.auth.ProjectAuthConfigSupport;
import com.qualitest.project.constant.TestProjectConstants;
import com.qualitest.project.domain.TestProjectAsset;
import com.qualitest.flow.context.MustacheScan;
import com.qualitest.flow.contract.SubflowEntryDefaults;
import lombok.Builder;
import lombok.Getter;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 项目模板预制内容解析，以及托管头派生。
 * <p>
 * 覆盖：鉴权端 authProfiles、预制素材、预制环境、预制测试流、预制插件挂载。
 * 一份模板的 authProfiles 可含多条端配置；每条可带路径前缀、托管头、响应约定与可选 credential。
 * 预制素材条目为 {key, value, remark}。
 * 预制插件挂载条目为 {pluginId, mountJson}：pluginId 标识插件，mountJson 为项目级挂载字段对象。
 * 托管头按端处理：该条已写全 headerName + headerValueTemplate 则直接用；
 * 否则优先该条 credential 捷径，再按 credential.asset（单端无 asset 时回落）从预制测试流 extracts 派生。
 * 端名称由 resolveTemplateProfileName 解析：单端可回落模板名，多端每条必须有 name。
 */
public final class PrefabricatedTemplateExtrasSupport {

    private PrefabricatedTemplateExtrasSupport() {}

    /**
     * 派生结果：写入项目 Profile 的托管头。
     */
    @Getter
    @Builder
    public static class DerivedCredential {
        /** 托管请求头名，如 Authorization / Cookie。 */
        private final String headerName;
        /** 托管请求头值模板，如 Bearer {{asset.adminAuth.token}}。 */
        private final String headerValueTemplate;
    }

    /**
     * 解析写入项目或模板包时使用的端名称。
     * 条目 name 非空则直接用；仅一条且 name 为空时回落为模板名；多条时 name 为空则抛业务异常。
     *
     * @param entryName    条目上的 name；可空或空白
     * @param templateName 模板名；单端回落时使用
     * @param profileCount 本包（或本次勾选）端条数
     * @return 非空端名称
     */
    public static String resolveTemplateProfileName(String entryName, String templateName, int profileCount) {
        String name = StrUtil.trimToNull(entryName);
        if (name != null) {
            return name;
        }
        String tpl = StrUtil.trimToNull(templateName);
        if (profileCount == 1 && tpl != null) {
            return tpl;
        }
        throw new ServiceException("模板「" + StrUtil.blankToDefault(templateName, "") + "」多端时每条 authProfiles 须填写 name");
    }

    /**
     * 模板 auth_profiles 一条的解析结果。
     */
    @Getter
    @Builder
    public static class TemplateAuthProfile {
        /** 端名称；可空（单端时可回落模板名）。 */
        private final String name;
        /** 路径匹配；未写为 null。 */
        private final Match match;
        /** 托管请求头名；可空。 */
        private final String headerName;
        /** 托管请求头值模板；可空。 */
        private final String headerValueTemplate;
        /** 响应约定四字段；未写为 null。 */
        private final Map<String, Object> responseConvention;
        /** 凭证捷径（asset / extract / headerName 等）；未写为 null。 */
        private final JSONObject credential;

        /** 头名与头值模板是否都已写全。 */
        public boolean hasCompleteHeader() {
            return StrUtil.isNotBlank(headerName) && StrUtil.isNotBlank(headerValueTemplate);
        }
    }

    /**
     * 一条预制测试流：名称 + 可选说明 + 画布 JSON。
     */
    @Getter
    @Builder
    public static class PrefabFlow {
        /** 流名称；种子到项目时按此去重。 */
        private final String flowName;
        /** 流说明。 */
        private final String description;
        /** 画布 JSON 字符串（nodes / edges / meta）。 */
        private final String graphJson;
    }

    /**
     * 一条待合并的变量条目（env 环境变量 / asset 项目素材）。
     */
    @Getter
    @Builder
    public static class PrefabParam {
        /** env（环境变量）/ asset（项目素材）。 */
        private final String kind;
        /** 变量名 / 素材 key。 */
        private final String name;
        /** 值；asset 可为对象或标量。 */
        private final Object value;
        /** 备注。 */
        private final String remark;
    }

    /**
     * 一条预制环境（名称 + baseUrl + 环境变量条目）。
     */
    @Getter
    @Builder
    public static class PrefabEnv {
        /** 环境名称；可空。 */
        private final String envName;
        /** 被测 baseUrl。 */
        private final String envUrl;
        /** 环境变量条目的 JSON 数组字符串（key/value/remark 列表）。 */
        private final String envVariablesJson;
    }

    /**
     * 一条预制插件项目挂载（写入项目挂载表前的中间结构）。
     */
    @Getter
    @Builder
    public static class PrefabPluginMount {
        /** 插件标识，对应挂载表 plugin_id。 */
        private final String pluginId;
        /** 挂载字段对象，序列化后写入挂载表 mount_json；可为空对象。 */
        private final Map<String, Object> mountJson;
    }

    /**
     * 解析模板上的预制插件挂载 JSON 数组。
     * 空白或字面 null 返回空列表；非数组文本抛业务异常。
     * 缺 pluginId 的条目跳过；同一数组内 pluginId 重复抛业务异常；
     * mountJson 缺省视为空对象，若出现且不是对象则抛业务异常。
     *
     * @param mountsJson 模板库列 template_plugin_mounts 的 JSON 文本
     * @return 解析后的挂载条目列表（保序）
     */
    public static List<PrefabPluginMount> parsePluginMounts(String mountsJson) {
        List<PrefabPluginMount> out = new ArrayList<>();
        if (StrUtil.isBlank(mountsJson) || "null".equalsIgnoreCase(mountsJson.trim())) {
            return out;
        }
        JSONArray arr;
        try {
            arr = JSON.parseArray(mountsJson.trim());
        } catch (Exception e) {
            throw new ServiceException("模板预制插件挂载不是合法 JSON 数组");
        }
        if (arr == null || arr.isEmpty()) {
            return out;
        }
        Set<String> seen = new LinkedHashSet<>();
        for (int i = 0; i < arr.size(); i++) {
            Object item = arr.get(i);
            if (!(item instanceof JSONObject row)) {
                throw new ServiceException("templatePluginMounts[" + i + "] 须为对象");
            }
            String pluginId = StrUtil.trimToNull(row.getString("pluginId"));
            if (pluginId == null) {
                continue;
            }
            if (!seen.add(pluginId)) {
                throw new ServiceException("templatePluginMounts 内 pluginId 重复: " + pluginId);
            }
            Map<String, Object> mountJson = new LinkedHashMap<>();
            Object rawMount = row.get("mountJson");
            if (rawMount instanceof JSONObject mj) {
                mountJson.putAll(mj);
            } else if (rawMount != null && !(rawMount instanceof JSONObject)) {
                throw new ServiceException("templatePluginMounts[" + i + "].mountJson 须为对象");
            }
            out.add(PrefabPluginMount.builder()
                    .pluginId(pluginId)
                    .mountJson(mountJson)
                    .build());
        }
        return out;
    }

    /**
     * 解析预制测试流 JSON。
     * 无 flowName 或无 graphJson 的条目跳过；非法 JSON 返回空列表。
     */
    public static List<PrefabFlow> parseFlows(String flowsJson) {
        List<PrefabFlow> out = new ArrayList<>();
        if (StrUtil.isBlank(flowsJson)) {
            return out;
        }
        try {
            JSONArray arr = JSON.parseArray(flowsJson);
            if (arr == null) {
                return out;
            }
            for (int i = 0; i < arr.size(); i++) {
                JSONObject row = arr.getJSONObject(i);
                if (row == null) {
                    continue;
                }
                String name = StrUtil.trimToNull(row.getString("flowName"));
                if (name == null) {
                    continue;
                }
                Object graph = row.get("graphJson");
                String graphJson;
                if (graph instanceof String s) {
                    graphJson = s;
                } else if (graph != null) {
                    graphJson = JSON.toJSONString(graph);
                } else {
                    continue;
                }
                out.add(PrefabFlow.builder()
                        .flowName(name)
                        .description(StrUtil.trimToNull(row.getString("description")))
                        .graphJson(graphJson)
                        .build());
            }
        } catch (Exception ignored) {
            return List.of();
        }
        return out;
    }

    /**
     * 解析预制素材 JSON。
     * 条目为 {key, value, remark}；缺 key 的条目跳过。
     *
     * @param assetsJson 模板 template_assets 列
     * @return 素材条目（kind 固定 asset）
     */
    public static List<PrefabParam> parseParams(String assetsJson) {
        List<PrefabParam> out = new ArrayList<>();
        if (StrUtil.isBlank(assetsJson)) {
            return out;
        }
        JSONArray arr;
        try {
            arr = JSON.parseArray(assetsJson);
        } catch (Exception e) {
            throw new ServiceException("模板预制素材不是合法 JSON 数组");
        }
        if (arr == null) {
            return out;
        }
        for (int i = 0; i < arr.size(); i++) {
            JSONObject row = arr.getJSONObject(i);
            if (row == null) {
                continue;
            }
            String key = StrUtil.trimToNull(row.getString("key"));
            if (key == null) {
                continue;
            }
            out.add(PrefabParam.builder()
                    .kind("asset")
                    .name(key)
                    .value(normalizeParamValue(row.get("value")))
                    .remark(StrUtil.trimToNull(row.getString("remark")))
                    .build());
        }
        return out;
    }

    /**
     * 解析模板 authProfiles JSON 列。
     * 空白、字面 null、空数组 [] 返回空列表；非空数组则逐条解析为对象（含 name、match、托管头、
     * responseConvention、credential）；某下标不是对象则抛业务异常。
     * 本方法不强制「至少 1 条」——勾选进项目或导入模板包时由调用方另行校验非空。
     *
     * @param authProfilesJson 模板 authProfiles JSON
     * @param templateName     模板名，用于报错文案
     * @return 端配置列表；未配置或空数组时为空列表
     */
    public static List<TemplateAuthProfile> parseTemplateAuthProfiles(String authProfilesJson, String templateName) {
        if (StrUtil.isBlank(authProfilesJson) || "null".equalsIgnoreCase(authProfilesJson.trim())) {
            return List.of();
        }
        String label = "模板「" + StrUtil.blankToDefault(templateName, "") + "」authProfiles";
        JSONArray arr;
        try {
            arr = JSON.parseArray(authProfilesJson.trim());
        } catch (Exception e) {
            throw new ServiceException(label + " 须为 JSON 数组");
        }
        if (arr == null || arr.isEmpty()) {
            return List.of();
        }
        List<TemplateAuthProfile> out = new ArrayList<>(arr.size());
        for (int i = 0; i < arr.size(); i++) {
            Object item = arr.get(i);
            if (!(item instanceof JSONObject row)) {
                throw new ServiceException(label + "[" + i + "] 须为对象");
            }
            out.add(parseOneTemplateAuthProfile(row));
        }
        return out;
    }

    /** 解析 authProfiles 一条：取出 name、pathPrefix、托管头、responseConvention、credential。 */
    private static TemplateAuthProfile parseOneTemplateAuthProfile(JSONObject row) {
        Match match = null;
        JSONObject matchObj = row.getJSONObject("match");
        if (matchObj != null) {
            JSONArray prefixes = matchObj.getJSONArray("pathPrefix");
            if (prefixes != null && !prefixes.isEmpty()) {
                match = Match.builder().pathPrefix(prefixes.toJavaList(String.class)).build();
            }
        }
        JSONObject convention = row.getJSONObject("responseConvention");
        JSONObject credential = row.getJSONObject("credential");
        return TemplateAuthProfile.builder()
                .name(StrUtil.trimToNull(row.getString("name")))
                .match(match)
                .headerName(StrUtil.trimToNull(row.getString("headerName")))
                .headerValueTemplate(StrUtil.trimToNull(row.getString("headerValueTemplate")))
                .responseConvention(convention == null || convention.isEmpty()
                        ? null
                        : new LinkedHashMap<>(convention))
                .credential(credential == null || credential.isEmpty() ? null : credential)
                .build();
    }

    /**
     * 解析预制环境 JSON。
     * 名称、URL、变量都空的条目跳过；非法 JSON 返回空列表。
     */
    public static List<PrefabEnv> parseEnvs(String envsJson) {
        List<PrefabEnv> out = new ArrayList<>();
        if (StrUtil.isBlank(envsJson)) {
            return out;
        }
        try {
            JSONArray arr = JSON.parseArray(envsJson);
            if (arr == null) {
                return out;
            }
            for (int i = 0; i < arr.size(); i++) {
                JSONObject row = arr.getJSONObject(i);
                if (row == null) {
                    continue;
                }
                String envName = StrUtil.trimToNull(row.getString("envName"));
                String envUrl = StrUtil.trimToNull(row.getString("envUrl"));
                String varsJson = envVariablesToJson(row.get("envVariables"));
                boolean hasVars = StrUtil.isNotBlank(varsJson) && !"[]".equals(varsJson.trim());
                if (envName == null && envUrl == null && !hasVars) {
                    continue;
                }
                out.add(PrefabEnv.builder()
                        .envName(envName)
                        .envUrl(envUrl)
                        .envVariablesJson(varsJson)
                        .build());
            }
        } catch (Exception ignored) {
            return List.of();
        }
        return out;
    }

    /** envVariables 字段转 JSON 数组字符串。 */
    private static String envVariablesToJson(Object raw) {
        if (raw == null) {
            return "[]";
        }
        if (raw instanceof String s) {
            return StrUtil.blankToDefault(s.trim(), "[]");
        }
        return JSON.toJSONString(raw);
    }

    /**
     * 建项默认 URL 或空串视为占位，Apply 时可被预制环境覆盖。
     */
    public static boolean isPlaceholderEnvUrl(String envUrl) {
        String url = StrUtil.trimToEmpty(envUrl);
        return url.isEmpty() || TestProjectConstants.DEFAULT_ENV_URL_PLACEHOLDER.equalsIgnoreCase(url);
    }

    /**
     * 把预制环境 envVariables（变量条目数组）转成 kind=env 的 PrefabParam，供 mergeEnvVariables。
     */
    public static List<PrefabParam> paramsFromEnvVariablesJson(String envVariablesJson) {
        if (StrUtil.isBlank(envVariablesJson) || "[]".equals(envVariablesJson.trim())) {
            return List.of();
        }
        List<TestProjectAsset> entries;
        try {
            entries = TestProjectVariableEntrySupport.parseEntries(envVariablesJson, false);
        } catch (Exception ignored) {
            return List.of();
        }
        List<PrefabParam> out = new ArrayList<>();
        for (TestProjectAsset entry : entries) {
            if (entry == null || StrUtil.isBlank(entry.getKey())) {
                continue;
            }
            Object inner = entry.getValue() != null ? entry.getValue() : "";
            out.add(PrefabParam.builder()
                    .kind("env")
                    .name(entry.getKey())
                    .value(inner != null ? inner : "")
                    .remark(StrUtil.trimToNull(entry.getRemark()))
                    .build());
        }
        return out;
    }

    /** 字符串若是 JSON 对象/数组则解析，便于素材嵌套字段落盘。 */
    private static Object normalizeParamValue(Object raw) {
        if (!(raw instanceof String s)) {
            return raw;
        }
        String text = s.trim();
        if (text.isEmpty()) {
            return "";
        }
        if ((text.startsWith("{") && text.endsWith("}")) || (text.startsWith("[") && text.endsWith("]"))) {
            try {
                return JSON.parse(text);
            } catch (Exception ignored) {
                return raw;
            }
        }
        return raw;
    }

    /**
     * 从 authProfiles 条目的 credential 凭证捷径派生托管头（模板无登录流时用）。
     * 读取字段：asset、extract、tokenField、headerName、headerValueTemplate、cookieName；
     * 据此拼出 headerName / headerValueTemplate。
     *
     * @param credential 凭证捷径对象；可空
     * @return 派生结果；credential 缺失或不完整时 null
     */
    public static DerivedCredential deriveCredentialFromShortcut(JSONObject credential) {
        if (credential == null || credential.isEmpty()) {
            return null;
        }
        String assetEntry = StrUtil.blankToDefault(credential.getString("asset"), "").trim();
        if (assetEntry.isEmpty()) {
            return null;
        }
        String extractExpr = credentialExtractExpr(credential.get("extract"));
        String tokenField = StrUtil.trimToNull(credential.getString("tokenField"));
        if (tokenField == null && extractExpr != null) {
            tokenField = lastPathSegment(extractExpr);
        }
        if (tokenField == null) {
            tokenField = "token";
        }
        String fullPlaceholder = "{{asset." + assetEntry + "." + tokenField + "}}";
        String cookieName = StrUtil.trimToNull(credential.getString("cookieName"));
        String headerName = StrUtil.trimToNull(credential.getString("headerName"));
        String headerValueTemplate = StrUtil.trimToNull(credential.getString("headerValueTemplate"));

        if (cookieName != null) {
            headerName = "Cookie";
            String valuePart = expandShortPlaceholders(
                    StrUtil.blankToDefault(headerValueTemplate, fullPlaceholder), fullPlaceholder);
            if (!valuePart.contains("=")) {
                headerValueTemplate = cookieName + "=" + ensureAssetOrFlowPlaceholder(valuePart, fullPlaceholder);
            } else {
                headerValueTemplate = expandShortPlaceholders(valuePart, fullPlaceholder);
            }
        } else if (headerName != null) {
            headerValueTemplate = expandShortPlaceholders(
                    StrUtil.blankToDefault(headerValueTemplate, fullPlaceholder), fullPlaceholder);
            headerValueTemplate = ensureAssetOrFlowPlaceholder(headerValueTemplate, fullPlaceholder);
        } else {
            headerName = "Authorization";
            String expanded = expandShortPlaceholders(
                    StrUtil.blankToDefault(headerValueTemplate, fullPlaceholder), fullPlaceholder);
            expanded = ensureAssetOrFlowPlaceholder(expanded, fullPlaceholder);
            if (!expanded.toLowerCase(Locale.ROOT).contains("bearer") && expanded.trim().startsWith("{{")) {
                headerValueTemplate = "Bearer " + expanded.trim();
            } else {
                headerValueTemplate = expanded;
            }
        }
        if (StrUtil.isBlank(headerName) || StrUtil.isBlank(headerValueTemplate)) {
            return null;
        }
        return DerivedCredential.builder()
                .headerName(headerName.trim())
                .headerValueTemplate(headerValueTemplate.trim())
                .build();
    }

    /**
     * 从凭证捷径 extract 取出 JsonPath 表达式。
     * 支持纯字符串，或带 expr 字段的对象。
     */
    public static String credentialExtractExpr(Object extract) {
        if (extract == null) {
            return null;
        }
        if (extract instanceof String s) {
            return StrUtil.trimToNull(s);
        }
        if (extract instanceof Map<?, ?> map) {
            Object expr = map.get("expr");
            return expr == null ? null : StrUtil.trimToNull(String.valueOf(expr));
        }
        if (extract instanceof JSONObject json) {
            return StrUtil.trimToNull(json.getString("expr"));
        }
        return StrUtil.trimToNull(String.valueOf(extract));
    }

    /** JSONPath 末段，如 $.data.token → token；$.data → data。 */
    public static String lastPathSegment(String jsonPath) {
        if (StrUtil.isBlank(jsonPath)) {
            return null;
        }
        String t = jsonPath.trim();
        int idx = Math.max(t.lastIndexOf('.'), t.lastIndexOf(']'));
        if (idx < 0 || idx >= t.length() - 1) {
            String bare = t.startsWith("$.") ? t.substring(2) : t;
            return StrUtil.trimToNull(bare.replaceAll("[^a-zA-Z0-9_]", ""));
        }
        String seg = t.substring(idx + 1).replaceAll("[^a-zA-Z0-9_]", "");
        return StrUtil.trimToNull(seg);
    }

    /**
     * 把 {@code {{token}}} 这类单段简写占位全部换成给定的完整占位文案。
     * 非简写占位原样保留；若没有任何简写被替换则返回原文。
     *
     * @param raw              原始头值或模板
     * @param fullPlaceholder  完整占位，如 {{asset.adminAuth.token}}
     * @return 展开后的字符串
     */
    static String expandShortPlaceholders(String raw, String fullPlaceholder) {
        if (StrUtil.isBlank(raw)) {
            return fullPlaceholder;
        }
        StringBuilder sb = new StringBuilder(raw.length());
        int[] cursor = {0};
        boolean[] replaced = {false};
        MustacheScan.forEachWhere(raw, MustacheScan::isShortIdentifier, span -> {
            sb.append(raw, cursor[0], span.start());
            sb.append(fullPlaceholder);
            replaced[0] = true;
            cursor[0] = span.endExclusive();
        });
        sb.append(raw, cursor[0], raw.length());
        return replaced[0] ? sb.toString() : raw;
    }

    /** 若模板仍无 asset./flow. 占位，则回落到完整占位符。 */
    private static String ensureAssetOrFlowPlaceholder(String raw, String fullPlaceholder) {
        if (StrUtil.isBlank(raw)) {
            return fullPlaceholder;
        }
        if (raw.contains("{{asset.") || raw.contains("{{flow.")) {
            return raw;
        }
        if (raw.contains("{{")) {
            return expandShortPlaceholders(raw, fullPlaceholder);
        }
        return fullPlaceholder;
    }

    /**
     * 派生凭证规则与托管头。
     * 扫描预制测试流 HTTP 节点 extracts，取第一条可识别的凭证抽取（优先 asset，其次 flow），
     * 据此得到托管头模板；找不到则返回 null。
     * 多端模板请优先 {@link #deriveCredentialForAsset}，避免串端。
     */
    public static DerivedCredential deriveCredential(String flowsJson) {
        return deriveCredentialForAsset(flowsJson, null);
    }

    /**
     * 按素材入口键从预制登录流 extracts 派生托管头。
     * assetKey 非空时只接受 {@code asset.<assetKey>.*}；为空时行为同取第一条凭证（优先 asset）。
     *
     * @param flowsJson 预制测试流 JSON
     * @param assetKey  素材入口，如 adminAuth / clientAuth；可空
     * @return 派生结果；找不到则 null
     */
    public static DerivedCredential deriveCredentialForAsset(String flowsJson, String assetKey) {
        String wantAsset = StrUtil.trimToNull(assetKey);
        for (PrefabFlow flow : parseFlows(flowsJson)) {
            JSONObject graph = JSON.parseObject(flow.getGraphJson());
            if (graph == null) {
                continue;
            }
            JSONArray nodes = graph.getJSONArray("nodes");
            if (nodes == null) {
                continue;
            }
            for (int i = 0; i < nodes.size(); i++) {
                JSONObject node = nodes.getJSONObject(i);
                if (node == null || !"http".equalsIgnoreCase(StrUtil.blankToDefault(node.getString("type"), ""))) {
                    continue;
                }
                JSONObject data = node.getJSONObject("data");
                if (data == null) {
                    continue;
                }
                CredentialExtract extract = wantAsset == null
                        ? CredentialTargetSupport.firstCredentialExtract(data.getJSONArray("extracts"))
                        : firstAssetCredentialExtract(data.getJSONArray("extracts"), wantAsset);
                if (extract == null) {
                    continue;
                }
                return buildDerived(extract);
            }
        }
        return null;
    }

    /** 从 extracts 取第一条目标为指定 asset 入口的凭证行。 */
    private static CredentialExtract firstAssetCredentialExtract(JSONArray extracts, String assetKey) {
        if (extracts == null || extracts.isEmpty() || StrUtil.isBlank(assetKey)) {
            return null;
        }
        for (int i = 0; i < extracts.size(); i++) {
            JSONObject row = extracts.getJSONObject(i);
            if (row == null) {
                continue;
            }
            String expr = StrUtil.trimToNull(row.getString("expr"));
            if (expr == null) {
                continue;
            }
            CredentialTargetSupport.CredentialTarget target = CredentialTargetSupport.targetFromExtractRow(row);
            if (target == null || !target.isAsset()) {
                continue;
            }
            if (!assetKey.equals(target.entryKey())) {
                continue;
            }
            String from = StrUtil.blankToDefault(row.getString("from"), "body");
            return new CredentialExtract(target, from, expr);
        }
        return null;
    }

    /**
     * 由一条凭证抽取结果拼出托管头模板。
     * 按凭证目标生成 headerName / headerValueTemplate；无法生成时返回 null。
     */
    private static DerivedCredential buildDerived(CredentialExtract extract) {
        if (extract == null) {
            return null;
        }
        ManagedHeaderTemplate header = CredentialTargetSupport.managedHeaderFor(
                extract.target(), extract.from(), extract.expr());
        if (header == null) {
            return null;
        }
        return DerivedCredential.builder()
                .headerName(header.headerName())
                .headerValueTemplate(header.headerValueTemplate())
                .build();
    }

    /**
     * 给画布里 type=http 的节点写入/重写 testProjectApiId。
     * 模板作者期 id 经 synthToProjectId remap；已是数字且不在 map → 视为项目主键跳过。
     *
     * @param synthToProjectId 模板合成 id → 项目接口主键；可空
     */
    public static String bindGraphApis(String graphJson, Map<String, Long> synthToProjectId) {
        return mutateProjectHttpNodes(graphJson, data -> {
            String rawId = StrUtil.trimToNull(data.getString("testProjectApiId"));
            if (rawId != null && synthToProjectId != null && synthToProjectId.containsKey(rawId)) {
                data.put("testProjectApiId", String.valueOf(synthToProjectId.get(rawId)));
                return true;
            }
            return false;
        });
    }

    /**
     * 将画布 HTTP 节点上的项目接口主键改回模板合成 id（与 bindGraphApis 方向相反）。
     * 仅处理 type=http 且 testProjectApiId 落在 projectIdToSynthId 中的节点。
     *
     * @param projectIdToSynthId 项目接口主键字符串 → 模板合成 id 字符串
     */
    public static String unbindGraphApis(String graphJson, Map<String, String> projectIdToSynthId) {
        if (projectIdToSynthId == null || projectIdToSynthId.isEmpty()) {
            return graphJson;
        }
        return mutateProjectHttpNodes(graphJson, data -> {
            String rawId = StrUtil.trimToNull(data.getString("testProjectApiId"));
            if (rawId == null) {
                return false;
            }
            String synth = projectIdToSynthId.get(rawId);
            if (synth == null) {
                return false;
            }
            data.put("testProjectApiId", synth);
            return true;
        });
    }

    /**
     * 收集画布中 type=http 节点所绑定的项目接口 id（去重、保序）。
     */
    public static List<String> collectGraphHttpApiIds(String graphJson) {
        List<String> out = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        forEachProjectHttpData(graphJson, data -> {
            String rawId = StrUtil.trimToNull(data.getString("testProjectApiId"));
            if (rawId != null && seen.add(rawId)) {
                out.add(rawId);
            }
        });
        return out;
    }

    /**
     * 判断预制流图中是否存在任意 HTTP extracts（用于另存时 warning）。
     */
    public static boolean graphHasHttpExtracts(String graphJson) {
        if (StrUtil.isBlank(graphJson)) {
            return false;
        }
        JSONObject graph = JSON.parseObject(graphJson);
        if (graph == null) {
            return false;
        }
        JSONArray nodes = graph.getJSONArray("nodes");
        if (nodes == null) {
            return false;
        }
        for (int i = 0; i < nodes.size(); i++) {
            JSONObject node = nodes.getJSONObject(i);
            if (node == null || !"http".equalsIgnoreCase(StrUtil.blankToDefault(node.getString("type"), ""))) {
                continue;
            }
            JSONObject data = node.getJSONObject("data");
            if (data == null) {
                continue;
            }
            JSONArray extracts = data.getJSONArray("extracts");
            if (extracts != null && !extracts.isEmpty()) {
                return true;
            }
        }
        return false;
    }

    /**
     * 从文本中收集 {@code {{asset.入口名…}}} 的素材入口名，写入 into（去重）。
     * 入口名须为字母数字下划线。
     *
     * @param text 可能含占位的文案
     * @param into 收集结果集合
     */
    public static void collectAssetKeys(String text, Set<String> into) {
        if (StrUtil.isBlank(text) || into == null) {
            return;
        }
        for (String inner : MustacheScan.listInners(text)) {
            if (!inner.regionMatches(true, 0, "asset.", 0, "asset.".length())) {
                continue;
            }
            String rest = inner.substring("asset.".length()).trim();
            if (rest.isEmpty()) {
                continue;
            }
            int dot = rest.indexOf('.');
            String entry = (dot >= 0 ? rest.substring(0, dot) : rest).trim();
            if (isAssetEntryKey(entry)) {
                into.add(entry);
            }
        }
    }

    /**
     * 判断字符串是否可作为素材入口名：非空且仅含字母、数字、下划线。
     *
     * @param key 候选入口名
     * @return 合法则 true
     */
    private static boolean isAssetEntryKey(String key) {
        if (StrUtil.isBlank(key)) {
            return false;
        }
        for (int i = 0; i < key.length(); i++) {
            char c = key.charAt(i);
            if (!(Character.isLetterOrDigit(c) || c == '_')) {
                return false;
            }
        }
        return true;
    }

    /**
     * 遍历画布中 type=http 的节点 data。
     */
    private static void forEachProjectHttpData(String graphJson, java.util.function.Consumer<JSONObject> consumer) {
        if (StrUtil.isBlank(graphJson) || consumer == null) {
            return;
        }
        JSONObject graph = JSON.parseObject(graphJson);
        if (graph == null) {
            return;
        }
        JSONArray nodes = graph.getJSONArray("nodes");
        if (nodes == null) {
            return;
        }
        for (int i = 0; i < nodes.size(); i++) {
            JSONObject node = nodes.getJSONObject(i);
            if (node == null || !"http".equalsIgnoreCase(StrUtil.blankToDefault(node.getString("type"), ""))) {
                continue;
            }
            JSONObject data = node.getJSONObject("data");
            if (data == null) {
                continue;
            }
            consumer.accept(data);
        }
    }

    /**
     * 可变遍历 project HTTP 节点；visitor 返回 true 表示改写了 data。
     * 有改写时返回新 JSON，否则原样返回 graphJson。
     */
    private static String mutateProjectHttpNodes(
            String graphJson, java.util.function.Function<JSONObject, Boolean> visitor) {
        if (StrUtil.isBlank(graphJson) || visitor == null) {
            return graphJson;
        }
        JSONObject graph = JSON.parseObject(graphJson);
        if (graph == null) {
            return graphJson;
        }
        JSONArray nodes = graph.getJSONArray("nodes");
        if (nodes == null) {
            return graphJson;
        }
        boolean changed = false;
        for (int i = 0; i < nodes.size(); i++) {
            JSONObject node = nodes.getJSONObject(i);
            if (node == null || !"http".equalsIgnoreCase(StrUtil.blankToDefault(node.getString("type"), ""))) {
                continue;
            }
            JSONObject data = node.getJSONObject("data");
            if (data == null) {
                continue;
            }
            Boolean mutated = visitor.apply(data);
            if (Boolean.TRUE.equals(mutated)) {
                changed = true;
            }
        }
        return changed ? graph.toJSONString() : graphJson;
    }

    /**
     * 把变量条目合并进环境变量或素材变量的 JSON 数组（已有同 key 不覆盖）。
     * @param expectedKind env 或 asset，只合并该 kind 的参数行
     */
    public static String mergeVariableEntries(String existingJson, List<PrefabParam> params, String expectedKind) {
        if (params == null || params.isEmpty() || StrUtil.isBlank(expectedKind)) {
            return existingJson;
        }
        List<com.qualitest.project.domain.TestProjectAsset> entries;
        try {
            entries = new ArrayList<>(TestProjectVariableEntrySupport.parseEntries(
                    StrUtil.blankToDefault(existingJson, "[]"), false));
        } catch (Exception e) {
            entries = new ArrayList<>();
        }
        List<TestProjectAsset> incoming = new ArrayList<>();
        for (PrefabParam param : params) {
            if (param == null || !expectedKind.equals(param.getKind()) || StrUtil.isBlank(param.getName())) {
                continue;
            }
            incoming.add(TestProjectAsset.builder()
                    .id(IdUtil.getSnowflakeNextId())
                    .key(param.getName())
                    .remark(param.getRemark())
                    .updateTime(TestProjectVariableEntrySupport.nowUpdateTime())
                    .value(param.getValue() != null ? param.getValue() : "")
                    .build());
        }
        // 已有同名入口不覆盖，只追加新 key
        List<TestProjectAsset> merged = AssetLibraryMergeSupport.merge(
                entries, incoming, AssetLibraryMergeSupport.Strategy.SKIP_EXISTING_KEY);
        if (merged.size() == entries.size()) {
            return existingJson;
        }
        return TestProjectVariableEntrySupport.toJson(
                TestProjectVariableEntrySupport.normalizeEntriesForPersist(merged));
    }

    /** 合并进环境 envVariables。 */
    public static String mergeEnvVariables(String existingJson, List<PrefabParam> envParams) {
        return mergeVariableEntries(existingJson, envParams, "env");
    }

    /** 合并进项目素材 asset_variables。 */
    public static String mergeAssetVariables(String existingJson, List<PrefabParam> assetParams) {
        return mergeVariableEntries(existingJson, assetParams, "asset");
    }

    /**
     * 组装项目模板种子用的「探活再登录」流 JSON 数组字符串。
     * 内置登录流图（简化参数版）：凭证已存在则探活，探活通过则结束，否则走登录 HTTP。
     * 默认探活 GET /getInfo；登录节点 extract 的 name 为 asset.入口.字段。
     */
    public static String builtinLoginFlowJson(
            String flowName,
            String method,
            String apiPath,
            String entryKey,
            String fieldPath,
            String from,
            String expr) {
        return builtinLoginFlowJson(flowName, method, apiPath, entryKey, fieldPath, from, expr,
                "GET", "/getInfo", null, null, null, null);
    }

    /**
     * 组装项目模板种子用的「探活再登录」流 JSON 数组字符串。
     * 内置登录流图：凭证已存在则探活（状态白名单 200/401/403），
     * 探活 200 且响应形态符合期望则结束，否则执行登录 HTTP。
     * 登录 extract 写入完整路径 asset.入口.字段；
     * 登录 body 引用同入口素材下的预制口令字段。
     */
    public static String builtinLoginFlowJson(
            String flowName,
            String method,
            String apiPath,
            String entryKey,
            String fieldPath,
            String from,
            String expr,
            String probeMethod,
            String probePath) {
        return builtinLoginFlowJson(flowName, method, apiPath, entryKey, fieldPath, from, expr,
                probeMethod, probePath, null, null, null, null);
    }

    /**
     * 组装项目模板种子用的「探活再登录」流（可绑定预制登录/探活口 id 与展示名）。
     *
     * @param loginApiId   预制登录口合成 id
     * @param probeApiId   预制探活口合成 id
     * @param loginApiName 登录口展示名
     * @param probeApiName 探活口展示名
     */
    public static String builtinLoginFlowJson(
            String flowName,
            String method,
            String apiPath,
            String entryKey,
            String fieldPath,
            String from,
            String expr,
            String probeMethod,
            String probePath,
            String loginApiId,
            String probeApiId,
            String loginApiName,
            String probeApiName) {
        // 登录 HTTP 节点 extract 的完整写入路径
        String assetPath = "asset." + entryKey + "." + fieldPath;
        String safeProbePath = ProjectAuthConfigSupport.normalizeApiPath(
                StrUtil.blankToDefault(probePath, "/getInfo"));
        String safeLoginPath = ProjectAuthConfigSupport.normalizeApiPath(apiPath);
        JSONObject extract = new JSONObject();
        extract.put("from", from);
        extract.put("expr", expr);
        extract.put("name", assetPath);

        // —— 节点 ——
        JSONObject condToken = new JSONObject();
        condToken.put("id", "cond_token");
        condToken.put("type", "condition");
        condToken.put("name", "凭证是否存在");
        condToken.put("position", pos(80, 260));
        JSONObject condTokenData = new JSONObject();
        condTokenData.put("branches", List.of(
                branch("b_token_if", "if", "probe_http", List.of(
                        condition(assetPath, "exists", ""))),
                branch("b_token_else", "else", "login_http", List.of())
        ));
        condToken.put("data", condTokenData);

        JSONObject probeHttp = new JSONObject();
        probeHttp.put("id", "probe_http");
        probeHttp.put("type", "http");
        probeHttp.put("name", "探活");
        probeHttp.put("position", pos(480, 60));
        JSONObject probeStatus = new JSONObject();
        probeStatus.put("mode", "whitelist");
        probeStatus.put("successValues", List.of(200, 401, 403));
        probeHttp.put("data", httpNodeData(probeApiId, requestValue("inherit", null),
                probeStatus, "off", List.of()));

        JSONObject condAlive = new JSONObject();
        condAlive.put("id", "cond_alive");
        condAlive.put("type", "condition");
        condAlive.put("name", "凭证是否有效");
        condAlive.put("position", pos(960, 60));
        JSONObject condAliveData = new JSONObject();
        // 已登录：HTTP 200 且实际响应符合接口期望形态（如期望 json 却回 HTML 则去登录）
        condAliveData.put("branches", List.of(
                // 已登录：组出参后进入入口分流守卫；场景跑自然结束，子流跑挂父
                branch("b_alive_if", "if", "pack_out", List.of(
                        condition("http.status", "eq", "200"),
                        condition("http.expectedMatch", "eq", "true"))),
                branch("b_alive_else", "else", "login_http", List.of())
        ));
        condAlive.put("data", condAliveData);

        JSONObject loginHttp = new JSONObject();
        loginHttp.put("id", "login_http");
        loginHttp.put("type", "http");
        loginHttp.put("name", "登录");
        loginHttp.put("position", pos(680, 440));
        JSONObject loginStatus = new JSONObject();
        loginStatus.put("mode", "2xx");
        loginHttp.put("data", httpNodeData(loginApiId, requestValue("none", loginBody(entryKey)),
                loginStatus, "inherit", List.of(extract)));

        JSONObject subflowEntry = new JSONObject();
        subflowEntry.put("id", "sub_entry");
        subflowEntry.put("type", "subflow-entry");
        subflowEntry.put("name", "登录子流入口");
        subflowEntry.put("position", pos(0, 520));
        JSONObject subEntryData = new JSONObject();
        subEntryData.put("doc", "被父流 subflow 节点挂载时从这里进；登录成功后挂出 token");
        subEntryData.put("inputDecl", List.of());
        JSONObject subEntryFallback = new JSONObject(SubflowEntryDefaults.defaultFallbackOut());
        subEntryData.put("fallbackOut", subEntryFallback);
        subflowEntry.put("data", subEntryData);

        JSONObject packOut = new JSONObject();
        packOut.put("id", "pack_out");
        packOut.put("type", "assign");
        packOut.put("name", "组出参");
        packOut.put("position", pos(1240, 60));
        JSONObject packOutData = new JSONObject();
        JSONObject packAssignment = new JSONObject();
        packAssignment.put("scope", "flow");
        packAssignment.put("name", "out");
        packAssignment.put("op", "set");
        JSONObject packBody = new JSONObject();
        packBody.put("token", "{{" + assetPath + "}}");
        JSONObject packValue = new JSONObject();
        packValue.put("body", packBody);
        packAssignment.put("value", packValue);
        packOutData.put("assignments", List.of(packAssignment));
        packOut.put("data", packOutData);

        JSONObject guardEntry = new JSONObject();
        guardEntry.put("id", "guard_entry");
        guardEntry.put("type", "condition");
        guardEntry.put("name", "按入口分流");
        guardEntry.put("position", pos(1480, 60));
        JSONObject guardData = new JSONObject();
        // 规范守卫：子流（或其它非场景入口）才走返回节点；场景跑走 ELSE 自然结束
        guardData.put("branches", List.of(
                branch("b_subflow", "if", "n_ret", List.of(
                        condition("run.entryKind", "ne", "scenario"))),
                endBranch("b_guard_else", "else", List.of())
        ));
        guardEntry.put("data", guardData);

        JSONObject subflowReturn = new JSONObject();
        subflowReturn.put("id", "n_ret");
        subflowReturn.put("type", "subflow-return");
        subflowReturn.put("name", "返回父流");
        subflowReturn.put("position", pos(1700, 60));
        JSONObject returnData = new JSONObject();
        returnData.put("from", "flow.out");
        subflowReturn.put("data", returnData);

        JSONObject viewport = new JSONObject();
        viewport.put("x", 0);
        viewport.put("y", 0);
        viewport.put("zoom", 0.85);

        String scenarioId = String.valueOf(IdUtil.getSnowflakeNextId());
        JSONObject scenario = new JSONObject();
        scenario.put("id", scenarioId);
        scenario.put("name", "默认（冒烟）");
        scenario.put("envId", "");
        scenario.put("inSeed", new JSONObject());
        scenario.put("remark", "");

        String entryId = String.valueOf(IdUtil.getSnowflakeNextId());
        JSONObject entryData = new JSONObject();
        entryData.put("doc", "");
        entryData.put("scenarios", List.of(scenario));
        JSONObject scenarioEntry = new JSONObject();
        scenarioEntry.put("id", entryId);
        scenarioEntry.put("type", "scenario-entry");
        scenarioEntry.put("name", "默认场景入口");
        scenarioEntry.put("position", new JSONObject(Map.of("x", 0, "y", 0)));
        scenarioEntry.put("data", entryData);

        // 场景入口只跑冒烟；子流入口供父流挂载。末端统一组 out，再由 run.entryKind 守卫决定是否返回
        List<JSONObject> edges = List.of(
                edge("e_entry", entryId, "cond_token"),
                edge("e_sub_entry", "sub_entry", "cond_token"),
                edge("e_token_if", "cond_token", "probe_http"),
                edge("e_token_else", "cond_token", "login_http"),
                edge("e_probe", "probe_http", "cond_alive"),
                edge("e_alive_if", "cond_alive", "pack_out"),
                edge("e_alive_else", "cond_alive", "login_http"),
                edge("e_login_out", "login_http", "pack_out"),
                edge("e_pack_guard", "pack_out", "guard_entry"),
                edge("e_guard_ret", "guard_entry", "n_ret")
        );

        JSONObject meta = new JSONObject();
        // 写入当前 graph_json 结构版本（入口节点化等能力）
        meta.put("schemaVersion", com.qualitest.flow.model.GraphSchemaVersions.CURRENT);
        // 预制流记为默认排版。节点坐标在组装时已经写好，这里不重排
        meta.put("layout", "default");
        meta.put("viewport", viewport);

        JSONObject graph = new JSONObject();
        graph.put("nodes", List.of(scenarioEntry, subflowEntry, condToken, probeHttp, condAlive, loginHttp,
                packOut, guardEntry, subflowReturn));
        graph.put("edges", edges);
        graph.put("meta", meta);

        JSONObject flow = new JSONObject();
        flow.put("flowName", flowName);
        flow.put("description", "探活复用或登录，抽出 asset." + entryKey + "." + fieldPath);
        flow.put("graphJson", graph);
        return JSON.toJSONString(List.of(flow));
    }

    /**
     * 登录 body：clientAuth 用 mobile/password，其余（如 adminAuth）用 username/password。
     */
    private static JSONObject loginBody(String entryKey) {
        String key = StrUtil.blankToDefault(entryKey, "adminAuth").trim();
        JSONObject body = new JSONObject();
        if ("clientAuth".equals(key)) {
            body.put("mobile", "{{asset.clientAuth.mobile}}");
            body.put("password", "{{asset.clientAuth.password}}");
        } else {
            body.put("username", "{{asset." + key + ".username}}");
            body.put("password", "{{asset." + key + ".password}}");
        }
        return body;
    }

    /**
     * 节点完整测值：headers / cookies / query / path 空桶 + auth；body 非空时写入。
     *
     * @param authMode 鉴权 mode（none / inherit）
     * @param body     请求体；GET 探活传 null
     */
    private static JSONObject requestValue(String authMode, JSONObject body) {
        JSONObject rv = new JSONObject();
        rv.put("headers", new JSONObject());
        rv.put("cookies", new JSONObject());
        rv.put("query", new JSONObject());
        rv.put("path", new JSONObject());
        if (body != null) {
            rv.put("body", body);
        }
        JSONObject auth = new JSONObject();
        auth.put("mode", authMode);
        rv.put("auth", auth);
        return rv;
    }

    /**
     * 组装预制登录流里 HTTP 节点的 data 对象：
     * 接口 id、完整测值、空脚本、超时、两层成功判定、抽取、失败不抽取、单次请求。
     *
     * @param apiId        预制接口合成 id；空则不写
     * @param requestValue 完整测值
     * @param status       successCheck.status
     * @param bizMode      successCheck.bizCode.mode
     * @param extracts     抽取规则
     */
    private static JSONObject httpNodeData(
            String apiId, JSONObject requestValue, JSONObject status, String bizMode, List<JSONObject> extracts) {
        JSONObject data = new JSONObject();
        if (StrUtil.isNotBlank(apiId)) {
            data.put("testProjectApiId", apiId.trim());
        }
        data.put("requestValue", requestValue);
        data.put("preRequestScript", "");
        data.put("postRequestScript", "");
        data.put("timeoutMs", 30000);
        JSONObject biz = new JSONObject();
        biz.put("mode", bizMode);
        JSONObject successCheck = new JSONObject();
        successCheck.put("status", status);
        successCheck.put("bizCode", biz);
        data.put("successCheck", successCheck);
        data.put("extracts", extracts);
        data.put("extractsOnFailure", "skip");
        JSONObject retryUntil = new JSONObject();
        retryUntil.put("maxAttempts", 1);
        retryUntil.put("intervalMs", 1000);
        data.put("retryUntil", retryUntil);
        return data;
    }

    private static JSONObject pos(int x, int y) {
        JSONObject p = new JSONObject();
        p.put("x", x);
        p.put("y", y);
        return p;
    }

    private static JSONObject condition(String left, String operator, String right) {
        JSONObject c = new JSONObject();
        c.put("left", left);
        c.put("operator", operator);
        c.put("right", right);
        return c;
    }

    private static JSONObject branch(String id, String kind, String target, List<JSONObject> conditions) {
        JSONObject b = new JSONObject();
        b.put("id", id);
        b.put("kind", kind);
        b.put("target", target);
        b.put("conditions", conditions);
        return b;
    }

    /** IF/ELIF 结束本流分支：只写 id/kind/conditions，不写 target。 */
    private static JSONObject endBranch(String id, String kind, List<JSONObject> conditions) {
        JSONObject b = new JSONObject();
        b.put("id", id);
        b.put("kind", kind);
        b.put("conditions", conditions);
        return b;
    }

    private static JSONObject edge(String id, String source, String target) {
        JSONObject e = new JSONObject();
        e.put("id", id);
        e.put("source", source);
        e.put("target", target);
        return e;
    }
}
