package com.qualitest.plugin.config;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.qualitest.plugin.PluginErrorCode;
import com.qualitest.plugin.PluginException;

/**
 * 插件环境侧 config 字符串的统一解析入口。
 * 启用写入时用严格模式，避免脏 JSON 入库；通道解析、挂点收集时用宽松模式，坏数据按空对象处理以免拖垮整条链路。
 */
public final class PluginConfigJson {

    private PluginConfigJson() {
    }

    /**
     * 严格解析环境配置 JSON。
     * 空或空白字符串得到空对象；解析失败抛出「环境配置无效」。
     */
    public static JSONObject parseStrict(String configJson) {
        if (configJson == null || configJson.isBlank()) {
            return new JSONObject();
        }
        try {
            JSONObject obj = JSON.parseObject(configJson);
            return obj == null ? new JSONObject() : obj;
        } catch (Exception e) {
            throw new PluginException(PluginErrorCode.CONFIG_SCHEMA_INVALID, "config JSON 无效", e);
        }
    }

    /**
     * 宽松解析环境配置 JSON。
     * 空串或解析失败一律返回空对象，不向外抛错。
     */
    public static JSONObject parseLenient(String configJson) {
        if (configJson == null || configJson.isBlank()) {
            return new JSONObject();
        }
        try {
            JSONObject obj = JSON.parseObject(configJson);
            return obj == null ? new JSONObject() : obj;
        } catch (Exception e) {
            return new JSONObject();
        }
    }
}
