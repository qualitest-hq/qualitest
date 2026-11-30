package com.qualitest.project.support;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.qualitest.api.util.ApiConfigBodyModes;
import com.qualitest.api.util.ApiConfigJsonSupport;
import com.qualitest.flow.http.RequestValueSupport;
import com.qualitest.project.domain.TestProjectApi;
import com.qualitest.project.result.TestProjectApiResult;
import lombok.Builder;
import lombok.Getter;

import java.util.Iterator;
import java.util.Map;

/**
 * 把接口结构配置与测值合成为运行时可发出的请求/响应配置。
 * <p>
 * 库中 request_config / response_config 只存结构定义；
 * test_value_config.request 存接口测值四桶（headers/query/path/body），
 * test_value_config.response.examplesById 存响应示例。
 * {@link #resolve} 叠接口测值到结构行与 {@code body.json.example}，供调试台编辑；
 * {@link #issueForRun} 一次给出叠层 requestConfig + 四桶测值供跑流组包/门禁；
 * JSON 正文不写回结构，组包直读四桶 {@code body}。
 * 叠正文测值时不修改 body.mode：mode=none 时不发正文。
 */
public final class TestProjectApiEffectiveConfigResolver {

    private TestProjectApiEffectiveConfigResolver() {
    }

    /**
     * 由库中 API 实体合成运行时有效配置。
     * headers、cookies、前后置脚本、biz_code_config、test_value_config 原样带出。
     * api 为 null 时返回空 JSON 占位，避免空指针。
     */
    public static EffectiveApiConfig resolve(TestProjectApi api) {
        if (api == null) {
            return EffectiveApiConfig.builder()
                    .requestConfig("{}")
                    .responseConfig("{}")
                    .headers("{}")
                    .cookies("{}")
                    .build();
        }
        ObjectNode testValue = ApiConfigJsonSupport.parseObjectOrEmpty(api.getTestValueConfig());
        ObjectNode testResponse = ApiConfigJsonSupport.objectOrEmpty(testValue.get("response"));
        JSONObject requestValue = RequestValueSupport.fromTestValueConfig(api);

        String requestConfig = overlayRequestValue(api.getRequestConfig(), requestValue);
        String responseConfig = overlayResponse(
                api.getResponseConfig(),
                ApiConfigJsonSupport.objectOrEmpty(testResponse.get("examplesById")));

        return EffectiveApiConfig.builder()
                .requestConfig(requestConfig)
                .responseConfig(responseConfig)
                .headers(api.getHeaders())
                .cookies(api.getCookies())
                .preRequestScript(api.getPreRequestScript())
                .postRequestScript(api.getPostRequestScript())
                .bizCodeConfig(api.getBizCodeConfig())
                .testValueConfig(api.getTestValueConfig())
                .build();
    }

    /**
     * Web 详情读路径：就地替换 Result 的 requestConfig、responseConfig 为叠加后的有效 JSON。
     * testValueConfig、bizCodeConfig 等其它列保持库中原值。
     */
    public static void overlayResultConfigs(TestProjectApiResult result) {
        if (result == null) {
            return;
        }
        EffectiveApiConfig effective = resolve(TestProjectApi.builder()
                .requestConfig(result.getRequestConfig())
                .responseConfig(result.getResponseConfig())
                .testValueConfig(result.getTestValueConfig())
                .headers(result.getHeaders())
                .cookies(result.getCookies())
                .preRequestScript(result.getPreRequestScript())
                .postRequestScript(result.getPostRequestScript())
                .bizCodeConfig(result.getBizCodeConfig())
                .build());
        result.setRequestConfig(effective.getRequestConfig());
        result.setResponseConfig(effective.getResponseConfig());
    }

    /**
     * 把四桶测值叠进请求结构副本（调试台路径）。
     * headers/query/path 写参数行；表单写行 value；其余写入 body.json.example。
     * 跑流请用 {@link #issuedRequestConfig}（JSON 不写回结构）。
     */
    public static String overlayRequestValue(String rawRequestConfig, JSONObject requestValue) {
        return overlayRequestValue(rawRequestConfig, requestValue, true);
    }

    /**
     * 把四桶测值叠进请求结构副本。
     * {@code writeJsonExample=true}：非表单 mode 写入 body.json.example（调试）；
     * {@code false}：只叠表单行，JSON 正文不写回结构（跑流直读四桶 body）。
     */
    private static String overlayRequestValue(String rawRequestConfig, JSONObject requestValue,
                                              boolean writeJsonExample) {
        if (RequestValueSupport.isEmpty(requestValue)) {
            return rawRequestConfig != null ? rawRequestConfig : "{}";
        }
        ObjectNode root = ApiConfigJsonSupport.parseObjectOrEmpty(rawRequestConfig);
        applyMapToParamArray(ensureArrayField(root, "declaredHeaders"),
                requestValue.getJSONObject(RequestValueSupport.KEY_HEADERS));
        applyMapToParamArray(ensureArrayField(root, "queryParams"),
                requestValue.getJSONObject(RequestValueSupport.KEY_QUERY));
        applyMapToParamArray(ensureArrayField(root, "pathParams"),
                requestValue.getJSONObject(RequestValueSupport.KEY_PATH));
        Object bodyVal = requestValue.get(RequestValueSupport.KEY_BODY);
        if (bodyVal != null) {
            JsonNode bodyNode = bodyVal instanceof JsonNode jn
                    ? jn
                    : parseJsonNodeQuietly(JSON.toJSONString(bodyVal));
            if (bodyNode != null) {
                applyBodyBucket(root, bodyNode, writeJsonExample);
            }
        }
        return ApiConfigJsonSupport.writeCompact(root);
    }

    /**
     * 接受 Map / JSON 字符串 / JsonNode 等形态的四桶对象，规范化后叠到请求配置上。
     */
    public static String overlayRequestValueRaw(String rawRequestConfig, Object requestValueRaw) {
        Object coerce = requestValueRaw;
        if (requestValueRaw instanceof JsonNode jn) {
            if (!jn.isObject() || jn.isEmpty()) {
                return rawRequestConfig != null ? rawRequestConfig : "{}";
            }
            coerce = jn.toString();
        }
        JSONObject rvObj = null;
        if (coerce instanceof Map<?, ?> map) {
            rvObj = new JSONObject(map);
        } else if (coerce instanceof String text && !text.isBlank()) {
            try {
                rvObj = JSON.parseObject(text);
            } catch (Exception ignored) {
                rvObj = null;
            }
        } else if (coerce instanceof JSONObject jo) {
            rvObj = jo;
        }
        JSONObject rv = RequestValueSupport.fromRequestObject(rvObj, rawRequestConfig);
        return overlayRequestValue(rawRequestConfig, rv, true);
    }

    /** 按 name→value 写入参数行数组。 */
    private static void applyMapToParamArray(ArrayNode rows, JSONObject map) {
        if (rows == null || map == null || map.isEmpty()) {
            return;
        }
        for (String name : map.keySet()) {
            String key = name == null ? null : name.trim();
            if (key == null || key.isEmpty()) {
                continue;
            }
            Object raw = map.get(name);
            JsonNode def = raw == null
                    ? JsonNodeFactory.instance.nullNode()
                    : parseJsonNodeQuietly(JSON.toJSONString(raw));
            if (def == null) {
                def = JsonNodeFactory.instance.textNode(String.valueOf(raw));
            }
            writeParamValue(upsertParamRow(rows, key), def);
        }
    }

    private static JsonNode parseJsonNodeQuietly(String json) {
        try {
            return ApiConfigJsonSupport.readTree(json);
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 节点 data 是否显式带有 requestValue 字段（含空对象）。
     * 显式空对象表示本跳故意不测值，不再回落接口测值。
     */
    private static boolean nodeHasExplicitRequestValue(Object nodeData) {
        if (nodeData instanceof JSONObject obj) {
            return obj.containsKey(RequestValueSupport.NODE_KEY);
        }
        if (nodeData instanceof Map<?, ?> map) {
            return map.containsKey(RequestValueSupport.NODE_KEY);
        }
        return false;
    }

    /**
     * 按当前 body.mode 叠正文测值：
     * urlencoded / form-data 把对象字段写入对应行；
     * 其余仅在 {@code writeJsonExample} 时写入 body.json.example（调试）。
     * mode=none 或不写 JSON 槽时跳过。不升格 mode。
     */
    private static void applyBodyBucket(ObjectNode root, JsonNode bodyVal, boolean writeJsonExample) {
        if (bodyVal == null || bodyVal.isNull()) {
            return;
        }
        JsonNode body = root.get("body");
        if (body == null || !body.isObject()) {
            return;
        }
        ObjectNode bodyObj = (ObjectNode) body;
        String mode = ApiConfigJsonSupport.textField(bodyObj, "mode");
        if (ApiConfigBodyModes.isUrlencoded(mode)) {
            applyBodyBucketToUrlencoded(bodyObj, bodyVal);
            return;
        }
        if (ApiConfigBodyModes.isFormData(mode) && bodyVal.isObject()) {
            JSONObject map = JSON.parseObject(bodyVal.toString());
            applyMapToParamArray(ensureArrayField(bodyObj, "formData"), map);
            return;
        }
        if (mode != null && "none".equalsIgnoreCase(mode.trim())) {
            return;
        }
        if (writeJsonExample) {
            applyBodyJsonExample(bodyObj, bodyVal);
        }
    }

    /** 保证 parent[field] 为数组并返回；原先非数组则新建空数组 */
    private static ArrayNode ensureArrayField(ObjectNode parent, String field) {
        JsonNode existing = parent.get(field);
        if (existing != null && existing.isArray()) {
            return (ArrayNode) existing;
        }
        ArrayNode created = JsonNodeFactory.instance.arrayNode();
        parent.set(field, created);
        return created;
    }

    /**
     * 按 name 取参数行：无则追加启用行；有且禁用则重新启用（覆盖即要发出）。
     */
    private static ObjectNode upsertParamRow(ArrayNode rows, String name) {
        ObjectNode row = findParamRowByName(rows, name);
        if (row == null) {
            row = JsonNodeFactory.instance.objectNode();
            row.put("name", name);
            row.put("type", "string");
            row.put("_enabled", true);
            rows.add(row);
            return row;
        }
        JsonNode enabled = row.get("_enabled");
        if (enabled != null && enabled.isBoolean() && !enabled.asBoolean()) {
            row.put("_enabled", true);
        }
        return row;
    }

    /** 把 JsonNode 测值写入行的 value 字段 */
    private static void writeParamValue(ObjectNode row, JsonNode def) {
        if (def == null || def.isNull()) {
            row.put("value", "");
        } else if (def.isTextual()) {
            row.put("value", def.asText());
        } else if (def.isValueNode()) {
            row.put("value", def.asText());
        } else {
            row.put("value", def.toString());
        }
    }

    /** 在参数数组中按 name 查找行 */
    private static ObjectNode findParamRowByName(ArrayNode rows, String name) {
        for (JsonNode item : rows) {
            if (!item.isObject()) {
                continue;
            }
            ObjectNode row = (ObjectNode) item;
            if (name.equals(ApiConfigJsonSupport.textField(row, "name"))) {
                return row;
            }
        }
        return null;
    }

    /**
     * 去掉请求配置里 body.json.example（及历史残留 wire）。
     * example 可能是导入残留或调试已烤进结构的测值；跑流发正文前先剥掉。
     */
    public static String stripBodyExample(String rawRequestConfig) {
        ObjectNode root = ApiConfigJsonSupport.parseObjectOrEmpty(rawRequestConfig);
        JsonNode body = root.get("body");
        if (body != null && body.isObject()) {
            ObjectNode bodyObj = (ObjectNode) body;
            JsonNode json = bodyObj.get("json");
            if (json != null && json.isObject()) {
                ObjectNode jsonObj = (ObjectNode) json;
                jsonObj.remove("example");
                jsonObj.remove("wire");
            }
        }
        return ApiConfigJsonSupport.writeCompact(root);
    }

    /**
     * 解析跑流用的四桶测值：节点 requestValue；未写且非显式空对象时回落接口测值。
     */
    public static JSONObject resolveIssuedRequestValue(TestProjectApi api, Object nodeData) {
        JSONObject nodeRv = RequestValueSupport.fromNodeData(nodeData, api);
        if (RequestValueSupport.isEmpty(nodeRv) && !nodeHasExplicitRequestValue(nodeData)) {
            return RequestValueSupport.fromTestValueConfig(api);
        }
        return nodeRv != null ? nodeRv : new JSONObject();
    }

    /**
     * 一次算出跑流所需：叠层后的 requestConfig + 四桶测值（避免组包/门禁各解析一遍）。
     * 调试台应走 {@link #resolve}，不要用本方法。
     */
    public static IssuedHttpOverlay issueForRun(TestProjectApi api, Object nodeData) {
        JSONObject requestValue = resolveIssuedRequestValue(api, nodeData);
        String base = "{}";
        if (api != null && api.getRequestConfig() != null && !api.getRequestConfig().isBlank()) {
            base = api.getRequestConfig();
        }
        base = stripBodyExample(base);
        // writeJsonExample=false：JSON 不进结构；表单仍写行 value
        String overlaid = overlayRequestValue(base, requestValue, false);
        JSONObject requestConfig = parseObjectOrEmpty(overlaid);
        return new IssuedHttpOverlay(requestConfig, requestValue);
    }

    /**
     * 合成跑流用的 requestConfig 副本（内部走 {@link #issueForRun}）。
     */
    public static JSONObject issuedRequestConfig(TestProjectApi api, Object nodeData) {
        return issueForRun(api, nodeData).requestConfig();
    }

    private static JSONObject parseObjectOrEmpty(String json) {
        if (json == null || json.isBlank()) {
            return new JSONObject();
        }
        try {
            JSONObject parsed = JSON.parseObject(json);
            return parsed != null ? parsed : new JSONObject();
        } catch (Exception e) {
            return new JSONObject();
        }
    }

    /**
     * 把 body 桶整段写入已定位的 body 对象上的 json.example。
     * 调用方须已排除 urlencoded / form-data / none。
     */
    private static void applyBodyJsonExample(ObjectNode bodyObj, JsonNode bodyVal) {
        if (bodyVal == null || bodyVal.isNull() || bodyObj == null) {
            return;
        }
        ObjectNode jsonPart = bodyObj.has("json") && bodyObj.get("json").isObject()
                ? (ObjectNode) bodyObj.get("json")
                : JsonNodeFactory.instance.objectNode();
        jsonPart.set("example", bodyVal.isTextual()
                ? JsonNodeFactory.instance.textNode(bodyVal.asText())
                : bodyVal.deepCopy());
        bodyObj.set("json", jsonPart);
    }

    /**
     * 跑流组包/门禁共用的 issued 快照：结构叠层结果 + 四桶测值。
     */
    public record IssuedHttpOverlay(JSONObject requestConfig, JSONObject requestValue) {
        public IssuedHttpOverlay {
            if (requestConfig == null) {
                requestConfig = new JSONObject();
            }
            if (requestValue == null) {
                requestValue = new JSONObject();
            }
        }

        /** 四桶 body；无则 null */
        public Object bodyBucket() {
            return requestValue.get(RequestValueSupport.KEY_BODY);
        }
    }

    /** 对象型 body 桶按字段写入 urlencoded 行 value。 */
    private static void applyBodyBucketToUrlencoded(ObjectNode bodyObj, JsonNode bodyVal) {
        if (!bodyVal.isObject()) {
            return;
        }
        ArrayNode rows = ensureArrayField(bodyObj, "urlencoded");
        Iterator<Map.Entry<String, JsonNode>> fields = bodyVal.fields();
        while (fields.hasNext()) {
            Map.Entry<String, JsonNode> entry = fields.next();
            String name = entry.getKey() == null ? null : entry.getKey().trim();
            if (name == null || name.isEmpty()) {
                continue;
            }
            writeParamValue(upsertParamRow(rows, name), entry.getValue());
        }
    }

    /**
     * 把 examplesById 里各响应 id 对应的 example 写回 responses[].example 后序列化。
     */
    private static String overlayResponse(String raw, ObjectNode examplesById) {
        ObjectNode root = ApiConfigJsonSupport.parseObjectOrEmpty(raw);
        JsonNode responsesNode = root.get("responses");
        if (responsesNode == null || !responsesNode.isArray()) {
            return ApiConfigJsonSupport.writeCompact(root);
        }
        ArrayNode responses = (ArrayNode) responsesNode;
        for (JsonNode item : responses) {
            if (!item.isObject()) {
                continue;
            }
            ObjectNode entry = (ObjectNode) item;
            String id = ApiConfigJsonSupport.textField(entry, "id");
            if (id != null && examplesById.has(id)) {
                entry.set("example", examplesById.get(id).deepCopy());
            }
        }
        return ApiConfigJsonSupport.writeCompact(root);
    }

    /**
     * 合成后的有效配置快照。
     * toApiView 可生成只替换配置字段、保留身份信息的 API 副本，供转发与脚本执行使用。
     */
    @Getter
    @Builder
    public static class EffectiveApiConfig {
        /** 叠入接口测值四桶后的 request_config */
        private final String requestConfig;
        /** 叠入 examplesById 后的 response_config */
        private final String responseConfig;
        /** 请求头 JSON，原样传递 */
        private final String headers;
        /** Cookie JSON，原样传递 */
        private final String cookies;
        /** 前置脚本，原样传递 */
        private final String preRequestScript;
        /** 后置脚本，原样传递 */
        private final String postRequestScript;
        /** 业务 code 白名单 JSON，原样传递 */
        private final String bizCodeConfig;
        /** 接口测值原始 JSON（四桶 + 响应示例），原样传递 */
        private final String testValueConfig;

        /**
         * 复制源 API 的 id、项目 id、路径与鉴权标签，其余请求/响应/覆盖层字段使用本快照中的有效值。
         * authConfig 必须原样带回：跑流 mergeHeaders 依此判断 none/inherit，丢失会把免登录接口当成 inherit。
         */
        public TestProjectApi toApiView(TestProjectApi source) {
            TestProjectApi view = new TestProjectApi();
            view.setTestProjectApiId(source.getTestProjectApiId());
            view.setTestProjectId(source.getTestProjectId());
            view.setApiPath(source.getApiPath());
            view.setAuthConfig(source.getAuthConfig());
            view.setRequestConfig(requestConfig);
            view.setResponseConfig(responseConfig);
            view.setHeaders(headers);
            view.setCookies(cookies);
            view.setPreRequestScript(preRequestScript);
            view.setPostRequestScript(postRequestScript);
            view.setBizCodeConfig(bizCodeConfig);
            view.setTestValueConfig(testValueConfig);
            return view;
        }
    }
}
