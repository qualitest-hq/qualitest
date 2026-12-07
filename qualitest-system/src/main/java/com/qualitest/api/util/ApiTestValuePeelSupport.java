package com.qualitest.api.util;

import cn.hutool.core.util.StrUtil;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.qualitest.common.exception.ServiceException;
import com.qualitest.flow.http.RequestValueSupport;
import lombok.Builder;
import lombok.Getter;

/**
 * 保存接口时，把填在参数行和示例上的试填值从接口定义里拆出去，写入 test_value_config。
 * <p>
 * 定义里只留参数名、类型、是否必填和 schema。请求试填值按位置写入 headers、query、path、body。
 * 响应示例按条目 id 写入 examplesById。空白格子不删除已经存着的试填值，只做合并。
 * 若拆出了 JSON 正文，而 body.mode 为空或 none，则把 mode 写成 json。
 * 项目接口保存和模板预制口落库都走这里。前端不再自己拆。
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
     * 从本次提交的 request、response 抽出试填值，合并进已有 test_value_config。
     * 某一侧没提交时传入空对象，不会清掉另一侧已经存着的试填值。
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
     * 模板预制口 JSON 数组：每条有 requestConfig 或 responseConfig 的口，把行上的值和示例拆进该口自己的 testValueConfig。
     * 列值可以是 JSON 对象，也可以是 JSON 字符串。定义上已经没有值时，已有试填值保持不动。
     */
    public static String peelTemplateApisJson(String templateApisJson) {
        if (StrUtil.isBlank(templateApisJson)) {
            return templateApisJson;
        }
        JsonNode root;
        try {
            root = ApiConfigJsonSupport.readTree(templateApisJson);
        } catch (JsonProcessingException e) {
            throw new ServiceException("预制接口 JSON 无效");
        }
        if (!root.isArray()) {
            throw new ServiceException("预制接口须为 JSON 数组");
        }
        for (JsonNode item : root) {
            if (item != null && item.isObject()) {
                peelOneTemplateApi((ObjectNode) item);
            }
        }
        return ApiConfigJsonSupport.writeCompact(root);
    }

    /** 就地拆一条预制口的结构测值。 */
    private static void peelOneTemplateApi(ObjectNode api) {
        String request = jsonColumn(api.get("requestConfig"));
        String response = jsonColumn(api.get("responseConfig"));
        if (request == null && response == null) {
            return;
        }
        PeelResult peeled = peel(
                request == null ? "{}" : request,
                response == null ? "{}" : response,
                jsonColumn(api.get("testValueConfig")));
        api.set("requestConfig", ApiConfigJsonSupport.parseObjectOrEmpty(peeled.getRequestConfig()));
        api.set("responseConfig", ApiConfigJsonSupport.parseObjectOrEmpty(peeled.getResponseConfig()));
        api.set("testValueConfig", ApiConfigJsonSupport.parseObjectOrEmpty(peeled.getTestValueConfig()));
    }

    /** 列值可以是 JSON 对象，也可以是 JSON 字符串。 */
    private static String jsonColumn(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        if (node.isTextual()) {
            String text = node.asText();
            return text.isBlank() ? null : text;
        }
        return ApiConfigJsonSupport.writeCompact(node);
    }

    /**
     * 就地拆请求试填值。
     * declaredHeaders 进 headers，queryParams 进 query，pathParams 进 path，
     * formData、urlencoded 字段和 json.example 进 body。
     * 有 JSON 正文写入 body 且 mode 为空或 none 时，把 mode 写成 json。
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

    /** 这一位置没有试填值时删掉对应键，避免落盘空对象。 */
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

    /** 遍历参数行：非空 value 写入对应位置的试填值，并从行上删除 value。空白不覆盖已有值。 */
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
