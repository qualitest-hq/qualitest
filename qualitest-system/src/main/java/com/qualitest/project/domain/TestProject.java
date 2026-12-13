package com.qualitest.project.domain;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.qualitest.common.core.domain.BaseEntity;
import lombok.*;
import org.apache.ibatis.type.Alias;

import java.io.Serial;
import java.util.Date;
import java.util.List;

/**
 * 测试项目对象 test_project
 *
 * @author qualitest
 * @date 2026-02-05
 */
@Getter
@Setter
@ToString
@AllArgsConstructor
@NoArgsConstructor
@Builder
@Alias("TestProject")
public class TestProject extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 测试项目ID
     */
    @JsonFormat(shape = JsonFormat.Shape.STRING)
    private Long testProjectId;

    /**
     * 项目名
     */
    private String projectName;

    /**
     * 素材变量
     */
    private String assetVariables;

    /**
     * 项目多端鉴权 Profile 的 JSON 数组字符串，对应库列 auth_profiles。
     * 每条含 id、name、路径前缀 match、托管头名称与值模板、业务响应约定四字段。
     * 勾选项目模板后可追加新端；跑流时读本字段副本补鉴权头与判业务码。
     * 空配置写 []。
     */
    private String authProfiles;

    /**
     * 跑流并发模式，对应列 run_concurrency_mode。
     * parallel：多条 Run 可同时执行；
     * serial_by_env：同一测试环境同时只跑一条，其余进入该环境排队（默认）。
     */
    private String runConcurrencyMode;

    /**
     * 是否允许暂停：Input 等人填表时可落 paused。
     * 关闭后碰到输入节点直接失败，不写 paused。库缺省 1（允许）；Java null 按允许处理。
     * 开跑时写入 {@code FlowRunContext.pausePermitted}（开放 HTTP 入站除外，入站固定禁止暂停）。
     */
    private Boolean allowPause;

    /**
     * 开放 HTTP 入站是否允许外联 HTTP。
     * 仅影响匿名开放入站开跑时的 {@code externalHttpPermitted}；
     * 不影响已登录场景/套件按成员外联能力判定。库缺省 0；Java null 按禁止处理。
     */
    private Boolean openHttpAllowExternal;

    /**
     * 接口调试台 HTTP 发送方式，对应列 debug_http_transport。
     * browser：浏览器直连；browser-java-forward：经质衡后端转发。库缺省 browser。
     */
    private String debugHttpTransport;

    /**
     * 开跑前解析「允许暂停」：字段为 null 或 true 时允许；false 时禁止。
     */
    public boolean isPauseAllowed() {
        return allowPause == null || Boolean.TRUE.equals(allowPause);
    }

    /**
     * 开跑前解析「开放入站允许外联」：仅 true 时允许，null/false 禁止。
     */
    public boolean isOpenHttpExternalAllowed() {
        return Boolean.TRUE.equals(openHttpAllowExternal);
    }

    /**
     * 本项目流检查严重性覆盖，JSON 对象。
     * 键为诊断码（核心短码或 {@code 插件id/短码}），值为 {@code ERROR}/{@code WARNING}/{@code OFF}。
     * 未出现的码使用目录默认；锁定项即使写了覆盖也仍按 ERROR 生效。
     */
    private String inspectionProfile;

    /**
     * 新建项目时勾选的模板主键列表。
     * 仅请求入参、不落库；创建时据此写入 authProfiles 并种子预制资产。
     */
    @JsonFormat(shape = JsonFormat.Shape.STRING)
    private List<Long> templateIds;

    /**
     * 最新API同步时间
     */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private Date lastApiSyncTime;

    /**
     * 项目下未删除 API 的条数冗余字段，由 refreshApiCount 从 test_project_api 统计后回写，
     * 用于项目列表、首页展示，避免列表页每次 COUNT 子查询。
     */
    private Integer apiCount;

    /**
     * 所有者ID
     */
    @JsonFormat(shape = JsonFormat.Shape.STRING)
    private Long ownerId;

    /**
     * 删除状态（0正常 1删除）
     */
    private Integer delStatus;

}
