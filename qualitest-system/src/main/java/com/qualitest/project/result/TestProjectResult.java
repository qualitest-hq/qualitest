package com.qualitest.project.result;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.*;
import org.apache.ibatis.type.Alias;
import java.util.Date;
import com.qualitest.common.annotation.Excel;

import java.io.Serializable;

/**
 * 测试项目 Result 对象
 *
 * @author qualitest
 * @since 2026-02-05
 */
@Getter
@Setter
@ToString
@AllArgsConstructor
@NoArgsConstructor
@Builder
@Alias("TestProjectResult")
public class TestProjectResult implements Serializable {

    /**
     * 测试项目ID
     */
    @JsonFormat(shape = JsonFormat.Shape.STRING)
    private Long testProjectId;

    /**
     * 项目名
     */
    @Excel(name = "项目名")
    private String projectName;

    /**
     * 素材变量
     */
    private String assetVariables;

    /**
     * 项目多端鉴权 Profile 的 JSON 数组字符串，详情接口回传给前端编辑。
     * 每条含 id、name、match、托管头名称与值模板、responseConvention。
     */
    private String authProfiles;

    /**
     * 跑流并发模式。
     * parallel：多条 Run 可同时执行；
     * serial_by_env：同一测试环境同时只跑一条，其余排队（默认）。
     */
    private String runConcurrencyMode;

    /**
     * 是否允许暂停（Input 等人填表后可续跑）。
     * 前端项目设置开关读写此字段；缺省按 true 展示。
     */
    private Boolean allowPause;

    /**
     * 开放 HTTP 入站是否允许外联 HTTP。
     * 前端项目设置开关读写此字段；缺省按 false 展示。
     */
    private Boolean openHttpAllowExternal;

    /**
     * 接口调试台 HTTP 发送方式：browser / browser-java-forward。
     * 前端项目设置读写此字段；缺省按 browser 展示。
     */
    private String debugHttpTransport;

    /**
     * 已有端配置但项目尚无接口时为 true，前端提示从项目模板添加。
     */
    private Boolean needsAuthTemplateHint;

    /**
     * 最新API同步时间
     */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    @Excel(name = "最新API同步时间", width = 30, dateFormat = "yyyy-MM-dd HH:mm:ss")
    private Date lastApiSyncTime;

    /**
     * 项目下未删除 API 条数，来源 test_project.api_count 冗余列。
     */
    @Excel(name = "API数量")
    private Integer apiCount;

    /**
     * 所有者ID
     */
    @JsonFormat(shape = JsonFormat.Shape.STRING)
    private Long ownerId;

    /**
     * 所有者名称
     */
    @Excel(name = "所有者")
    private String ownerName;


}
