package com.qualitest.api.util;

import cn.hutool.core.util.StrUtil;
import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.qualitest.api.params.ApiImportParams;
import com.qualitest.common.exception.ServiceException;
import com.qualitest.project.domain.TestProjectTemplate;

import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 导入链路废弃字段检测：发现旧键名则整批拒绝。
 */
public final class ImportLegacyNameGuard {

    /** 接口导入项顶层废弃键 */
    private static final Set<String> API_ITEM_TOP_LEGACY = Set.of(
            "testValueConfig",
            "designHints");

    /** requestConfig / responseConfig 子树内废弃键 */
    private static final Set<String> CONFIG_SUBTREE_LEGACY = Set.of(
            "declaredHeaders",
            "configVersion",
            "examplesById",
            "removedParams",
            "archivedExamples");

    /** 导入包 JSON 顶层废弃键（与 formatVersion 无关） */
    private static final Set<String> PACK_ROOT_LEGACY = Set.of("configVersion");

    /** 流程图节点 data 上废弃键 */
    private static final Set<String> FLOW_NODE_DATA_LEGACY = Set.of(
            "callMode",
            "statusCheck",
            "apiAuthMode",
            "authProfileId",
            "requestBody");

    private ImportLegacyNameGuard() {
    }

    /**
     * 校验 API 批量导入包，含任意旧字段则抛业务异常。
     */
    public static void assertNoLegacyApiImport(ApiImportParams params) {
        if (params == null) {
            return;
        }
        if (params.getUnknownFields() != null) {
            for (String key : PACK_ROOT_LEGACY) {
                if (params.getUnknownFields().containsKey(key)) {
                    throw legacyField(key);
                }
            }
        }
        List<ApiImportParams.ApiImportItem> list = params.getApiList();
        if (list == null || list.isEmpty()) {
            return;
        }
        for (ApiImportParams.ApiImportItem item : list) {
            assertNoLegacyApiImportItem(item);
        }
    }

    /**
     * 校验 MCP import_apis 单条原始 item 对象。
     */
    public static void assertNoLegacyMcpRawItem(JSONObject item) {
        if (item == null || item.isEmpty()) {
            return;
        }
        for (String key : API_ITEM_TOP_LEGACY) {
            if (item.containsKey(key)) {
                throw legacyField(key);
            }
        }
        for (String key : PACK_ROOT_LEGACY) {
            if (item.containsKey(key)) {
                throw legacyField(key);
            }
        }
        for (String key : CONFIG_SUBTREE_LEGACY) {
            if (item.containsKey(key)) {
                throw legacyField(key);
            }
        }
        Object requestConfig = item.get("requestConfig");
        if (requestConfig != null) {
            String found = findLegacyInConfigSubtree(toJsonNode(requestConfig));
            if (found != null) {
                throw legacyField(found);
            }
        }
        Object responseConfig = item.get("responseConfig");
        if (responseConfig != null) {
            String found = findLegacyInConfigSubtree(toJsonNode(responseConfig));
            if (found != null) {
                throw legacyField(found);
            }
        }
    }

    /**
     * 校验项目模板完整包 / 精简包 JSON 根节点。
     */
    public static void assertNoLegacyTemplatePack(JsonNode root) {
        if (root == null || !root.isObject()) {
            return;
        }
        String packRoot = firstLegacyObjectKey(root, PACK_ROOT_LEGACY);
        if (packRoot != null) {
            throw legacyField(packRoot);
        }
        JsonNode templateApis = root.get("templateApis");
        if (templateApis != null && templateApis.isArray()) {
            scanPrefabApiArray(templateApis);
        }
        JsonNode slimApis = root.get("apis");
        if (slimApis != null && slimApis.isArray()) {
            scanPrefabApiArray(slimApis);
        }
        JsonNode templateFlows = root.get("templateFlows");
        if (templateFlows != null && templateFlows.isArray()) {
            scanTemplateFlows(templateFlows);
        }
    }

    /**
     * 校验项目鉴权配置原始 JSON：每个 Profile 的预制接口 apis[] 含旧字段则拒绝。
     * 非法 JSON 或结构不符时不在此处报错，交给后续解析。
     */
    public static void assertNoLegacyAuthConfigJson(String raw) {
        if (StrUtil.isBlank(raw)) {
            return;
        }
        JsonNode root;
        try {
            root = ApiConfigJsonSupport.readTree(raw.trim());
        } catch (JsonProcessingException e) {
            return;
        }
        JsonNode profiles = root == null ? null : root.get("authProfiles");
        if (profiles == null || !profiles.isArray()) {
            return;
        }
        for (JsonNode profile : profiles) {
            JsonNode apis = profile == null ? null : profile.get("apis");
            if (apis != null && apis.isArray()) {
                scanPrefabApiArray(apis);
            }
        }
    }

    /**
     * 校验库内模板实体上的预制接口与预制流 JSON。
     */
    public static void assertNoLegacyTemplateEntity(TestProjectTemplate template) {
        if (template == null) {
            return;
        }
        if (StrUtil.isNotBlank(template.getTemplateApis())) {
            JsonNode apis = parseJsonArrayOrThrow(template.getTemplateApis(), "templateApis");
            scanPrefabApiArray(apis);
        }
        if (StrUtil.isNotBlank(template.getTemplateFlows())) {
            JsonNode flows = parseJsonArrayOrThrow(template.getTemplateFlows(), "templateFlows");
            scanTemplateFlows(flows);
        }
    }

    private static void assertNoLegacyApiImportItem(ApiImportParams.ApiImportItem item) {
        if (item == null) {
            return;
        }
        if (item.getUnknownFields() != null) {
            for (String key : API_ITEM_TOP_LEGACY) {
                if (item.getUnknownFields().containsKey(key)) {
                    throw legacyField(key);
                }
            }
        }
        String inRequest = findLegacyInConfigJsonString(item.getRequestConfig());
        if (inRequest != null) {
            throw legacyField(inRequest);
        }
        String inResponse = findLegacyInConfigJsonString(item.getResponseConfig());
        if (inResponse != null) {
            throw legacyField(inResponse);
        }
    }

    private static void scanPrefabApiArray(JsonNode array) {
        if (array == null || !array.isArray()) {
            return;
        }
        for (JsonNode api : array) {
            scanPrefabApiObject(api);
        }
    }

    private static void scanPrefabApiObject(JsonNode api) {
        if (api == null || !api.isObject()) {
            return;
        }
        String top = firstLegacyObjectKey(api, API_ITEM_TOP_LEGACY);
        if (top != null) {
            throw legacyField(top);
        }
        JsonNode requestConfig = api.get("requestConfig");
        if (requestConfig != null) {
            String found = findLegacyInConfigSubtree(requestConfig);
            if (found != null) {
                throw legacyField(found);
            }
        }
        JsonNode responseConfig = api.get("responseConfig");
        if (responseConfig != null) {
            String found = findLegacyInConfigSubtree(responseConfig);
            if (found != null) {
                throw legacyField(found);
            }
        }
    }

    private static void scanTemplateFlows(JsonNode flows) {
        for (JsonNode flow : flows) {
            if (flow == null || !flow.isObject()) {
                continue;
            }
            JsonNode graph = flow.get("graphJson");
            if (graph == null || graph.isNull()) {
                graph = flow.get("graph");
            }
            if (graph == null || !graph.isObject()) {
                continue;
            }
            JsonNode nodes = graph.get("nodes");
            if (nodes == null || !nodes.isArray()) {
                continue;
            }
            for (JsonNode node : nodes) {
                if (node == null || !node.isObject()) {
                    continue;
                }
                JsonNode data = node.get("data");
                if (data != null && data.isObject()) {
                    String legacy = firstLegacyObjectKey(data, FLOW_NODE_DATA_LEGACY);
                    if (legacy != null) {
                        throw legacyField(legacy);
                    }
                }
            }
        }
    }

    private static String findLegacyInConfigJsonString(String raw) {
        if (StrUtil.isBlank(raw)) {
            return null;
        }
        try {
            return findLegacyInConfigSubtree(ApiConfigJsonSupport.readTree(raw));
        } catch (JsonProcessingException e) {
            return null;
        }
    }

    private static String findLegacyInConfigSubtree(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        if (node.isObject()) {
            Iterator<Map.Entry<String, JsonNode>> it = node.fields();
            while (it.hasNext()) {
                Map.Entry<String, JsonNode> entry = it.next();
                if (CONFIG_SUBTREE_LEGACY.contains(entry.getKey())) {
                    return entry.getKey();
                }
                String nested = findLegacyInConfigSubtree(entry.getValue());
                if (nested != null) {
                    return nested;
                }
            }
        } else if (node.isArray()) {
            for (JsonNode child : node) {
                String nested = findLegacyInConfigSubtree(child);
                if (nested != null) {
                    return nested;
                }
            }
        }
        return null;
    }

    private static String firstLegacyObjectKey(JsonNode object, Set<String> legacyKeys) {
        if (object == null || !object.isObject()) {
            return null;
        }
        Iterator<String> names = object.fieldNames();
        while (names.hasNext()) {
            String name = names.next();
            if (legacyKeys.contains(name)) {
                return name;
            }
        }
        return null;
    }

    private static JsonNode parseJsonArrayOrThrow(String raw, String label) {
        try {
            JsonNode node = ApiConfigJsonSupport.readTree(raw);
            if (!node.isArray()) {
                throw new ServiceException(label + " 须为 JSON 数组");
            }
            return node;
        } catch (JsonProcessingException e) {
            throw new ServiceException(label + " 不是合法 JSON");
        }
    }

    private static JsonNode toJsonNode(Object raw) {
        if (raw == null) {
            return null;
        }
        if (raw instanceof JsonNode jn) {
            return jn;
        }
        try {
            if (raw instanceof String s) {
                if (s.isBlank()) {
                    return null;
                }
                return ApiConfigJsonSupport.readTree(s);
            }
            return ApiConfigJsonSupport.readTree(JSON.toJSONString(raw));
        } catch (Exception e) {
            return null;
        }
    }

    private static ServiceException legacyField(String field) {
        return new ServiceException(
                "导入包包含已废弃字段「" + field + "」，请升级 IDEA 插件或按新版契约重导");
    }
}