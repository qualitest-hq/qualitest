package com.qualitest.ai.scenario.flow;

import cn.hutool.core.util.StrUtil;
import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.qualitest.flow.context.ExtractTargetPath;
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
import java.util.Map;

/**
 * 设计 patch 落盘前，规范化 HTTP / http-external 节点 data。
 * <p>
 * type=http（项目）：试填值整理为 requestValue；剥 requestConfig / apiPath 等厚字段；
 * successCheck 默认 inherit。
 * type=http-external：整理 requestValue（仅 headers/cookies/query/body）；successCheck 默认 off。
 * 两类节点均处理 extracts、retryUntil，并收成 alwaysRun / snapshotBefore 布尔。
 */
public final class FlowDesignHttpNodeNormalizer {

    private static final List<String> EXTERNAL_REQUEST_VALUE_KEYS =
            List.of(RequestValueSupport.KEY_HEADERS, "cookies", RequestValueSupport.KEY_QUERY, RequestValueSupport.KEY_BODY);

    private FlowDesignHttpNodeNormalizer() {
    }

    /**
     * 无项目 API 上下文时的轻量规范化（按节点 type 分支）。
     */
    public static void normalizeWithoutApi(String nodeType, Map<String, Object> data) {
        if (data == null) {
            return;
        }
        if (FlowNodeType.HTTP_EXTERNAL.matches(nodeType)) {
            normalizeHttpExternal(data);
            return;
        }
        normalizeHttpProjectLite(data);
    }

    /** 兼容旧调用：按项目 HTTP 轻量规范化。 */
    public static void normalizeWithoutApi(Map<String, Object> data) {
        normalizeWithoutApi(FlowNodeType.HTTP.getCode(), data);
    }

    /**
     * 规范化节点 data（就地修改）；未传 type 时按项目 HTTP 处理。
     */
    public static void normalize(Map<String, Object> data, TestProjectApi api, String projectAuthJson) {
        normalize(FlowNodeType.HTTP.getCode(), data, api, projectAuthJson);
    }

    /**
     * 按节点 type 规范化 data（就地修改）。
     */
    public static void normalize(String nodeType, Map<String, Object> data, TestProjectApi api, String projectAuthJson) {
        if (data == null) {
            return;
        }
        if (FlowNodeType.HTTP_EXTERNAL.matches(nodeType)) {
            normalizeHttpExternal(data);
            return;
        }
        normalizeHttpProject(data, api);
    }

    /** 无项目鉴权 JSON 时规范化项目 HTTP。 */
    public static void normalize(Map<String, Object> data, TestProjectApi api) {
        normalize(FlowNodeType.HTTP.getCode(), data, api, null);
    }

    /** 外联 HTTP 节点规范化。 */
    public static void normalizeHttpExternal(Map<String, Object> data) {
        if (data == null) {
            return;
        }
        normalizeExtracts(data);
        ensureSuccessCheckDefault(data, SuccessCheckResolver.BIZ_MODE_OFF);
        HttpRetryUntilSupport.normalizeForDesign(data);
        GraphNodeBooleanFieldRules.coerceForNodeType(FlowNodeType.HTTP_EXTERNAL.getCode(), data);
        trimExternalRequestValue(data);
    }

    /** 项目 HTTP 节点完整规范化（含 requestValue 瘦身）。 */
    public static void normalizeHttpProject(Map<String, Object> data, TestProjectApi api) {
        if (data == null) {
            return;
        }
        normalizeHttpProjectLite(data);
        GraphNodeBooleanFieldRules.coerceForNodeType(FlowNodeType.HTTP.getCode(), data);

        JSONObject nodeRv = RequestValueSupport.fromNodeData(data, api);
        Map<String, Object> persist = RequestValueSupport.toPersistMap(nodeRv);
        if (persist != null) {
            data.put(RequestValueSupport.NODE_KEY, persist);
        } else {
            data.remove(RequestValueSupport.NODE_KEY);
        }
        data.remove("requestConfig");
        data.remove("requestBody");
        FlowHttpNodePathSupport.stripNodeApiPath(data);
    }

    private static void normalizeHttpProjectLite(Map<String, Object> data) {
        normalizeExtracts(data);
        ensureSuccessCheckDefault(data, SuccessCheckResolver.BIZ_MODE_INHERIT);
        HttpRetryUntilSupport.normalizeForDesign(data);
        data.remove("headers");
        data.remove("cookies");
        data.remove("apiAuthMode");
        data.remove("authProfileId");
    }

    /**
     * 剔除顶层 statusCheck；为缺失的 successCheck.bizCode.mode 写入默认值。
     */
    static void ensureSuccessCheckDefault(Map<String, Object> data, String defaultBizMode) {
        if (data == null) {
            return;
        }
        data.remove("statusCheck");
        Map<String, Object> successCheck = new LinkedHashMap<>();
        Object existing = data.get("successCheck");
        if (existing instanceof Map<?, ?> map) {
            Object status = map.get("status");
            if (status instanceof Map<?, ?>) {
                successCheck.put("status", new LinkedHashMap<>((Map<?, ?>) status));
            }
            Object biz = map.get("bizCode");
            if (biz instanceof Map<?, ?>) {
                successCheck.put("bizCode", new LinkedHashMap<>((Map<?, ?>) biz));
            }
        }
        Map<String, Object> bizCode;
        Object bizRaw = successCheck.get("bizCode");
        if (bizRaw instanceof Map<?, ?> bizMap) {
            bizCode = new LinkedHashMap<>();
            for (Map.Entry<?, ?> e : bizMap.entrySet()) {
                if (e.getKey() != null) {
                    bizCode.put(String.valueOf(e.getKey()), e.getValue());
                }
            }
        } else {
            bizCode = new LinkedHashMap<>();
        }
        Object mode = bizCode.get("mode");
        if (mode == null || String.valueOf(mode).isBlank()) {
            bizCode.put("mode", defaultBizMode);
        }
        successCheck.put("bizCode", bizCode);
        data.put("successCheck", successCheck);
    }

    /** 外联 requestValue 只保留 headers/cookies/query/body。 */
    private static void trimExternalRequestValue(Map<String, Object> data) {
        Object raw = data.get(RequestValueSupport.NODE_KEY);
        if (!(raw instanceof Map<?, ?> map)) {
            return;
        }
        Map<String, Object> next = new LinkedHashMap<>();
        for (String key : EXTERNAL_REQUEST_VALUE_KEYS) {
            if (map.containsKey(key)) {
                next.put(key, map.get(key));
            }
        }
        if (next.isEmpty()) {
            data.remove(RequestValueSupport.NODE_KEY);
        } else {
            data.put(RequestValueSupport.NODE_KEY, next);
        }
    }

    /**
     * 规范化节点 extracts 列表。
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
        data.put("extracts", normalized);
    }

    private static JSONObject normalizeExtractRow(JSONObject row) {
        String expr = row.getString("expr");
        String from = StrUtil.blankToDefault(row.getString("from"), "body");
        boolean status = "status".equalsIgnoreCase(from);
        if (!status && (expr == null || expr.isBlank())) {
            return null;
        }
        if (status && expr == null) {
            expr = "";
        }

        ExtractTargetPath.Resolved target = ExtractTargetPath.resolve(row);
        if (!target.isValid()) {
            return null;
        }

        JSONObject next = new JSONObject();
        next.put("from", from);
        next.put("expr", expr);
        next.put("name", target.displayPath());
        if (row.containsKey("persist")) {
            next.put("persist", row.get("persist"));
        }
        return next;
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