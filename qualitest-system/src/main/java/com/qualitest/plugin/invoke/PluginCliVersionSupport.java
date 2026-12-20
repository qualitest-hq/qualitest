package com.qualitest.plugin.invoke;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;

/**
 * 从被测端 CLI 或执行代理的探活输出中读取版本号。
 * 只有输出是 JSON 对象，且 version 字段去掉空白后仍有内容时，才认为读到了版本。
 */
public final class PluginCliVersionSupport {

    private PluginCliVersionSupport() {
    }

    /**
     * 读取探活输出里的 version。
     * 输出为空、不是 JSON 对象、没有 version 字段，或 version 只有空白时返回 null，表示这次无法比对版本。
     * JSON 解析失败也返回 null，不向外抛错。
     */
    public static String readVersion(String pingStdout) {
        if (pingStdout == null || pingStdout.isBlank()) {
            return null;
        }
        try {
            Object parsed = JSON.parse(pingStdout.trim());
            if (!(parsed instanceof JSONObject json)) {
                return null;
            }
            String version = json.getString("version");
            return version == null || version.isBlank() ? null : version;
        } catch (RuntimeException e) {
            return null;
        }
    }
}
