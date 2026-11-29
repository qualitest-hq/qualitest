package com.qualitest.api.util;

import cn.hutool.core.util.StrUtil;
import com.alibaba.fastjson2.JSONObject;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.qualitest.flow.http.RequestValueSupport;
import lombok.Builder;
import lombok.Getter;

/**
 * 保存接口时：把结构里的调试测值拆出，写入 test_value_config。
 * <p>
 * 结构侧只保留参数定义与 schema（行上的 value、json.example 会删掉）；
 * 请求测值按部位写入 headers/query/path/body 四桶；
 * 响应 example 按条目 id 写入 examplesById。
 * 若剥出 JSON 正文且结构 mode 为空或 none，则写妥 mode=json（发不发仍由 mode 控制）。
 */
public final class ApiTestValuePeelSupport {

    private ApiTestValuePeelSupport() {
    }

    /**
     * 一次剥离后的三份 JSON：干净的 request、干净的 response、合并后的测值。
     */
    @Getter
    @Builder
    public static class PeelResult {
        /** 去掉测值后的 request_config */
        private final String requestConfig;
        /** 去掉测值后的 response_config */
        private final String responseConfig;
        /** 合并后的 test_value_config */
        private final String testValueConfig;
    }

    /**
     * 从 request / response 抽出测值，合并进已有测值配置后返回三份结果。
     */
    public static PeelResult peel(String requestConfigJson, String responseConfigJson, String existingTestValueJson) {
        ObjectNode testRoot = ApiConfigJsonSupport.parseObjectOrEmpty(existingTestValueJson);
        ObjectNode testRequest = ApiConfigJsonSupport.ensureObject(testRoot, "request");
        ObjectNode testResponse = ApiConfigJsonSupport.ensureObject(testRoot, "response");

        ObjectNode request = ApiConfigJsonSupport.parseObjectOrEmpty(requestConfigJson);
        peelRequest(request, testRequest);

        ObjectNode response = ApiConfigJsonSupport.parseObjectOrEmpty(responseConfigJson);
        peelResponse(response, testResponse);

        return PeelResult.builder()
                .requestConfig(ApiConfigJsonSupport.writeCompact(request))
                .responseConfig(ApiConfigJsonSupport.writeCompact(response))
                .testValueConfig(ApiConfigJsonSupport.writeCompact(testRoot))
                .build();
    }

    /**
     * 就地剥离请求测值到四桶。
     * declaredHeaders → headers；queryParams → query；pathParams → path；
     * formData/urlencoded 字段与 json.example → body。
     * 有 JSON 正文写入 body 且 mode 为空/none 时，写妥 mode=json。
     */
    public static void peelRequest(ObjectNode request, ObjectNode testRequest) {
        if (request == null || testRequest == null) {
            return;
        }
        ObjectNode headers = ApiConfigJsonSupport.ensureObject(testRequest, RequestValueSupport.KEY_HEADERS);
        ObjectNode query = ApiConfigJsonSupport.ensureObject(testRequest, RequestValueSupport.KEY_QUERY);
        ObjectNode path = ApiConfigJsonSupport.ensureObject(testRequest, RequestValueSupport.KEY_PATH);

        peelParamArray(request.get("declaredHeaders"), headers);
        peelParamArray(request.get("queryParams"), query);
        peelParamArray(request.get("pathParams"), path);

        JsonNode body = request.get("body");
        if (body != null && body.isObject()) {
            ObjectNode bodyObj = (ObjectNode) body;
            ObjectNode bodyFields = JsonNodeFactory.instance.objectNode();
            peelParamArray(bodyObj.get("formData"), bodyFields);
            peelParamArray(bodyObj.get("urlencoded"), bodyFields);
            JsonNode jsonPart = bodyObj.get("json");
            if (jsonPart != null && jsonPart.isObject()) {
                ObjectNode jsonObj = (ObjectNode) jsonPart;
                JsonNode example = jsonObj.get("example");
                if (example != null && !example.isNull()) {
                    testRequest.set(RequestValueSupport.KEY_BODY, example.deepCopy());
                    jsonObj.remove("example");
                    ensureJsonMode(bodyObj);
                }
            }
            if (!bodyFields.isEmpty()) {
                JsonNode existingBody = testRequest.get(RequestValueSupport.KEY_BODY);
                if (existingBody != null && existingBody.isObject()) {
                    ObjectNode merged = (ObjectNode) existingBody.deepCopy();
                    bodyFields.fields().forEachRemaining(e -> merged.set(e.getKey(), e.getValue()));
                    testRequest.set(RequestValueSupport.KEY_BODY, merged);
                } else if (existingBody == null || existingBody.isNull()) {
                    testRequest.set(RequestValueSupport.KEY_BODY, bodyFields);
                }
            }
        }

        pruneEmptyBucket(testRequest, RequestValueSupport.KEY_HEADERS, headers);
        pruneEmptyBucket(testRequest, RequestValueSupport.KEY_QUERY, query);
        pruneEmptyBucket(testRequest, RequestValueSupport.KEY_PATH, path);
        if (!testRequest.has(RequestValueSupport.KEY_BODY)
                || testRequest.get(RequestValueSupport.KEY_BODY) == null
                || testRequest.get(RequestValueSupport.KEY_BODY).isNull()) {
            testRequest.remove(RequestValueSupport.KEY_BODY);
        }

    }

    /** 剥出 JSON 正文后：若 mode 为空或 none，写成 json，避免有正文却标成不发。 */
    private static void ensureJsonMode(ObjectNode bodyObj) {
        String mode = ApiConfigJsonSupport.textField(bodyObj, "mode");
        if (mode == null || mode.isBlank() || "none".equalsIgnoreCase(mode)) {
            bodyObj.put("mode", "json");
        }
    }

    /** 桶为空则从测值对象删除该键，避免落盘空对象。 */
    private static void pruneEmptyBucket(ObjectNode testRequest, String key, ObjectNode bucket) {
        if (bucket == null || bucket.isEmpty()) {
            testRequest.remove(key);
        }
    }

    /**
     * 就地剥离响应测值：有 id 的条目把 example 写入 examplesById，并从结构里删掉。
     */
    public static void peelResponse(ObjectNode response, ObjectNode testResponse) {
        if (response == null || testResponse == null) {
            return;
        }
        ArrayNode responses = ApiConfigJsonSupport.arrayOrEmpty(response.get("responses"));
        ObjectNode examplesById = ApiConfigJsonSupport.ensureObject(testResponse, "examplesById");
        for (JsonNode item : responses) {
            if (item == null || !item.isObject()) {
                continue;
            }
            ObjectNode entry = (ObjectNode) item;
            String id = ApiConfigJsonSupport.textField(entry, "id");
            JsonNode example = entry.get("example");
            if (id != null && example != null && !example.isNull()) {
                examplesById.set(id, example.deepCopy());
                entry.remove("example");
            }
        }
        if (examplesById.isEmpty()) {
            testResponse.remove("examplesById");
        }
    }

    /** 遍历参数数组：非空 value 写入目标桶，并从行上删除 value。 */
    private static void peelParamArray(JsonNode arrNode, ObjectNode bucket) {
        if (arrNode == null || !arrNode.isArray() || bucket == null) {
            return;
        }
        for (JsonNode item : arrNode) {
            if (item == null || !item.isObject()) {
                continue;
            }
            ObjectNode row = (ObjectNode) item;
            String name = ApiConfigJsonSupport.textField(row, "name");
            if (StrUtil.isBlank(name)) {
                continue;
            }
            JsonNode valueNode = row.get("value");
            if (valueNode == null || valueNode.isNull()) {
                continue;
            }
            String value = valueNode.isTextual() ? valueNode.asText() : ApiConfigJsonSupport.writeCompact(valueNode);
            if (StrUtil.isNotBlank(value)) {
                if (valueNode.isValueNode()) {
                    bucket.put(name, valueNode.asText());
                } else {
                    bucket.set(name, valueNode.deepCopy());
                }
            }
            row.remove("value");
        }
    }
}
