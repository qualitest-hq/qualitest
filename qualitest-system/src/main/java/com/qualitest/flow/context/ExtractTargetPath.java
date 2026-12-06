package com.qualitest.flow.context;

import com.alibaba.fastjson2.JSONObject;

import java.util.Locale;

/**
 * 解析 HTTP 节点 extract 的写入目标。
 * <p>
 * 规范：行上 {@code name} 为完整路径，首段 {@code flow} / {@code env} / {@code asset}，
 * 其后点分相对路径（例：{@code flow.token}、{@code asset.adminAuth.token}）；可带一层 {@code {{…}}}。
 * 兼容旧种子：短名 + {@code scope}/{@code entryKey}/{@code fieldPath}。
 */
public final class ExtractTargetPath {

    /**
     * 解析结果。
     *
     * @param scope        作用域：flow / env / asset
     * @param relativePath 作用域后的点分路径
     * @param displayPath  规范化后的完整路径（scope.relativePath）
     */
    public record Resolved(String scope, String relativePath, String displayPath) {
        /** 作用域与相对路径均非空时有效。 */
        public boolean isValid() {
            return scope != null && !scope.isEmpty()
                    && relativePath != null && !relativePath.isEmpty();
        }
    }

    private ExtractTargetPath() {
    }

    /**
     * 从 extract 行解析写入目标。
     * 优先 {@code name} 完整路径；兼容旧种子 {@code scope}+{@code entryKey}/{@code fieldPath}（或短名 name）。
     */
    public static Resolved resolve(JSONObject row) {
        if (row == null) {
            return new Resolved("", "", "");
        }
        Resolved fromName = parse(row.getString("name"));
        if (fromName.isValid()) {
            return fromName;
        }
        String scopeRaw = row.getString("scope");
        if (scopeRaw == null || scopeRaw.isBlank()) {
            return fromName;
        }
        String scope = scopeRaw.trim().toLowerCase(Locale.ROOT);
        if ("asset".equals(scope)) {
            String entry = trimToNull(row.getString("entryKey"));
            String field = trimToNull(row.getString("fieldPath"));
            if (field == null) {
                field = trimToNull(peelMustache(row.getString("name")));
            }
            if (entry != null && field != null) {
                String relative = entry + "." + field;
                return new Resolved("asset", relative, "asset." + relative);
            }
            return fromName;
        }
        if ("flow".equals(scope) || "env".equals(scope)) {
            String relative = trimToNull(row.getString("fieldPath"));
            if (relative == null) {
                relative = trimToNull(peelMustache(row.getString("name")));
            }
            if (relative != null) {
                return new Resolved(scope, relative, scope + "." + relative);
            }
        }
        return fromName;
    }

    private static String trimToNull(String raw) {
        if (raw == null) {
            return null;
        }
        String t = raw.trim();
        return t.isEmpty() ? null : t;
    }

    /**
     * 解析完整路径字符串。
     * 非法（空、无点、首段不是 flow/env/asset、相对段为空）时返回无效结果。
     */
    public static Resolved parse(String rawName) {
        String peeled = peelMustache(rawName);
        if (peeled.isEmpty()) {
            return new Resolved("", "", "");
        }
        int dot = peeled.indexOf('.');
        if (dot <= 0 || dot >= peeled.length() - 1) {
            return new Resolved("", "", "");
        }
        String head = peeled.substring(0, dot).trim().toLowerCase(Locale.ROOT);
        if (!"flow".equals(head) && !"env".equals(head) && !"asset".equals(head)) {
            return new Resolved("", "", "");
        }
        String relative = peeled.substring(dot + 1).trim();
        if (relative.isEmpty()) {
            return new Resolved("", "", "");
        }
        return new Resolved(head, relative, head + "." + relative);
    }

    /**
     * 若首尾是一对 {@code {{…}}}，去掉这一层括号并去空白；否则原样 trim。
     * 只剥一层，不处理嵌套花括号。
     */
    public static String peelMustache(String raw) {
        if (raw == null) {
            return "";
        }
        String s = raw.trim();
        if (s.startsWith("{{") && s.endsWith("}}") && s.length() >= 4) {
            return s.substring(2, s.length() - 2).trim();
        }
        return s;
    }
}
