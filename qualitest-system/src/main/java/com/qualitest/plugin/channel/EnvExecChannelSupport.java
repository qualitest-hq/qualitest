package com.qualitest.plugin.channel;

import cn.hutool.core.util.StrUtil;
import com.alibaba.fastjson2.JSONObject;
import com.qualitest.plugin.PluginErrorCode;
import com.qualitest.plugin.PluginException;
import com.qualitest.plugin.config.PluginConfigJson;
import com.qualitest.plugin.enable.PluginEnableService;
import com.qualitest.project.domain.TestPluginEnvBinding;
import lombok.Builder;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 按环境可用插件推断执行通道。
 * 若存在说明书标记 providesExecChannel=true 且环境 config 中 baseUrl 非空的可用插件，
 * 则走执行代理；否则为本机直接起 CLI。
 */
@Component
@RequiredArgsConstructor
public class EnvExecChannelSupport {

    private final PluginEnableService enableService;

    /**
     * 解析当前环境应使用的通道端点。
     * 找不到通道插件或缺少 baseUrl 时返回本机通道。
     */
    public ChannelEndpoint resolve(Long envId) {
        if (envId == null) {
            return ChannelEndpoint.local();
        }
        TestPluginEnvBinding binding = findExecChannelBinding(envId);
        if (binding == null) {
            return ChannelEndpoint.local();
        }
        JSONObject cfg = PluginConfigJson.parseLenient(binding.getConfigJson());
        String baseUrl = resolveBaseUrl(cfg);
        if (baseUrl == null || baseUrl.isBlank()) {
            return ChannelEndpoint.local();
        }
        String token = resolveToken(cfg);
        return ChannelEndpoint.builder()
                .kind(ExecChannelKind.EXEC_AGENT)
                .pluginId(binding.getPluginId())
                .baseUrl(baseUrl.trim())
                .token(token == null ? "" : token.trim())
                .build();
    }

    /**
     * 从环境 config 读取执行代理基址字段 baseUrl；空白视为未配置。
     */
    public static String resolveBaseUrl(JSONObject cfg) {
        if (cfg == null) {
            return null;
        }
        String v = cfg.getString("baseUrl");
        return StrUtil.isBlank(v) ? null : v.trim();
    }

    /**
     * 从环境 config 读取执行代理鉴权令牌字段 token；空白视为未配置。
     */
    public static String resolveToken(JSONObject cfg) {
        if (cfg == null) {
            return null;
        }
        String v = cfg.getString("token");
        return StrUtil.isBlank(v) ? null : v.trim();
    }

    /**
     * 要求当前环境必须是可用的执行代理通道；仍是本机通道时抛「被测端 CLI 不可达」。
     */
    public ChannelEndpoint requireExecAgent(Long envId) {
        ChannelEndpoint ep = resolve(envId);
        if (ep.getKind() != ExecChannelKind.EXEC_AGENT) {
            throw new PluginException(PluginErrorCode.CLI_UNREACHABLE,
                    "当前环境未启用执行通道插件或未配置 baseUrl");
        }
        return ep;
    }

    /**
     * 环境可用插件中声明 providesExecChannel 的那一个（启用时已保证至多一个）。
     */
    private TestPluginEnvBinding findExecChannelBinding(Long envId) {
        return enableService.listActive(envId).stream()
                .filter(a -> a.manifest().isProvidesExecChannel())
                .map(PluginEnableService.ActivePlugin::binding)
                .findFirst()
                .orElse(null);
    }

    /**
     * 解析后的执行通道端点：本机直跑，或经执行代理转发。
     */
    @Getter
    @Builder
    public static class ChannelEndpoint {
        /** 通道种类：本机或执行代理 */
        private final ExecChannelKind kind;
        /** 提供通道的插件 id；本机通道为空 */
        private final String pluginId;
        /** 执行代理 HTTP 基址；本机通道为空串 */
        private final String baseUrl;
        /** 执行代理 Bearer 令牌；本机通道为空串 */
        private final String token;

        /** 构造无代理的本机直跑端点。 */
        public static ChannelEndpoint local() {
            return ChannelEndpoint.builder().kind(ExecChannelKind.LOCAL_EXEC).pluginId(null).baseUrl("").token("").build();
        }
    }
}
