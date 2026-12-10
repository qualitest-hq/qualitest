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
 * 保存接口时，把填在参数行和示例上的试填值从接口定义里拆出去，写入 request_value / response_value。
 */
public final class ApiTestValuePeelSupport {

    public static final String KEY_EXAMPLES = "examples";

    private ApiTestValuePeelSupport() {
    }

    @Getter
    @Builder
    public static class PeelResult {
        private final String requestConfig;
        private final String responseConfig;
        private final String requestValue;
        private final String responseValue;
    }

    public static PeelResult peel(
            String requestConfigJson,
            String responseConfigJson,
            String existingRequestValueJson,
            String existingResponseValueJson) {
        ObjectNode requestValue = ApiConfigJsonSupport.parseObjectOrEmpty(existingRequestValueJson);
        ObjectNode responseValue = ApiConfigJsonSupport.parseObjectOrEmpty(existingResponseValueJson);

        ObjectNode request = ApiConfigJsonSupport.parseObjectOrEmpty(requestConfigJson);
        peelRequest(request, requestValue);

        ObjectNode response = ApiConfigJsonSupport.parseObjectOrEmpty(responseConfigJson);
        peelResponse(response, responseValue);

        return PeelResult.builder()
                .requestConfig(ApiConfigJsonSupport.writeCompact(request))
                .responseConfig(ApiConfigJsonSupport.writeCompact(response))
                .requestValue(ApiConfigJsonSupport.writeCompact(requestValue))
                .responseValue(ApiConfigJsonSupport.writeCompact(responseValue))
                .build();
    }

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

    private static void peelOneTemplateApi(ObjectNode api) {
        String request = jsonColumn(api.get("requestConfig"));
        String response = jsonColumn(api.get("responseConfig"));
        if (request == null && response == null) {
            return;
        }
        PeelResult peeled = peel(
                request == null ? "{}" : request,
                response == null ? "{}" : response,
                jsonColumn(api.get("requestValue")),
                jsonColumn(api.get("responseValue")));
        api.set("requestConfig", ApiConfigJsonSupport.parseObjectOrEmpty(peeled.getRequestConfig()));
        api.set("responseConfig", ApiConfigJsonSupport.parseObjectOrEmpty(peeled.getResponseConfig()));
        api.set("requestValue", ApiConfigJsonSupport.parseObjectOrEmpty(peeled.getRequestValue()));
        api.set("responseValue", ApiConfigJsonSupport.parseObjectOrEmpty(peeled.getResponseValue()));
    }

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
     * 就地拆请求试填值到 request_value 根对象。
     */
    public static void peelRequest(ObjectNode request, ObjectNode requestValue) {
        if (request == null || requestValue == null) {
            return;
        }
        ObjectNode headers = ApiConfigJsonSupport.ensureObject(requestValue, RequestValueSupport.KEY_HEADERS);
        ObjectNode cookies = ApiConfigJsonSupport.ensureObject(requestValue, RequestValueSupport.KEY_COOKIES);
        ObjectNode query = ApiConfigJsonSupport.ensureObject(requestValue, RequestValueSupport.KEY_QUERY);
        ObjectNode path = ApiConfigJsonSupport.ensureObject(requestValue, RequestValueSupport.KEY_PATH);

        peelParamArray(request.get("headerParams"), headers);
        peelParamArray(request.get("cookieParams"), cookies);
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
                    requestValue.set(RequestValueSupport.KEY_BODY, example.deepCopy());
                    jsonObj.remove("example");
                    ensureJsonMode(bodyObj);
                }
            }
            if (!bodyFields.isEmpty()) {
                JsonNode existingBody = requestValue.get(RequestValueSupport.KEY_BODY);
                if (existingBody != null && existingBody.isObject()) {
                    ObjectNode merged = (ObjectNode) existingBody.deepCopy();
                    bodyFields.fields().forEachRemaining(e -> merged.set(e.getKey(), e.getValue()));
                    requestValue.set(RequestValueSupport.KEY_BODY, merged);
                } else if (existingBody == null || existingBody.isNull()) {
                    requestValue.set(RequestValueSupport.KEY_BODY, bodyFields);
                }
            }
        }

        pruneEmptyBucket(requestValue, RequestValueSupport.KEY_HEADERS, headers);
        pruneEmptyBucket(requestValue, RequestValueSupport.KEY_COOKIES, cookies);
        pruneEmptyBucket(requestValue, RequestValueSupport.KEY_QUERY, query);
        pruneEmptyBucket(requestValue, RequestValueSupport.KEY_PATH, path);
        if (!requestValue.has(RequestValueSupport.KEY_BODY)
                || requestValue.get(RequestValueSupport.KEY_BODY) == null
                || requestValue.get(RequestValueSupport.KEY_BODY).isNull()) {
            requestValue.remove(RequestValueSupport.KEY_BODY);
        }
    }

    private static void ensureJsonMode(ObjectNode bodyObj) {
        String mode = ApiConfigJsonSupport.textField(bodyObj, "mode");
        if (mode == null || mode.isBlank() || "none".equalsIgnoreCase(mode)) {
            bodyObj.put("mode", "json");
        }
    }

    private static void pruneEmptyBucket(ObjectNode requestValue, String key, ObjectNode bucket) {
        if (bucket == null || bucket.isEmpty()) {
            requestValue.remove(key);
        }
    }

    /** 就地剥离响应测值到 response_value.examples。 */
    public static void peelResponse(ObjectNode response, ObjectNode responseValue) {
        if (response == null || responseValue == null) {
            return;
        }
        ArrayNode responses = ApiConfigJsonSupport.arrayOrEmpty(response.get("responses"));
        ObjectNode examples = ApiConfigJsonSupport.ensureObject(responseValue, KEY_EXAMPLES);
        for (JsonNode item : responses) {
            if (item == null || !item.isObject()) {
                continue;
            }
            ObjectNode entry = (ObjectNode) item;
            String id = ApiConfigJsonSupport.textField(entry, "id");
            JsonNode example = entry.get("example");
            if (id != null && example != null && !example.isNull()) {
                examples.set(id, example.deepCopy());
                entry.remove("example");
            }
        }
        if (examples.isEmpty()) {
            responseValue.remove(KEY_EXAMPLES);
        }
    }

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