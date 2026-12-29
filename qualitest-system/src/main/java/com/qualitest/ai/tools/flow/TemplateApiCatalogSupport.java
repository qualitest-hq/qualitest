package com.qualitest.ai.tools.flow;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.qualitest.ai.tools.FlowDesignApiSummarizer;
import com.qualitest.api.util.ExpectedResponseKindSupport;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 模板 designMode 下内联 templateApis 的检索与详情组装。
 */
final class TemplateApiCatalogSupport {

    private TemplateApiCatalogSupport() {}

    /**
     * 读预制口作者期合成 id；缺 id 返回 null（禁止 tpl-{index} 兜底，避免与流图绑 id 错位）。
     */
    static String resolveSyntheticId(JSONObject api) {
        if (api == null) {
            return null;
        }
        String id = api.getString("testProjectApiId");
        if (id != null && !id.isBlank()) {
            return id.trim();
        }
        return null;
    }

    static String resolveMethod(JSONObject api) {
        if (api == null) {
            return "GET";
        }
        JSONObject requestConfig = api.getJSONObject("requestConfig");
        if (requestConfig != null) {
            String method = requestConfig.getString("method");
            if (method != null && !method.isBlank()) {
                return method.trim().toUpperCase(Locale.ROOT);
            }
        }
        String method = api.getString("httpMethod");
        if (method != null && !method.isBlank()) {
            return method.trim().toUpperCase(Locale.ROOT);
        }
        return "GET";
    }

    static boolean matchesKeyword(JSONObject api, String keyword) {
        if (keyword == null || keyword.isEmpty()) {
            return true;
        }
        String kw = keyword.toLowerCase(Locale.ROOT);
        return contains(api.getString("apiName"), kw)
                || contains(api.getString("apiPath"), kw)
                || contains(api.getString("apiDescription"), kw)
                || contains(resolveMethod(api), kw);
    }

    private static boolean contains(String value, String kw) {
        return value != null && value.toLowerCase(Locale.ROOT).contains(kw);
    }

    /** 按关键词过滤内联接口，返回摘要项列表（已截断前的全量匹配） */
    static List<JSONObject> search(JSONArray templateApis, String keyword) {
        List<JSONObject> matched = new ArrayList<>();
        if (templateApis == null || templateApis.isEmpty()) {
            return matched;
        }
        for (int i = 0; i < templateApis.size(); i++) {
            JSONObject api = templateApis.getJSONObject(i);
            if (api == null) {
                continue;
            }
            String path = api.getString("apiPath");
            if (path == null || path.isBlank()) {
                continue;
            }
            if (!matchesKeyword(api, keyword)) {
                continue;
            }
            String syntheticId = resolveSyntheticId(api);
            if (syntheticId == null) {
                continue;
            }
            JSONObject item = new JSONObject();
            item.put("id", syntheticId);
            item.put("method", resolveMethod(api));
            item.put("path", path.trim());
            item.put("name", api.getString("apiName") != null ? api.getString("apiName") : path.trim());
            JSONObject rv = api.getJSONObject("requestValue");
            item.put("auth", rv != null ? rv.get("auth") : null);
            matched.add(item);
        }
        return matched;
    }

    /** 按合成 id 查找内联接口原文；缺 id 的行不可检索。 */
    static JSONObject findById(JSONArray templateApis, String apiId) {
        if (templateApis == null || apiId == null || apiId.isBlank()) {
            return null;
        }
        String want = apiId.trim();
        for (int i = 0; i < templateApis.size(); i++) {
            JSONObject api = templateApis.getJSONObject(i);
            if (api == null) {
                continue;
            }
            String syntheticId = resolveSyntheticId(api);
            if (want.equals(syntheticId)) {
                return api;
            }
        }
        return null;
    }

    /**
     * 将预制接口 JSON 转为造流详情摘要：方法、路径、分组、query/path/header/cookie 参数与 body 预览。
     * 请求参数只从 requestConfig 抽取。
     */
    static JSONObject buildDetail(JSONObject api, String syntheticId) {
        JSONObject result = new JSONObject();
        result.put("testProjectApiId", syntheticId);
        result.put("method", resolveMethod(api));
        result.put("path", api.getString("apiPath"));
        result.put("name", api.getString("apiName"));
        result.put("description", api.getString("apiDescription") != null ? api.getString("apiDescription") : "");
        if (api.getString("apiGroup") != null) {
            result.put("apiGroup", api.getString("apiGroup"));
        }
        String requestConfigJson = stringifyJsonField(api.get("requestConfig"));
        String responseConfigJson = stringifyJsonField(api.get("responseConfig"));
        JSONObject requestSummary = FlowDesignApiSummarizer.summarizeRequest(requestConfigJson);
        result.put("queryParams", requestSummary.getJSONArray("queryParams"));
        result.put("pathParams", requestSummary.getJSONArray("pathParams"));
        result.put("headerParams", requestSummary.getJSONArray("headerParams"));
        result.put("cookieParams", requestSummary.getJSONArray("cookieParams"));
        result.put("bodyParams", requestSummary.getJSONArray("bodyParams"));
        result.put("bodyExample", requestSummary.getString("bodyExample"));
        result.put("bodySchemaLeaves", requestSummary.getJSONArray("bodySchemaLeaves"));
        result.put("responseSchemaSummary", FlowDesignApiSummarizer.summarizeResponse(responseConfigJson));
        result.put("responseSchemaLeaves", FlowDesignApiSummarizer.summarizeResponseLeaves(responseConfigJson));
        // 期望响应形态，供造探活 Conditon 使用
        result.put("expectedResponseKind",
                ExpectedResponseKindSupport.fromResponseConfigJson(responseConfigJson));
        result.put("responseConvention", new JSONObject());
        JSONObject rv = api.getJSONObject("requestValue");
        result.put("auth", rv != null ? rv.get("auth") : null);
        return result;
    }

    private static String stringifyJsonField(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof String s) {
            return s;
        }
        return JSONObject.toJSONString(value);
    }
}
