package com.qualitest.plugin.invoke;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import lombok.Builder;
import lombok.Getter;

/**
 * 插件调用成功结果：封装 CLI 进程输出。
 * 调用失败一律以 PluginException 抛出，不会构造本对象。
 */
@Getter
@Builder
public class PluginInvokeResult {

    /** 标准输出原文；CLI 约定成功时为 JSON */
    private final String stdout;
    /** 标准错误原文 */
    private final String stderr;
    /** 进程退出码 */
    private final int exitCode;

    /**
     * 把标准输出解析为 JSON 对象；空白、非 JSON 或非对象返回 null。
     */
    public JSONObject jsonOrNull() {
        if (stdout == null || stdout.isBlank()) {
            return null;
        }
        try {
            Object parsed = JSON.parse(stdout.trim());
            return parsed instanceof JSONObject obj ? obj : null;
        } catch (RuntimeException e) {
            return null;
        }
    }

    /**
     * 读取标准输出 JSON 中的字符串字段；无法解析或缺失返回 null。
     */
    public String getString(String key) {
        JSONObject json = jsonOrNull();
        return json == null ? null : json.getString(key);
    }
}
