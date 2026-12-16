package com.qualitest.plugin;

/**
 * 平台插件启用、登记或调用失败时的原因码；接口失败文案常带 code 前缀返回前端。
 */
public enum PluginErrorCode {

    /** 说明书缺失、格式或字段不合法 */
    MANIFEST_INVALID("MANIFEST_INVALID", "说明书无效"),
    /**
     * 插件包完整性校验失败。
     * 包括：缺少 SHA256SUMS、清单格式错误、路径越界、清单文件缺失、
     * 包内多出未列入清单的文件、或文件内容的摘要和清单记录不同。
     */
    PACKAGE_CHECKSUM_INVALID("PACKAGE_CHECKSUM_INVALID", "插件包校验失败"),
    /** 项目未配置插件所需挂载（如 bindAlias） */
    PROJECT_MOUNT_REQUIRED("PROJECT_MOUNT_REQUIRED", "缺少项目挂载"),
    /** 请求的能力名不在说明书 capabilities 中 */
    UNKNOWN_CAPABILITY("UNKNOWN_CAPABILITY", "未知能力"),
    /** 破坏性能力或启用需要总闸，但环境未开还原 */
    GATE_DENIED("GATE_DENIED", "总闸未开"),
    /** 环境未启用该插件，或环境本身不存在 */
    PROVIDER_NOT_FOUND("PROVIDER_NOT_FOUND", "插件未启用"),
    /** 环境配置 JSON 或环境记录无效 */
    CONFIG_SCHEMA_INVALID("CONFIG_SCHEMA_INVALID", "环境配置无效"),
    /**
     * 被测端 CLI 或执行代理不可用。
     * 包括：本机起不了进程、ping 非 0、执行代理 HTTP 不通或鉴权失败、ping 回报的 version 与登记版本不一致。
     */
    CLI_UNREACHABLE("CLI_UNREACHABLE", "被测端 CLI 不可达或版本不匹配"),
    /** CLI 执行退出码非 0、超时被强杀、或代理返回业务失败 */
    INVOKE_FAILED("INVOKE_FAILED", "插件调用失败"),
    /** 登记表中无此插件包 */
    PACKAGE_NOT_FOUND("PACKAGE_NOT_FOUND", "插件包未登记"),
    /** 同环境另一插件已占用说明书声明的相同 UI 槽名，拒绝启用 */
    UI_SLOT_MUTEX("UI_SLOT_MUTEX", "UI 槽位已被占用"),
    /**
     * 插件 hostVersion 与当前宿主代际不兼容。
     * 当前代际须不小于声明的 min，且未声明 max 或当前代际不大于 max。
     */
    HOST_VERSION_MISMATCH("HOST_VERSION_MISMATCH", "宿主契约版本不兼容");

    private final String code;
    private final String defaultMessage;

    PluginErrorCode(String code, String defaultMessage) {
        this.code = code;
        this.defaultMessage = defaultMessage;
    }

    /** 原因码字符串，接口失败文案常作前缀。 */
    public String getCode() {
        return code;
    }

    /** 默认中文说明。 */
    public String getDefaultMessage() {
        return defaultMessage;
    }
}
