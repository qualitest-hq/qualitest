package com.qualitest.project.domain;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.qualitest.common.core.domain.BaseEntity;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;
import org.apache.ibatis.type.Alias;

import java.io.Serial;

/**
 * 项目模板对象 test_project_template
 *
 * @author qualitest
 * @date 2026-09-09
 */
@Getter
@Setter
@ToString
@AllArgsConstructor
@NoArgsConstructor
@Builder
@Alias("TestProjectTemplate")
public class TestProjectTemplate extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 模板主键。 */
    @JsonFormat(shape = JsonFormat.Shape.STRING)
    private Long testProjectTemplateId;

    /** 模板名称；未删除范围内唯一；勾选进项目后用作鉴权 Profile 名称。 */
    private String templateName;

    /**
     * 鉴权端配置 JSON 数组（导入/种子包至少 1 条）：
     * [{name, match:{pathPrefix}, headerName, headerValueTemplate, responseConvention, credential?}]；
     * 可含多端；勾选进项目时按条追加到项目 auth_profiles，已有同名端则跳过该条。
     * credential 仅作托管头缺省时的捷径，不会写入项目 auth_profiles。
     */
    private String authProfiles;

    /**
     * 预制接口 JSON 数组（必填，不能为空数组）。
     * 勾选进项目时按 method+path 种子到项目接口表（已存在则跳过）；鉴权写在 requestValue.auth。
     */
    private String templateApis;

    /**
     * 预制素材 JSON 数组（可空，缺省按 []），条目为 {key, value, remark}。
     */
    private String templateAssets;

    /**
     * 预制环境 JSON 数组（可空，缺省按 []）。
     * 勾选进项目时填建项占位环境的 envUrl，并合并 envVariables（同 key 不覆盖）。
     */
    private String templateEnvs;

    /**
     * 预制测试流 JSON 数组（可空，缺省按 []）。
     * 勾选进项目时按 flowName 种子测试流（同名跳过）；
     * 流内 HTTP 节点的 extracts 用于生成凭证规则与托管头。
     */
    private String templateFlows;

    /**
     * 预制 AI 提示词 JSON 数组（可空，缺省按 []）。
     * 勾选进项目时种子为项目级 ai_prompt_template（同 sessionScene+title 跳过）。
     */
    private String templatePrompts;

    /** 启用标记：0 禁用（不可勾选进项目），1 启用。 */
    private Integer enableStatus;

    /** 列表排序，数值越小越靠前。 */
    private Integer sortNum;

    /** 删除标记：0 正常，1 已删。 */
    private Integer delStatus;
}
