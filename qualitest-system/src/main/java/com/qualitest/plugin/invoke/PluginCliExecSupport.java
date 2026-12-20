package com.qualitest.plugin.invoke;

import com.alibaba.fastjson2.JSONObject;
import com.qualitest.plugin.PluginDestructiveGate;
import com.qualitest.plugin.PluginException;
import com.qualitest.plugin.channel.EnvExecChannelSupport;
import com.qualitest.plugin.channel.ExecAgentChannel;
import com.qualitest.plugin.channel.ExecChannelKind;
import com.qualitest.plugin.channel.LocalExecChannel;
import com.qualitest.plugin.config.PluginConfigJson;
import com.qualitest.plugin.enable.PluginEnableService;
import com.qualitest.plugin.manifest.PluginManifest;
import com.qualitest.project.domain.TestProjectEnv;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 按环境当前执行通道启动被测端 CLI，并组装传给 CLI 的临时配置。
 * 能力调用和环境页版本检查都从这里执行 CLI，避免各自判断本机通道或执行代理通道。
 */
@Component
@RequiredArgsConstructor
public class PluginCliExecSupport {

    /** 本机直接启动 CLI 进程的通道 */
    private final LocalExecChannel localExecChannel;
    /** 经执行代理 HTTP 代跑 CLI 的通道 */
    private final ExecAgentChannel execAgentChannel;

    /**
     * 执行一次 CLI。
     * 通道是执行代理时，把命令、参数和临时配置交给代理代跑；否则在质衡本机启动进程。
     * 返回退出码、标准输出和标准错误，不在这里判断业务成败。
     */
    public LocalExecChannel.ExecResult exec(
            EnvExecChannelSupport.ChannelEndpoint channel,
            String bin,
            List<String> args,
            String configText,
            long timeoutMs
    ) {
        if (channel.getKind() == ExecChannelKind.EXEC_AGENT) {
            return execAgentChannel.exec(channel.getBaseUrl(), channel.getToken(), bin, args, configText, timeoutMs);
        }
        return localExecChannel.exec(bin, args, configText, timeoutMs);
    }

    /**
     * 取出 CLI 探活参数。
     * 没有 CLI 规格，或说明书没有给出探活参数时，使用单个参数 ping。
     * 返回可修改的新列表，调用方追加参数不会改到说明书对象。
     */
    public static List<String> pingArgs(PluginManifest.CliSpec cli) {
        if (cli == null || cli.getPingArgs().isEmpty()) {
            return new ArrayList<>(List.of("ping"));
        }
        return new ArrayList<>(cli.getPingArgs());
    }

    /**
     * 生成给人看的执行摘要。
     * 标准输出去掉首尾空白后非空就用标准输出，否则用标准错误；超过 500 个字符时截断。
     */
    public static String trimOutput(String stdout, String stderr) {
        String s = stdout == null ? "" : stdout.trim();
        if (s.isBlank()) {
            s = stderr == null ? "" : stderr.trim();
        }
        return s.length() > 500 ? s.substring(0, 500) : s;
    }

    /**
     * 组装能力调用使用的临时配置。
     * 严格解析环境绑定配置，合并该项目对该插件的挂载，再写入插件标识、项目标识、环境标识和是否允许破坏性操作。
     * 配置不是合法 JSON，或项目挂载缺失、损坏、不合格时直接抛出插件异常。
     */
    public static String buildConfig(
            PluginEnableService enableService,
            TestProjectEnv env,
            String pluginId,
            PluginManifest manifest,
            String configJson,
            String projectId
    ) {
        return assemble(enableService, env, pluginId, manifest, configJson, projectId, false).text();
    }

    /**
     * 组装版本检查使用的临时配置。
     * 配置不是合法 JSON 时按空对象继续；项目挂载不合格时保留已经解析出的配置。
     * 随后写入插件标识、项目标识、环境标识和是否允许破坏性操作。
     * 失败原因放进 warning，检查结果可以同时展示探活结论和这段提示。
     * 项目标识取自当前环境所属项目。
     */
    public static ConfigAssembly assembleLenient(
            PluginEnableService enableService,
            TestProjectEnv env,
            String pluginId,
            PluginManifest manifest,
            String configJson
    ) {
        return assemble(enableService, env, pluginId, manifest, configJson,
                env.getTestProjectId() == null ? null : String.valueOf(env.getTestProjectId()), true);
    }

    /**
     * 按严格或宽松方式组装临时配置。
     * lenient 为 false 时，配置或挂载失败立即抛出；为 true 时记录原因并继续。
     * 配置和挂载都失败时，warning 用中文分号拼接两段原因。
     */
    private static ConfigAssembly assemble(
            PluginEnableService enableService,
            TestProjectEnv env,
            String pluginId,
            PluginManifest manifest,
            String configJson,
            String projectId,
            boolean lenient
    ) {
        String warning = null;
        JSONObject config;
        try {
            // 空配置按空对象处理；非法 JSON 在严格模式下失败
            config = PluginConfigJson.parseStrict(configJson);
        } catch (PluginException e) {
            if (!lenient) {
                throw e;
            }
            config = new JSONObject();
            warning = e.getMessage();
        }
        try {
            // 把项目挂载字段注入环境配置；没有挂载声明时不改配置
            enableService.mergeMountIntoConfig(env.getTestProjectId(), manifest, config);
        } catch (PluginException e) {
            if (!lenient) {
                throw e;
            }
            warning = warning == null ? e.getMessage() : warning + "；" + e.getMessage();
        }
        String resolvedProjectId = projectId != null ? projectId
                : (env.getTestProjectId() == null ? null : String.valueOf(env.getTestProjectId()));
        // 平台固定写入本次调用所属的插件、项目、环境和破坏性开关，供 CLI 读取
        config.put("pluginId", pluginId);
        config.put("projectId", resolvedProjectId);
        config.put("envId", String.valueOf(env.getTestProjectEnvId()));
        config.put("allowDestructive", PluginDestructiveGate.isAllowed(env));
        return new ConfigAssembly(config.toJSONString(), warning);
    }

    /**
     * 临时配置组装结果。
     * text 是传给 CLI 的 JSON 文本；warning 只在宽松组装遇到配置或挂载问题时有值。
     */
    public record ConfigAssembly(String text, String warning) {
    }
}
