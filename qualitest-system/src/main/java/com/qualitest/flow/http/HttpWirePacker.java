package com.qualitest.flow.http;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 把 path、query、Cookie 行拼成发出前的 URL 和请求头。跑流和调试台都调用这里。
 * <p>
 * 不替换 {{…}}。跑流先替换再调用；调试台拿到结果后在浏览器里再替换。
 * path、query 的空格编成 %20。值为空的 query 不出现在 URL 上。多条 Cookie 合成一个 Cookie 头。
 * 行名本身是 Cookie 时，值按已经拼好的串并入，不再加「名字=」。
 */
public final class HttpWirePacker {

    private HttpWirePacker() {
    }

    /**
     * 用 baseUrl、path、参数行和已有头装箱。
     * 入参里的 value 原样编码，不解析花括号。
     */
    public static PackedHttpWire pack(
            String baseUrl,
            String apiPath,
            List<Map<String, Object>> pathParams,
            List<Map<String, Object>> queryParams,
            Map<String, String> headers,
            List<Map<String, Object>> cookieRows) {
        String urlPath = applyPathParams(normalizePath(apiPath), pathParams);
        String query = buildQueryString(queryParams);
        String base = baseUrl == null ? "" : baseUrl.replaceAll("/$", "");
        String fullUrl = base + urlPath + (query.isEmpty() ? "" : "?" + query);
        Map<String, String> out = new LinkedHashMap<>();
        if (headers != null) {
            out.putAll(headers);
        }
        appendCookieRows(out, cookieRows);
        return new PackedHttpWire(fullUrl, out);
    }

    /** 保证 path 以 / 开头。 */
    public static String normalizePath(String apiPath) {
        String path = apiPath == null ? "" : apiPath.trim();
        if (path.isEmpty()) {
            return "/";
        }
        return path.startsWith("/") ? path : "/" + path;
    }

    /** 用 path 行替换 {name}。禁用行和空名跳过。 */
    public static String applyPathParams(String apiPath, List<Map<String, Object>> pathParams) {
        String urlPath = apiPath == null ? "/" : apiPath;
        if (pathParams == null) {
            return urlPath;
        }
        for (Map<String, Object> row : pathParams) {
            if (disabled(row)) {
                continue;
            }
            String name = rowName(row);
            if (name.isEmpty()) {
                continue;
            }
            urlPath = urlPath.replace("{" + name + "}", encodePathQuery(rowValue(row)));
        }
        return urlPath;
    }

    /** 拼 query。空值不发出。 */
    public static String buildQueryString(List<Map<String, Object>> queryParams) {
        if (queryParams == null || queryParams.isEmpty()) {
            return "";
        }
        List<String> pairs = new ArrayList<>();
        for (Map<String, Object> row : queryParams) {
            if (disabled(row)) {
                continue;
            }
            String name = rowName(row);
            if (name.isEmpty()) {
                continue;
            }
            String val = rowValue(row);
            if (val.isBlank()) {
                continue;
            }
            pairs.add(encodePathQuery(name) + "=" + encodePathQuery(val));
        }
        return String.join("&", pairs);
    }

    /**
     * 把 cookie 行追加进 headers 的 Cookie 头。
     * 行名本身是 Cookie 时，值按已拼好的串并入。
     */
    public static void appendCookieRows(Map<String, String> headers, List<Map<String, Object>> rows) {
        if (headers == null || rows == null || rows.isEmpty()) {
            return;
        }
        List<String> parts = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            if (disabled(row)) {
                continue;
            }
            String name = rowName(row);
            if (name.isEmpty()) {
                continue;
            }
            if ("cookie".equalsIgnoreCase(name)) {
                String raw = rowValue(row).trim();
                if (!raw.isEmpty()) {
                    parts.add(raw);
                }
                continue;
            }
            parts.add(name + "=" + rowValue(row));
        }
        if (parts.isEmpty()) {
            return;
        }
        String joined = String.join("; ", parts);
        String existingKey = null;
        for (String key : headers.keySet()) {
            if (key != null && key.equalsIgnoreCase("Cookie")) {
                existingKey = key;
                break;
            }
        }
        if (existingKey != null) {
            String existing = headers.get(existingKey);
            if (existing != null && !existing.isBlank()) {
                headers.put(existingKey, existing + "; " + joined);
                return;
            }
        }
        headers.put("Cookie", joined);
    }

    /** path/query 百分号编码，空格为 %20。 */
    public static String encodePathQuery(String value) {
        return URLEncoder.encode(value == null ? "" : value, StandardCharsets.UTF_8).replace("+", "%20");
    }

    private static boolean disabled(Map<String, Object> row) {
        return row == null || Boolean.FALSE.equals(row.get("_enabled"));
    }

    private static String rowName(Map<String, Object> row) {
        Object name = row.get("name");
        if (name == null) {
            name = row.get("key");
        }
        return name == null ? "" : String.valueOf(name).trim();
    }

    private static String rowValue(Map<String, Object> row) {
        Object value = row.get("value");
        return value == null ? "" : String.valueOf(value);
    }

    /** 装箱结果：完整 URL 与请求头。 */
    public record PackedHttpWire(String fullUrl, Map<String, String> headers) {
    }
}
