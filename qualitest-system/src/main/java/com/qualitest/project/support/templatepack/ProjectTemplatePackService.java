package com.qualitest.project.support.templatepack;

import cn.hutool.core.util.StrUtil;
import com.fasterxml.jackson.databind.JsonNode;
import com.qualitest.api.util.ImportLegacyNameGuard;
import com.qualitest.common.exception.ServiceException;
import com.qualitest.common.utils.ClasspathMarkdownSupport;
import com.qualitest.project.domain.TestProjectTemplate;
import com.qualitest.project.mapper.TestProjectTemplateMapper;
import com.qualitest.project.service.ITestProjectTemplateService;
import com.qualitest.project.support.templatepack.ProjectTemplatePackModels.ImportRequest;
import com.qualitest.project.support.templatepack.ProjectTemplatePackModels.PackOpResult;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 项目模板包的导入、导出与校验。
 * 包根字段直接对应模板表 JSON 列：authProfiles（恰好 1 条）、templateApis、
 * templateAssets、templateEnvs、templateFlows、templatePrompts；另含 formatVersion、templateName 等元数据。
 */
@Service
public class ProjectTemplatePackService {

    private final ProjectTemplateFullPackCodec fullPackCodec;
    private final ITestProjectTemplateService templateService;
    private final TestProjectTemplateMapper templateMapper;

    public ProjectTemplatePackService(
            ProjectTemplateFullPackCodec fullPackCodec,
            ITestProjectTemplateService templateService,
            TestProjectTemplateMapper templateMapper) {
        this.fullPackCodec = fullPackCodec;
        this.templateService = templateService;
        this.templateMapper = templateMapper;
    }

    /** 返回模板包 JSON Schema 原文，供外部校验结构。 */
    public String loadSchemaJson() {
        return ClasspathMarkdownSupport.loadClasspathUtf8(
                "project-template/project-template.schema.json", "模板包 Schema");
    }

    /**
     * 返回可复制给 AI 的模板包生成提示词正文。
     * 会去掉资源文件开头说明，只保留分隔线之后的可粘贴内容。
     */
    public String loadAiPromptText() {
        return ClasspathMarkdownSupport.extractCopyablePrompt(
                ClasspathMarkdownSupport.loadClasspathUtf8(
                        "project-template/AI_PROMPT.md", "模板包生成提示词"),
                "模板包生成提示词");
    }

    /** 校验模板包：预览编解码结果，不写库。 */
    public PackOpResult validate(JsonNode template) {
        Resolved resolved = resolve(template);
        return toOpResult(null, resolved);
    }

    /**
     * 导入为自定义模板（builtinStatus=0）。
     * dryRun=true 只预览不写库；overwriteByName=true 时同名自定义模板做更新。
     * 写库走 insertTemplatePack / updateTemplatePack，templateFlows 可以落库。
     */
    @Transactional(rollbackFor = Exception.class)
    public PackOpResult importTemplate(ImportRequest request) {
        if (request == null || request.getTemplate() == null || request.getTemplate().isNull()) {
            throw new ServiceException("template 不能为空");
        }
        boolean dryRun = Boolean.TRUE.equals(request.getDryRun());
        boolean overwrite = Boolean.TRUE.equals(request.getOverwriteByName());
        Resolved resolved = resolve(request.getTemplate());
        TestProjectTemplate entity = resolved.entity;

        if (dryRun) {
            return toOpResult(null, resolved);
        }

        Long existingId = findCustomIdByName(entity.getTemplateName());
        if (existingId != null) {
            if (!overwrite) {
                throw new ServiceException("模板名称已存在: " + entity.getTemplateName() + "（可设 overwriteByName=true）");
            }
            entity.setTestProjectTemplateId(existingId);
            templateService.updateTemplatePack(entity);
            return toOpResult(existingId, resolved);
        }
        templateService.insertTemplatePack(entity);
        return toOpResult(entity.getTestProjectTemplateId(), resolved);
    }

    /**
     * 按模板 id 导出包 Map（含 formatVersion、接口、素材、环境、测试流、提示词等）。
     * 已删除或不存在的模板会失败。
     */
    public Map<String, Object> exportPack(Long testProjectTemplateId) {
        TestProjectTemplate entity = templateService.selectTestProjectTemplateById(testProjectTemplateId);
        if (entity == null || (entity.getDelStatus() != null && entity.getDelStatus() == 1)) {
            throw new ServiceException("模板不存在");
        }
        return fullPackCodec.toPack(entity);
    }

    /** 校验包字段并解析为待入库实体，同时生成摘要与预览，不写库。 */
    private Resolved resolve(JsonNode template) {
        if (template == null || template.isNull()) {
            throw new ServiceException("template 不能为空");
        }
        ImportLegacyNameGuard.assertNoLegacyTemplatePack(template);
        TestProjectTemplate entity = fullPackCodec.fromPack(template);
        return resolved(entity, List.of(), fullPackCodec.summaryOf(entity), fullPackCodec.previewOf(entity));
    }

    /** 组装解析中间结果。 */
    private static Resolved resolved(
            TestProjectTemplate entity,
            List<String> warnings,
            Map<String, Object> expandedSummary,
            Map<String, Object> preview) {
        Resolved resolved = new Resolved();
        resolved.entity = entity;
        resolved.warnings = warnings == null ? new ArrayList<>() : new ArrayList<>(warnings);
        resolved.expandedSummary = expandedSummary;
        resolved.preview = preview;
        return resolved;
    }

    /**
     * 按名称查找未删除的自定义模板 id（跳过内置）。
     * 用于同名覆盖导入。
     */
    private Long findCustomIdByName(String name) {
        if (StrUtil.isBlank(name)) {
            return null;
        }
        String trimmed = name.trim();
        TestProjectTemplate probe = new TestProjectTemplate();
        probe.setTemplateName(trimmed);
        probe.setDelStatus(0);
        List<TestProjectTemplate> list = templateMapper.selectTestProjectTemplateList(probe);
        if (list == null || list.isEmpty()) {
            return null;
        }
        for (TestProjectTemplate row : list) {
            if (row == null || (row.getBuiltinStatus() != null && row.getBuiltinStatus() == 1)) {
                continue;
            }
            if (trimmed.equals(row.getTemplateName())) {
                return row.getTestProjectTemplateId();
            }
        }
        return null;
    }

    /** 中间结果转为接口响应。 */
    private static PackOpResult toOpResult(Long id, Resolved resolved) {
        PackOpResult result = new PackOpResult();
        result.setTestProjectTemplateId(id);
        result.setWarnings(resolved.warnings);
        result.setExpandedSummary(resolved.expandedSummary);
        result.setPreview(resolved.preview);
        return result;
    }

    /** validate / import 共用的解析中间态。 */
    private static final class Resolved {
        private TestProjectTemplate entity;
        private List<String> warnings;
        private Map<String, Object> expandedSummary;
        private Map<String, Object> preview;
    }
}
