package com.qualitest.ai.scenario.flow;

import cn.hutool.core.util.StrUtil;
import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.qualitest.flow.http.FlowHttpCallMode;
import com.qualitest.flow.http.FlowHttpNodePathSupport;
import com.qualitest.flow.http.HttpRetryUntilSupport;
import com.qualitest.flow.http.RequestValueSupport;
import com.qualitest.flow.http.SuccessCheckResolver;
import com.qualitest.flow.model.FlowNodeType;
import com.qualitest.flow.validate.GraphNodeBooleanFieldRules;
import com.qualitest.project.domain.TestProjectApi;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 设计 patch 落盘前，规范化 HTTP 节点 data。
 * <p>
 * project 模式：
 * <ul>
 *   <li>测值整理为 data.requestValue 四桶整份（headers/query/path/body）</li>
 *   <li>临时 requestBody 并入 body 桶后删除</li>
 *   <li>删除节点上整份 requestConfig 与 apiPath（跑流不读这两项）</li>
 *   <li>必要时从所绑接口补全 httpMethod</li>
 * </ul>
 * 另处理 extracts 路径规范化、successCheck 默认 mode、
 * retryUntil（次数/间隔上下限、无意义配置删除）。
 * external 模式同样处理 extracts、successCheck 与 retryUntil。
 * 完整 normalize 路径还会把 alwaysRun、snapshotBefore 的常见脏值收成布尔。
 */
public final class FlowDesignHttpNodeNormalizer {

    private FlowDesignHttpNodeNormalizer() {
    }

    /**
     * 空 callMode 写成 project；非法非空串留给图校验。
     */
    public static void ensureCallModeDefault(Map<String, Object> data) {
        if (data == null) {
            return;
        }
        Object raw = data.get("callMode");
        if (raw == null || String.valueOf(raw).trim().isEmpty()) {
            data.put("callMode", FlowHttpCallMode.PROJECT);
        }
    }

    /**
     * 无项目 API 上下文时的轻量规范化：补默认 callMode、整理 extracts、补 successCheck 默认 mode、
     * 规范化 retryUntil（次数/间隔上下限；无意义配置删除）。
     * 不整理 requestValue；alwaysRun / snapshotBefore 收布尔由调用方统一处理。
     */
    public static void normalizeWithoutApi(Map<String, Object> data) {
        if (data == null) {
            return;
        }
        ensureCallModeDefault(data);
        normalizeExtracts(data);
        ensureSuccessCheckDefault(data);
        HttpRetryUntilSupport.normalizeForDesign(data);
    }

    /**
     * 规范化 HTTP 节点 data（就地修改）。
     * patch 规范化会直接调用本方法，因此在此自行把 alwaysRun / snapshotBefore 常见脏值收成布尔。
     *
     * @param data            节点 data
     * @param api             已绑定的项目接口；未绑定或外联时为 null
     * @param projectAuthJson 项目鉴权 JSON（保留参数以兼容调用点）
     */
    public static void normalize(Map<String, Object> data, TestProjectApi api, String projectAuthJson) {
        if (data == null) {
            return;
        }
        ensureCallModeDefault(data);
        normalizeExtracts(data);
        ensureSuccessCheckDefault(data);
        HttpRetryUntilSupport.normalizeForDesign(data);
        // HTTP 允许 alwaysRun / snapshotBefore：常见脏值收成 Boolean
        GraphNodeBooleanFieldRules.coerceForNodeType(FlowNodeType.HTTP.getCode(), data);

        String callMode = data.get("callMode") != null ? String.valueOf(data.get("callMode")).trim() : "";
        if (FlowHttpCallMode.isExternal(callMode)) {
            return;
        }
        if (!FlowHttpCallMode.isProject(callMode) && data.get("testProjectApiId") == null) {
            return;
        }

        syncHttpMethodFromApi(data, api);

        // 读现有 requestValue；临时 requestBody 并入 body 桶后落盘整份四桶
        JSONObject nodeRv = RequestValueSupport.fromNodeData(data, api);
        Object rb = data.get("requestBody");
        if (rb != null && !String.valueOf(rb).trim().isEmpty()) {
            String bodyText = String.valueOf(rb).trim();
            try {
                nodeRv.put(RequestValueSupport.KEY_BODY, JSON.parse(bodyText));
            } catch (Exception e) {
                nodeRv.put(RequestValueSupport.KEY_BODY, bodyText);
            }
        }
        Map<String, Object> persist = RequestValueSupport.toPersistMap(nodeRv);
        if (persist != null) {
            data.put(RequestValueSupport.NODE_KEY, persist);
        } else {
            data.remove(RequestValueSupport.NODE_KEY);
        }
        // 跑流只认 requestValue，不保留节点整份 requestConfig / 临时 body 文本
        data.remove("requestConfig");
        data.remove("requestBody");
        FlowHttpNodePathSupport.stripNodeApiPath(data);
    }

    /** 无项目鉴权 JSON 时规范化：不自动补登录 extract。 */
    public static void normalize(Map<String, Object> data, TestProjectApi api) {
        normalize(data, api, null);
    }

    /**
     * 节点未写 httpMethod 时，从 API 的 requestConfig.method 补上。
     */
    private static void syncHttpMethodFromApi(Map<String, Object> data, TestProjectApi api) {
        Object existing = data.get("httpMethod");
        if (existing != null && !String.valueOf(existing).isBlank()) {
            data.put("httpMethod", String.valueOf(existing).trim().toUpperCase(Locale.ROOT));
            return;
        }
        if (api == null || api.getRequestConfig() == null || api.getRequestConfig().isBlank()) {
            return;
        }
        try {
            JSONObject rc = JSON.parseObject(api.getRequestConfig());
            if (rc == null) {
                return;
            }
            String method = rc.getString("method");
            if (method != null && !method.isBlank()) {
                data.put("httpMethod", method.trim().toUpperCase(Locale.ROOT));
            }
        } catch (Exception ignored) {
            // keep unset
        }
    }

    /**
     * 为缺失的 successCheck 写入默认 mode：
     * project → inherit（按项目约定校验业务码）；external → off（不校验）。
     * 节点已配置 mode 时不覆盖。
     */
    static void ensureSuccessCheckDefault(Map<String, Object> data) {
        if (data == null) {
            return;
        }
        Object existing = data.get("successCheck");
        if (existing instanceof Map<?, ?> map && map.get("mode") != null
                && !String.valueOf(map.get("mode")).isBlank()) {
            return;
        }
        String callMode = data.get("callMode") != null ? String.valueOf(data.get("callMode")).trim() : "";
        String mode = FlowHttpCallMode.isExternal(callMode)
                ? SuccessCheckResolver.MODE_OFF
                : SuccessCheckResolver.MODE_INHERIT;
        Map<String, Object> successCheck = new LinkedHashMap<>();
        successCheck.put("mode", mode);
        data.put("successCheck", successCheck);
    }

    /**
     * 规范化 extracts 列表：补全 from/scope/name，对 expr 做路径规范化，
     * 并将「入口.字段」形式的 name 拆成 asset 抽取。不猜测补 $.data 前缀。
     */
    public static void normalizeExtracts(Map<String, Object> data) {
        Object raw = data.get("extracts");
        if (!(raw instanceof List<?> list) || list.isEmpty()) {
            return;
        }
        JSONArray normalized = new JSONArray();
        for (Object item : list) {
            JSONObject row = toJsonObject(item);
            if (row == null) {
                continue;
            }
            JSONObject next = normalizeExtractRow(row);
            if (next != null) {
                normalized.add(next);
            }
        }
        if (!normalized.isEmpty()) {
            data.put("extracts", normalized);
        }
    }

    /**
     * 规范化单行 extract：补 from/scope/name，规范化 expr；
     * 若 name 形如 adminAuth.token 且缺 entryKey，则拆成 asset 的 entryKey/fieldPath。
     *
     * @return 规范化后的行；name 或 expr 缺失时返回 null（丢弃该行）
     */
    private static JSONObject normalizeExtractRow(JSONObject row) {
        String name = StrUtil.blankToDefault(row.getString("name"), row.getString("entryKey"));
        String expr = row.getString("expr");
        if (expr != null && !expr.isBlank()) {
            expr = normalizeExtractExprPath(expr);
        }
        if (name == null || name.isBlank() || expr == null || expr.isBlank()) {
            return null;
        }
        String rawScope = StrUtil.trimToNull(row.getString("scope"));
        String scope = rawScope != null ? rawScope : "flow";
        String entryKey = StrUtil.trimToNull(row.getString("entryKey"));
        String fieldPath = StrUtil.trimToNull(row.getString("fieldPath"));

        // 仅当显式 scope=asset 且 name=entry.field、缺 entryKey 时拆分；不做「含 auth 即 asset」启发式
        String dotted = name.trim();
        int dot = dotted.indexOf('.');
        if (entryKey == null && "asset".equalsIgnoreCase(scope)
                && dot > 0 && dot < dotted.length() - 1
                && dotted.indexOf('.', dot + 1) < 0) {
            String left = dotted.substring(0, dot).trim();
            String right = dotted.substring(dot + 1).trim();
            if (!left.isEmpty() && !right.isEmpty()) {
                entryKey = left;
                fieldPath = fieldPath != null ? fieldPath : right;
                name = fieldPath;
                scope = "asset";
            }
        }

        JSONObject next = new JSONObject();
        next.put("from", StrUtil.blankToDefault(row.getString("from"), "body"));
        next.put("expr", expr);
        next.put("scope", scope);
        next.put("name", name.trim());
        if (entryKey != null) {
            next.put("entryKey", entryKey);
        }
        if (fieldPath != null) {
            next.put("fieldPath", fieldPath);
        }
        return next;
    }

    /**
     * 将 LLM 等非标准提取路径规范为 $.a.b 形式。
     * 识别前缀：http.body. / responses. / response. / body.；已是 $. 则不动。
     */
    static String normalizeExtractExprPath(String raw) {
        if (raw == null) {
            return "";
        }
        String text = raw.trim();
        if (text.isEmpty()) {
            return "";
        }
        if (text.startsWith("$.")) {
            return text;
        }
        if (text.startsWith("http.body.")) {
            return "$." + text.substring("http.body.".length());
        }
        if (text.startsWith("responses.")) {
            return "$." + text.substring("responses.".length());
        }
        if (text.startsWith("response.")) {
            return "$." + text.substring("response.".length());
        }
        if (text.startsWith("body.")) {
            return "$." + text.substring("body.".length());
        }
        if (!text.startsWith("$") && !text.contains("{{")) {
            return "$." + text;
        }
        return text;
    }

    private static JSONObject toJsonObject(Object raw) {
        if (raw instanceof JSONObject obj) {
            return obj;
        }
        if (raw instanceof Map<?, ?> map) {
            return new JSONObject(map);
        }
        if (raw instanceof String text && !text.isBlank()) {
            try {
                return JSON.parseObject(text);
            } catch (Exception ignored) {
                return null;
            }
        }
        return null;
    }

}
