package com.qualitest.flow.http;

import com.qualitest.api.params.DebugHttpForwardParams;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * HTTP 请求组包公共辅助：超时解析、请求头查找/转换、转发参数与快照组装。
 */
final class HttpRequestBuildSupport {

    private static final int DEFAULT_TIMEOUT_MS = 30000;

    private HttpRequestBuildSupport() {
    }

    static BuiltHttpRequest assembleBuiltRequest(
            String method,
            String fullUrl,
            Map<String, String> headers,
            DebugHttpForwardParams.DebugBodySpec bodySpec,
            Map<String, Object> nodeData) {
        Integer timeoutMs = resolveTimeout(nodeData);

        DebugHttpForwardParams params = DebugHttpForwardParams.builder()
                .method(method)
                .url(fullUrl)
                .headers(toHeaderPairs(headers))
                .timeoutMs(timeoutMs)
                .followRedirects(true)
                .allowInsecureTls(false)
                .body(bodySpec)
                .build();

        Map<String, Object> requestSnapshot = new LinkedHashMap<>();
        requestSnapshot.put("method", method);
        requestSnapshot.put("url", fullUrl);
        requestSnapshot.put("headers", new LinkedHashMap<>(headers));
        if (bodySpec != null) {
            requestSnapshot.put("body", bodySpec);
        }

        return new BuiltHttpRequest(params, method, fullUrl, requestSnapshot);
    }

    static Integer resolveTimeout(Map<String, Object> nodeData) {
        Object ms = nodeData != null ? nodeData.get("timeoutMs") : null;
        if (ms instanceof Number n) {
            return n.intValue();
        }
        if (ms != null) {
            try {
                return Integer.parseInt(String.valueOf(ms));
            } catch (NumberFormatException ignored) {
                return DEFAULT_TIMEOUT_MS;
            }
        }
        return DEFAULT_TIMEOUT_MS;
    }

    static List<DebugHttpForwardParams.HeaderPair> toHeaderPairs(Map<String, String> headers) {
        List<DebugHttpForwardParams.HeaderPair> pairs = new ArrayList<>();
        if (headers == null) {
            return pairs;
        }
        for (Map.Entry<String, String> e : headers.entrySet()) {
            pairs.add(new DebugHttpForwardParams.HeaderPair(e.getKey(), e.getValue()));
        }
        return pairs;
    }

    static boolean hasHeader(Map<String, String> headers, String name) {
        return findHeaderKey(headers, name) != null;
    }

    static String findHeaderKey(Map<String, String> headers, String name) {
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
}
