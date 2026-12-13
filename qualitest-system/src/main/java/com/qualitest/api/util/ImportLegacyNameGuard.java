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
 * 导入字段名校验：接口导入项与项目模板包只认当前允许的键名，出现未允许键则整批拒绝。
 * <p>
 * 模板包根级仅允许：templateName、remark、enableStatus、sortNum、
 * authProfiles、templateApis、templateAssets、templateEnvs、templateFlows、templatePluginMounts；
 * 根上出现其它键一律拒绝。
 * authProfiles 每条只允许 name、match、headerName、headerValueTemplate、responseConvention、credential；
 * match / responseConvention / credential 子对象也各自有允许键白名单。
 * templatePluginMounts 每条只允许 pluginId、mountJson。
 */
public final class ImportLegacyNameGuard {

    /** 接口导入项顶层不支持的键 */
    private static final Set<String> API_ITEM_UNSUPPORTED = Set.of(
            "testValueConfig",
            "designHints");

    /** requestConfig / responseConfig 子树内不支持的键 */
    private static final Set<String> CONFIG_SUBTREE_UNSUPPORTED = Set.of(
            "declaredHeaders",
            "configVersion",
            "examplesById",
            "removedParams",
            "archivedExamples");

    /** 导入包 JSON 顶层不支持的键 */
    private static final Set<String> PACK_ROOT_UNSUPPORTED = Set.of("configVersion");

    /** 项目模板包根级允许的键（含预制插件挂载数组 templatePluginMounts）。 */
    private static final Set<String> TEMPLATE_PACK_ALLOWED_ROOT = Set.of(
            "templateName",
            "remark",
            "enableStatus",
            "sortNum",
            "authProfiles",
            "templateApis",
            "templateAssets",
            "templateEnvs",
            "templateFlows",
            "templatePluginMounts");

    /** 模板预制插件挂载条目上允许出现的键（仅插件标识与挂载对象）。 */
    private static final Set<String> TEMPLATE_PLUGIN_MOUNT_ALLOWED = Set.of(
            "pluginId",
            "mountJson");

    /** 模板 authProfiles 条目允许的键 */
    private static final Set<String> TEMPLATE_AUTH_PROFILE_ALLOWED = Set.of(
            "name",
            "match",
            "headerName",
            "headerValueTemplate",
            "responseConvention",
            "credential");

    /** authProfiles.credential 允许的键 */
    private static final Set<String> TEMPLATE_AUTH_CREDENTIAL_ALLOWED = Set.of(
            "asset",
            "extract",
            "tokenField",
            "cookieName",
            "headerName",
            "headerValueTemplate");

    /** authProfiles.match 允许的键 */
    private static final Set<String> TEMPLATE_AUTH_MATCH_ALLOWED = Set.of("pathPrefix");

    /** authProfiles.responseConvention 允许的键 */
    private static final Set<String> TEMPLATE_AUTH_RESPONSE_CONVENTION_ALLOWED = Set.of(
            "codePath",
            "successValues",
            "messagePath",
            "dataPath");

    /** 预制接口条目允许的键 */
    private static final Set<String> TEMPLATE_API_ALLOWED = Set.of(
            "testProjectApiId",
            "apiName",
            "apiPath",
            "apiGroup",
            "protocolType",
            "apiStatus",
            "apiDescription",
            "requestConfig",
            "headers",
            "cookies",
            "responseConfig",
            "requestValue",
            "responseValue",
            "syncProtected",
            "preRequestScript",
            "postRequestScript");

    /** 预制素材条目允许的键 */
    private static final Set<String> TEMPLATE_ASSET_ALLOWED = Set.of(
            "key",
            "value",
            "remark");

    /** 流程图节点 data 上不支持的键 */
    private static final Set<String> FLOW_NODE_DATA_UNSUPPORTED = Set.of(
            "callMode",
            "statusCheck",
            "apiAuthMode",
            "authProfileId",
            "requestBody");

    private ImportLegacyNameGuard() {
    }

    /**
     * 校验 API 批量导入包，含不支持字段则抛业务异常。
     */
    public static void assertNoLegacyApiImport(ApiImportParams params) {
        if (params == null) {
            return;
        }
        if (params.getUnknownFields() != null) {
            for (String key : PACK_ROOT_UNSUPPORTED) {
                if (params.getUnknownFields().containsKey(key)) {
                    throw unsupportedField(key);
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
        for (String key : API_ITEM_UNSUPPORTED) {
            if (item.containsKey(key)) {
                throw unsupportedField(key);
            }
        }
        for (String key : PACK_ROOT_UNSUPPORTED) {
            if (item.containsKey(key)) {
                throw unsupportedField(key);
            }
        }
        for (String key : CONFIG_SUBTREE_UNSUPPORTED) {
            if (item.containsKey(key)) {
                throw unsupportedField(key);
            }
        }
        Object requestConfig = item.get("requestConfig");
        if (requestConfig != null) {
            String found = findUnsupportedInConfigSubtree(toJsonNode(requestConfig));
            if (found != null) {
                throw unsupportedField(found);
            }
        }
        Object responseConfig = item.get("responseConfig");
        if (responseConfig != null) {
            String found = findUnsupportedInConfigSubtree(toJsonNode(responseConfig));
            if (found != null) {
                throw unsupportedField(found);
            }
        }
    }

    /**
     * 校验项目模板包 JSON：根级键白名单，并检查 authProfiles、预制接口、素材、流、插件挂载条目上的未知键。
     */
    public static void assertNoLegacyTemplatePack(JsonNode root) {
        if (root == null || !root.isObject()) {
            return;
        }
        String unknownRoot = firstDisallowedObjectKey(root, TEMPLATE_PACK_ALLOWED_ROOT);
        if (unknownRoot != null) {
            throw unsupportedField(unknownRoot);
        }
        JsonNode authProfiles = root.get("authProfiles");
        if (authProfiles != null && authProfiles.isArray()) {
            scanAuthProfilesArray(authProfiles);
        }
        JsonNode templateApis = root.get("templateApis");
        if (templateApis != null && templateApis.isArray()) {
            scanPrefabApiArray(templateApis);
        }
        JsonNode templateAssets = root.get("templateAssets");
        if (templateAssets != null && templateAssets.isArray()) {
            scanPrefabAssetArray(templateAssets);
        }
        JsonNode templateFlows = root.get("templateFlows");
        if (templateFlows != null && templateFlows.isArray()) {
            scanTemplateFlows(templateFlows);
        }
        JsonNode pluginMounts = root.get("templatePluginMounts");
        if (pluginMounts != null && pluginMounts.isArray()) {
            scanTemplatePluginMounts(pluginMounts);
        }
    }

    /**
     * 校验库内模板实体各 JSON 列：authProfiles 条目与子对象、预制接口 / 素材 / 流 / 插件挂载。
     * 列为空则跳过该列。
     */
    public static void assertNoLegacyTemplateEntity(TestProjectTemplate template) {
        if (template == null) {
            return;
        }
        if (StrUtil.isNotBlank(template.getAuthProfiles())) {
            JsonNode profiles = parseJsonArrayOrThrow(template.getAuthProfiles(), "authProfiles");
            scanAuthProfilesArray(profiles);
        }
        if (StrUtil.isNotBlank(template.getTemplateApis())) {
            JsonNode apis = parseJsonArrayOrThrow(template.getTemplateApis(), "templateApis");
            scanPrefabApiArray(apis);
        }
        if (StrUtil.isNotBlank(template.getTemplateAssets())) {
            JsonNode assets = parseJsonArrayOrThrow(template.getTemplateAssets(), "templateAssets");
            scanPrefabAssetArray(assets);
        }
        if (StrUtil.isNotBlank(template.getTemplateFlows())) {
            JsonNode flows = parseJsonArrayOrThrow(template.getTemplateFlows(), "templateFlows");
            scanTemplateFlows(flows);
        }
        if (StrUtil.isNotBlank(template.getTemplatePluginMounts())) {
            JsonNode mounts = parseJsonArrayOrThrow(template.getTemplatePluginMounts(), "templatePluginMounts");
            scanTemplatePluginMounts(mounts);
        }
    }

    private static void assertNoLegacyApiImportItem(ApiImportParams.ApiImportItem item) {
        if (item == null) {
            return;
        }
        if (item.getUnknownFields() != null) {
            for (String key : API_ITEM_UNSUPPORTED) {
                if (item.getUnknownFields().containsKey(key)) {
                    throw unsupportedField(key);
                }
            }
        }
        String inRequest = findUnsupportedInConfigJsonString(item.getRequestConfig());
        if (inRequest != null) {
            throw unsupportedField(inRequest);
        }
        String inResponse = findUnsupportedInConfigJsonString(item.getResponseConfig());
        if (inResponse != null) {
            throw unsupportedField(inResponse);
        }
    }

    /** 扫描 authProfiles 数组：拒收条目上的未知键，以及 match / responseConvention / credential 子树未知键。 */
    private static void scanAuthProfilesArray(JsonNode array) {
        if (array == null || !array.isArray()) {
            return;
        }
        for (JsonNode row : array) {
            if (row == null || !row.isObject()) {
                continue;
            }
            String unknown = firstDisallowedObjectKey(row, TEMPLATE_AUTH_PROFILE_ALLOWED);
            if (unknown != null) {
                throw unsupportedField(unknown);
            }
            JsonNode match = row.get("match");
            if (match != null && match.isObject()) {
                String bad = firstDisallowedObjectKey(match, TEMPLATE_AUTH_MATCH_ALLOWED);
                if (bad != null) {
                    throw unsupportedField(bad);
                }
            }
            JsonNode convention = row.get("responseConvention");
            if (convention != null && convention.isObject()) {
                String bad = firstDisallowedObjectKey(convention, TEMPLATE_AUTH_RESPONSE_CONVENTION_ALLOWED);
                if (bad != null) {
                    throw unsupportedField(bad);
                }
            }
            JsonNode credential = row.get("credential");
            if (credential != null && credential.isObject()) {
                String bad = firstDisallowedObjectKey(credential, TEMPLATE_AUTH_CREDENTIAL_ALLOWED);
                if (bad != null) {
                    throw unsupportedField(bad);
                }
            }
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
        String unknown = firstDisallowedObjectKey(api, TEMPLATE_API_ALLOWED);
        if (unknown != null) {
            throw unsupportedField(unknown);
        }
        JsonNode requestConfig = api.get("requestConfig");
        if (requestConfig != null) {
            String found = findUnsupportedInConfigSubtree(requestConfig);
            if (found != null) {
                throw unsupportedField(found);
            }
        }
        JsonNode responseConfig = api.get("responseConfig");
        if (responseConfig != null) {
            String found = findUnsupportedInConfigSubtree(responseConfig);
            if (found != null) {
                throw unsupportedField(found);
            }
        }
    }

    private static void scanPrefabAssetArray(JsonNode array) {
        if (array == null || !array.isArray()) {
            return;
        }
        for (JsonNode row : array) {
            if (row == null || !row.isObject()) {
                continue;
            }
            String unknown = firstDisallowedObjectKey(row, TEMPLATE_ASSET_ALLOWED);
            if (unknown != null) {
                throw unsupportedField(unknown);
            }
        }
    }

    /**
     * 扫描预制插件挂载数组：每条须为对象，且对象上只允许 pluginId、mountJson 两个键。
     */
    private static void scanTemplatePluginMounts(JsonNode array) {
        if (array == null || !array.isArray()) {
            return;
        }
        for (JsonNode row : array) {
            if (row == null || !row.isObject()) {
                continue;
            }
            String unknown = firstDisallowedObjectKey(row, TEMPLATE_PLUGIN_MOUNT_ALLOWED);
            if (unknown != null) {
                throw unsupportedField(unknown);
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
                    String unsupported = firstObjectKeyInSet(data, FLOW_NODE_DATA_UNSUPPORTED);
                    if (unsupported != null) {
                        throw unsupportedField(unsupported);
                    }
                }
            }
        }
    }

    private static String findUnsupportedInConfigJsonString(String raw) {
        if (StrUtil.isBlank(raw)) {
            return null;
        }
        try {
            return findUnsupportedInConfigSubtree(ApiConfigJsonSupport.readTree(raw));
        } catch (JsonProcessingException e) {
            return null;
        }
    }

    private static String findUnsupportedInConfigSubtree(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        if (node.isObject()) {
            Iterator<Map.Entry<String, JsonNode>> it = node.fields();
            while (it.hasNext()) {
                Map.Entry<String, JsonNode> entry = it.next();
                if (CONFIG_SUBTREE_UNSUPPORTED.contains(entry.getKey())) {
                    return entry.getKey();
                }
                String nested = findUnsupportedInConfigSubtree(entry.getValue());
                if (nested != null) {
                    return nested;
                }
            }
        } else if (node.isArray()) {
            for (JsonNode child : node) {
                String nested = findUnsupportedInConfigSubtree(child);
                if (nested != null) {
                    return nested;
                }
            }
        }
        return null;
    }

    /** 对象上出现不在 allow 集合中的键时返回该键名。 */
    private static String firstDisallowedObjectKey(JsonNode object, Set<String> allowed) {
        if (object == null || !object.isObject()) {
            return null;
        }
        Iterator<String> names = object.fieldNames();
        while (names.hasNext()) {
            String name = names.next();
            if (!allowed.contains(name)) {
                return name;
            }
        }
        return null;
    }

    /** 对象上出现 forbidden 集合中的键时返回该键名。 */
    private static String firstObjectKeyInSet(JsonNode object, Set<String> keys) {
        if (object == null || !object.isObject()) {
            return null;
        }
        Iterator<String> names = object.fieldNames();
        while (names.hasNext()) {
            String name = names.next();
            if (keys.contains(name)) {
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

    private static ServiceException unsupportedField(String field) {
        return new ServiceException("不支持字段「" + field + "」");
    }
}
