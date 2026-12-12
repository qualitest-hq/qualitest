package com.qualitest.api.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serial;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 项目多端鉴权的内存模型：解析自 / 写出到 test_project.auth_profiles（JSON 数组）。
 * <p>
 * 选端：按接口路径命中最长 pathPrefix 的 Profile；都未命中则不加托管头。
 * 每条 Profile 含托管头与可选业务响应约定，不含接口清单。
 * 单次请求是否免登只看该接口或节点的 requestValue.auth.mode。
 * 登录抽凭证：节点 extracts 的写出目标应对齐本端托管头值模板里的占位符。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ProjectAuthConfig implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 多端 Profile 列表。勾选模板的先后即数组顺序；路径都未命中时不加托管头。
     */
    @Builder.Default
    private List<ProjectAuthProfile> authProfiles = new ArrayList<>();

    /**
     * 一端鉴权决策：路径匹配、托管头、业务响应约定。
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ProjectAuthProfile implements Serializable {

        @Serial
        private static final long serialVersionUID = 1L;

        /** 端唯一 id；从模板写入项目时重新生成，不复用模板侧标识。 */
        private String id;

        /** 端展示名；常取自模板名称。 */
        private String name;

        /** 路径前缀匹配；空表示本端不按路径区分。 */
        private Match match;

        /** 托管头名称，如 Authorization、Cookie。 */
        private String headerName;

        /** 托管头值模板，如 Bearer {{asset.adminAuth.token}}。 */
        private String headerValueTemplate;

        /**
         * 本端业务响应约定：codePath、successValues、messagePath、dataPath。
         * 未写或字段为空时，运行时用缺省 code / [200] / msg / data 判业务码。
         */
        private Map<String, Object> responseConvention;
    }

    /**
     * 模板包里的预制接口条目（写入模板 templateApis 列）。
     * 字段含义对齐项目接口表业务列，但不含项目归属与正式库主键约束。
     * 模板内存中以对象存放；勾选进项目时再序列化为接口表各 JSON 列。
     * 请求鉴权只写在 requestValue.auth，且必须含 mode。
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class PrefabricatedApi implements Serializable {

        @Serial
        private static final long serialVersionUID = 1L;

        /**
         * 作者期雪花 id（十进制字符串），供模板画布绑定引用。
         * 勾选进项目时替换为新生成的 test_project_api 主键。
         */
        private String testProjectApiId;

        /** 接口名称。 */
        private String apiName;

        /** 接口路径。 */
        private String apiPath;

        /** 分组名，可用点号表示多级，如 管理端.系统.登录。 */
        private String apiGroup;

        /** 协议，默认 http。 */
        private String protocolType;

        /** 接口状态，默认 normal。 */
        private String apiStatus;

        /** 接口详细描述。 */
        private String apiDescription;

        /** 请求配置（method、body.example 等）。 */
        private Object requestConfig;

        /** 请求头配置。 */
        private Object headers;

        /** Cookie 配置。 */
        private Object cookies;

        /** 响应配置。 */
        private Object responseConfig;

        /** 请求测值；auth.mode 必填（none / inherit / override）。 */
        private Object requestValue;

        /** 响应测值。 */
        private Object responseValue;

        /**
         * 可选上传保护：1=种子到项目后导入跳过；0/缺省=不保护。
         */
        private Integer syncProtected;

        /** 前置操作脚本。 */
        private String preRequestScript;

        /** 后置操作脚本。 */
        private String postRequestScript;
    }

    /**
     * 路径匹配规则：接口路径命中任一 pathPrefix 即选用本 Profile；多条命中取最长前缀。
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Match implements Serializable {

        @Serial
        private static final long serialVersionUID = 1L;

        /** 路径前缀列表，如 /api/、/system/。禁止单独写 /。 */
        private List<String> pathPrefix;
    }
}
