package com.qualitest.flow.http;

import com.alibaba.fastjson2.JSONObject;
import com.qualitest.api.params.DebugHttpForwardParams;
import com.qualitest.flow.context.FlowRunContext;
import com.qualitest.flow.context.PlaceholderResolver;
import com.qualitest.flow.exception.FlowErrorCode;
import com.qualitest.flow.exception.FlowExecutionException;
import lombok.Getter;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 外联 HTTP 节点（type=http-external）请求组装。
 * <p>
 * 读节点 {@code url} / {@code method} / {@code requestValue}.{headers,cookies,query,body}。
 * 正文若为字符串则原样保留（占位符替换后），不做 JSON 结构解析。
 * {@code requestValue} 中的 path / auth 在规范化阶段剥离，此处忽略。
 */
public final class ExternalHttpRequestBuilder {

    private static final PlaceholderResolver STRICT = PlaceholderResolver.strict();

    private ExternalHttpRequestBuilder() {
    }

    /**
     * 按外联节点 data 组装转发参数与报告用请求快照。
     */
    public static BuiltHttpRequest build(FlowRunContext ctx, Map<String, Object> nodeData) {
        if (nodeData == null) {
            nodeData = Map.of();
        }
        Object urlObj = nodeData.get("url");
        if (urlObj == null || String.valueOf(urlObj).isBlank()) {
            throw new FlowExecutionException(FlowErrorCode.TF_HTTP_EXTERNAL_DENIED, "外联 URL 未配置");
        }
        String resolvedUrl = STRICT.resolve(String.valueOf(urlObj), ctx).trim();
        ExternalUrlValidator.validate(resolvedUrl);

        String method = resolveMethod(nodeData);
        JSONObject requestValue = readRequestValue(nodeData);
        Map<String, String> headers = mergeHeaders(requestValue, ctx);
        resolvedUrl = appendQuery(resolvedUrl, requestValue, ctx);
        DebugHttpForwardParams.DebugBodySpec bodySpec = buildBody(requestValue, method, ctx, headers);

        Integer timeoutMs = resolveTimeout(nodeData);
        DebugHttpForwardParams params = DebugHttpForwardParams.builder()
                .method(method)
                .url(resolvedUrl)
                .headers(toHeaderPairs(headers))
                .timeoutMs(timeoutMs)
                .followRedirects(true)
                .allowInsecureTls(false)
                .body(bodySpec)
                .build();

        Map<String, Object> requestSnapshot = new LinkedHashMap<>();
        requestSnapshot.put("method", method);
        requestSnapshot.put("url", resolvedUrl);
        requestSnapshot.put("headers", new LinkedHashMap<>(headers));
        if (bodySpec != null) {
            requestSnapshot.put("body", bodySpec);
        }
        return new BuiltHttpRequest(params, method, resolvedUrl, requestSnapshot);
    }

    /** 从 url 提取 host/path 用于摘要展示 */
    public static String formatSummary(String method, String url) {
        try {
            String resolved = url != null ? url.trim() : "";
            if (resolved.contains("{{")) {
                int slash = resolved.indexOf('/', resolved.indexOf("}}") + 2);
                String hostPart = slash > 0 ? resolved.substring(0, slash) : resolved;
                String pathPart = slash > 0 ? resolved.substring(slash) : "";
                return method + " ↗ " + hostPart + pathPart;
            }
            URI uri = new URI(resolved.startsWith("http") ? resolved : "https://" + resolved);
            String host = uri.getHost() != null ? uri.getHost() : resolved;
            String path = uri.getRawPath() != null && !uri.getRawPath().isBlank() ? uri.getRawPath() : "/";
            return method + " ↗ " + host + path;
        } catch (Exception e) {
            return method + " ↗ " + (url != null ? url : "—");
        }
    }

    private static String resolveMethod(Map<String, Object> nodeData) {
        Object hm = nodeData.get("method");
        if (hm == null || String.valueOf(hm).isBlank()) {
            throw new FlowExecutionException(FlowErrorCode.TF_STEP_ERROR, "外联 HTTP 缺少 method");
        }
        return String.valueOf(hm).trim().toUpperCase();
    }

    private static JSONObject readRequestValue(Map<String, Object> nodeData) {
        Object raw = nodeData.get(RequestValueSupport.NODE_KEY);
        if (raw instanceof JSONObject jo) {
            return jo;
        }
        if (raw instanceof Map<?, ?> map) {
            return new JSONObject(map);
        }
        return new JSONObject();
    }

    private static Map<String, String> mergeHeaders(JSONObject requestValue, FlowRunContext ctx) {
        Map<String, String> headers = new LinkedHashMap<>();
        Object headersObj = requestValue.get(RequestValueSupport.KEY_HEADERS);
        if (headersObj instanceof Map<?, ?> map) {
            for (Map.Entry<?, ?> e : map.entrySet()) {
                if (e.getKey() == null) {
                    continue;
                }
                String name = String.valueOf(e.getKey()).trim();
                if (name.isEmpty()) {
                    continue;
                }
                String value = e.getValue() != null
                        ? STRICT.resolve(String.valueOf(e.getValue()), ctx)
                        : "";
                headers.put(name, value);
            }
        }
        Object cookiesObj = requestValue.get("cookies");
        if (cookiesObj instanceof Map<?, ?> cookieMap && !cookieMap.isEmpty()) {
            StringBuilder cookieHeader = new StringBuilder();
            for (Map.Entry<?, ?> e : cookieMap.entrySet()) {
                if (e.getKey() == null) {
                    continue;
                }
                String name = String.valueOf(e.getKey()).trim();
                if (name.isEmpty()) {
                    continue;
                }
                String value = e.getValue() != null
                        ? STRICT.resolve(String.valueOf(e.getValue()), ctx)
                        : "";
                if (!cookieHeader.isEmpty()) {
                    cookieHeader.append("; ");
                }
                cookieHeader.append(name).append('=').append(value);
            }
            if (!cookieHeader.isEmpty()) {
                String existingKey = findHeaderKey(headers, "Cookie");
                if (existingKey != null) {
                    headers.put(existingKey, headers.get(existingKey) + "; " + cookieHeader);
                } else {
                    headers.put("Cookie", cookieHeader.toString());
                }
            }
        }
        return headers;
    }

    private static String appendQuery(String url, JSONObject requestValue, FlowRunContext ctx) {
        Object queryObj = requestValue.get(RequestValueSupport.KEY_QUERY);
        if (!(queryObj instanceof Map<?, ?> queryMap) || queryMap.isEmpty()) {
            return url;
        }
        StringBuilder qs = new StringBuilder();
        for (Map.Entry<?, ?> e : queryMap.entrySet()) {
            if (e.getKey() == null) {
                continue;
            }
            String name = String.valueOf(e.getKey()).trim();
            if (name.isEmpty()) {
                continue;
            }
            String value = e.getValue() != null
                    ? STRICT.resolve(String.valueOf(e.getValue()), ctx)
                    : "";
            if (!qs.isEmpty()) {
                qs.append('&');
            }
            qs.append(URLEncoder.encode(name, StandardCharsets.UTF_8))
                    .append('=')
                    .append(URLEncoder.encode(value, StandardCharsets.UTF_8));
        }
        if (qs.isEmpty()) {
            return url;
        }
        int hash = url.indexOf('#');
        String base = hash >= 0 ? url.substring(0, hash) : url;
        String frag = hash >= 0 ? url.substring(hash) : "";
        return base + (base.contains("?") ? "&" : "?") + qs + frag;
    }

    /**
     * 外联正文：字符串原样保留（仅做占位符替换），不推断 JSON 结构。
     * 有正文时须已配置 Content-Type。
     */
    private static DebugHttpForwardParams.DebugBodySpec buildBody(
            JSONObject requestValue, String method, FlowRunContext ctx, Map<String, String> headers) {
        if ("GET".equals(method) || "HEAD".equals(method)) {
            return null;
        }
        Object bodyObj = requestValue.get(RequestValueSupport.KEY_BODY);
        if (bodyObj == null) {
            return null;
        }
        String rawText;
        if (bodyObj instanceof String s) {
            if (s.isBlank()) {
                return null;
            }
            rawText = STRICT.resolve(s, ctx);
        } else if (bodyObj instanceof Map<?, ?> || bodyObj instanceof List<?>) {
            // 兼容误写成对象的旧草稿：序列化后仍按 raw 发出，不做 kind=json 解析
            rawText = STRICT.resolve(String.valueOf(bodyObj), ctx);
        } else {
            String s = String.valueOf(bodyObj);
            if (s.isBlank()) {
                return null;
            }
            rawText = STRICT.resolve(s, ctx);
        }
        if (rawText == null || rawText.isBlank()) {
            return null;
        }
        if (!hasHeader(headers, "Content-Type")) {
            throw new FlowExecutionException(FlowErrorCode.TF_STEP_ERROR,
                    "外联 HTTP 有请求体但缺少 Content-Type，请在 requestValue.headers 中显式配置");
        }
        DebugHttpForwardParams.DebugBodySpec spec = new DebugHttpForwardParams.DebugBodySpec();
        spec.setKind("raw");
        spec.setRaw(rawText);
        spec.setContentType(headers.get(findHeaderKey(headers, "Content-Type")));
        return spec;
    }

    private static Integer resolveTimeout(Map<String, Object> nodeData) {
        Object ms = nodeData.get("timeoutMs");
        if (ms instanceof Number n) {
            return n.intValue();
        }
        if (ms != null) {
            try {
                return Integer.parseInt(String.valueOf(ms));
            } catch (NumberFormatException ignored) {
                return 30000;
            }
        }
        return 30000;
    }

    private static List<DebugHttpForwardParams.HeaderPair> toHeaderPairs(Map<String, String> headers) {
        List<DebugHttpForwardParams.HeaderPair> pairs = new ArrayList<>();
        for (Map.Entry<String, String> e : headers.entrySet()) {
            pairs.add(new DebugHttpForwardParams.HeaderPair(e.getKey(), e.getValue()));
        }
        return pairs;
    }

    private static boolean hasHeader(Map<String, String> headers, String name) {
        return findHeaderKey(headers, name) != null;
    }

    private static String findHeaderKey(Map<String, String> headers, String name) {
        if (headers == null || name == null) {
            return null;
        }
        for (String key : headers.keySet()) {
            if (key != null && key.equalsIgnoreCase(name)) {
                return key;
            }
        }
        return null;
    }

    /** 外联组包结果：转发参数 + 步骤报告请求快照 */
    @Getter
    public static class BuiltHttpRequest {
        private final DebugHttpForwardParams forwardParams;
        private final String method;
        private final String url;
        private final Map<String, Object> requestSnapshot;

        public BuiltHttpRequest(DebugHttpForwardParams forwardParams, String method, String url,
                                Map<String, Object> requestSnapshot) {
            this.forwardParams = forwardParams;
            this.method = method;
            this.url = url;
            this.requestSnapshot = requestSnapshot;
        }
    }
}
