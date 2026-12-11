package com.qualitest.api.service;

import cn.hutool.core.util.StrUtil;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.qualitest.api.result.ApiImportMergeResult;
import com.qualitest.api.result.ApiImportMergeSummary;
import com.qualitest.api.util.ApiConfigJsonSupport;
import com.qualitest.api.util.ApiImportConfigPipeline;
import com.qualitest.api.util.ApiSchemaSoftMergeSupport;
import com.qualitest.api.util.ApiTestValuePeelSupport;
import com.qualitest.api.util.ExpectedResponseKindSupport;
import com.qualitest.project.domain.TestProjectApi;
import org.springframework.stereotype.Service;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * 已有接口再次导入时：合并请求/响应结构，并把上传包里的调试测值写入 request_value / response_value。
 */
@Service
public class ApiImportMergeService {

    private static final String FIELD_QUERY = "queryParams";
    private static final String FIELD_PATH = "pathParams";
    private static final String FIELD_HEADERS = "headerParams";
    private static final String FIELD_COOKIES = "cookieParams";

    public ApiImportMergeResult merge(TestProjectApi existing, String incomingRequestRaw, String incomingResponseRaw) {
        ApiImportMergeSummary summary = ApiImportMergeSummary.builder().build();

        ObjectNode incomingRequest = ApiConfigJsonSupport.parseObjectOrEmpty(
                ApiImportConfigPipeline.normalizeAndEnrichRequest(incomingRequestRaw));
        ObjectNode incomingResponse = ApiConfigJsonSupport.parseObjectOrEmpty(
                ApiImportConfigPipeline.normalizeAndEnrichResponse(incomingResponseRaw));

        ObjectNode existingRequest = ApiConfigJsonSupport.parseObjectOrEmpty(existing.getRequestConfig());
        ObjectNode existingResponse = ApiConfigJsonSupport.parseObjectOrEmpty(existing.getResponseConfig());

        ObjectNode requestValue = ApiConfigJsonSupport.parseObjectOrEmpty(existing.getRequestValue());
        ObjectNode responseValue = ApiConfigJsonSupport.parseObjectOrEmpty(existing.getResponseValue());

        ObjectNode mergedRequest = mergeRequestConfig(existingRequest, incomingRequest, requestValue, summary);
        boolean incomingExplicitKind = hasExplicitResponseKind(incomingResponseRaw);
        ObjectNode mergedResponse = mergeResponseConfig(
                existingResponse, incomingResponse, responseValue, summary, incomingExplicitKind);

        summary.setSchemaUpdated(true);

        return ApiImportMergeResult.builder()
                .requestConfig(ApiConfigJsonSupport.writeCompact(mergedRequest))
                .responseConfig(ApiConfigJsonSupport.writeCompact(mergedResponse))
                .requestValue(ApiConfigJsonSupport.writeCompact(requestValue))
                .responseValue(ApiConfigJsonSupport.writeCompact(responseValue))
                .mergeSummary(summary)
                .build();
    }

    private static ObjectNode mergeRequestConfig(
            ObjectNode existing,
            ObjectNode incoming,
            ObjectNode requestValue,
            ApiImportMergeSummary summary) {
        ObjectNode out = incoming.deepCopy();

        mergeParamArray(FIELD_QUERY, existing, incoming, out, summary);
        mergeParamArray(FIELD_PATH, existing, incoming, out, summary);
        mergeParamArray(FIELD_HEADERS, existing, incoming, out, summary);
        mergeParamArray(FIELD_COOKIES, existing, incoming, out, summary);

        mergeBodySchema(existing, out);
        JsonNode preservedBody =
                requestValue.has("body") ? requestValue.get("body").deepCopy() : null;
        ApiTestValuePeelSupport.peelRequest(out, requestValue);
        if (preservedBody != null) {
            requestValue.set("body", preservedBody);
        }
        if (requestValue.has("body")) {
            summary.addUserPreserved("body");
        }
        return out;
    }

    private static void mergeParamArray(
            String field,
            ObjectNode existing,
            ObjectNode incoming,
            ObjectNode out,
            ApiImportMergeSummary summary) {
        ArrayNode existingArr = ApiConfigJsonSupport.arrayOrEmpty(existing.get(field));
        ArrayNode incomingArr = ApiConfigJsonSupport.arrayOrEmpty(incoming.get(field));

        Map<String, JsonNode> existingByName = indexByName(existingArr);
        Map<String, JsonNode> incomingByName = indexByName(incomingArr);
        Set<String> removedNames = new HashSet<>(existingByName.keySet());
        removedNames.removeAll(incomingByName.keySet());

        for (String removed : removedNames) {
            trackParamRemoved(summary, field, removed);
        }

        ArrayNode mergedArr = JsonNodeFactory.instance.arrayNode();
        for (JsonNode incomingParam : incomingArr) {
            String name = ApiConfigJsonSupport.textField(incomingParam, "name");
            ObjectNode stripped = stripParamValue(incomingParam);
            if (name == null) {
                mergedArr.add(stripped);
                continue;
            }
            JsonNode localParam = existingByName.get(name);
            if (localParam == null) {
                trackParamAdded(summary, field, name);
                mergedArr.add(stripped);
            } else {
                mergedArr.add(ApiSchemaSoftMergeSupport.mergeParamNode(localParam, stripped));
            }
        }
        out.set(field, mergedArr);
    }

    private static void mergeBodySchema(ObjectNode existing, ObjectNode out) {
        JsonNode outBody = out.get("body");
        if (outBody == null || !outBody.isObject()) {
            return;
        }
        JsonNode outJson = outBody.get("json");
        if (outJson == null || !outJson.isObject()) {
            return;
        }

        JsonNode localSchema = null;
        JsonNode existingBody = existing.get("body");
        if (existingBody != null && existingBody.isObject()) {
            JsonNode existingJson = existingBody.get("json");
            if (existingJson != null && existingJson.isObject()) {
                localSchema = existingJson.get("schema");
            }
        }

        ApiSchemaSoftMergeSupport.setOrNull(
                (ObjectNode) outJson,
                "schema",
                ApiSchemaSoftMergeSupport.mergeSchema(localSchema, outJson.get("schema")));
    }

    /** 上传的原始响应配置是否显式带了期望响应形态（规范化后一定有值，故必须看原文）。 */
    private static boolean hasExplicitResponseKind(String incomingResponseRaw) {
        ObjectNode raw = ApiConfigJsonSupport.parseObjectOrEmpty(incomingResponseRaw);
        return raw.hasNonNull(ExpectedResponseKindSupport.FIELD);
    }

    private static ObjectNode mergeResponseConfig(
            ObjectNode existing,
            ObjectNode incoming,
            ObjectNode responseValue,
            ApiImportMergeSummary summary,
            boolean incomingHasKind) {
        ObjectNode out = JsonNodeFactory.instance.objectNode();
        String incomingKind = ExpectedResponseKindSupport.fromObjectNode(incoming);
        boolean existingHasKind = existing != null
                && existing.hasNonNull(ExpectedResponseKindSupport.FIELD);
        String existingKind = ExpectedResponseKindSupport.fromObjectNode(existing);
        // 上传未显式指定时保留库内已有形态；库内也没有才采用推断值
        ExpectedResponseKindSupport.putOnObjectNode(out,
                incomingHasKind || !existingHasKind ? incomingKind : existingKind);

        ArrayNode existingResponses = ApiConfigJsonSupport.arrayOrEmpty(existing.get("responses"));
        ArrayNode incomingResponses = ApiConfigJsonSupport.arrayOrEmpty(incoming.get("responses"));
        ObjectNode examples = ApiConfigJsonSupport.ensureObject(responseValue, ApiTestValuePeelSupport.KEY_EXAMPLES);

        Map<String, JsonNode> existingByKey = indexResponses(existingResponses);
        Map<String, JsonNode> incomingByKey = indexResponses(incomingResponses);

        for (String key : existingByKey.keySet()) {
            if (!incomingByKey.containsKey(key)) {
                JsonNode old = existingByKey.get(key);
                String id = ApiConfigJsonSupport.textField(old, "id");
                if (id != null && examples.has(id)) {
                    examples.remove(id);
                }
            }
        }

        ArrayNode mergedResponses = JsonNodeFactory.instance.arrayNode();
        for (JsonNode incomingEntry : incomingResponses) {
            ObjectNode mergedEntry = incomingEntry.deepCopy();
            String id = ApiConfigJsonSupport.textField(incomingEntry, "id");
            String key = responseKey(incomingEntry);

            JsonNode oldEntry = existingByKey.get(key);
            if (oldEntry != null) {
                ApiSchemaSoftMergeSupport.setOrNull(
                        mergedEntry,
                        "schema",
                        ApiSchemaSoftMergeSupport.mergeSchema(
                                oldEntry.get("schema"), incomingEntry.get("schema")));
            }
            captureResponseExample(incomingEntry, id, examples);
            mergedEntry.remove("example");
            if (id != null && examples.has(id)) {
                summary.addUserPreserved("responseExample:" + id);
            }
            mergedResponses.add(mergedEntry);
        }
        out.set("responses", mergedResponses);
        if (examples.isEmpty()) {
            responseValue.remove(ApiTestValuePeelSupport.KEY_EXAMPLES);
        }
        return out;
    }

    private static void captureResponseExample(JsonNode entry, String id, ObjectNode examples) {
        if (id == null || entry == null || !entry.has("example") || entry.get("example").isNull()) {
            return;
        }
        if (!examples.has(id)) {
            examples.set(id, entry.get("example").deepCopy());
        }
    }

    private static ObjectNode stripParamValue(JsonNode param) {
        ObjectNode copy = param.deepCopy();
        copy.remove("value");
        return copy;
    }

    private static Map<String, JsonNode> indexByName(ArrayNode arr) {
        Map<String, JsonNode> map = new LinkedHashMap<>();
        for (JsonNode node : arr) {
            String name = ApiConfigJsonSupport.textField(node, "name");
            if (name != null) {
                map.put(name, node);
            }
        }
        return map;
    }

    private static Map<String, JsonNode> indexResponses(ArrayNode arr) {
        Map<String, JsonNode> map = new LinkedHashMap<>();
        for (JsonNode node : arr) {
            map.put(responseKey(node), node);
        }
        return map;
    }

    private static String responseKey(JsonNode entry) {
        String id = ApiConfigJsonSupport.textField(entry, "id");
        if (StrUtil.isNotBlank(id)) {
            return "id:" + id;
        }
        int status = entry != null && entry.has("httpStatus") ? entry.get("httpStatus").asInt(200) : 200;
        String name = entry != null && entry.has("name") ? entry.get("name").asText("") : "";
        return "status:" + status + ":name:" + name;
    }

    private static void trackParamAdded(ApiImportMergeSummary summary, String field, String name) {
        switch (field) {
            case FIELD_QUERY -> summary.getQueryParamsAdded().add(name);
            case FIELD_PATH -> summary.getPathParamsAdded().add(name);
            default -> { }
        }
    }

    private static void trackParamRemoved(ApiImportMergeSummary summary, String field, String name) {
        switch (field) {
            case FIELD_QUERY -> summary.getQueryParamsRemoved().add(name);
            case FIELD_PATH -> summary.getPathParamsRemoved().add(name);
            default -> { }
        }
    }
}