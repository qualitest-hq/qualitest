package com.qualitest.project.support.templatepack;

import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONUtil;
import com.fasterxml.jackson.databind.JsonNode;
import com.qualitest.common.exception.ServiceException;
import com.qualitest.project.domain.TestProjectTemplate;
import com.qualitest.project.support.PrefabricatedTemplateExtrasSupport;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 项目模板包与模板表实体之间的编解码。
 * 导出：把库内 JSON 列解析成包内数组字段（鉴权端、预制接口、素材、环境、测试流、插件挂载）。
 * 导入：把包内数组写成可入库的 JSON 字符串；authProfiles 须至少 1 条对象；
 * templateApis 不能缺或为空数组；素材与插件挂载会做结构校验；缺省的可选数组写成 []。
 */
@Component
public class ProjectTemplateFullPackCodec {

    /**
     * 实体 → 模板包 Map，供导出下载。
     * 各 JSON 列从字符串解析成数组；空列或解析失败给出空数组；含 templatePluginMounts。
     */
    public Map<String, Object> toPack(TestProjectTemplate entity) {
        Map<String, Object> pack = new LinkedHashMap<>();
        if (entity == null) {
            return pack;
        }
        pack.put("templateName", entity.getTemplateName());
        if (StrUtil.isNotBlank(entity.getRemark())) {
            pack.put("remark", entity.getRemark());
        }
        if (entity.getEnableStatus() != null) {
            pack.put("enableStatus", entity.getEnableStatus());
        }
        if (entity.getSortNum() != null) {
            pack.put("sortNum", entity.getSortNum());
        }
        pack.put("authProfiles", parseArrayOrEmpty(entity.getAuthProfiles()));
        pack.put("templateApis", parseArrayOrEmpty(entity.getTemplateApis()));
        pack.put("templateAssets", parseArrayOrEmpty(entity.getTemplateAssets()));
        pack.put("templateEnvs", parseArrayOrEmpty(entity.getTemplateEnvs()));
        pack.put("templateFlows", parseArrayOrEmpty(entity.getTemplateFlows()));
        pack.put("templatePluginMounts", parseArrayOrEmpty(entity.getTemplatePluginMounts()));
        return pack;
    }

    /**
     * 包 JSON → 待入库实体。
     * templateApis 不能缺或为空数组；authProfiles 须为至少 1 条对象的数组；
     * templateAssets / templatePluginMounts 会解析校验（插件挂载校验 pluginId 唯一且 mountJson 为对象）；
     * templateEnvs / templateFlows / templatePluginMounts 缺省写成 []。
     */
    public TestProjectTemplate fromPack(JsonNode node) {
        if (node == null || node.isNull() || !node.isObject()) {
            throw new ServiceException("template 必须是 JSON 对象");
        }
        String templateName = textOrNull(node.get("templateName"));
        if (templateName == null) {
            throw new ServiceException("templateName 不能为空");
        }
        JsonNode apisNode = node.get("templateApis");
        if (apisNode == null || apisNode.isNull()) {
            throw new ServiceException("templateApis 不能为空");
        }
        String templateApis = toJsonArrayString(apisNode, "templateApis");
        if ("[]".equals(templateApis.trim())) {
            throw new ServiceException("templateApis 不能为空数组");
        }
        String authProfiles = requireAuthProfiles(node.get("authProfiles"));
        String templateAssets = toJsonArrayString(node.get("templateAssets"), "templateAssets");
        PrefabricatedTemplateExtrasSupport.parseParams(templateAssets);
        String templatePluginMounts = toJsonArrayString(node.get("templatePluginMounts"), "templatePluginMounts");
        PrefabricatedTemplateExtrasSupport.parsePluginMounts(templatePluginMounts);

        TestProjectTemplate entity = TestProjectTemplate.builder()
                .templateName(templateName)
                .authProfiles(authProfiles)
                .templateApis(templateApis)
                .templateAssets(templateAssets)
                .templateEnvs(toJsonArrayString(node.get("templateEnvs"), "templateEnvs"))
                .templateFlows(toJsonArrayString(node.get("templateFlows"), "templateFlows"))
                .templatePluginMounts(templatePluginMounts)
                .enableStatus(intOrDefault(node.get("enableStatus"), 1))
                .sortNum(intOrDefault(node.get("sortNum"), 0))
                .delStatus(0)
                .build();
        entity.setRemark(textOrNull(node.get("remark")));
        return entity;
    }

    /**
     * 统计模板实体各预制数组条数。
     * 返回 apiCount、assetCount、envCount、flowCount、pluginMountCount。
     */
    public Map<String, Object> summaryOf(TestProjectTemplate entity) {
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("apiCount", arraySize(entity.getTemplateApis()));
        summary.put("assetCount", arraySize(entity.getTemplateAssets()));
        summary.put("envCount", arraySize(entity.getTemplateEnvs()));
        summary.put("flowCount", arraySize(entity.getTemplateFlows()));
        summary.put("pluginMountCount", arraySize(entity.getTemplatePluginMounts()));
        return summary;
    }

    /**
     * 导入预览用字段快照。
     */
    public Map<String, Object> previewOf(TestProjectTemplate entity) {
        return toPack(entity);
    }

    /**
     * 导入 authProfiles：须为数组且至少 1 条对象，返回入库 JSON 字符串。
     * 条目常见字段：name、match、headerName、headerValueTemplate、responseConvention、credential。
     */
    private static String requireAuthProfiles(JsonNode node) {
        if (node == null || node.isNull()) {
            throw new ServiceException("authProfiles 必填，且须至少 1 条");
        }
        if (!node.isArray()) {
            throw new ServiceException("authProfiles 必须是 JSON 数组");
        }
        if (node.isEmpty()) {
            throw new ServiceException("authProfiles 须至少 1 条，当前 0 条");
        }
        for (int i = 0; i < node.size(); i++) {
            if (!node.get(i).isObject()) {
                throw new ServiceException("authProfiles[" + i + "] 须为对象");
            }
        }
        return node.toString();
    }

    /** 库内 JSON 数组字符串 → List；坏数据当空列表。 */
    private static List<Object> parseArrayOrEmpty(String raw) {
        if (StrUtil.isBlank(raw)) {
            return new ArrayList<>();
        }
        try {
            JSONArray arr = JSONUtil.parseArray(raw);
            List<Object> out = new ArrayList<>();
            for (int i = 0; i < arr.size(); i++) {
                out.add(arr.get(i));
            }
            return out;
        } catch (Exception e) {
            return new ArrayList<>();
        }
    }

    /**
     * 导入字段 → 入库用 JSON 数组字符串。
     * 已是数组则序列化；已是合法数组文本则沿用；缺省为 []。
     */
    private static String toJsonArrayString(JsonNode node, String field) {
        if (node == null || node.isNull()) {
            return "[]";
        }
        if (node.isTextual()) {
            String s = node.asText().trim();
            if (s.isEmpty()) {
                return "[]";
            }
            try {
                JSONUtil.parseArray(s);
                return s;
            } catch (Exception e) {
                throw new ServiceException(field + " 必须是 JSON 数组");
            }
        }
        if (!node.isArray()) {
            throw new ServiceException(field + " 必须是 JSON 数组");
        }
        return node.toString();
    }

    private static String textOrNull(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        return StrUtil.trimToNull(node.asText());
    }

    private static int intOrDefault(JsonNode node, int defaultValue) {
        if (node == null || node.isNull() || !node.isNumber()) {
            return defaultValue;
        }
        return node.asInt();
    }

    private static int arraySize(String raw) {
        return parseArrayOrEmpty(raw).size();
    }
}
