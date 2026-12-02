package com.qualitest.plugin;

import com.qualitest.plugin.manifest.PluginManifest;

/**
 * 质衡平台插件宿主契约代际。
 * <p>
 * 插件在说明书里用 hostVersion 声明认哪些代；本类只公布 CURRENT，并在装包/启用时执行不等式校验。
 * 不维护宿主侧 MIN_SUPPORTED 放行窗口。
 */
public final class PluginHostVersion {

    /** 当前宿主契约代际；破坏性变更时整代 +1 */
    public static final int CURRENT = 1;

    private PluginHostVersion() {
    }

    /**
     * 校验说明书声明的 hostVersion 是否接纳当前宿主。
     * 装包/发现走登记 upsert，启用走 enable；勿在多层入口重复调用。
     */
    public static void requireCompatible(PluginManifest manifest) {
        requireCompatible(manifest == null ? null : manifest.getHostVersion());
    }

    /**
     * 校验插件声明的 hostVersion 是否接纳当前宿主。
     * 判定式：min ≤ CURRENT，且（未声明 max 或 CURRENT ≤ max）。
     *
     * @param spec 说明书解析后的范围；null 视为非法（应由解析器先拦）
     */
    public static void requireCompatible(PluginManifest.HostVersionSpec spec) {
        if (spec == null) {
            throw new PluginException(PluginErrorCode.HOST_VERSION_MISMATCH,
                    "缺少 hostVersion（宿主 CURRENT=" + CURRENT + "）");
        }
        int min = spec.getMin();
        Integer max = spec.getMax();
        if (min > CURRENT || (max != null && CURRENT > max)) {
            String range = max == null ? ("min=" + min) : ("min=" + min + ", max=" + max);
            throw new PluginException(PluginErrorCode.HOST_VERSION_MISMATCH,
                    "宿主契约不兼容：CURRENT=" + CURRENT + "，插件声明 " + range);
        }
    }
}
