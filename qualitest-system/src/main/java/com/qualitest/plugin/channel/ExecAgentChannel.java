package com.qualitest.plugin.channel;

import cn.hutool.core.util.StrUtil;
import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.qualitest.plugin.PluginErrorCode;
import com.qualitest.plugin.PluginException;
import com.qualitest.plugin.config.PluginProperties;
import lombok.Builder;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;

/**
 * 经被测旁执行代理完成探活、代跑 CLI、安装制品、写入 bind。
 * 与本机通道同口径：连不上或鉴权失败为「被测端 CLI 不可达」；超时、业务失败为「插件调用失败」；
 * 代跑 CLI 退出码非 0 不在此抛错，原样返回由运行入口统一判定。
 */
@Component
@RequiredArgsConstructor
public class ExecAgentChannel {

    /** 代理 HTTP 超时比 CLI 本身多留的余量 */
    private static final long HTTP_MARGIN_MS = 15_000L;

    private final PluginProperties pluginProperties;

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    /**
     * 探活执行代理：GET {baseUrl}/ping，要求响应 JSON 含 ok=true。
     */
    public PingResult ping(String baseUrl, String token) {
        String url = join(baseUrl, "/ping");
        try {
            HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofMillis(pluginProperties.getPingTimeoutMs()))
                    .GET();
            applyToken(b, token);
            HttpResponse<String> resp = httpClient.send(b.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (resp.statusCode() == 401) {
                throw new PluginException(PluginErrorCode.CLI_UNREACHABLE, "执行代理鉴权失败");
            }
            if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
                throw new PluginException(PluginErrorCode.CLI_UNREACHABLE,
                        "执行代理 ping HTTP " + resp.statusCode());
            }
            JSONObject json = JSON.parseObject(resp.body());
            boolean ok = json != null && Boolean.TRUE.equals(json.getBoolean("ok"));
            if (!ok) {
                throw new PluginException(PluginErrorCode.CLI_UNREACHABLE, "执行代理 ping 未返回 ok");
            }
            return PingResult.builder()
                    .ok(true)
                    .version(json.getString("version"))
                    .hostname(json.getString("hostname"))
                    .raw(resp.body())
                    .build();
        } catch (PluginException e) {
            throw e;
        } catch (Exception e) {
            throw new PluginException(PluginErrorCode.CLI_UNREACHABLE,
                    "执行代理不可达: " + e.getMessage(), e);
        }
    }

    /**
     * 代跑业务 CLI：POST {baseUrl}/exec，把退出码与 stdout/stderr 转成与本机通道相同的结果结构。
     *
     * @param timeoutMs CLI 等待上限；小于等于 0 时用 execTimeoutMs
     */
    public LocalExecChannel.ExecResult exec(
            String baseUrl, String token, String bin, List<String> args, String configText, long timeoutMs) {
        long cliTimeout = timeoutMs > 0 ? timeoutMs : pluginProperties.getExecTimeoutMs();
        JSONObject body = new JSONObject();
        body.put("bin", bin);
        body.put("args", args == null ? List.of() : args);
        if (configText != null) {
            body.put("configText", configText);
        }
        body.put("timeoutMs", cliTimeout);
        JSONObject json = postJson(baseUrl, token, "/exec", body, cliTimeout + HTTP_MARGIN_MS, true);
        return LocalExecChannel.ExecResult.builder()
                .exitCode(json.getIntValue("exitCode", -1))
                .stdout(StrUtil.nullToEmpty(json.getString("stdout")))
                .stderr(StrUtil.nullToEmpty(StrUtil.firstNonBlank(
                        json.getString("stderrTail"),
                        json.getString("stderr"),
                        json.getString("error"))))
                .build();
    }

    /**
     * 推送安装业务 CLI：POST {baseUrl}/install。
     */
    public JSONObject install(String baseUrl, String token, Map<String, Object> payload) {
        return postJson(baseUrl, token, "/install", payload, pluginProperties.getAgentInstallTimeoutMs(), false);
    }

    /**
     * 推送写 bind：POST {baseUrl}/bind-write。
     */
    public JSONObject bindWrite(String baseUrl, String token, Map<String, Object> payload) {
        return postJson(baseUrl, token, "/bind-write", payload, pluginProperties.getAgentAdminTimeoutMs(), false);
    }

    /**
     * 卸载业务 CLI：POST {baseUrl}/uninstall。
     */
    public JSONObject uninstall(String baseUrl, String token, Map<String, Object> payload) {
        return postJson(baseUrl, token, "/uninstall", payload, pluginProperties.getAgentAdminTimeoutMs(), false);
    }

    /**
     * 向执行代理发 JSON POST；校验 HTTP 状态与响应体 ok 字段后返回解析后的 JSON。
     *
     * @param exitCodeIsResult 为 true 时，响应带 exitCode 即视为 CLI 已跑完，不因 ok=false 抛错
     */
    private JSONObject postJson(String baseUrl, String token, String path, Object payload,
                                long timeoutMs, boolean exitCodeIsResult) {
        String url = join(baseUrl, path);
        try {
            HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofMillis(Math.max(timeoutMs, 5_000L)))
                    .header("Content-Type", "application/json; charset=utf-8")
                    .POST(HttpRequest.BodyPublishers.ofString(JSON.toJSONString(payload), StandardCharsets.UTF_8));
            applyToken(b, token);
            HttpResponse<String> resp = httpClient.send(b.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (resp.statusCode() == 401) {
                throw new PluginException(PluginErrorCode.CLI_UNREACHABLE, "执行代理鉴权失败");
            }
            JSONObject json = JSON.parseObject(resp.body());
            if (json == null) {
                throw new PluginException(PluginErrorCode.INVOKE_FAILED,
                        "执行代理响应非 JSON: HTTP " + resp.statusCode());
            }
            if (exitCodeIsResult && json.containsKey("exitCode")) {
                return json;
            }
            if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
                throw new PluginException(PluginErrorCode.INVOKE_FAILED,
                        "执行代理 HTTP " + resp.statusCode() + ": "
                                + StrUtil.nullToEmpty(StrUtil.firstNonBlank(json.getString("error"), resp.body())));
            }
            if (Boolean.FALSE.equals(json.getBoolean("ok"))) {
                throw new PluginException(PluginErrorCode.INVOKE_FAILED,
                        StrUtil.blankToDefault(json.getString("error"), "执行代理返回失败"));
            }
            return json;
        } catch (PluginException e) {
            throw e;
        } catch (HttpTimeoutException e) {
            throw new PluginException(PluginErrorCode.INVOKE_FAILED, "执行代理请求超时: " + path, e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new PluginException(PluginErrorCode.INVOKE_FAILED, "执行代理请求被中断", e);
        } catch (Exception e) {
            throw new PluginException(PluginErrorCode.CLI_UNREACHABLE,
                    "执行代理请求失败: " + e.getMessage(), e);
        }
    }

    /** 非空 token 时附加 Bearer 鉴权头。 */
    private static void applyToken(HttpRequest.Builder b, String token) {
        if (token != null && !token.isBlank()) {
            b.header("Authorization", "Bearer " + token.trim());
        }
    }

    /** 拼接代理基址与路径；去掉基址尾部斜杠。 */
    private static String join(String baseUrl, String path) {
        if (baseUrl == null || baseUrl.isBlank()) {
            throw new PluginException(PluginErrorCode.CONFIG_SCHEMA_INVALID, "exec-agent baseUrl 为空");
        }
        String base = baseUrl.trim().replaceAll("/+$", "");
        return base + path;
    }

    /**
     * 执行代理探活结果。
     */
    @Getter
    @Builder
    public static class PingResult {
        /** 探活是否成功 */
        private final boolean ok;
        /** 代理报告的版本号 */
        private final String version;
        /** 代理所在主机名 */
        private final String hostname;
        /** 原始响应正文 */
        private final String raw;
    }
}
