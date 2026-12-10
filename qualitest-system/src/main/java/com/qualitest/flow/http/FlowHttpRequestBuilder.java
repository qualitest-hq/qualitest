package com.qualitest.flow.http;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.qualitest.api.params.DebugHttpForwardParams;
import com.qualitest.project.auth.AuthHeaderResolver;
import com.qualitest.common.config.QualitestConfig;
import com.qualitest.common.utils.file.FileUtils;
import com.qualitest.flow.context.EnvUrlSupport;
import com.qualitest.flow.context.FlowRunContext;
import com.qualitest.flow.context.PlaceholderResolver;
import com.qualitest.flow.exception.FlowErrorCode;
import com.qualitest.flow.exception.FlowExecutionException;
import com.qualitest.project.domain.TestProjectApi;
import com.qualitest.project.support.TestProjectApiEffectiveConfigResolver;
import lombok.Getter;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 项目 HTTP 节点（type=http）请求组装：解析占位符后产出 {@link com.qualitest.api.params.DebugHttpForwardParams}。
 * <p>
 * URL = env.baseUrl + 所绑 API 的 apiPath；
 * 方法只读接口 request_config.method，空则 GET。路径只读接口 apiPath。
 * 请求头、query、path、正文来自节点 data.requestValue（未写则为空，不回落接口试填）。
 * 定义上的 body.json.example 不作为发出正文；JSON 正文读节点试填值里的 body。
 * <p>
 * 外联 HTTP 见 {@link ExternalHttpRequestBuilder}。
 * 正式跑流：{{…}} 未定义则失败。先替换各字段，再交给 {@link HttpWirePacker} 拼 URL 和请求头。
 */
public final class FlowHttpRequestBuilder {

    /** 正式 Run：未定义占位符抛错 */
    private static final PlaceholderResolver STRICT = PlaceholderResolver.strict();

    private FlowHttpRequestBuilder() {
    }

    /**
     * 绑定 testProjectApiId，合并 API 资产定义。
     */
    public static BuiltHttpRequest buildFromProject(FlowRunContext ctx, TestProjectApi api, Map<String, Object> nodeData) {
        if (nodeData == null) {
            nodeData = Map.of();
        }
        Object apiIdObj = nodeData.get("testProjectApiId");
        if (apiIdObj == null || String.valueOf(apiIdObj).isBlank()) {
            throw new FlowExecutionException(FlowErrorCode.TF_HTTP_UNBOUND, "未绑定 testProjectApiId");
        }

        TestProjectApiEffectiveConfigResolver.RunHttpOverlay issued =
                TestProjectApiEffectiveConfigResolver.resolveRunOverlay(api, nodeData);
        JSONObject requestConfig = issued.requestConfig();
        JSONObject nodeRequestValue = issued.requestValue();
        String method = resolveMethod(requestConfig);
        String apiPath = resolveApiPath(api);

        String baseUrl = EnvUrlSupport.ensureHttpSchemeForRequest(
                String.valueOf(ctx.getEnv().getOrDefault("baseUrl", ""))
        ).replaceAll("/$", "");
        if (baseUrl.isBlank()) {
            throw new FlowExecutionException(FlowErrorCode.TF_STEP_ERROR, "环境 baseUrl 未配置");
        }

        // 占位符已替换。URL 与请求头交给 HttpWirePacker。Cookie 已合进请求头，这里不再传 Cookie 行。
        HttpWirePacker.PackedHttpWire packed = HttpWirePacker.pack(
                baseUrl,
                apiPath,
                resolveRows(requestConfig.getJSONArray("pathParams"), ctx),
                resolveRows(requestConfig.getJSONArray("queryParams"), ctx),
                mergeHeaders(api, nodeRequestValue, ctx),
                List.of());
        String fullUrl = packed.fullUrl();
        Map<String, String> headers = packed.headers();
        DebugHttpForwardParams.DebugBodySpec bodySpec =
                buildBody(requestConfig, method, ctx, headers, issued.bodyBucket());

        return assembleBuiltRequest(method, fullUrl, headers, bodySpec, nodeData);
    }

    private static BuiltHttpRequest assembleBuiltRequest(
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

    /** 方法只读接口 request_config.method。空则 GET。 */
    private static String resolveMethod(JSONObject requestConfig) {
        String method = requestConfig == null ? null : requestConfig.getString("method");
        if (method == null || method.isBlank()) {
            return "GET";
        }
        return method.trim().toUpperCase();
    }

    /** 路径取所绑接口的 apiPath，并补上前导斜杠。节点上的路径不参与。 */
    private static String resolveApiPath(TestProjectApi api) {
        return HttpWirePacker.normalizePath(api != null ? api.getApiPath() : null);
    }

    /** 按严格规则替换参数行上的 {{…}}。未定义则失败。替换后再拼 URL。 */
    private static List<Map<String, Object>> resolveRows(JSONArray rows, FlowRunContext ctx) {
        List<Map<String, Object>> resolved = new ArrayList<>();
        if (rows == null) {
            return resolved;
        }
        for (int i = 0; i < rows.size(); i++) {
            JSONObject row = rows.getJSONObject(i);
            if (row == null) {
                continue;
            }
            Object raw = row.get("value");
            String val = STRICT.resolve(raw == null ? "" : String.valueOf(raw), ctx);
            Map<String, Object> copy = new LinkedHashMap<>();
            copy.put("name", row.getString("name"));
            copy.put("value", val);
            if (row.containsKey("_enabled")) {
                copy.put("_enabled", row.get("_enabled"));
            }
            resolved.add(copy);
        }
        return resolved;
    }

    private static Map<String, String> mergeHeaders(TestProjectApi api, JSONObject nodeRequestValue, FlowRunContext ctx) {
        Map<String, String> headers = new LinkedHashMap<>();
        String authJson = resolveRunAuthConfigJson(api, nodeRequestValue);
        if (api != null && ctx != null && authJson != null && !authJson.isBlank()) {
            AuthHeaderResolver.ResolvedAuthHeader resolved = AuthHeaderResolver.resolve(
                    authJson,
                    ctx.getProjectAuthConfig(),
                    resolveApiPath(api));
            AuthHeaderResolver.putResolvedHeader(headers, resolved, template ->
                    STRICT.resolve(template == null ? "" : template, ctx));
        }
        if (nodeRequestValue != null) {
            appendBucketAsHeaders(headers, nodeRequestValue.getJSONObject(RequestValueSupport.KEY_HEADERS), ctx);
            appendBucketAsCookieHeader(headers, nodeRequestValue.getJSONObject(RequestValueSupport.KEY_COOKIES), ctx);
        }
        return headers;
    }

    /** 跑流鉴权：节点 requestValue.auth 非空优先，否则接口 authConfig。 */
    private static String resolveRunAuthConfigJson(TestProjectApi api, JSONObject nodeRequestValue) {
        if (nodeRequestValue != null) {
            Object authBucket = nodeRequestValue.get(RequestValueSupport.KEY_AUTH);
            if (authBucket instanceof JSONObject jo && !jo.isEmpty()) {
                return jo.toJSONString();
            }
            if (authBucket instanceof Map<?, ?> map && !map.isEmpty()) {
                return JSON.toJSONString(map);
            }
        }
        return api != null ? api.getAuthConfig() : null;
    }

    private static void appendBucketAsHeaders(
            Map<String, String> headers, JSONObject bucket, FlowRunContext ctx) {
        if (bucket == null || bucket.isEmpty()) {
            return;
        }
        for (String key : bucket.keySet()) {
            if (key == null || key.isBlank()) {
                continue;
            }
            Object raw = bucket.get(key);
            String val = STRICT.resolve(raw == null ? "" : String.valueOf(raw), ctx);
            putHeaderCaseInsensitive(headers, key.trim(), val);
        }
    }

    /** 同名头（大小写不敏感）先删再写，保证 requestValue.headers 能盖过托管鉴权头。 */
    static void putHeaderCaseInsensitive(Map<String, String> headers, String name, String value) {
        if (headers == null || name == null || name.isBlank()) {
            return;
        }
        String target = name.trim();
        List<String> toRemove = new ArrayList<>();
        for (String existing : headers.keySet()) {
            if (existing != null && existing.equalsIgnoreCase(target)) {
                toRemove.add(existing);
            }
        }
        for (String existing : toRemove) {
            headers.remove(existing);
        }
        headers.put(target, value != null ? value : "");
    }

    private static void appendBucketAsCookieHeader(
            Map<String, String> headers, JSONObject bucket, FlowRunContext ctx) {
        if (bucket == null || bucket.isEmpty()) {
            return;
        }
        List<Map<String, Object>> rows = new ArrayList<>();
        for (String key : bucket.keySet()) {
            if (key == null || key.isBlank()) {
                continue;
            }
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("_enabled", true);
            row.put("name", key.trim());
            row.put("value", bucket.get(key));
            rows.add(row);
        }
        HttpWirePacker.appendCookieRows(headers, resolveHeaderRows(rows, ctx));
    }

    @SuppressWarnings("unchecked")
    private static void appendHeaderRows(Map<String, String> headers, List<Map<String, Object>> rows, FlowRunContext ctx) {
        if (rows == null) {
            return;
        }
        for (Map<String, Object> row : rows) {
            if (row == null || Boolean.FALSE.equals(row.get("_enabled"))) {
                continue;
            }
            String name = headerRowName(row);
            if (name.isEmpty()) {
                continue;
            }
            String val = STRICT.resolve(String.valueOf(row.getOrDefault("value", "")), ctx);
            headers.put(name, val);
        }
    }

    /** 按严格规则替换请求头和 Cookie 行里的 {{…}}。未定义则失败。 */
    private static List<Map<String, Object>> resolveHeaderRows(List<Map<String, Object>> rows, FlowRunContext ctx) {
        List<Map<String, Object>> resolved = new ArrayList<>();
        if (rows == null) {
            return resolved;
        }
        for (Map<String, Object> row : rows) {
            if (row == null) {
                continue;
            }
            Object raw = row.get("value");
            Map<String, Object> copy = new LinkedHashMap<>(row);
            copy.put("value", STRICT.resolve(raw == null ? "" : String.valueOf(raw), ctx));
            resolved.add(copy);
        }
        return resolved;
    }

    /** 从 KV 行取头名（字段 name）。 */
    private static String headerRowName(Map<String, Object> row) {
        return row.get("name") != null ? String.valueOf(row.get("name")).trim() : "";
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> parseHeaderRows(Object raw) {
        if (raw == null) {
            return List.of();
        }
        if (raw instanceof List<?> list) {
            List<Map<String, Object>> out = new ArrayList<>();
            for (Object item : list) {
                if (item instanceof Map<?, ?> m) {
                    out.add((Map<String, Object>) m);
                }
            }
            return out;
        }
        JSONObject obj = parseJsonObject(raw);
        if (obj == null) {
            return List.of();
        }
        List<Map<String, Object>> out = new ArrayList<>();
        for (String key : obj.keySet()) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("_enabled", true);
            row.put("name", key);
            row.put("value", obj.getString(key));
            out.add(row);
        }
        return out;
    }

    /**
     * 按 requestConfig.body.mode 组装 HTTP 请求体。
     * 支持 json、urlencoded、text/xml、form-data、binary。
     * 未识别的 mode 抛步骤失败，避免发出空 body。
     */
    private static DebugHttpForwardParams.DebugBodySpec buildBody(
            JSONObject requestConfig,
            String method,
            FlowRunContext ctx,
            Map<String, String> headers,
            Object bodyBucket) {
        if ("GET".equals(method) || "HEAD".equals(method)) {
            return null;
        }
        JSONObject body = requestConfig.getJSONObject("body");
        if (body == null) {
            return null;
        }
        String mode = body.getString("mode");
        if (mode == null || mode.isBlank() || "none".equals(mode)) {
            return null;
        }
        return switch (mode) {
            case "json" -> buildJsonBody(bodyBucket, ctx, headers);
            case "x-www-form-urlencoded", "urlencoded" -> buildUrlencodedBody(body, ctx, headers);
            case "text", "xml" -> buildRawBody(body, ctx, mode, headers);
            case "form-data", "formData", "multipart" -> buildFormDataBody(body, ctx);
            case "binary" -> buildBinaryBody(body, ctx, headers);
            default -> throw new FlowExecutionException(FlowErrorCode.TF_STEP_ERROR,
                    "不支持的 body.mode：" + mode + "（请使用 json / x-www-form-urlencoded / form-data 等）");
        };
    }

    private static final int MAX_FILE_BYTES = 2 * 1024 * 1024;

    /**
     * 组装 form-data 请求体：普通字段进 fields；type=file 的行按路径读盘后进 files（真文件 part）。
     */
    private static DebugHttpForwardParams.DebugBodySpec buildFormDataBody(JSONObject body, FlowRunContext ctx) {
        JSONArray rows = body.getJSONArray("formData");
        List<List<String>> fields = new ArrayList<>();
        List<DebugHttpForwardParams.DebugBodySpec.FormFile> files = new ArrayList<>();
        if (rows != null) {
            for (int i = 0; i < rows.size(); i++) {
                JSONObject row = rows.getJSONObject(i);
                if (row == null || Boolean.FALSE.equals(row.getBoolean("_enabled"))) {
                    continue;
                }
                String name = row.getString("name");
                if (name == null || name.isBlank()) {
                    continue;
                }
                String type = row.getString("type");
                String rawVal = String.valueOf(row.getOrDefault("value", ""));
                String resolved = STRICT.resolve(rawVal, ctx);
                if (type != null && "file".equalsIgnoreCase(type.trim())) {
                    files.add(loadFormFile(name, resolved));
                } else {
                    fields.add(List.of(name, resolved));
                }
            }
        }
        DebugHttpForwardParams.DebugBodySpec spec = new DebugHttpForwardParams.DebugBodySpec();
        spec.setKind("formData");
        spec.setFields(fields);
        spec.setFiles(files);
        return spec;
    }

    private static DebugHttpForwardParams.DebugBodySpec buildBinaryBody(
            JSONObject body, FlowRunContext ctx, Map<String, String> headers) {
        JSONObject binary = body.getJSONObject("binary");
        String pathValue = "";
        if (binary != null) {
            Object v = binary.get("value");
            if (v == null) {
                v = binary.get("filePath");
            }
            if (v != null) {
                pathValue = String.valueOf(v);
            }
        }
        if (pathValue.isBlank()) {
            pathValue = body.getString("text");
        }
        if (pathValue == null) {
            pathValue = "";
        }
        String resolved = STRICT.resolve(pathValue, ctx);
        Path file = resolveReadableFile(resolved);
        byte[] data = readFileBytes(file);
        String fileName = file.getFileName().toString();
        String contentType = guessFileContentType(fileName);
        if (!hasHeader(headers, "Content-Type")) {
            headers.put("Content-Type", contentType);
        }
        DebugHttpForwardParams.DebugBodySpec spec = new DebugHttpForwardParams.DebugBodySpec();
        spec.setKind("binary");
        spec.setFileName(fileName);
        spec.setContentType(contentType);
        spec.setRaw(Base64.getEncoder().encodeToString(data));
        return spec;
    }

    /**
     * 按已解析路径读本地文件，编成 form-data 文件 part（字段名、文件名、Content-Type、base64 内容）。
     */
    private static DebugHttpForwardParams.DebugBodySpec.FormFile loadFormFile(String fieldName, String resolvedPath) {
        if (resolvedPath == null || resolvedPath.isBlank()) {
            throw new FlowExecutionException(FlowErrorCode.TF_STEP_ERROR,
                    "form-data 文件字段 " + fieldName + " 未配置路径");
        }
        Path file = resolveReadableFile(resolvedPath.trim());
        byte[] data = readFileBytes(file);
        String fileName = file.getFileName().toString();
        DebugHttpForwardParams.DebugBodySpec.FormFile formFile =
                new DebugHttpForwardParams.DebugBodySpec.FormFile();
        formFile.setName(fieldName);
        formFile.setFileName(fileName);
        formFile.setContentType(guessFileContentType(fileName));
        formFile.setBase64(Base64.getEncoder().encodeToString(data));
        return formFile;
    }

    /**
     * 把测参路径解析成可读的本地文件。
     * 依次尝试：绝对路径 → 去掉 /profile 前缀后拼到 profile 根目录 → 相对 profile → 相对 upload 目录。
     */
    private static Path resolveReadableFile(String resolvedPath) {
        Path direct = Path.of(resolvedPath);
        if (Files.isRegularFile(direct)) {
            return direct.toAbsolutePath().normalize();
        }
        String profile = QualitestConfig.getProfile();
        if (profile == null || profile.isBlank()) {
            throw new FlowExecutionException(FlowErrorCode.TF_STEP_ERROR,
                    "找不到上传文件：" + resolvedPath);
        }
        // 存储路径常带 /profile 前缀，需剥掉后再拼到 profile 根目录
        Path viaProfilePrefix = tryResolveUnderProfile(profile, FileUtils.stripPrefix(resolvedPath));
        if (viaProfilePrefix != null) {
            return viaProfilePrefix;
        }
        Path underProfile = Path.of(profile, resolvedPath);
        if (Files.isRegularFile(underProfile)) {
            return underProfile.toAbsolutePath().normalize();
        }
        Path underUpload = Path.of(QualitestConfig.getUploadPath(), resolvedPath);
        if (Files.isRegularFile(underUpload)) {
            return underUpload.toAbsolutePath().normalize();
        }
        throw new FlowExecutionException(FlowErrorCode.TF_STEP_ERROR,
                "找不到上传文件：" + resolvedPath);
    }

    /**
     * 在 profile 根目录下按相对路径找文件。
     * @param stripped 已去掉 /profile 前缀的路径（可带或不带前导斜杠）
     * @return 存在则返回规范化绝对路径，否则 null
     */
    private static Path tryResolveUnderProfile(String profile, String stripped) {
        if (stripped == null || stripped.isBlank()) {
            return null;
        }
        String relative = stripped.startsWith("/") || stripped.startsWith("\\")
                ? stripped.substring(1)
                : stripped;
        if (relative.isBlank()) {
            return null;
        }
        Path path = Path.of(profile, relative);
        return Files.isRegularFile(path) ? path.toAbsolutePath().normalize() : null;
    }

    private static byte[] readFileBytes(Path file) {
        try {
            byte[] data = Files.readAllBytes(file);
            if (data.length > MAX_FILE_BYTES) {
                throw new FlowExecutionException(FlowErrorCode.TF_STEP_ERROR,
                        "文件超过 " + (MAX_FILE_BYTES / 1024 / 1024) + "MB 限制：" + file);
            }
            return data;
        } catch (FlowExecutionException e) {
            throw e;
        } catch (Exception e) {
            throw new FlowExecutionException(FlowErrorCode.TF_STEP_ERROR,
                    "读取上传文件失败：" + file + " — " + e.getMessage());
        }
    }

    private static String guessFileContentType(String fileName) {
        String lower = fileName != null ? fileName.toLowerCase() : "";
        if (lower.endsWith(".png")) {
            return "image/png";
        }
        if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) {
            return "image/jpeg";
        }
        if (lower.endsWith(".gif")) {
            return "image/gif";
        }
        if (lower.endsWith(".webp")) {
            return "image/webp";
        }
        if (lower.endsWith(".mp4")) {
            return "video/mp4";
        }
        if (lower.endsWith(".avi")) {
            return "video/x-msvideo";
        }
        return "application/octet-stream";
    }

    /**
     * 用节点试填值里的 body 组装 JSON 正文，不读定义上的 example。
     * body 为空时发 "{}"。
     */
    private static DebugHttpForwardParams.DebugBodySpec buildJsonBody(
            Object bodyBucket, FlowRunContext ctx, Map<String, String> headers) {
        String rawJson = stringifyBodyBucket(bodyBucket);
        String resolved = STRICT.resolve(rawJson, ctx);
        if (!hasHeader(headers, "Content-Type")) {
            headers.put("Content-Type", "application/json");
        }
        DebugHttpForwardParams.DebugBodySpec spec = new DebugHttpForwardParams.DebugBodySpec();
        spec.setKind("json");
        spec.setRaw(resolved);
        try {
            spec.setJson(JSON.parseObject(resolved));
        } catch (Exception e) {
            spec.setJson(null);
        }
        return spec;
    }

    /** 把试填值里的 body 收成 JSON 文本。空则 "{}"。 */
    private static String stringifyBodyBucket(Object bodyBucket) {
        if (bodyBucket == null) {
            return "{}";
        }
        if (bodyBucket instanceof String s) {
            return s.isBlank() ? "{}" : s;
        }
        if (bodyBucket instanceof JSONObject || bodyBucket instanceof JSONArray) {
            return JSON.toJSONString(bodyBucket);
        }
        if (bodyBucket instanceof Map<?, ?> || bodyBucket instanceof Iterable<?>) {
            return JSON.toJSONString(bodyBucket);
        }
        return String.valueOf(bodyBucket);
    }

    /**
     * 从 urlencoded 参数行组装发送规格：解析占位符后写入 fields，并补 Content-Type。
     */
    private static DebugHttpForwardParams.DebugBodySpec buildUrlencodedBody(
            JSONObject body, FlowRunContext ctx, Map<String, String> headers) {
        JSONArray rows = body.getJSONArray("urlencoded");
        List<List<String>> fields = new ArrayList<>();
        if (rows != null) {
            for (int i = 0; i < rows.size(); i++) {
                JSONObject row = rows.getJSONObject(i);
                if (row == null || Boolean.FALSE.equals(row.getBoolean("_enabled"))) {
                    continue;
                }
                String name = row.getString("name");
                if (name == null || name.isBlank()) {
                    continue;
                }
                String val = STRICT.resolve(String.valueOf(row.getOrDefault("value", "")), ctx);
                fields.add(List.of(name, val));
            }
        }
        if (!hasHeader(headers, "Content-Type")) {
            headers.put("Content-Type", "application/x-www-form-urlencoded");
        }
        DebugHttpForwardParams.DebugBodySpec spec = new DebugHttpForwardParams.DebugBodySpec();
        spec.setKind("urlencoded");
        spec.setFields(fields);
        return spec;
    }

    private static DebugHttpForwardParams.DebugBodySpec buildRawBody(
            JSONObject body, FlowRunContext ctx, String mode, Map<String, String> headers) {
        String text = body.getString("text");
        if (text == null) {
            text = "";
        }
        String resolved = STRICT.resolve(text, ctx);
        if (!hasHeader(headers, "Content-Type")) {
            headers.put("Content-Type", "xml".equals(mode) ? "application/xml" : "text/plain");
        }
        DebugHttpForwardParams.DebugBodySpec spec = new DebugHttpForwardParams.DebugBodySpec();
        spec.setKind("raw");
        spec.setRaw(resolved);
        spec.setContentType(headers.get("Content-Type"));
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

    /** 忽略大小写查找头名；未找到返回 null */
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

    private static JSONObject parseJsonObject(Object raw) {
        if (raw == null) {
            return null;
        }
        if (raw instanceof JSONObject jo) {
            return jo;
        }
        if (raw instanceof Map<?, ?> map) {
            return new JSONObject(map);
        }
        try {
            return JSON.parseObject(String.valueOf(raw));
        } catch (Exception e) {
            return null;
        }
    }

    /** build 方法的返回值：转发参数 + 写入 step_details 的请求快照字段 */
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
