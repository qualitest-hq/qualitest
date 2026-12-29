package com.qualitest.api.util;

import cn.hutool.core.util.StrUtil;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.qualitest.common.exception.ServiceException;
import com.qualitest.project.domain.TestProjectTemplate;

import java.util.Iterator;
import java.util.Set;

/**
 * 项目模板包字段校验：根级与 authProfiles / 素材 / 插件挂载只认当前允许的键名。
 * 预制接口、导入项上的未知键不拦截。
 */
public final class ImportLegacyNameGuard {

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

    /** 预制素材条目允许的键 */
    private static final Set<String> TEMPLATE_ASSET_ALLOWED = Set.of(
            "key",
            "value",
            "remark");

    private ImportLegacyNameGuard() {
    }

    /**
     * 校验项目模板包 JSON：根级键白名单，并检查 authProfiles、素材、插件挂载条目上的未知键。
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
        JsonNode templateAssets = root.get("templateAssets");
        if (templateAssets != null && templateAssets.isArray()) {
            scanPrefabAssetArray(templateAssets);
        }
        JsonNode pluginMounts = root.get("templatePluginMounts");
        if (pluginMounts != null && pluginMounts.isArray()) {
            scanTemplatePluginMounts(pluginMounts);
        }
    }

    /**
     * 校验库内模板实体各 JSON 列：authProfiles 条目与子对象、素材、插件挂载。
     * 列为空则跳过该列。预制接口与流图未知键不拦截。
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
            parseJsonArrayOrThrow(template.getTemplateApis(), "templateApis");
        }
        if (StrUtil.isNotBlank(template.getTemplateAssets())) {
            JsonNode assets = parseJsonArrayOrThrow(template.getTemplateAssets(), "templateAssets");
            scanPrefabAssetArray(assets);
        }
        if (StrUtil.isNotBlank(template.getTemplateFlows())) {
            parseJsonArrayOrThrow(template.getTemplateFlows(), "templateFlows");
        }
        if (StrUtil.isNotBlank(template.getTemplatePluginMounts())) {
            JsonNode mounts = parseJsonArrayOrThrow(template.getTemplatePluginMounts(), "templatePluginMounts");
            scanTemplatePluginMounts(mounts);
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

    private static ServiceException unsupportedField(String field) {
        return new ServiceException("不支持字段「" + field + "」");
    }
}
