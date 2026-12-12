package com.qualitest.project.support.templatepack;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.Data;

import java.util.List;
import java.util.Map;

/**
 * 项目模板导入导出用的请求 / 响应模型。
 */
public final class ProjectTemplatePackModels {

    private ProjectTemplatePackModels() {
    }

    /** 导入请求体。 */
    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class ImportRequest {
        /** true 时只校验预览、不写库 */
        private Boolean dryRun;
        /** true 时同名自定义模板更新而非报错 */
        private Boolean overwriteByName;
        /** 模板包 JSON 根对象 */
        private JsonNode template;
    }

    /** 校验 / 导入接口的响应。 */
    @Data
    public static class PackOpResult {
        /** 写入后的模板 id；dryRun 或仅校验时为空 */
        private Long testProjectTemplateId;
        /** 非致命提示 */
        private List<String> warnings;
        /** 数量摘要：apiCount、assetCount、flowCount 等 */
        private Map<String, Object> expandedSummary;
        /** 字段预览，供管理端展示 */
        private Map<String, Object> preview;
    }
}
