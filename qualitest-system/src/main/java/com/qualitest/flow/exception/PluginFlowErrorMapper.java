package com.qualitest.flow.exception;

import com.qualitest.plugin.PluginErrorCode;
import com.qualitest.plugin.PluginException;

/**
 * 插件原因码到跑流错误码的唯一映射。
 * <p>
 * 「不可用」= 跑之前就能确定调不了（未启用、未登记、版本不兼容、缺挂载、总闸、配置无效、插件包校验失败等）；
 * 其余（CLI 不可达、调用失败）为「执行失败」。
 */
public final class PluginFlowErrorMapper {

    private PluginFlowErrorMapper() {
    }

    /** 是否属于「插件不可用」一类原因 */
    public static boolean isUnavailable(PluginErrorCode code) {
        if (code == null) {
            return false;
        }
        return switch (code) {
            // 包校验失败表示登记侧包不完整，按不可用处理
            case PROVIDER_NOT_FOUND, PACKAGE_NOT_FOUND, PROJECT_MOUNT_REQUIRED, GATE_DENIED,
                 HOST_VERSION_MISMATCH, UNKNOWN_CAPABILITY, MANIFEST_INVALID, PACKAGE_CHECKSUM_INVALID,
                 UI_SLOT_MUTEX, CONFIG_SCHEMA_INVALID -> true;
            case CLI_UNREACHABLE, INVOKE_FAILED -> false;
        };
    }

    /** 插件步骤与跑前 / 跑后挂点 */
    public static FlowErrorCode forPluginAction(PluginException e) {
        return isUnavailable(e == null ? null : e.getErrorCode())
                ? FlowErrorCode.TF_NODE_CAPABILITY_UNAVAILABLE
                : FlowErrorCode.TF_PLUGIN_ACTION_FAILED;
    }

    /** 执行前数据快照 */
    public static FlowErrorCode forCheckpoint(PluginException e) {
        return isUnavailable(e == null ? null : e.getErrorCode())
                ? FlowErrorCode.TF_SNAPSHOT_PLUGIN_UNAVAILABLE
                : FlowErrorCode.TF_SNAPSHOT_FAILED;
    }
}
