package com.qualitest.api.params;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.qualitest.api.model.ApiAuthConfig;
import com.qualitest.api.model.ApiImportUploadType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.io.Serial;
import java.io.Serializable;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * API 批量导入请求参数。
 * <p>
 * 由 IDEA 插件或其他工具上传；{@code apiList} 中每项携带 requestConfig、responseConfig 等 JSON 字符串字段。
 *
 * @author qualitest
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ApiImportParams implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 测试项目ID（从Token验证中获取，此处可选用于二次校验）
     */
    private Long testProjectId;

    /**
     * 上传类型：项目级 / Controller 全部 / Controller 选择。
     * 决定是否种子项目鉴权等按入口区分的策略；缺省视为未声明（不种子）。
     */
    private ApiImportUploadType uploadType;

    /**
     * 接口信息列表（支持批量导入）
     */
    @Valid
    @NotEmpty(message = "接口列表不能为空")
    private List<ApiImportItem> apiList;

    /**
     * 未在模型中声明的顶层键（反序列化时收集），供废弃字段拒收检测使用。
     */
    @JsonIgnore
    private Map<String, Object> unknownFields;

    /**
     * 收集未知顶层键。
     *
     * @param key   JSON 键名
     * @param value 原始值
     */
    @JsonAnySetter
    public void putUnknownField(String key, Object value) {
        if (unknownFields == null) {
            unknownFields = new LinkedHashMap<>();
        }
        unknownFields.put(key, value);
    }

    /**
     * 单条接口导入项。
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ApiImportItem implements Serializable {

        private static final long serialVersionUID = 1L;

        /**
         * API状态（normal/deprecated）
         */
        private String apiStatus;

        /**
         * API分组（支持多级，如 "用户相关.用户登录"）
         */
        private String apiGroup;

        /**
         * API名称
         */
        private String apiName;

        /**
         * API详细描述
         */
        private String apiDescription;

        /**
         * API路径
         */
        private String apiPath;

        /**
         * 协议类型（http/https等）
         */
        private String protocolType;

        /**
         * 请求配置 JSON（含 queryParams、headerParams、body 等）。
         */
        private String requestConfig;

        /**
         * 响应配置 JSON（含 responses 数组）。
         */
        private String responseConfig;

        /**
         * 请求头配置（JSON字符串，导入可不传）
         */
        private String headers;

        /**
         * Cookie配置（JSON字符串，导入可不传）
         */
        private String cookies;

        /**
         * 前置操作脚本
         */
        private String preRequestScript;

        /**
         * 后置操作脚本
         */
        private String postRequestScript;

        /**
         * 来源系统标识（如 "idea-plugin", "postman", "swagger"）
         */
        private String sourceSystem;

        /**
         * 外部系统ID
         */
        private String externalId;

        /**
         * 最后同步时间
         */
        private Date lastSyncTime;

        /**
         * 接口鉴权标签：是否免登录、选用哪套鉴权配置等。
         * 上传包未带本字段时，不覆盖库中已有值。
         */
        private ApiAuthConfig auth;

        /**
         * 未在模型中声明的条目键（反序列化时收集），供废弃字段拒收检测使用。
         */
        @JsonIgnore
        private Map<String, Object> unknownFields;

        /**
         * 收集未知条目键。
         *
         * @param key   JSON 键名
         * @param value 原始值
         */
        @JsonAnySetter
        public void putUnknownField(String key, Object value) {
            if (unknownFields == null) {
                unknownFields = new LinkedHashMap<>();
            }
            unknownFields.put(key, value);
        }
    }
}
