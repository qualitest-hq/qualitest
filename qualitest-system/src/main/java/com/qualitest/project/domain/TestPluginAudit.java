package com.qualitest.project.domain;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;
import org.apache.ibatis.type.Alias;
import com.qualitest.common.core.domain.BaseEntity;
import com.fasterxml.jackson.annotation.JsonFormat;
import java.io.Serial;

/**
 * 平台插件审计行。
 * 记录一次能力调用或一次生命周期写操作。只追加，不在业务里改删。
 * 列表看 headline；详情保留脱敏后的入参、配置、CLI 输出和插件自己给出的说明。
 */
@Getter
@Setter
@ToString
@AllArgsConstructor
@NoArgsConstructor
@Builder
@Alias("TestPluginAudit")
public class TestPluginAudit extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 插件审计ID
     */
    @JsonFormat(shape = JsonFormat.Shape.STRING)
    private Long testPluginAuditId;

    /**
     * 操作种类（invoke调用 install装包 discover发现 uninstall卸包 enable启用 disable停用 mount保存挂载 push_install推送安装 push_bind推送bind）
     */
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
    private String pluginId;

    /**
     * 能力名
     */
    private String capability;

    /**
     * 能力读写效应
     */
    private String effect;

    /**
     * 是否破坏性能力
     */
    private Integer destructive;

    /**
     * 调用来源
     */
    private String source;

    /**
     * 执行通道
     */
    private String channel;

    /**
     * 是否成功（0否 1是）
     */
    private Integer ok;

    /**
     * CLI 退出码
     */
    private Integer exitCode;

    /**
     * 失败原因码
     */
    private String errorCode;

    /**
     * 失败说明
     */
    private String errorMessage;

    /**
     * 给人看的主句
     */
    private String headline;

    /**
     * 操作者登录名
     */
    private String operName;

    /**
     * 耗时（毫秒）
     */
    @JsonFormat(shape = JsonFormat.Shape.STRING)
    private Long durationMs;

    /**
     * 脱敏后的入参摘要
     */
    private String argsSummary;

    /**
     * 脱敏后的配置/挂载/装包等详情 JSON
     */
    private String detailJson;

    /**
     * CLI 标准输出尾（脱敏截断）
     */
    private String stdoutTail;

    /**
     * CLI 标准错误尾（脱敏截断）
     */
    private String stderrTail;

    /**
     * 系统解析后的 stdout JSON（大数组可改为条数占位）
     */
    private String stdoutJson;

    /**
     * 插件贡献的摘要
     */
    private String pluginSummary;

    /**
     * 插件贡献的 audit 对象 JSON
     */
    private String pluginDetailJson;

}
