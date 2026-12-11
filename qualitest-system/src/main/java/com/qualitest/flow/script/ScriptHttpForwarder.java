package com.qualitest.flow.script;

import com.qualitest.api.params.DebugHttpForwardParams;
import com.qualitest.api.result.DebugHttpForwardResult;
import com.qualitest.api.service.IDebugHttpForwardService;
import com.qualitest.flow.context.FlowRunContext;
import com.qualitest.flow.http.ExternalHttpRequestBuilder;
import com.qualitest.flow.http.RequestValueSupport;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Script 节点 {@code ctx.http(options)} 的 HTTP 转发实现。
 * <p>
 * 将 options 转为外联节点 data 并转发；占位符严格解析。
 * 出站前会校验外联 URL 协议/主机，以及转发层出口白名单（若已开启）。
 */
public final class ScriptHttpForwarder {

    private ScriptHttpForwarder() {
    }

    /**
     * @param opts {@code { method, url, headers?, body?, timeoutMs? }}
     * @return {@code { ok, status, headers, body, durationMs, error? }}
     */
    public static Map<String, Object> forward(
            FlowRunContext ctx,
            Map<String, Object> opts,
            IDebugHttpForwardService forwardService
    ) {
        if (forwardService == null) {
            throw new IllegalStateException("ctx.http 不可用");
        }
        if (ctx != null && !ctx.isExternalHttpPermitted()) {
            throw new IllegalStateException("无测试流外联 HTTP 权限（flow:external），不能使用 ctx.http");
        }
        if (opts == null || opts.isEmpty()) {
            throw new IllegalArgumentException("ctx.http 参数不能为空");
        }
        Object urlObj = opts.get("url");
        if (urlObj == null || String.valueOf(urlObj).isBlank()) {
            throw new IllegalArgumentException("ctx.http 缺少 url");
        }
        String method = opts.get("method") != null
                ? String.valueOf(opts.get("method")).trim().toUpperCase(Locale.ROOT)
                : "GET";

        Map<String, Object> headerMap = toHeaderMap(opts.get("headers"));
        Map<String, Object> requestValue = new LinkedHashMap<>();
        if (!headerMap.isEmpty()) {
            requestValue.put(RequestValueSupport.KEY_HEADERS, headerMap);
        }
        Object body = opts.get("body");
        if (body != null && !String.valueOf(body).isBlank()) {
            String bodyText = body instanceof String s ? s : ScriptValueConverter.jsonStringify(
                    ScriptValueConverter.fromGuest(body));
            requestValue.put(RequestValueSupport.KEY_BODY, bodyText);
            if (!hasContentType(headerMap)) {
                headerMap = new LinkedHashMap<>(headerMap);
                headerMap.put("Content-Type", "application/json");
                requestValue.put(RequestValueSupport.KEY_HEADERS, headerMap);
            }
        }

        Map<String, Object> nodeData = new LinkedHashMap<>();
        nodeData.put("url", String.valueOf(urlObj).trim());
        nodeData.put("method", method);
        if (!requestValue.isEmpty()) {
            nodeData.put(RequestValueSupport.NODE_KEY, requestValue);
        }
        Object timeoutMs = opts.get("timeoutMs");
        if (timeoutMs != null) {
            nodeData.put("timeoutMs", timeoutMs);
        }

        com.qualitest.flow.http.BuiltHttpRequest built = ExternalHttpRequestBuilder.build(ctx, nodeData);
        long t0 = System.currentTimeMillis();
        DebugHttpForwardResult result = forwardService.forward(built.getForwardParams());
        long durationMs = System.currentTimeMillis() - t0;

        int status = result.getStatus() != null ? result.getStatus() : 0;
        boolean ok = result.getError() == null && status >= 200 && status < 300;

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("ok", ok);
        response.put("status", status);
        response.put("headers", result.getResponseHeaders() != null ? result.getResponseHeaders() : Map.of());
        response.put("body", result.getBodyText() != null ? result.getBodyText() : "");
        response.put("durationMs", durationMs);
        if (result.getError() != null) {
            response.put("error", result.getError());
        }
        return response;
    }

    private static Map<String, Object> toHeaderMap(Object headersObj) {
        if (!(headersObj instanceof Map<?, ?> headerMap) || headerMap.isEmpty()) {
            return Map.of();
        }
        Map<String, Object> out = new LinkedHashMap<>();
        for (Map.Entry<?, ?> entry : headerMap.entrySet()) {
            if (entry.getKey() == null) {
                continue;
            }
            out.put(String.valueOf(entry.getKey()),
                    entry.getValue() != null ? String.valueOf(entry.getValue()) : "");
        }
        return out;
    }

    private static boolean hasContentType(Map<String, Object> headers) {
        for (String key : headers.keySet()) {
            if (key != null && "Content-Type".equalsIgnoreCase(key)) {
                return true;
            }
        }
        return false;
    }
}