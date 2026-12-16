package com.qualitest.project.params;

import com.qualitest.common.core.domain.BaseEntity;
import lombok.*;
import org.apache.ibatis.type.Alias;

import java.io.Serializable;

/**
 * 平台插件审计列表查询条件。
 * 可按种类、项目、环境、运行、插件、能力、成败、调用或配置范围、时间窗筛选。
 * 时间窗沿用 BaseEntity.params 里的 beginTime / endTime。
 */
@Getter
@Setter
@ToString
@AllArgsConstructor
@NoArgsConstructor
@Builder
@Alias("TestPluginAuditParams")
public class TestPluginAuditParams extends BaseEntity implements Serializable {

    /**
     * 操作种类（invoke调用 install装包 discover发现 uninstall卸包 enable启用 disable停用 mount保存挂载 push_install推送安装 push_bind推送bind）
     */
    private String kind;

    /**
     * 测试项目ID
     */
    private Long testProjectId;

    /**
     * 测试项目环境ID
     */
    private Long testProjectEnvId;

    /**
     * 测试流运行ID
     */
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
     * 列表范围：invoke 仅调用；config 仅生命周期配置变更（非 invoke）。
     */
    private String scope;

}
