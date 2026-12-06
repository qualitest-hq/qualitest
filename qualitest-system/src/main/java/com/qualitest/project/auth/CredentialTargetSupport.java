package com.qualitest.project.auth;

import cn.hutool.core.util.StrUtil;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.qualitest.api.model.ProjectAuthConfig.ProjectAuthProfile;
import com.qualitest.flow.context.ExtractTargetPath;
import com.qualitest.flow.context.MustacheScan;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 解析鉴权凭证写入/引用目标。
 * <p>
 * 支持两类完整路径：{@code flow.…}（相对路径可多段）与 {@code asset.入口.字段…}。
 * 用于：从 Profile 托管头模板拆占位、从 extract 行读写出目标、拼托管 Authorization/Cookie 模板、
 * 判断 extracts 是否已产出某凭证。{@code env.*} 不是凭证目标。
 */
public final class CredentialTargetSupport {

    private CredentialTargetSupport() {}

    /**
     * 一条凭证目标。
     * flow：flowKey 为作用域后整段相对路径；asset：entryKey 为入口，fieldPath 为字段点分路径。
     */
    public record CredentialTarget(String scope, String flowKey, String entryKey, String fieldPath) {

        /** 构造 flow 凭证；空白 flowKey 返回 null。 */
        public static CredentialTarget flow(String flowKey) {
            String key = StrUtil.trimToNull(flowKey);
            if (key == null) {
                return null;
            }
            return new CredentialTarget("flow", key, null, null);
        }

        /** 构造 asset 凭证；入口或字段空白返回 null。 */
        public static CredentialTarget asset(String entryKey, String fieldPath) {
            String entry = StrUtil.trimToNull(entryKey);
            String field = StrUtil.trimToNull(fieldPath);
            if (entry == null || field == null) {
                return null;
            }
            return new CredentialTarget("asset", null, entry, field);
        }

        /** 完整展示路径，如 {@code asset.adminAuth.token}、{@code flow.token}。 */
        public String displayPath() {
            if ("asset".equals(scope)) {
                return "asset." + entryKey + "." + fieldPath;
            }
            return "flow." + flowKey;
        }

        /** 小写展示路径，用于去重与碰撞比较。 */
        public String identityKey() {
            return displayPath().toLowerCase(Locale.ROOT);
        }

        public boolean isAsset() {
            return "asset".equalsIgnoreCase(scope);
        }

        public boolean isFlow() {
            return "flow".equalsIgnoreCase(scope);
        }
    }

    /** 登录 extract 一行：凭证目标 + 抽取来源 from + 表达式 expr。 */
    public record CredentialExtract(CredentialTarget target, String from, String expr) {}

    /** 由凭证目标拼出的托管请求头：头名 + 值模板（含占位符）。 */
    public record ManagedHeaderTemplate(String headerName, String headerValueTemplate) {}

    /**
     * 从 extracts 取第一条可用作凭证的行。
     * 优先返回 asset 目标；若没有 asset 则返回第一条 flow 目标。
     */
    public static CredentialExtract firstCredentialExtract(JSONArray extracts) {
        if (extracts == null || extracts.isEmpty()) {
            return null;
        }
        CredentialExtract flowFallback = null;
        for (int i = 0; i < extracts.size(); i++) {
            JSONObject row = extracts.getJSONObject(i);
            if (row == null) {
                continue;
            }
            String expr = StrUtil.trimToNull(row.getString("expr"));
            if (expr == null) {
                continue;
            }
            String from = StrUtil.blankToDefault(row.getString("from"), "body");
            CredentialTarget target = targetFromExtractRow(row);
            if (target == null) {
                continue;
            }
            if (target.isAsset()) {
                return new CredentialExtract(target, from, expr);
            }
            if (flowFallback == null) {
                flowFallback = new CredentialExtract(target, from, expr);
            }
        }
        return flowFallback;
    }

    /**
     * 按凭证目标与 from/expr 拼托管头。
     * setCookie 来源 → Cookie 头（名=占位）；其它 → Authorization: Bearer 占位。
     */
    public static ManagedHeaderTemplate managedHeaderFor(CredentialTarget target, String from, String expr) {
        if (target == null) {
            return null;
        }
        String fromNorm = StrUtil.blankToDefault(from, "body").trim().toLowerCase(Locale.ROOT);
        String placeholder = "{{" + target.displayPath() + "}}";
        if ("setcookie".equals(fromNorm) || "set_cookie".equals(fromNorm)) {
            String cookieName = StrUtil.blankToDefault(expr, "JSESSIONID");
            return new ManagedHeaderTemplate("Cookie", cookieName + "=" + placeholder);
        }
        return new ManagedHeaderTemplate("Authorization", "Bearer " + placeholder);
    }

    /**
     * 从头值模板中的双花括号占位解析凭证目标（保序去重）。
     * 只认 flow.… / asset.…；其它占位忽略。
     *
     * @param headerValueTemplate 头值模板，如 {@code Bearer {{flow.token}}}
     * @return 凭证目标列表；无命中则为空列表
     */
    public static List<CredentialTarget> parseFromHeaderTemplate(String headerValueTemplate) {
        List<CredentialTarget> out = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        if (StrUtil.isBlank(headerValueTemplate)) {
            return out;
        }
        for (String inner : MustacheScan.listInners(headerValueTemplate)) {
            CredentialTarget target = fromDisplayPath(inner);
            if (target == null || !seen.add(target.identityKey())) {
                continue;
            }
            out.add(target);
        }
        return out;
    }

    /**
     * 从完整展示路径解析凭证目标（可带一层 {@code {{…}}}）。
     * flow：相对路径整段作为 flowKey；asset：第一段为入口、其余为字段；env 返回 null。
     */
    public static CredentialTarget fromDisplayPath(String path) {
        ExtractTargetPath.Resolved target = ExtractTargetPath.parse(path);
        if (!target.isValid()) {
            return null;
        }
        return parseRest(target.scope(), target.relativePath());
    }

    /** 按已拆好的作用域与相对路径组装凭证目标。 */
    private static CredentialTarget parseRest(String scope, String rest) {
        if (StrUtil.isBlank(rest)) {
            return null;
        }
        if ("flow".equals(scope)) {
            return CredentialTarget.flow(rest);
        }
        if (!"asset".equals(scope)) {
            return null;
        }
        int dot = rest.indexOf('.');
        if (dot <= 0 || dot >= rest.length() - 1) {
            return null;
        }
        return CredentialTarget.asset(rest.substring(0, dot), rest.substring(dot + 1));
    }

    /** 读取 Profile 托管头值模板上的全部凭证目标。 */
    public static List<CredentialTarget> targetsOnProfile(ProjectAuthProfile profile) {
        if (profile == null) {
            return List.of();
        }
        return parseFromHeaderTemplate(profile.getHeaderValueTemplate());
    }

    /** 取 Profile 托管头上的第一条凭证目标；无则 null。 */
    public static CredentialTarget primaryTarget(ProjectAuthProfile profile) {
        List<CredentialTarget> targets = targetsOnProfile(profile);
        return targets.isEmpty() ? null : targets.get(0);
    }

    /**
     * 当头名为 Cookie 时，从「Cookie名={{占位}}」形态解析 Cookie 名；
     * 非 Cookie 头或解析失败返回 null。
     */
    public static String cookieNameFromHeader(String headerName, String headerValueTemplate) {
        if (headerName == null || !"cookie".equalsIgnoreCase(headerName.trim())) {
            return null;
        }
        if (StrUtil.isBlank(headerValueTemplate)) {
            return null;
        }
        int eq = headerValueTemplate.indexOf('=');
        if (eq <= 0) {
            return null;
        }
        return StrUtil.trimToNull(headerValueTemplate.substring(0, eq));
    }

    /** extracts 中是否已有写出该凭证目标的行。 */
    public static boolean extractsContainTarget(Object rawExtracts, CredentialTarget target) {
        return findExtractRow(rawExtracts, target) != null;
    }

    /** 查找写出指定凭证目标的 extract 行上的 expr；找不到返回 null。 */
    public static String extractExprForTarget(Object rawExtracts, CredentialTarget target) {
        Map<?, ?> row = findExtractRow(rawExtracts, target);
        if (row == null) {
            return null;
        }
        Object expr = row.get("expr");
        return expr != null && !String.valueOf(expr).isBlank() ? String.valueOf(expr).trim() : null;
    }

    /** 列出 extracts 中全部可解析的凭证目标（flow + asset，保序去重）。 */
    public static List<CredentialTarget> listProducedTargets(Object rawExtracts) {
        List<CredentialTarget> out = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        if (!(rawExtracts instanceof Iterable<?> list)) {
            return out;
        }
        for (Object item : list) {
            if (!(item instanceof Map<?, ?> row)) {
                continue;
            }
            CredentialTarget target = targetFromExtractRow(row);
            if (target == null || !seen.add(target.identityKey())) {
                continue;
            }
            out.add(target);
        }
        return out;
    }

    /** 按凭证 identityKey 查找 extracts 中对应行。 */
    private static Map<?, ?> findExtractRow(Object rawExtracts, CredentialTarget target) {
        if (target == null || !(rawExtracts instanceof Iterable<?> list)) {
            return null;
        }
        for (Object item : list) {
            if (!(item instanceof Map<?, ?> row)) {
                continue;
            }
            CredentialTarget produced = targetFromExtractRow(row);
            if (produced != null && Objects.equals(produced.identityKey(), target.identityKey())) {
                return row;
            }
        }
        return null;
    }

    /**
     * 从 extract 行解析凭证目标。
     * 优先读 {@code name} 完整路径（flow.… / asset.…）；
     * 兼容旧种子：{@code scope=asset} + {@code entryKey}/{@code fieldPath}（或短名 name）。
     */
    public static CredentialTarget targetFromExtractRow(Map<?, ?> row) {
        if (row == null) {
            return null;
        }
        Object name = row.get("name");
        CredentialTarget fromName = fromDisplayPath(name == null ? null : String.valueOf(name));
        if (fromName != null) {
            return fromName;
        }
        String scope = StrUtil.trimToNull(stringOrNull(row.get("scope")));
        if (scope == null) {
            return null;
        }
        if ("asset".equalsIgnoreCase(scope)) {
            String entry = StrUtil.trimToNull(stringOrNull(row.get("entryKey")));
            String field = StrUtil.trimToNull(stringOrNull(row.get("fieldPath")));
            if (field == null) {
                field = StrUtil.trimToNull(stringOrNull(name));
            }
            return CredentialTarget.asset(entry, field);
        }
        if ("flow".equalsIgnoreCase(scope)) {
            String flowKey = StrUtil.trimToNull(stringOrNull(row.get("fieldPath")));
            if (flowKey == null) {
                flowKey = StrUtil.trimToNull(stringOrNull(name));
            }
            return flowKey == null ? null : CredentialTarget.flow(flowKey);
        }
        return null;
    }

    private static String stringOrNull(Object raw) {
        return raw == null ? null : String.valueOf(raw);
    }
}
