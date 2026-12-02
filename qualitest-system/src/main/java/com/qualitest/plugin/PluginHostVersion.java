package com.qualitest.plugin;

import com.qualitest.plugin.manifest.PluginManifest;

/**
 * 质衡平台插件宿主契约代际。
 * <p>
 * 插件说明书用 hostVersion 声明可接受的宿主代际范围；本类公布当前代际 CURRENT，
 * 并提供只读判定与强制校验。装包登记、环境启用、能力调用前须通过校验；
 * 挂点收集与执行通道推断对不兼容包直接跳过，不修改环境绑定的启用标记。
 * 宿主侧不另维护「最低放行代际」窗口。
 */
public final class PluginHostVersion {

    /** 当前宿主契约代际；宿主破坏性契约变更时整代加一 */
    public static final int CURRENT = 1;

    private PluginHostVersion() {
    }

    /**
     * 判断说明书是否接纳当前宿主。
     * 用于列表投影、挂点收集、通道推断等只需布尔结果的场景；不抛异常。
     *
     * @param manifest 解析后的说明书；null 视为不兼容
     * @return 接纳当前宿主为 true，否则 false
     */
    public static boolean isCompatible(PluginManifest manifest) {
        return isCompatible(manifest == null ? null : manifest.getHostVersion());
    }

    /**
     * 判断 hostVersion 范围是否接纳当前宿主。
     * 规则：min 不大于 CURRENT，且未声明 max 或 CURRENT 不大于 max；spec 为 null 视为不兼容。
     *
     * @param spec 说明书中的代际范围；可为 null
     * @return 接纳当前宿主为 true，否则 false
     */
    public static boolean isCompatible(PluginManifest.HostVersionSpec spec) {
        if (spec == null) {
            return false;
        }
        int min = spec.getMin();
        Integer max = spec.getMax();
        return min <= CURRENT && (max == null || CURRENT <= max);
    }

    /**
     * 强制校验说明书的 hostVersion 是否接纳当前宿主。
     * 不通过时抛 HOST_VERSION_MISMATCH。
     *
     * @param manifest 解析后的说明书；null 或不兼容均失败
     */
    public static void requireCompatible(PluginManifest manifest) {
        requireCompatible(manifest == null ? null : manifest.getHostVersion());
    }

    /**
     * 强制校验 hostVersion 范围是否接纳当前宿主。
     * 不通过时抛 HOST_VERSION_MISMATCH；用于装包、启用、能力调用等必须失败退出的路径。
     *
     * @param spec 说明书中的代际范围；null 视为缺少声明并失败
     */
    public static void requireCompatible(PluginManifest.HostVersionSpec spec) {
        if (!isCompatible(spec)) {
            if (spec == null) {
                throw new PluginException(PluginErrorCode.HOST_VERSION_MISMATCH,
                        "缺少 hostVersion（宿主 CURRENT=" + CURRENT + "）");
            }
            Integer max = spec.getMax();
            String range = max == null ? ("min=" + spec.getMin()) : ("min=" + spec.getMin() + ", max=" + max);
            throw new PluginException(PluginErrorCode.HOST_VERSION_MISMATCH,
                    "宿主契约不兼容：CURRENT=" + CURRENT + "，插件声明 " + range);
        }
    }
}
