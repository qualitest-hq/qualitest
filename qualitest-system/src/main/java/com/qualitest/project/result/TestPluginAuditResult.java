package com.qualitest.project.result;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.*;
import org.apache.ibatis.type.Alias;
import java.util.Date;
import java.math.BigDecimal;
import com.qualitest.common.annotation.Excel;

import java.io.Serializable;

/**
 * 平台插件审计 Result 对象
 *
 * @author qualitest
 * @since 2026-12-16
 */
@Getter
@Setter
@ToString
@AllArgsConstructor
@NoArgsConstructor
@Builder
@Alias("TestPluginAuditResult")
public class TestPluginAuditResult implements Serializable {

    /**
     * 插件审计ID
     */
    @JsonFormat(shape = JsonFormat.Shape.STRING)
    private Long testPluginAuditId;

    /**
     * 操作种类（invoke调用 install装包 discover发现 uninstall卸包 enable启用 disable停用 mount保存挂载 push_install推送安装 push_bind推送bind）
     */
    @Excel(name = "操作种类", readConverterExp = "invoke=调用,install=装包,discover=发现,uninstall=卸包,enable=启用,disable=停用,mount=保存挂载,push_install=推送安装,push_bind=推送bind")
    private String kind;

    /**
     * 测试项目ID
     */
    @JsonFormat(shape = JsonFormat.Shape.STRING)
    private Long testProjectId;

    /**
     * 测试项目环境ID
     */
    @JsonFormat(shape = JsonFormat.Shape.STRING)
    private Long testProjectEnvId;

    /**
     * 测试流运行ID
     */
    @JsonFormat(shape = JsonFormat.Shape.STRING)
    private Long testFlowRunId;

    /**
     * 插件标识
     */
    @Excel(name = "插件标识")
    private String pluginId;

    /**
     * 能力名
     */
    @Excel(name = "能力名")
    private String capability;

    /**
     * 能力读写效应
     */
    @Excel(name = "能力读写效应")
    private String effect;

    /**
     * 是否破坏性能力
     */
    @Excel(name = "是否破坏性能力")
    private Integer destructive;

    /**
     * 调用来源
     */
    @Excel(name = "调用来源")
    private String source;

    /**
     * 执行通道
     */
    @Excel(name = "执行通道")
    private String channel;

    /**
     * 是否成功（0否 1是）
     */
    @Excel(name = "是否成功", readConverterExp = "0=否,1=是")
    private Integer ok;

    /**
     * CLI 退出码
     */
    @Excel(name = "CLI 退出码")
    private Integer exitCode;

    /**
     * 失败原因码
     */
    @Excel(name = "失败原因码")
    private String errorCode;

    /**
     * 失败说明
     */
    @Excel(name = "失败说明")
    private String errorMessage;

    /**
     * 给人看的主句
     */
    @Excel(name = "给人看的主句")
    private String headline;

    /**
     * 操作者登录名
     */
    @Excel(name = "操作者登录名")
    private String operName;

    /**
     * 耗时（毫秒）
     */
    @Excel(name = "耗时", readConverterExp = "")
    private Long durationMs;

    /**
     * 脱敏后的入参摘要
     */
    @Excel(name = "脱敏后的入参摘要")
    private String argsSummary;

    /**
     * 脱敏后的配置/挂载/装包等详情 JSON
     */
    @Excel(name = "脱敏后的配置/挂载/装包等详情 JSON")
    private String detailJson;

    /**
     * CLI 标准输出尾（脱敏截断）
     */
    @Excel(name = "CLI 标准输出尾", readConverterExp = "")
    private String stdoutTail;

    /**
     * CLI 标准错误尾（脱敏截断）
     */
    @Excel(name = "CLI 标准错误尾", readConverterExp = "")
    private String stderrTail;

    /**
     * 系统解析后的 stdout JSON（大数组可改为条数占位）
     */
    @Excel(name = "系统解析后的 stdout JSON", readConverterExp = "")
    private String stdoutJson;

    /**
     * 插件贡献的摘要
     */
    @Excel(name = "插件贡献的摘要")
    private String pluginSummary;

    /**
     * 插件贡献的 audit 对象 JSON
     */
    @Excel(name = "插件贡献的 audit 对象 JSON")
    private String pluginDetailJson;


}
