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
 * 导出：把各 JSON 列解析成包内数组对象（authProfiles 仅 1 条，另有 templateApis / Assets / Envs / Flows / Prompts）。
 * 导入：把包内数组再写成可入库的 JSON 字符串，并校验 authProfiles 条数与素材条目结构。
 */
@Component
public class ProjectTemplateFullPackCodec {

    /** 本服务支持的最高包版本号；更大则拒绝导入。 */
    public static final int CURRENT_FORMAT_VERSION = 1;

    /**
     * 校验 formatVersion：必填，须为 1 到当前最高版本之间的整数。
     */
    public void assertFormatVersion(JsonNode node) {
        if (node == null || !node.has("formatVersion") || node.get("formatVersion").isNull()) {
            throw new ServiceException("formatVersion 必填");
        }
        JsonNode v = node.get("formatVersion");
        if (!v.isNumber()) {
            throw new ServiceException("formatVersion 必须是数字");
        }
        int ver = v.asInt();
        if (ver < 1) {
            throw new ServiceException("formatVersion 无效: " + ver);
        }
        if (ver > CURRENT_FORMAT_VERSION) {
            throw new ServiceException("formatVersion=" + ver + " 不受支持，当前最高为 " + CURRENT_FORMAT_VERSION);
        }
    }

    /**
     * 实体 → 模板包 Map，供导出下载。
     * templateFlows 等列从 JSON 字符串解析成数组；空列给出空数组。
     */
    public Map<String, Object> toPack(TestProjectTemplate entity) {
        Map<String, Object> pack = new LinkedHashMap<>();
        if (entity == null) {
            return pack;
        }
        pack.put("formatVersion", CURRENT_FORMAT_VERSION);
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
        pack.put("templatePrompts", parseArrayOrEmpty(entity.getTemplatePrompts()));
        return pack;
    }

    /**
     * 包 JSON → 待入库实体。
     * 固定写成自定义模板；templateFlows 允许空数组；templateApis 不能缺或空；
     * authProfiles 须为恰好 1 条对象的数组；templateAssets 条目须为 {key, value, remark}。
     */
    public TestProjectTemplate fromPack(JsonNode node) {
        if (node == null || node.isNull() || !node.isObject()) {
            throw new ServiceException("template 必须是 JSON 对象");
        }
        assertFormatVersion(node);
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
        String authProfiles = requireSingleAuthProfile(node.get("authProfiles"));
        String templateAssets = toJsonArrayString(node.get("templateAssets"), "templateAssets");
        PrefabricatedTemplateExtrasSupport.parseParams(templateAssets);

        TestProjectTemplate entity = TestProjectTemplate.builder()
                .templateName(templateName)
                .authProfiles(authProfiles)
                .templateApis(templateApis)
                .templateAssets(templateAssets)
                .templateEnvs(toJsonArrayString(node.get("templateEnvs"), "templateEnvs"))
                .templateFlows(toJsonArrayString(node.get("templateFlows"), "templateFlows"))
                .templatePrompts(toJsonArrayString(node.get("templatePrompts"), "templatePrompts"))
                .builtinStatus(0)
                .enableStatus(intOrDefault(node.get("enableStatus"), 1))
                .sortNum(intOrDefault(node.get("sortNum"), 0))
                .delStatus(0)
                .build();
        entity.setRemark(textOrNull(node.get("remark")));
        return entity;
    }

    /** 统计接口 / 素材 / 环境 / 流 / 提示词数量。 */
    public Map<String, Object> summaryOf(TestProjectTemplate entity) {
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("apiCount", arraySize(entity.getTemplateApis()));
        summary.put("assetCount", arraySize(entity.getTemplateAssets()));
        summary.put("envCount", arraySize(entity.getTemplateEnvs()));
        summary.put("flowCount", arraySize(entity.getTemplateFlows()));
        summary.put("promptCount", arraySize(entity.getTemplatePrompts()));
        return summary;
    }

    /**
     * 导入预览用字段快照：去掉 formatVersion。
     */
    public Map<String, Object> previewOf(TestProjectTemplate entity) {
        Map<String, Object> preview = toPack(entity);
        preview.remove("formatVersion");
        return preview;
    }

    /**
     * 导入 authProfiles：须为数组且恰好 1 条对象，返回入库 JSON 字符串。
     * 条目字段为 name、match、headerName、headerValueTemplate、responseConvention。
     */
    private static String requireSingleAuthProfile(JsonNode node) {
        if (node == null || node.isNull()) {
            throw new ServiceException("authProfiles 必填，且须恰好 1 条");
        }
        if (!node.isArray()) {
            throw new ServiceException("authProfiles 必须是 JSON 数组");
        }
        if (node.size() != 1) {
            throw new ServiceException("authProfiles 须恰好 1 条，当前 " + node.size() + " 条");
        }
        if (!node.get(0).isObject()) {
            throw new ServiceException("authProfiles[0] 须为对象");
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
