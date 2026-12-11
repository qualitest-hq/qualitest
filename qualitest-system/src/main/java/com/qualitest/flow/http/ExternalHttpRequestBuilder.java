package com.qualitest.flow.http;

import com.alibaba.fastjson2.JSONObject;
import com.qualitest.api.params.DebugHttpForwardParams;
import com.qualitest.flow.context.FlowRunContext;
import com.qualitest.flow.context.PlaceholderResolver;
import com.qualitest.flow.exception.FlowErrorCode;
import com.qualitest.flow.exception.FlowExecutionException;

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

        return HttpRequestBuildSupport.assembleBuiltRequest(method, resolvedUrl, headers, bodySpec, nodeData);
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
        Object cookiesObj = requestValue.get(RequestValueSupport.KEY_COOKIES);
        if (cookiesObj instanceof Map<?, ?> cookieMap && !cookieMap.isEmpty()) {
            List<Map<String, Object>> cookieRows = new ArrayList<>();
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
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("_enabled", true);
                row.put("name", name);
                row.put("value", value);
                cookieRows.add(row);
            }
            HttpWirePacker.appendCookieRows(headers, cookieRows);
        }
        return headers;
    }

    /** 将 requestValue.query 解析占位符并按标准查询串规则编码后追加到 URL。 */
    private static String appendQuery(String url, JSONObject requestValue, FlowRunContext ctx) {
        Object queryObj = requestValue.get(RequestValueSupport.KEY_QUERY);
        if (!(queryObj instanceof Map<?, ?> queryMap) || queryMap.isEmpty()) {
            return url;
        }
        List<Map<String, Object>> queryRows = new ArrayList<>();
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
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("_enabled", true);
            row.put("name", name);
            row.put("value", value);
            queryRows.add(row);
        }
        String qs = HttpWirePacker.buildQueryString(queryRows);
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
        if (!(bodyObj instanceof String s)) {
            throw new FlowExecutionException(FlowErrorCode.TF_STEP_ERROR,
                    "外联 HTTP requestValue.body 须为字符串（签名场景原样发送），勿传对象/数组");
        }
        if (s.isBlank()) {
            return null;
        }
        String rawText = STRICT.resolve(s, ctx);
        if (rawText == null || rawText.isBlank()) {
            return null;
        }
        if (!HttpRequestBuildSupport.hasHeader(headers, "Content-Type")) {
            throw new FlowExecutionException(FlowErrorCode.TF_STEP_ERROR,
                    "外联 HTTP 有请求体但缺少 Content-Type，请在 requestValue.headers 中显式配置");
        }
        DebugHttpForwardParams.DebugBodySpec spec = new DebugHttpForwardParams.DebugBodySpec();
        spec.setKind("raw");
        spec.setRaw(rawText);
        spec.setContentType(headers.get(HttpRequestBuildSupport.findHeaderKey(headers, "Content-Type")));
        return spec;
    }
}
