package com.qualitest.project.result;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.qualitest.common.annotation.Excel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;
import org.apache.ibatis.type.Alias;

import java.io.Serializable;
import java.util.Date;

/**
 * 项目模板查询结果。
 * JSON 列以字符串返回，含鉴权端、预制接口、素材、环境、测试流、预制插件挂载。
 */
@Getter
@Setter
@ToString
@AllArgsConstructor
@NoArgsConstructor
@Builder
@Alias("TestProjectTemplateResult")
public class TestProjectTemplateResult implements Serializable {

    /** 模板主键。 */
    @JsonFormat(shape = JsonFormat.Shape.STRING)
    private Long testProjectTemplateId;

    /** 模板名称。 */
    @Excel(name = "模板名称")
    private String templateName;

    /** 鉴权端配置 JSON 数组；可多条，字段含 name / match / 托管头 / responseConvention / credential。 */
    private String authProfiles;

    /** 预制接口 JSON 数组。 */
    private String templateApis;

    /** 预制素材 JSON 数组（{key, value, remark}）。 */
    private String templateAssets;

    /** 预制环境 JSON 数组。 */
    private String templateEnvs;

    /** 预制测试流 JSON 数组。 */
    private String templateFlows;

    /**
     * 预制插件项目挂载 JSON 数组字符串。
     * 元素为 {pluginId, mountJson}；空表示模板不含插件挂载种子。
     */
    private String templatePluginMounts;

    /** 启用标记：0 禁用，1 启用。 */
    @Excel(name = "启用状态", readConverterExp = "0=禁用,1=启用")
    private Integer enableStatus;

    /** 列表排序。 */
    @Excel(name = "排序")
    private Integer sortNum;

    /** 备注。 */
    @Excel(name = "备注")
    private String remark;

    /** 删除标记：0 正常，1 已删。 */
    private Integer delStatus;

    /** 创建时间。 */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private Date createTime;

    /** 最近修改时间。 */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private Date updateTime;
}
