package com.qualitest.project.auth;

import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONUtil;
import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.qualitest.api.model.ApiAuthConfig;
import com.qualitest.api.model.ProjectAuthConfig;
import com.qualitest.api.util.ApiTestValuePeelSupport;
import com.qualitest.api.model.ProjectAuthConfig.Match;
import com.qualitest.api.model.ProjectAuthConfig.PrefabricatedApi;
import com.qualitest.api.model.ProjectAuthConfig.ProjectAuthProfile;
import com.qualitest.common.exception.ServiceException;
import com.qualitest.project.support.ResponseConventionSupport;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 项目多端鉴权的解析、校验、写出与按路径选端。
 * <p>
 * 持久化形态是 Profile 对象的 JSON 数组（库列 auth_profiles）。
 * 每条含路径前缀、托管头名称与值模板、业务响应约定；不含接口清单。
 * <ul>
 *   <li>选端：接口 path 命中最长 pathPrefix；都未命中则不加托管头</li>
 *   <li>是否免登：只看该次请求的 requestValue.auth.mode；模板预制口的 auth 在种子时写入接口库</li>
 *   <li>抽凭证：登录节点 extracts 的写出名应对齐托管头值模板中的占位</li>
 *   <li>响应约定：取命中 Profile 上的四字段；缺省用 code / [200] / msg / data</li>
 * </ul>
 */
public final class ProjectAuthConfigSupport {

    /** 内置 RuoYi 管理端 Bearer 的 Profile id。 */
    public static final String PROFILE_RUOYI = "ruoyiBearer";

    /** 内置客户端 Bearer 的 Profile id。 */
    public static final String PROFILE_CLIENT = "clientBearer";

    /** 内置管理端 Bearer 的 Profile id。 */
    public static final String PROFILE_ADMIN = "adminBearer";

    /** 无端时落库的空 JSON 数组。 */
    public static final String EMPTY_JSON = "[]";

    private ProjectAuthConfigSupport() {}

    /**
     * 把库列字符串解析为内存配置。
     * 空白视为无端；须以 [ 开头的 JSON 数组，否则抛业务异常。
     */
    public static ProjectAuthConfig parse(String json) {
        if (StrUtil.isBlank(json)) {
            return empty();
        }
        try {
            String trimmed = json.trim();
            if (!trimmed.startsWith("[")) {
                throw new ServiceException("项目鉴权须为 Profile JSON 数组");
            }
            List<ProjectAuthProfile> profiles = JSON.parseArray(trimmed, ProjectAuthProfile.class);
            return ProjectAuthConfig.builder()
                    .authProfiles(profiles != null ? profiles : new ArrayList<>())
                    .build();
        } catch (ServiceException e) {
            throw e;
        } catch (Exception e) {
            throw new ServiceException("项目鉴权配置不是合法 JSON");
        }
    }

    /**
     * 把内存配置序列化为可落库的 Profile JSON 数组字符串。
     * 每条写出 id、name、match、扁平托管头字段与 responseConvention；不写接口列表。
     * 无端时返回 []。
     */
    public static String toJson(ProjectAuthConfig config) {
        if (isEmpty(config)) {
            return EMPTY_JSON;
        }
        List<Map<String, Object>> profiles = new ArrayList<>();
        for (ProjectAuthProfile profile : config.getAuthProfiles()) {
            if (profile != null) {
                profiles.add(writeProfile(profile));
            }
        }
        return JSONUtil.toJsonStr(profiles);
    }

    /** 写出一条 Profile：id、name、match、扁平头、响应约定。 */
    private static Map<String, Object> writeProfile(ProjectAuthProfile profile) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", profile.getId());
        if (StrUtil.isNotBlank(profile.getName())) {
            map.put("name", profile.getName());
        }
        if (profile.getMatch() != null && profile.getMatch().getPathPrefix() != null
                && !profile.getMatch().getPathPrefix().isEmpty()) {
            Map<String, Object> match = new LinkedHashMap<>();
            match.put("pathPrefix", profile.getMatch().getPathPrefix());
            map.put("match", match);
        }
        map.put("headerName", profile.getHeaderName());
        map.put("headerValueTemplate", profile.getHeaderValueTemplate());
        map.put("responseConvention", ResponseConventionSupport.toMap(profile.getResponseConvention()));
        return map;
    }

    /**
     * 校验用户提交的 JSON 数组并写成可落库字符串。
     * 空白或校验后无端写成 []；非法 JSON 或规则失败抛业务异常。
     * Profile 上若残留接口列表字段，写出时丢弃。
     */
    public static String normalizeToJson(String raw) {
        if (StrUtil.isBlank(raw)) {
            return EMPTY_JSON;
        }
        ProjectAuthConfig parsed = parse(raw);
        ProjectAuthConfig normalized = normalize(parsed);
        if (isEmpty(normalized)) {
            return EMPTY_JSON;
        }
        return toJson(normalized);
    }

    /**
     * 校验并清理配置对象，只保留当前结构。
     */
    public static ProjectAuthConfig normalize(ProjectAuthConfig input) {
        if (input == null) {
            return empty();
        }
        List<ProjectAuthProfile> profiles = normalizeProfiles(input.getAuthProfiles());
        return ProjectAuthConfig.builder()
                .authProfiles(profiles)
                .build();
    }

    /** 校验 Profile：id 非空且不重复，必须有头名称和值模板，禁止 pathPrefix=/。 */
    private static List<ProjectAuthProfile> normalizeProfiles(List<ProjectAuthProfile> raw) {
        List<ProjectAuthProfile> out = new ArrayList<>();
        if (raw == null) {
            return out;
        }
        Set<String> ids = new HashSet<>();
        for (int i = 0; i < raw.size(); i++) {
            ProjectAuthProfile profile = raw.get(i);
            if (profile == null) {
                continue;
            }
            String id = StrUtil.trimToNull(profile.getId());
            if (id == null) {
                throw new ServiceException("authProfiles[" + i + "].id 不能为空");
            }
            if (!ids.add(id)) {
                throw new ServiceException("authProfiles.id 重复: " + id);
            }
            String headerName = StrUtil.trimToNull(profile.getHeaderName());
            String valueTemplate = StrUtil.trimToNull(profile.getHeaderValueTemplate());
            if (headerName == null || valueTemplate == null) {
                throw new ServiceException("Profile「" + id + "」须配置 headerName 与 headerValueTemplate");
            }
            List<String> pathPrefixes = null;
            if (profile.getMatch() != null && profile.getMatch().getPathPrefix() != null) {
                pathPrefixes = normalizePrefixPaths(profile.getMatch().getPathPrefix(),
                        "Profile「" + id + "」.match.pathPrefix");
            }
            Match match = (pathPrefixes != null && !pathPrefixes.isEmpty())
                    ? Match.builder().pathPrefix(pathPrefixes).build()
                    : null;
            out.add(ProjectAuthProfile.builder()
                    .id(id)
                    .name(StrUtil.trimToNull(profile.getName()))
                    .match(match)
                    .headerName(headerName)
                    .headerValueTemplate(valueTemplate)
                    .responseConvention(ResponseConventionSupport.toMap(profile.getResponseConvention()))
                    .build());
        }
        return out;
    }

    /**
     * 校验并规范化模板预制接口列表：按 method+path 去重，补默认 protocol/status。
     * 每条必须带 requestValue.auth.mode（none/inherit/override），缺省或非法直接抛错，不会默认写成 inherit；
     * mode 统一写成规范小写。
     *
     * @param raw   模板预制接口
     * @param label 报错前缀，如模板名
     * @return 规范化后的列表
     */
    public static List<PrefabricatedApi> normalizeTemplateApis(List<PrefabricatedApi> raw, String label) {
        List<PrefabricatedApi> out = new ArrayList<>();
        if (raw == null) {
            return out;
        }
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < raw.size(); i++) {
            PrefabricatedApi api = raw.get(i);
            if (api == null || StrUtil.isBlank(api.getApiPath())) {
                continue;
            }
            String path = normalizeApiPath(api.getApiPath().trim());
            String method = prefabricatedHttpMethod(api);
            String identity = (method != null ? method : "") + " " + path;
            if (!seen.add(identity)) {
                continue;
            }
            Map<String, Object> requestValue = requestValueWithCanonicalAuth(api.getRequestValue(), label, i);
            out.add(PrefabricatedApi.builder()
                    .testProjectApiId(StrUtil.trimToNull(api.getTestProjectApiId()))
                    .apiName(StrUtil.blankToDefault(StrUtil.trimToNull(api.getApiName()), path))
                    .apiPath(path)
                    .apiGroup(StrUtil.trimToNull(api.getApiGroup()))
                    .protocolType(StrUtil.blankToDefault(StrUtil.trimToNull(api.getProtocolType()), "http"))
                    .apiStatus(StrUtil.blankToDefault(StrUtil.trimToNull(api.getApiStatus()), "normal"))
                    .apiDescription(StrUtil.trimToNull(api.getApiDescription()))
                    .requestConfig(api.getRequestConfig())
                    .headers(api.getHeaders())
                    .cookies(api.getCookies())
                    .responseConfig(api.getResponseConfig())
                    .requestValue(requestValue)
                    .responseValue(api.getResponseValue())
                    .syncProtected(normalizeSyncProtected(api.getSyncProtected()))
                    .preRequestScript(StrUtil.trimToNull(api.getPreRequestScript()))
                    .postRequestScript(StrUtil.trimToNull(api.getPostRequestScript()))
                    .build());
        }
        return out;
    }

    /**
     * 复制预制口 requestValue，并把 auth.mode 规范化；缺 auth.mode 或取值非法时抛业务异常。
     *
     * @param raw   requestValue（Map 或 JSON 字符串）
     * @param label 报错前缀
     * @param index 条目下标
     * @return 可直接落库的 requestValue
     */
    private static Map<String, Object> requestValueWithCanonicalAuth(Object raw, String label, int index) {
        String where = StrUtil.blankToDefault(label, "模板") + ".templateApis[" + index + "]";
        Map<String, Object> rv = toObjectMap(raw);
        if (rv == null) {
            throw new ServiceException(where + " 须含 requestValue.auth.mode（none/inherit/override）");
        }
        Map<String, Object> auth = toObjectMap(rv.get("auth"));
        Object modeRaw = auth == null ? null : auth.get("mode");
        if (modeRaw == null || StrUtil.isBlank(String.valueOf(modeRaw))) {
            throw new ServiceException(where + " 须含 requestValue.auth.mode（none/inherit/override）");
        }
        String mode = ApiAuthConfigSupport.canonicalizeMode(String.valueOf(modeRaw));
        if (mode == null) {
            throw new ServiceException(where + ".requestValue.auth.mode 不支持: " + modeRaw);
        }
        Map<String, Object> nextAuth = new LinkedHashMap<>(auth);
        nextAuth.put("mode", mode);
        Map<String, Object> next = new LinkedHashMap<>(rv);
        next.put("auth", nextAuth);
        return next;
    }

    /** Map 或 JSON 对象字符串转可变 Map；其它返回 null。 */
    @SuppressWarnings("unchecked")
    private static Map<String, Object> toObjectMap(Object raw) {
        if (raw instanceof Map<?, ?> map) {
            return new LinkedHashMap<>((Map<String, Object>) map);
        }
        if (raw instanceof String s && StrUtil.isNotBlank(s)) {
            try {
                Map<String, Object> parsed = JSONUtil.toBean(s.trim(), Map.class);
                return parsed != null ? new LinkedHashMap<>(parsed) : null;
            } catch (Exception e) {
                return null;
            }
        }
        return null;
    }

    /**
     * 预制口 requestValue.auth.mode；缺失返回 null。
     *
     * @param api 模板预制接口
     * @return 鉴权 mode
     */
    public static String prefabricatedAuthMode(PrefabricatedApi api) {
        if (api == null) {
            return null;
        }
        Map<String, Object> rv = toObjectMap(api.getRequestValue());
        Map<String, Object> auth = rv == null ? null : toObjectMap(rv.get("auth"));
        Object mode = auth == null ? null : auth.get("mode");
        return mode == null ? null : StrUtil.trimToNull(String.valueOf(mode));
    }

    /** 仅保留 1；其它（含 0/null）视为未开，不落盘。 */
    private static Integer normalizeSyncProtected(Integer raw) {
        return Integer.valueOf(1).equals(raw) ? 1 : null;
    }

    /** 整理 pathPrefix：去空、补前导斜杠，单独的 / 拒绝。 */
    private static List<String> normalizePrefixPaths(List<String> raw, String fieldLabel) {
        List<String> out = new ArrayList<>();
        if (raw == null) {
            return out;
        }
        for (String item : raw) {
            if (StrUtil.isBlank(item)) {
                continue;
            }
            String trimmed = item.trim();
            if ("/".equals(trimmed)) {
                throw new ServiceException(fieldLabel + " 禁止使用 \"/\"（须写具体前缀，如 /api/）");
            }
            String stored = trimmed.startsWith("/") ? trimmed : "/" + trimmed;
            out.add(stored);
        }
        return out;
    }

    /** 空配置：没有 Profile。列表可变，调用方可追加。 */
    public static ProjectAuthConfig empty() {
        return ProjectAuthConfig.builder().authProfiles(new ArrayList<>()).build();
    }

    /**
     * 是否还没有可用 Profile。
     */
    public static boolean isEmpty(ProjectAuthConfig config) {
        return config == null
                || config.getAuthProfiles() == null
                || config.getAuthProfiles().isEmpty();
    }

    /**
     * 已有 Profile 但项目接口数为 0 时为 true，需要提示去勾选模板补登录口。
     *
     * @param config   项目多端配置
     * @param apiCount 项目接口数；null 视为 0
     * @return 是否提示
     */
    public static boolean needsAuthTemplateHint(ProjectAuthConfig config, Integer apiCount) {
        if (isEmpty(config)) {
            return false;
        }
        return apiCount == null || apiCount <= 0;
    }

    /**
     * RuoYi Bearer 种子 Profile：只含托管头，接口另由 {@link #ruoyiBearerApis()} 种子到接口表。
     * 登录抽凭证写 asset.adminAuth.token（见内置登录流）。
     */
    public static ProjectAuthConfig ruoyiBearerTemplate() {
        return ProjectAuthConfig.builder()
                .authProfiles(List.of(
                        ProjectAuthProfile.builder()
                                .id(PROFILE_RUOYI)
                                .name("RuoYi Bearer")
                                .headerName("Authorization")
                                .headerValueTemplate("Bearer {{asset.adminAuth.token}}")
                                .build()
                ))
                .build();
    }

    /**
     * RuoYi Bearer 与管理端共用预制口：登录/注册/验证码（none）+ 探活 /getInfo（inherit）。
     * 鉴权写在 requestValue.auth。
     */
    public static List<PrefabricatedApi> ruoyiBearerApis() {
        List<PrefabricatedApi> apis = new ArrayList<>();
        apis.add(prefabricated(
                "登录", "/login", "管理端.系统.登录", "POST", ApiAuthConfig.MODE_NONE,
                Map.of("username", "", "password", "", "code", "", "uuid", ""),
                requestBodyTestValue(Map.of(
                        "username", "{{asset.adminAuth.username}}",
                        "password", "{{asset.adminAuth.password}}")),
                loginResponseConfig(Map.of("code", 200, "msg", "操作成功", "token", "...")),
                null));
        apis.add(prefabricated(
                "注册", "/register", "管理端.系统.登录", "POST", ApiAuthConfig.MODE_NONE,
                Map.of("username", "", "password", ""),
                null, null, null));
        apis.add(prefabricated(
                "验证码", "/captchaImage", "管理端.系统.登录", "GET", ApiAuthConfig.MODE_NONE,
                null, null, null, null));
        apis.add(prefabricated(
                "获取用户信息", "/getInfo", "管理端.系统.登录", "GET", ApiAuthConfig.MODE_INHERIT,
                null, null, null, "探活：校验 asset 凭证是否仍有效"));
        return apis;
    }

    /** 客户端：登录/注册（none）+ 探活 profile（inherit）。 */
    public static List<PrefabricatedApi> clientBearerApis() {
        List<PrefabricatedApi> apis = new ArrayList<>();
        apis.add(prefabricated(
                "登录", "/api/account/auth/login", "客户端.账号", "POST", ApiAuthConfig.MODE_NONE,
                Map.of("mobile", "", "password", ""),
                requestBodyTestValue(Map.of(
                        "mobile", "{{asset.clientAuth.mobile}}",
                        "password", "{{asset.clientAuth.password}}")),
                loginResponseConfig(Map.of("code", 200, "msg", "操作成功",
                        "data", Map.of("token", "..."))),
                null));
        apis.add(prefabricated(
                "注册", "/api/account/auth/register", "客户端.账号", "POST", ApiAuthConfig.MODE_NONE,
                Map.of("mobile", "", "password", ""),
                null, null, null));
        apis.add(prefabricated(
                "当前用户信息", "/api/account/auth/profile", "客户端.账号", "GET", ApiAuthConfig.MODE_INHERIT,
                null, null, null, "探活：校验 asset.clientAuth.token 是否仍有效"));
        return apis;
    }

    /**
     * 组装一条预制接口：请求结构只有 schema；响应 example 拆进测值配置；鉴权 mode 写进 requestValue.auth。
     */
    private static PrefabricatedApi prefabricated(
            String apiName,
            String apiPath,
            String apiGroup,
            String method,
            String authMode,
            Map<String, Object> bodySkeleton,
            Object requestValue,
            Object responseConfig,
            String apiDescription) {
        Map<String, Object> rv = new LinkedHashMap<>();
        if (requestValue instanceof Map<?, ?> existingRv) {
            @SuppressWarnings("unchecked")
            Map<String, Object> cast = (Map<String, Object>) existingRv;
            rv.putAll(cast);
        }
        Map<String, Object> respV = new LinkedHashMap<>();
        Object responseOut = peelPrefabResponseIntoTestValue(responseConfig, rv, respV);
        Map<String, Object> auth = new LinkedHashMap<>();
        auth.put("mode", authMode);
        rv.put("auth", auth);
        return PrefabricatedApi.builder()
                .apiName(apiName)
                .apiPath(apiPath)
                .apiGroup(apiGroup)
                .protocolType("http")
                .apiStatus("normal")
                .requestConfig(minimalRequestConfigStructure(method, bodySkeleton))
                .requestValue(rv)
                .responseValue(respV.isEmpty() ? null : respV)
                .responseConfig(responseOut)
                .apiDescription(StrUtil.trimToNull(apiDescription))
                .build();
    }

    /** 测值：登录 body 引用预制素材口令。 */
    private static Map<String, Object> requestBodyTestValue(Map<String, Object> body) {
        return Map.of("body", body);
    }

    /** 登录响应草稿：期望形态 json，带 schema 与 example；组装时会把 example 拆进测值。 */
    private static Map<String, Object> loginResponseConfig(Map<String, Object> example) {
        return Map.of(
                "expectedResponseKind", "json",
                "responses", List.of(Map.of(
                        "id", "resp-login",
                        "name", "成功",
                        "httpStatus", 200,
                        "contentType", "json",
                        "schema", inferObjectSchema(example),
                        "example", example)));
    }

    /**
     * 把响应里的 example 拆进测值 Map，返回去掉 example 后的响应对象。
     */
    @SuppressWarnings("unchecked")
    private static Object peelPrefabResponseIntoTestValue(
            Object responseConfig, Map<String, Object> requestValue, Map<String, Object> responseValue) {
        if (responseConfig == null) {
            return null;
        }
        String rvJson = (requestValue == null || requestValue.isEmpty()) ? null : JSONUtil.toJsonStr(requestValue);
        String respJson = (responseValue == null || responseValue.isEmpty()) ? null : JSONUtil.toJsonStr(responseValue);
        ApiTestValuePeelSupport.PeelResult peeled = ApiTestValuePeelSupport.peel(
                "{}", JSONUtil.toJsonStr(responseConfig), rvJson, respJson);
        if (requestValue != null) {
            requestValue.clear();
            Map<String, Object> nextRv = JSONUtil.toBean(peeled.getRequestValue(), Map.class);
            if (nextRv != null && !nextRv.isEmpty()) {
                requestValue.putAll(nextRv);
            }
        }
        if (responseValue != null) {
            responseValue.clear();
            Map<String, Object> nextRespV = JSONUtil.toBean(peeled.getResponseValue(), Map.class);
            if (nextRespV != null && !nextRespV.isEmpty()) {
                responseValue.putAll(nextRespV);
            }
        }
        return JSONUtil.toBean(peeled.getResponseConfig(), Map.class);
    }

    /** 预制请求结构：只有 method / 空参数数组 / body.schema，不含 example。 */
    private static Object minimalRequestConfigStructure(String method, Map<String, Object> bodySkeleton) {
        Map<String, Object> body;
        if ("GET".equalsIgnoreCase(method) || bodySkeleton == null || bodySkeleton.isEmpty()) {
            body = Map.of("mode", "none");
        } else {
            body = Map.of("mode", "json", "json", Map.of("schema", inferObjectSchema(bodySkeleton)));
        }
        Map<String, Object> rc = new LinkedHashMap<>();
        rc.put("method", method != null ? method.toUpperCase(Locale.ROOT) : "GET");
        rc.put("queryParams", List.of());
        rc.put("pathParams", List.of());
        rc.put("headerParams", List.of());
        rc.put("cookieParams", List.of());
        rc.put("body", body);
        return rc;
    }

    /** 判断是否已是 requestConfig 形状（与纯 example 字段 map 区分）。 */
    private static boolean isRequestConfigShape(Map<?, ?> m) {
        return m.containsKey("method")
                || m.containsKey("queryParams")
                || m.containsKey("pathParams")
                || m.containsKey("headerParams")
                || m.containsKey("body");
    }

    private static Map<String, Object> inferObjectSchema(Map<String, Object> example) {
        Map<String, Object> props = new LinkedHashMap<>();
        if (example != null) {
            for (Map.Entry<String, Object> e : example.entrySet()) {
                props.put(e.getKey(), Map.of("type", schemaTypeOf(e.getValue())));
            }
        }
        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", "object");
        schema.put("properties", props);
        return schema;
    }

    private static String schemaTypeOf(Object v) {
        if (v instanceof Boolean) {
            return "boolean";
        }
        if (v instanceof Integer || v instanceof Long) {
            return "integer";
        }
        if (v instanceof Number) {
            return "number";
        }
        if (v instanceof Map<?, ?>) {
            return "object";
        }
        if (v instanceof List<?>) {
            return "array";
        }
        return "string";
    }

    /**
     * 最小 requestConfig：补齐 method、空参数数组和 body。
     * 已有完整配置则只改 method；传入 example Map 则写成 json body。
     */
    public static Object minimalRequestConfig(String method, Object existingOrExample) {
        Map<String, Object> body;
        if (existingOrExample instanceof Map<?, ?> existing && isRequestConfigShape(existing)) {
            @SuppressWarnings("unchecked")
            Map<String, Object> copied = new LinkedHashMap<>((Map<String, Object>) existing);
            if (StrUtil.isNotBlank(method)) {
                copied.put("method", method.toUpperCase(Locale.ROOT));
            }
            return copied;
        }
        if (existingOrExample instanceof Map<?, ?> example && !isRequestConfigShape(example)) {
            body = Map.of("mode", "json", "json", Map.of("example", example));
        } else if ("GET".equalsIgnoreCase(method) || existingOrExample == null) {
            body = Map.of("mode", "none");
        } else {
            body = Map.of("mode", "json", "json", Map.of("example", existingOrExample));
        }
        Map<String, Object> rc = new LinkedHashMap<>();
        rc.put("method", method != null ? method.toUpperCase(Locale.ROOT) : "GET");
        rc.put("queryParams", List.of());
        rc.put("pathParams", List.of());
        rc.put("headerParams", List.of());
        rc.put("cookieParams", List.of());
        rc.put("body", body);
        return rc;
    }

    /**
     * 预制口 HTTP 方法；requestConfig.method 缺失则返回 null。
     */
    public static String prefabricatedHttpMethod(PrefabricatedApi api) {
        if (api == null || api.getRequestConfig() == null) {
            return null;
        }
        Object rc = api.getRequestConfig();
        if (rc instanceof Map<?, ?> map) {
            Object m = map.get("method");
            if (m != null && StrUtil.isNotBlank(String.valueOf(m))) {
                return String.valueOf(m).trim().toUpperCase(Locale.ROOT);
            }
        }
        return null;
    }

    /**
     * 按接口路径解析应使用的 Profile id。
     * 规则：在所有 Profile 的 pathPrefix 里取最长命中；都未命中返回 null。
     *
     * @return profile id；未命中或配置为空时为 null
     */
    public static String resolveProfileId(String apiPath, ProjectAuthConfig config) {
        return resolveProfileIdByPrefixOnly(apiPath, config);
    }

    /**
     * 只按 pathPrefix 选 Profile id。
     * 最长前缀命中优先；都未命中返回 null。
     */
    public static String resolveProfileIdByPrefixOnly(String apiPath, ProjectAuthConfig config) {
        PrefixHit hit = bestPrefixHit(apiPath, config);
        return hit != null ? hit.profileId() : null;
    }

    /**
     * 返回命中该 apiPath 的最长 pathPrefix（规范化后带尾斜杠）。
     * 未命中返回 null，供告警文案展示「实际命中了哪段前缀」。
     */
    public static String resolveMatchedPathPrefix(String apiPath, ProjectAuthConfig config) {
        PrefixHit hit = bestPrefixHit(apiPath, config);
        return hit != null ? hit.prefix() : null;
    }

    /**
     * 在全部 Profile 的 pathPrefix 中找最长命中。
     * 返回 profileId 与规范化后的 prefix；都未命中返回 null。
     */
    private static PrefixHit bestPrefixHit(String apiPath, ProjectAuthConfig config) {
        if (isEmpty(config)) {
            return null;
        }
        String path = normalizeApiPath(apiPath);
        String bestId = null;
        String bestPrefix = null;
        int bestLen = -1;
        for (ProjectAuthProfile profile : config.getAuthProfiles()) {
            if (profile == null || StrUtil.isBlank(profile.getId()) || profile.getMatch() == null) {
                continue;
            }
            List<String> prefixes = profile.getMatch().getPathPrefix();
            if (prefixes == null) {
                continue;
            }
            for (String rawPrefix : prefixes) {
                String prefix = toMatchPrefix(rawPrefix);
                if (prefix == null) {
                    continue;
                }
                if ((path + "/").startsWith(prefix) && prefix.length() > bestLen) {
                    bestLen = prefix.length();
                    bestId = profile.getId().trim();
                    bestPrefix = prefix;
                }
            }
        }
        return bestId != null ? new PrefixHit(bestId, bestPrefix) : null;
    }

    /** pathPrefix 最长命中结果：Profile id + 规范化前缀。 */
    private record PrefixHit(String profileId, String prefix) {}

    /** 把前缀整理成可匹配形式（带尾斜杠）；空或单独 / 视为无效，返回 null。 */
    static String toMatchPrefix(String rawPrefix) {
        if (StrUtil.isBlank(rawPrefix) || "/".equals(rawPrefix.trim())) {
            return null;
        }
        return normalizePrefix(rawPrefix);
    }

    /**
     * 按 id 查找 Profile（入参会 trim）。
     *
     * @param config    多端配置
     * @param profileId Profile id，可带首尾空白
     * @return 命中的 Profile；未找到为 null
     */
    public static ProjectAuthProfile findProfile(ProjectAuthConfig config, String profileId) {
        if (config == null || config.getAuthProfiles() == null || StrUtil.isBlank(profileId)) {
            return null;
        }
        String want = profileId.trim();
        for (ProjectAuthProfile p : config.getAuthProfiles()) {
            if (p != null && want.equals(p.getId())) {
                return p;
            }
        }
        return null;
    }

    /**
     * 按接口路径解析应使用的 Profile。
     * 最长 pathPrefix 命中优先；多端都未命中返回 null。
     * 项目只有一套 Profile 时，未命中前缀仍可能返回该套。
     *
     * @param apiPath 接口路径
     * @param config  多端配置
     * @return 命中的 Profile；未命中或配置为空时为 null
     */
    public static ProjectAuthProfile resolveProfile(String apiPath, ProjectAuthConfig config) {
        return findProfile(config, resolveProfileId(apiPath, config));
    }

    /**
     * 按接口路径解析本端响应约定 JSON 字符串（四字段已规范化）。
     * Profile 未配置约定或配置为空时返回代码缺省约定。
     *
     * @param apiPath         接口路径
     * @param authConfigJson  项目 auth_profiles JSON 数组
     * @return 约定 JSON 字符串
     */
    public static String resolveResponseConventionJson(String apiPath, String authConfigJson) {
        return resolveResponseConventionJson(apiPath, parse(authConfigJson));
    }

    /**
     * 按接口路径解析本端响应约定 JSON 字符串（四字段已规范化）。
     * Profile 未配置约定或配置为空时返回代码缺省约定。
     *
     * @param apiPath 接口路径
     * @param config  多端配置
     * @return 约定 JSON 字符串
     */
    public static String resolveResponseConventionJson(String apiPath, ProjectAuthConfig config) {
        return conventionJsonOf(resolveProfile(apiPath, config));
    }

    /**
     * 取出 Profile 上的响应约定并规范化为 JSON。
     * Profile 为空或约定字段为空时返回代码缺省约定。
     *
     * @param profile 多端 Profile，可空
     * @return 约定 JSON 字符串
     */
    public static String conventionJsonOf(ProjectAuthProfile profile) {
        if (profile == null || profile.getResponseConvention() == null
                || profile.getResponseConvention().isEmpty()) {
            return ResponseConventionSupport.DEFAULT_JSON;
        }
        return ResponseConventionSupport.normalizeToJson(JSON.toJSONString(profile.getResponseConvention()));
    }

    /**
     * Profile 展示名：优先用配置的 name；没有 name 时按常见 id 回落中文名；再没有则用 id 本身。
     */
    public static String displayProfileName(ProjectAuthConfig config, String profileId) {
        ProjectAuthProfile profile = findProfile(config, profileId);
        if (profile != null && StrUtil.isNotBlank(profile.getName())) {
            return profile.getName().trim();
        }
        if (PROFILE_RUOYI.equals(profileId)) {
            return "RuoYi Bearer";
        }
        if (PROFILE_CLIENT.equals(profileId)) {
            return "客户端 Bearer";
        }
        if (PROFILE_ADMIN.equals(profileId)) {
            return "管理端 Bearer";
        }
        return StrUtil.blankToDefault(profileId, "多端 Profile");
    }

    /** 读扁平头名称。 */
    public static String resolveHeaderName(ProjectAuthProfile profile) {
        if (profile == null) {
            return null;
        }
        return StrUtil.trimToNull(profile.getHeaderName());
    }

    /** 读扁平头值模板。 */
    public static String resolveHeaderValueTemplate(ProjectAuthProfile profile) {
        if (profile == null) {
            return null;
        }
        return StrUtil.trimToNull(profile.getHeaderValueTemplate());
    }

    /** 收集各 Profile 托管头模板里的占位路径（小写），供碰撞检查等集合运算。 */
    public static Set<String> collectCredentialIdentityKeys(ProjectAuthConfig config) {
        return ManagedAuthHeaderApplier.placeholderPathsInProjectAuth(config);
    }

    /**
     * 规范化接口路径：补前导 /，去掉末尾 /（根路径除外）。
     */
    public static String normalizeApiPath(String apiPath) {
        if (StrUtil.isBlank(apiPath)) {
            return "/";
        }
        String p = apiPath.trim();
        if (!p.startsWith("/")) {
            p = "/" + p;
        }
        while (p.length() > 1 && p.endsWith("/")) {
            p = p.substring(0, p.length() - 1);
        }
        return p;
    }

    /** 路径前缀匹配用：补前导 /，并保证以 / 结尾。 */
    static String normalizePrefix(String prefix) {
        String p = prefix.trim();
        if (!p.startsWith("/")) {
            p = "/" + p;
        }
        if (!p.endsWith("/")) {
            p = p + "/";
        }
        return p;
    }
}
