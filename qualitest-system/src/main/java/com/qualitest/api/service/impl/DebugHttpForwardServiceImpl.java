package com.qualitest.api.service.impl;

import cn.hutool.json.JSONUtil;
import com.qualitest.api.params.DebugHttpForwardParams;
import com.qualitest.api.params.DebugHttpForwardParams.DebugBodySpec;
import com.qualitest.api.params.DebugHttpForwardParams.HeaderPair;
import com.qualitest.api.params.DebugHttpWirePackParams;
import com.qualitest.api.result.DebugHttpForwardResult;
import com.qualitest.api.result.DebugHttpWirePackResult;
import com.qualitest.api.service.IDebugHttpForwardService;
import com.qualitest.flow.http.HttpBodyPacker;
import com.qualitest.flow.http.HttpWirePacker;
import com.qualitest.api.util.HttpEgressAllowlist;
import com.qualitest.api.util.MediaContentTypes;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.cert.X509Certificate;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 通过 Java HttpClient 将调试请求转发至被测 URL，并提供调试台装箱。
 * <p>
 * 转发前校验目标 URL（协议、主机，以及可选的出口白名单）。
 * 鉴权头由调试台在发送前写好，这里不再按项目配置补头。
 * 装箱只拼 URL、请求头和可序列化正文，不真正发出请求。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DebugHttpForwardServiceImpl implements IDebugHttpForwardService {

    private static final int DEFAULT_TIMEOUT_MS = 60_000;
    private static final int MAX_RESPONSE_BYTES = 8 * 1024 * 1024;
    private static final int MAX_FILE_BYTES = 2 * 1024 * 1024;

    private static final Set<String> HOP_BY_HOP = Set.of(
            "connection", "transfer-encoding", "host", "content-length",
            "keep-alive", "proxy-connection", "te", "trailer", "upgrade"
    );

    /** HTTP 出站目标校验（协议 / 主机 / 可选白名单） */
    private final HttpEgressAllowlist httpEgressAllowlist;

    /**
     * 转发调试 HTTP 请求。
     * <p>
     * 目标 URL 未通过出口校验时返回策略错误，不发起网络请求。
     */
    @Override
    public DebugHttpForwardResult forward(DebugHttpForwardParams params) {
        if (params == null) {
            return DebugHttpForwardResult.policyError("请求体不能为空");
        }
        // 协议、主机及可选 host:port 白名单
        String policyError = httpEgressAllowlist.check(params.getUrl());
        if (policyError != null) {
            return DebugHttpForwardResult.policyError(policyError);
        }

        String method = params.getMethod() != null
                ? params.getMethod().trim().toUpperCase(Locale.ROOT)
                : "GET";
        int timeoutMs = params.getTimeoutMs() != null && params.getTimeoutMs() > 0
                ? params.getTimeoutMs()
                : DEFAULT_TIMEOUT_MS;
        boolean followRedirects = params.getFollowRedirects() == null || params.getFollowRedirects();
        boolean allowInsecureTls = Boolean.TRUE.equals(params.getAllowInsecureTls());

        try {
            HttpClient client = buildClient(timeoutMs, followRedirects, allowInsecureTls);
            HttpRequest request = buildRequest(params, method);
            HttpResponse<byte[]> response = client.send(request, HttpResponse.BodyHandlers.ofByteArray());
            return buildSuccessResult(response);
        } catch (java.net.http.HttpTimeoutException e) {
            log.debug("debug forward timeout correlationId={}", params.getCorrelationId(), e);
            return DebugHttpForwardResult.forwardError(e.getMessage(), "TIMEOUT", null);
        } catch (javax.net.ssl.SSLException e) {
            return DebugHttpForwardResult.forwardError(e.getMessage(), "TLS", null);
        } catch (java.net.UnknownHostException e) {
            return DebugHttpForwardResult.forwardError(e.getMessage(), "DNS", null);
        } catch (IOException e) {
            String msg = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
            String code = classifyIo(msg);
            return DebugHttpForwardResult.forwardError(msg, code, null);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return DebugHttpForwardResult.forwardError("请求已中断", "UNKNOWN", null);
        } catch (IllegalArgumentException e) {
            return DebugHttpForwardResult.policyError(e.getMessage());
        } catch (Exception e) {
            log.warn("debug forward failed correlationId={}", params.getCorrelationId(), e);
            return DebugHttpForwardResult.forwardError(
                    e.getMessage() != null ? e.getMessage() : "转发失败",
                    "UNKNOWN",
                    null);
        }
    }

    private static String classifyIo(String msg) {
        String lower = msg.toLowerCase(Locale.ROOT);
        if (lower.contains("timeout") || lower.contains("timed out")) {
            return "TIMEOUT";
        }
        if (lower.contains("certificate") || lower.contains("ssl") || lower.contains("tls")) {
            return "TLS";
        }
        if (lower.contains("unknown host") || lower.contains("nodename")) {
            return "DNS";
        }
        return "NETWORK";
    }

    private HttpClient buildClient(int timeoutMs, boolean followRedirects, boolean allowInsecureTls)
            throws Exception {
        HttpClient.Builder builder = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(timeoutMs))
                .followRedirects(followRedirects ? HttpClient.Redirect.NORMAL : HttpClient.Redirect.NEVER);
        if (allowInsecureTls) {
            TrustManager[] trustAll = new TrustManager[]{
                    new X509TrustManager() {
                        @Override
                        public void checkClientTrusted(X509Certificate[] chain, String authType) {
                        }

                        @Override
                        public void checkServerTrusted(X509Certificate[] chain, String authType) {
                        }

                        @Override
                        public X509Certificate[] getAcceptedIssuers() {
                            return new X509Certificate[0];
                        }
                    }
            };
            SSLContext ssl = SSLContext.getInstance("TLS");
            ssl.init(null, trustAll, new java.security.SecureRandom());
            builder.sslContext(ssl);
        }
        return builder.build();
    }

    private HttpRequest buildRequest(DebugHttpForwardParams params, String method) throws Exception {
        Map<String, String> headers = pairsToMap(params.getHeaders());
        stripHopByHop(headers);

        HttpRequest.Builder req = HttpRequest.newBuilder()
                .uri(URI.create(params.getUrl().trim()))
                .timeout(Duration.ofMillis(
                        params.getTimeoutMs() != null && params.getTimeoutMs() > 0
                                ? params.getTimeoutMs()
                                : DEFAULT_TIMEOUT_MS));

        BodyPublishResult bodyResult = buildBodyPublisher(params.getBody(), method, headers);
        if (bodyResult.contentType != null && !hasHeader(headers, "content-type")) {
            headers.put("Content-Type", bodyResult.contentType);
        }
        headers.forEach((k, v) -> {
            if (k != null && v != null) {
                req.header(k, v);
            }
        });

        String m = method;
        if ("GET".equals(m) || "HEAD".equals(m)) {
            req.method(m, HttpRequest.BodyPublishers.noBody());
        } else if (bodyResult.publisher != null) {
            req.method(m, bodyResult.publisher);
        } else {
            req.method(m, HttpRequest.BodyPublishers.noBody());
        }
        return req.build();
    }

    private static boolean hasHeader(Map<String, String> headers, String name) {
        return getHeaderIgnoreCase(headers, name, null) != null;
    }

    private static String getHeaderIgnoreCase(Map<String, String> headers, String name, String defaultValue) {
        if (headers == null || name == null) {
            return defaultValue;
        }
        for (Map.Entry<String, String> e : headers.entrySet()) {
            if (e.getKey() != null && e.getKey().equalsIgnoreCase(name)) {
                return e.getValue() != null ? e.getValue() : defaultValue;
            }
        }
        return defaultValue;
    }

    private record BodyPublishResult(HttpRequest.BodyPublisher publisher, String contentType) {
    }

    /**
     * 调试台拼 URL、请求头和可序列化正文。不替换 {{…}}。
     * form-data 文件与 binary 仍由浏览器组。
     */
    @Override
    public DebugHttpWirePackResult packWire(DebugHttpWirePackParams params) {
        DebugHttpWirePackParams body = params == null ? new DebugHttpWirePackParams() : params;
        HttpWirePacker.PackedHttpWire packed = HttpWirePacker.pack(
                body.getBaseUrl(),
                body.getApiPath(),
                toWireRows(body.getPathParams()),
                toWireRows(body.getQueryParams()),
                body.getHeaders(),
                toWireRows(body.getCookieRows()),
                true);
        Map<String, String> headers = packed.headers();
        HttpBodyPacker.PackedBody packedBody = HttpBodyPacker.pack(
                body.getMethod(),
                body.getBodyMode(),
                body.getJsonBody(),
                toWireRows(body.getUrlencodedRows()),
                body.getTextBody(),
                true);
        HttpBodyPacker.putDefaultContentType(headers, packedBody);
        DebugHttpWirePackResult result = new DebugHttpWirePackResult();
        result.setFullUrl(packed.fullUrl());
        result.setHeaders(headers);
        if (packedBody != null) {
            result.setBodyRaw(packedBody.raw());
            result.setBodyKind(packedBody.kind());
        }
        return result;
    }

    /**
     * 得到 urlencoded 实际发送字符串。
     * 已有非空 raw 则直接用；否则把 fields 编成 name=value&…（UTF-8 百分号，空格为 +）。
     * fields 与 raw 都空时返回空串。
     *
     * @param spec 请求体规格（kind=urlencoded）
     * @return 可写入 HTTP 实体的表单字符串
     */
    static String resolveUrlencodedRaw(DebugBodySpec spec) {
        if (spec.getRaw() != null && !spec.getRaw().isBlank()) {
            return spec.getRaw();
        }
        List<List<String>> fields = spec.getFields();
        if (fields == null || fields.isEmpty()) {
            return "";
        }
        List<Map<String, Object>> rows = new ArrayList<>();
        for (List<String> pair : fields) {
            if (pair == null || pair.isEmpty() || pair.get(0) == null || pair.get(0).isBlank()) {
                continue;
            }
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("name", pair.get(0));
            row.put("value", pair.size() > 1 && pair.get(1) != null ? pair.get(1) : "");
            rows.add(row);
        }
        return HttpBodyPacker.pack("POST", "x-www-form-urlencoded", null, rows, null, false).raw();
    }

    /** 把装箱入参里的 name/value 行转成组包用的 Map 行，并保留是否启用。 */
    private static List<Map<String, Object>> toWireRows(List<DebugHttpWirePackParams.Row> rows) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (rows == null) {
            return out;
        }
        for (DebugHttpWirePackParams.Row row : rows) {
            if (row == null) {
                continue;
            }
            Map<String, Object> map = new LinkedHashMap<>();
            map.put("name", row.getName());
            map.put("value", row.getValue());
            if (row.getEnabled() != null) {
                map.put("_enabled", row.getEnabled());
            }
            out.add(map);
        }
        return out;
    }

    /**
     * 按 body.kind 生成 HttpClient 的 BodyPublisher 与 Content-Type。
     * GET/HEAD、无 body、kind=none 时不发实体。
     */
    private BodyPublishResult buildBodyPublisher(DebugBodySpec spec, String method, Map<String, String> headers) {
        if ("GET".equals(method) || "HEAD".equals(method)) {
            return new BodyPublishResult(null, null);
        }
        if (spec == null || spec.getKind() == null || "none".equalsIgnoreCase(spec.getKind())) {
            return new BodyPublishResult(null, null);
        }
        String kind = spec.getKind().toLowerCase(Locale.ROOT);
        return switch (kind) {
            case "raw" -> new BodyPublishResult(
                    HttpRequest.BodyPublishers.ofString(spec.getRaw() != null ? spec.getRaw() : ""),
                    getHeaderIgnoreCase(headers, "Content-Type", "text/plain"));
            case "urlencoded" -> new BodyPublishResult(
                    // fields 编成表单串再发出；仅有 fields、无 raw 时也必须非空
                    HttpRequest.BodyPublishers.ofString(resolveUrlencodedRaw(spec), StandardCharsets.UTF_8),
                    "application/x-www-form-urlencoded");
            case "json" -> {
                String json = spec.getJson() != null
                        ? JSONUtil.toJsonStr(spec.getJson())
                        : (spec.getRaw() != null ? spec.getRaw() : "{}");
                yield new BodyPublishResult(
                        HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8),
                        "application/json");
            }
            case "formdata" -> buildMultipart(spec);
            case "binary" -> {
                String b64 = spec.getRaw() != null ? spec.getRaw() : "";
                byte[] bytes = b64.isBlank() ? new byte[0] : Base64.getDecoder().decode(b64.trim());
                if (bytes.length > MAX_FILE_BYTES) {
                    throw new IllegalArgumentException(
                            "二进制请求体超过 " + (MAX_FILE_BYTES / 1024 / 1024) + "MB 限制");
                }
                String ct = spec.getContentType() != null && !spec.getContentType().isBlank()
                        ? spec.getContentType()
                        : getHeaderIgnoreCase(headers, "Content-Type", "application/octet-stream");
                yield new BodyPublishResult(HttpRequest.BodyPublishers.ofByteArray(bytes), ct);
            }
            default -> new BodyPublishResult(
                    HttpRequest.BodyPublishers.ofString(spec.getRaw() != null ? spec.getRaw() : ""),
                    null);
        };
    }

    private BodyPublishResult buildMultipart(DebugBodySpec spec) {
        String boundary = "qualitest-" + System.currentTimeMillis();
        var parts = new java.util.ArrayList<byte[]>();

        if (spec.getFields() != null) {
            for (List<String> pair : spec.getFields()) {
                if (pair == null || pair.isEmpty()) {
                    continue;
                }
                String name = pair.get(0);
                String value = pair.size() > 1 ? pair.get(1) : "";
                parts.add(formFieldPart(boundary, name, value != null ? value : ""));
            }
        }
        if (spec.getFiles() != null) {
            for (DebugBodySpec.FormFile f : spec.getFiles()) {
                if (f == null || f.getName() == null) {
                    continue;
                }
                byte[] data = decodeFile(f);
                String fileName = f.getFileName() != null ? f.getFileName() : "file";
                String ct = f.getContentType() != null && !f.getContentType().isBlank()
                        ? f.getContentType()
                        : "application/octet-stream";
                parts.add(filePart(boundary, f.getName(), fileName, ct, data));
            }
        }

        byte[] body = joinMultipart(boundary, parts);
        return new BodyPublishResult(
                HttpRequest.BodyPublishers.ofByteArray(body),
                "multipart/form-data; boundary=" + boundary);
    }

    private byte[] decodeFile(DebugBodySpec.FormFile f) {
        if (f.getBase64() == null || f.getBase64().isBlank()) {
            return new byte[0];
        }
        byte[] data = Base64.getDecoder().decode(f.getBase64().trim());
        if (data.length > MAX_FILE_BYTES) {
            throw new IllegalArgumentException(
                    "文件字段 " + f.getName() + " 超过 " + (MAX_FILE_BYTES / 1024 / 1024) + "MB 限制");
        }
        return data;
    }

    private static byte[] formFieldPart(String boundary, String name, String value) {
        String part = "--" + boundary + "\r\n"
                + "Content-Disposition: form-data; name=\"" + escapeQuotes(name) + "\"\r\n\r\n"
                + value + "\r\n";
        return part.getBytes(StandardCharsets.UTF_8);
    }

    private static byte[] filePart(String boundary, String name, String fileName, String contentType, byte[] data) {
        String header = "--" + boundary + "\r\n"
                + "Content-Disposition: form-data; name=\"" + escapeQuotes(name)
                + "\"; filename=\"" + escapeQuotes(fileName) + "\"\r\n"
                + "Content-Type: " + contentType + "\r\n\r\n";
        byte[] headerBytes = header.getBytes(StandardCharsets.UTF_8);
        byte[] tail = "\r\n".getBytes(StandardCharsets.UTF_8);
        byte[] out = new byte[headerBytes.length + data.length + tail.length];
        System.arraycopy(headerBytes, 0, out, 0, headerBytes.length);
        System.arraycopy(data, 0, out, headerBytes.length, data.length);
        System.arraycopy(tail, 0, out, headerBytes.length + data.length, tail.length);
        return out;
    }

    private static String escapeQuotes(String s) {
        return s.replace("\"", "\\\"");
    }

    private static byte[] joinMultipart(String boundary, List<byte[]> parts) {
        byte[] end = ("--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8);
        int len = end.length;
        for (byte[] p : parts) {
            len += p.length;
        }
        byte[] out = new byte[len];
        int off = 0;
        for (byte[] p : parts) {
            System.arraycopy(p, 0, out, off, p.length);
            off += p.length;
        }
        System.arraycopy(end, 0, out, off, end.length);
        return out;
    }

    /**
     * 组装成功转发结果：按 Content-Type 区分文本与媒体，媒体填 bodyBase64。
     */
    private DebugHttpForwardResult buildSuccessResult(HttpResponse<byte[]> response) {
        byte[] bytes = response.body() != null ? response.body() : new byte[0];
        boolean truncated = bytes.length > MAX_RESPONSE_BYTES;
        byte[] slice = truncated ? java.util.Arrays.copyOf(bytes, MAX_RESPONSE_BYTES) : bytes;

        String contentType = response.headers().firstValue("content-type").orElse("");
        BodyPreview preview = decodeBodyPreview(slice, contentType, bytes.length);
        String bodyText = preview.bodyText();
        if (truncated) {
            bodyText = bodyText + "\n\n… 响应体已截断（>" + MAX_RESPONSE_BYTES + " 字节）";
        }

        Map<String, String> respHeaders = new LinkedHashMap<>();
        response.headers().map().forEach((k, values) -> {
            if (k == null || isHopByHop(k)) {
                return;
            }
            String v = values != null && !values.isEmpty()
                    ? values.stream().collect(Collectors.joining(", "))
                    : "";
            respHeaders.put(k, v);
        });

        return DebugHttpForwardResult.success(
                response.statusCode(),
                "",
                respHeaders,
                bodyText,
                preview.bodyEncoding(),
                preview.bodyBase64());
    }

    /** 解码后的响应体预览：文本原文，或媒体短提示 + Base64 */
    private record BodyPreview(String bodyText, String bodyEncoding, String bodyBase64) {
    }

    /**
     * 按 Content-Type 解码响应体切片。
     * 媒体类型：bodyText 为短提示，bodyEncoding=base64，填充 bodyBase64；
     * 其它：UTF-8 文本，bodyEncoding=text。
     *
     * @param originalLength 截断前的完整字节数（用于提示文案）
     */
    private static BodyPreview decodeBodyPreview(byte[] buf, String contentType, int originalLength) {
        String mime = MediaContentTypes.mediaMime(contentType);
        if (mime != null) {
            String b64 = Base64.getEncoder().encodeToString(buf);
            String hint = "[binary " + mime + " · " + originalLength + " bytes]";
            return new BodyPreview(hint, DebugHttpForwardResult.BODY_ENCODING_BASE64, b64);
        }
        return new BodyPreview(
                new String(buf, StandardCharsets.UTF_8),
                DebugHttpForwardResult.BODY_ENCODING_TEXT,
                null);
    }

    private static Map<String, String> pairsToMap(List<HeaderPair> pairs) {
        Map<String, String> map = new LinkedHashMap<>();
        if (pairs == null) {
            return map;
        }
        for (HeaderPair p : pairs) {
            if (p != null && p.getName() != null && !p.getName().isBlank()) {
                map.put(p.getName(), p.getValue() != null ? p.getValue() : "");
            }
        }
        return map;
    }

    private static void stripHopByHop(Map<String, String> headers) {
        headers.keySet().removeIf(k -> k != null && isHopByHop(k));
    }

    private static boolean isHopByHop(String name) {
        return HOP_BY_HOP.contains(name.toLowerCase(Locale.ROOT));
    }
}
