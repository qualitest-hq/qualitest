package com.qualitest.project.auth;

import cn.hutool.core.util.StrUtil;
import com.alibaba.fastjson2.JSONObject;
import com.qualitest.api.model.ProjectAuthConfig.ProjectAuthProfile;
import com.qualitest.flow.context.ExtractTargetPath;
import com.qualitest.project.auth.CredentialTargetSupport.CredentialTarget;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 为登录/注册类接口推荐 token 抽取配置。
 * <p>
 * 按接口 path 命中 Profile 后，用托管头占位确定写入目标；
 * Cookie 托管头建议 from=setCookie，否则按响应 schema 嗅探 token 字段作 expr。
 * 仅对 path 以 /login 或 /register 结尾的接口给建议；业务口不自动建议。
 * 空 extracts 不强制拦截。
 */
public final class LoginExtractSuggestor {

    /** 凭证类字段名（末段匹配，忽略大小写）。 */
    private static final Set<String> CREDENTIAL_NAMES = Set.of("token", "admintoken", "accesstoken", "jsessionid");

    /** 响应 schema 中按优先级嗅探的 token 叶路径。 */
    private static final List<String> TOKEN_SCHEMA_PATHS = List.of(
            "data.token",
            "token",
            "data.accessToken",
            "accessToken");

    private static final Set<String> TOKEN_LIKE_EXPR = TOKEN_SCHEMA_PATHS.stream()
            .map(p -> "$." + p.toLowerCase(Locale.ROOT))
            .collect(Collectors.toUnmodifiableSet());

    /**
     * 一条抽取建议。
     * flow：name 为相对变量名；asset：entryKey + fieldPath 组成写入目标。
     */
    public record Suggestion(
            String name,
            String from,
            String expr,
            String scope,
            String entryKey,
            String fieldPath) {

        /** 构造写入 flow 的建议。 */
        public static Suggestion flow(String name, String from, String expr) {
            return new Suggestion(name, from, expr, "flow", null, null);
        }

        /** 构造写入 asset.入口.字段 的建议。 */
        public static Suggestion asset(String entryKey, String fieldPath, String from, String expr) {
            return new Suggestion(fieldPath, from, expr, "asset", entryKey, fieldPath);
        }

        /**
         * 转成节点 extracts 行。
         * 只含 from / expr / name；name 为完整路径（asset.… 或 flow.…）。
         */
        public Map<String, Object> toExtractRow() {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("from", from != null ? from : "body");
            row.put("expr", expr);
            String sc = scope != null ? scope : "flow";
            if ("asset".equalsIgnoreCase(sc) && entryKey != null && fieldPath != null) {
                row.put("name", "asset." + entryKey + "." + fieldPath);
            } else {
                String key = name != null ? name : fieldPath;
                row.put("name", key != null && key.startsWith("flow.") ? key : "flow." + key);
            }
            return row;
        }

        /** 转成凭证目标对象。 */
        public CredentialTarget toTarget() {
            if ("asset".equalsIgnoreCase(scope)) {
                return CredentialTarget.asset(entryKey, fieldPath);
            }
            return CredentialTarget.flow(name);
        }
    }

    private LoginExtractSuggestor() {}

    /**
     * path 规范化后是否以 /login 或 /register 结尾。
     * 仅用于是否给建议，不作为运行硬门槛。
     */
    public static boolean isLoginLikeApi(String apiPath) {
        String path = ProjectAuthConfigSupport.normalizeApiPath(apiPath).toLowerCase(Locale.ROOT);
        return path.endsWith("/login") || path.endsWith("/register");
    }

    /** 推荐登录 extract（无 method 时）。 */
    public static Suggestion suggest(
            String projectAuthJson,
            String apiPath,
            JSONObject responseSchemaSummary) {
        return suggest(projectAuthJson, null, apiPath, responseSchemaSummary);
    }

    /**
     * 推荐一条登录 extract。
     * 非登录类 path 返回 null。
     * 有 Cookie 托管头时建议 setCookie；否则用 schema 嗅探的 JsonPath 作 body 抽取。
     * 有托管头目标但既无 Cookie 名也无嗅探结果、且目标是 flow 时返回 null。
     * 无托管头但嗅探到 token 时，默认建议写入 flow.token。
     */
    public static Suggestion suggest(
            String projectAuthJson,
            String method,
            String apiPath,
            JSONObject responseSchemaSummary) {
        if (!isLoginLikeApi(apiPath)) {
            return null;
        }
        ProjectAuthProfile profile = ProjectAuthConfigSupport.resolveProfile(
                apiPath, ProjectAuthConfigSupport.parse(projectAuthJson));
        CredentialTarget target = profile != null ? CredentialTargetSupport.primaryTarget(profile) : null;
        String cookieName = profile != null
                ? CredentialTargetSupport.cookieNameFromHeader(
                        profile.getHeaderName(), profile.getHeaderValueTemplate())
                : null;

        if (target != null && cookieName != null) {
            return toSuggestion(target, "setCookie", cookieName);
        }

        String sniffed = sniffTokenJsonPath(responseSchemaSummary);
        if (target != null && sniffed != null) {
            return toSuggestion(target, "body", sniffed);
        }
        if (target != null && target.isFlow() && sniffed == null) {
            return null;
        }
        if (target == null && sniffed != null) {
            return Suggestion.flow("token", "body", sniffed);
        }
        return null;
    }

    /** 凭证目标 + from/expr → Suggestion。 */
    private static Suggestion toSuggestion(CredentialTarget target, String from, String expr) {
        if (target == null || StrUtil.isBlank(expr)) {
            return null;
        }
        if (target.isAsset()) {
            return Suggestion.asset(target.entryKey(), target.fieldPath(), from, expr);
        }
        return Suggestion.flow(target.flowKey(), from, expr);
    }

    /** 从响应 schema 叶路径中按优先级找 token 字段，返回带 $. 前缀的 JsonPath；找不到返回 null。 */
    static String sniffTokenJsonPath(JSONObject responseSchemaSummary) {
        if (responseSchemaSummary == null || responseSchemaSummary.isEmpty()) {
            return null;
        }
        for (String path : TOKEN_SCHEMA_PATHS) {
            if (hasPath(responseSchemaSummary, path)) {
                return "$." + path;
            }
        }
        return null;
    }

    private static boolean hasPath(JSONObject summary, String path) {
        for (String key : summary.keySet()) {
            if (key != null && path.equalsIgnoreCase(key.trim())) {
                return true;
            }
        }
        return false;
    }

    /**
     * 节点 extracts 中是否已有写出指定 flow 变量的行。
     * flowKey 可为相对名（如 token）或完整路径（如 flow.token）。
     */
    public static boolean extractsContainFlowKey(Object rawExtracts, String flowKey) {
        return findFlowKeyRow(rawExtracts, flowKey) != null;
    }

    /** 查找写出指定 flow 变量的行上的 expr；找不到返回 null。 */
    public static String extractExprForFlowKey(Object rawExtracts, String flowKey) {
        Map<?, ?> row = findFlowKeyRow(rawExtracts, flowKey);
        if (row == null) {
            return null;
        }
        Object expr = row.get("expr");
        return expr != null && !String.valueOf(expr).isBlank() ? String.valueOf(expr).trim() : null;
    }

    /** 在 extracts 中按完整路径 name 查找 flow 作用域匹配行。 */
    private static Map<?, ?> findFlowKeyRow(Object rawExtracts, String flowKey) {
        if (flowKey == null || flowKey.isBlank() || !(rawExtracts instanceof Iterable<?> list)) {
            return null;
        }
        String want = flowKey.trim();
        String wantRelative = want.startsWith("flow.") ? want.substring("flow.".length()) : want;
        for (Object item : list) {
            if (!(item instanceof Map<?, ?> row)) {
                continue;
            }
            Object name = row.get("name");
            if (name == null) {
                continue;
            }
            ExtractTargetPath.Resolved target = ExtractTargetPath.parse(String.valueOf(name));
            if (!target.isValid() || !"flow".equals(target.scope())) {
                continue;
            }
            if (wantRelative.equals(target.relativePath()) || want.equals(target.displayPath())) {
                return row;
            }
        }
        return null;
    }

    /** 是否已写出 flowKeys 中任一 flow 变量。 */
    public static boolean extractsContainAnyFlowKey(Object rawExtracts, Iterable<String> flowKeys) {
        if (flowKeys == null) {
            return false;
        }
        for (String key : flowKeys) {
            if (extractsContainFlowKey(rawExtracts, key)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 判断 extract 行是否像登录凭证。
     * name 须为完整路径，且末段属于 token / accessToken / jsessionId 等凭证名；
     * asset 目标到此即可；flow 目标还要求 expr 像 token 路径，或 from 为 setCookie。
     */
    public static boolean isCredentialLikeExtract(Map<?, ?> row) {
        if (row == null) {
            return false;
        }
        Object name = row.get("name");
        if (name == null) {
            return false;
        }
        ExtractTargetPath.Resolved target = ExtractTargetPath.parse(String.valueOf(name));
        if (!target.isValid()) {
            return false;
        }
        String rel = target.relativePath();
        int lastDot = rel.lastIndexOf('.');
        String leaf = (lastDot >= 0 ? rel.substring(lastDot + 1) : rel).trim().toLowerCase(Locale.ROOT);
        if (!CREDENTIAL_NAMES.contains(leaf)) {
            return false;
        }
        if ("asset".equals(target.scope())) {
            return true;
        }
        if (!"flow".equals(target.scope())) {
            return false;
        }
        Object expr = row.get("expr");
        return isTokenLikeExpr(expr != null ? String.valueOf(expr) : null)
                || "setCookie".equalsIgnoreCase(String.valueOf(row.get("from")));
    }

    public static boolean exprsMatch(String expected, String actual) {
        String a = normalizeExpr(expected);
        String b = normalizeExpr(actual);
        return !a.isEmpty() && a.equalsIgnoreCase(b);
    }

    private static boolean isTokenLikeExpr(String expr) {
        String normalized = normalizeExpr(expr).toLowerCase(Locale.ROOT);
        return TOKEN_LIKE_EXPR.contains(normalized);
    }

    static String normalizeExpr(String expr) {
        if (expr == null) {
            return "";
        }
        String text = expr.trim();
        if (text.isEmpty()) {
            return "";
        }
        if (text.startsWith("$.")) {
            return text;
        }
        if (!text.startsWith("$") && !text.contains("{{")) {
            return "$." + text;
        }
        return text;
    }

    /**
     * 按登录类接口 path 命中 Profile 后，取其托管头上的第一条凭证目标。
     * 非登录类 path 或无 Profile/无托管头目标时返回 null。
     */
    public static CredentialTarget resolveExpectedTarget(String projectAuthJson, String method, String apiPath) {
        if (!isLoginLikeApi(apiPath)) {
            return null;
        }
        ProjectAuthProfile profile = ProjectAuthConfigSupport.resolveProfile(
                apiPath, ProjectAuthConfigSupport.parse(projectAuthJson));
        return CredentialTargetSupport.primaryTarget(profile);
    }
}
