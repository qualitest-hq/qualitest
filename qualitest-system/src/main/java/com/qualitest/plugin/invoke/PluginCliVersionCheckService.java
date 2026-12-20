package com.qualitest.plugin.invoke;

import com.qualitest.plugin.PluginErrorCode;
import com.qualitest.plugin.PluginException;
import com.qualitest.plugin.channel.EnvExecChannelSupport;
import com.qualitest.plugin.channel.ExecAgentChannel;
import com.qualitest.plugin.channel.ExecChannelKind;
import com.qualitest.plugin.channel.LocalExecChannel;
import com.qualitest.plugin.config.PluginProperties;
import com.qualitest.plugin.enable.PluginEnableService;
import com.qualitest.plugin.manifest.PluginManifest;
import com.qualitest.project.domain.TestPluginEnvBinding;
import com.qualitest.project.domain.TestProjectEnv;
import com.qualitest.project.service.ITestPluginEnvBindingService;
import com.qualitest.project.service.ITestProjectEnvService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 环境页对照插件包版本与被测端 CLI 探活回报版本。
 * 只读取版本，不执行插件能力，也不写入插件审计；插件在该环境未启用时仍可检查。
 * 版本不一致时同时给出升级方式，供界面提示推送安装、本机安装脚本或人工升级。
 */
@Service
@RequiredArgsConstructor
public class PluginCliVersionCheckService {

    /** 探活读到的版本与插件包版本相同 */
    public static final String MATCH = "MATCH";
    /** 探活读到的版本与插件包版本不同 */
    public static final String MISMATCH = "MISMATCH";
    /** CLI 或执行代理没有成功完成探活 */
    public static final String UNREACHABLE = "UNREACHABLE";
    /** 探活成功，但输出里没有可供比对的 version */
    public static final String VERSION_UNKNOWN = "VERSION_UNKNOWN";
    /** 当前无法对该插件执行 CLI 探活 */
    public static final String NO_CLI = "NO_CLI";

    /** 可通过执行代理把插件包里的制品推送到被测机 */
    public static final String PUSH = "PUSH";
    /** 质衡与被测 CLI 在同一台机器上，适合用插件包内的安装脚本升级 */
    public static final String LOCAL_INSTALL = "LOCAL_INSTALL";
    /** 不能走推送，需要人工安装或通过部署方式升级 */
    public static final String MANUAL = "MANUAL";

    /** 读取已登记插件说明书，并在组装临时配置时合并项目挂载 */
    private final PluginEnableService enableService;
    /** 查询环境是否存在、是否已删除，以及所属项目 */
    private final ITestProjectEnvService envService;
    /** 查询该环境中该插件尚未删除的绑定，用来带上已保存配置 */
    private final ITestPluginEnvBindingService bindingService;
    /** 当前通道由执行代理提供时，读取该代理自身的 HTTP 探活响应 */
    private final ExecAgentChannel execAgentChannel;
    /** 按环境当前通道执行 CLI 探活，并宽松组装临时配置 */
    private final PluginCliExecSupport cliExecSupport;
    /** 根据环境绑定判断当前是本机通道还是执行代理通道 */
    private final EnvExecChannelSupport channelSupport;
    /** 提供 CLI 探活超时时间 */
    private final PluginProperties pluginProperties;

    /**
     * 检查指定环境中某个已登记插件的 CLI 版本。
     * 环境不存在或已删除时抛出环境不存在；插件未登记或说明书无效时沿用登记读取的失败结果。
     * 返回字段包括插件标识、包版本、CLI 版本、通道种类、对照状态、说明文字、升级方式、可推送制品标识，
     * 以及配置或挂载不合格时的 configWarning。探活失败时状态为不可达，不向外抛出执行异常。
     */
    public Map<String, Object> check(Long envId, String pluginId) {
        TestProjectEnv env = envService.selectTestProjectEnvById(envId);
        if (env == null || !PluginEnableService.isLive(env.getDelStatus())) {
            throw new PluginException(PluginErrorCode.PROVIDER_NOT_FOUND, "环境不存在");
        }
        PluginManifest manifest = enableService.requireManifest(pluginId);
        EnvExecChannelSupport.ChannelEndpoint channel = channelSupport.resolve(envId);
        List<String> productIds = pushProductIds(manifest);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("pluginId", manifest.getPluginId());
        out.put("packageVersion", manifest.getPluginVersion());
        out.put("cliVersion", null);
        out.put("channelKind", channel.getKind().getWire());
        out.put("upgradeMode", upgradeMode(manifest, channel, productIds));
        out.put("pushProductIds", productIds);
        out.put("configWarning", null);

        // 既没有 CLI，也不是执行代理插件时，无法探活，直接返回
        if (!manifest.hasCliRuntime() && !manifest.isProvidesExecChannel()) {
            return finish(out, NO_CLI, "插件未声明 runtime.cli，无法检查 CLI 版本", null);
        }

        String pingStdout;
        String configWarning = null;
        try {
            // 当前通道正由这个执行代理插件提供时，读取代理自身探活响应里的版本
            boolean agentSelf = manifest.isProvidesExecChannel()
                    && channel.getKind() == ExecChannelKind.EXEC_AGENT
                    && manifest.getPluginId().equals(channel.getPluginId());
            if (agentSelf) {
                pingStdout = execAgentChannel.ping(channel.getBaseUrl(), channel.getToken()).getRaw();
            } else if (!manifest.hasCliRuntime()) {
                // 执行代理插件没有作为当前通道时，不能改去本机执行它的 CLI
                return finish(out, NO_CLI, "插件未声明 runtime.cli，无法检查 CLI 版本", null);
            } else {
                // 未启用也可以检查；有绑定就带上已保存配置，没有绑定则按空配置组装
                TestPluginEnvBinding binding = findBinding(env.getTestProjectEnvId(), manifest.getPluginId());
                PluginCliExecSupport.ConfigAssembly config = PluginCliExecSupport.assembleLenient(
                        enableService, env, manifest.getPluginId(), manifest,
                        binding == null ? null : binding.getConfigJson());
                configWarning = config.warning();
                out.put("configWarning", configWarning);
                PluginManifest.CliSpec cli = manifest.getRuntime().getCli();
                LocalExecChannel.ExecResult ping = cliExecSupport.exec(channel, cli.getBin(),
                        PluginCliExecSupport.pingArgs(cli), config.text(), pluginProperties.getPingTimeoutMs());
                pingStdout = ping.getStdout();
                if (ping.getExitCode() != 0) {
                    // 失败输出里如果仍带 version，一并返回，便于看出实际装了哪个版本
                    out.put("cliVersion", PluginCliVersionSupport.readVersion(pingStdout));
                    return finish(out, UNREACHABLE,
                            "CLI ping 失败: " + PluginCliExecSupport.trimOutput(ping.getStdout(), ping.getStderr()),
                            configWarning);
                }
            }
        } catch (PluginException e) {
            return finish(out, UNREACHABLE, e.getMessage(), configWarning);
        } catch (RuntimeException e) {
            return finish(out, UNREACHABLE, "CLI 版本检查失败: " + e.getMessage(), configWarning);
        }

        // 只有探活输出是 JSON 对象且 version 非空时才比较；比较使用字符串完全相等
        String cliVersion = PluginCliVersionSupport.readVersion(pingStdout);
        String expected = manifest.getPluginVersion();
        out.put("cliVersion", cliVersion);
        if (cliVersion == null || expected == null || expected.isBlank()) {
            return finish(out, VERSION_UNKNOWN, "CLI 可执行，但 ping 输出没有可供比对的 version", configWarning);
        }
        if (cliVersion.equals(expected)) {
            return finish(out, MATCH, "CLI 版本与包版本一致", configWarning);
        }
        return finish(out, MISMATCH,
                "被测端 CLI 版本 " + cliVersion + " 不同于登记版本 " + expected + "，请升级被测端",
                configWarning);
    }

    /** 写入对照状态、说明文字和配置提示后返回同一结果对象。 */
    private static Map<String, Object> finish(Map<String, Object> out, String status, String message, String warning) {
        out.put("status", status);
        out.put("message", message);
        out.put("configWarning", warning);
        return out;
    }

    /**
     * 查找该环境中该插件尚未删除的绑定行。
     * 没有绑定或查询结果为空时返回 null，版本检查仍会继续探活。
     */
    private TestPluginEnvBinding findBinding(Long envId, String pluginId) {
        List<TestPluginEnvBinding> rows = bindingService.selectTestPluginEnvBindingList(
                TestPluginEnvBinding.builder().testProjectEnvId(envId).pluginId(pluginId).delStatus(0).build());
        if (rows == null) {
            return null;
        }
        return rows.stream().filter(r -> r != null).findFirst().orElse(null);
    }

    /**
     * 收集插件声明的推送制品标识，供界面提示推送哪一项。
     * 制品没有填写标识时，改用该插件 CLI 的可执行文件名；重复标识只保留一次。
     */
    private static List<String> pushProductIds(PluginManifest manifest) {
        List<String> ids = new ArrayList<>();
        for (PluginManifest.PushProduct product : manifest.getPushProducts()) {
            if (product == null) {
                continue;
            }
            String id = product.getProductId();
            if ((id == null || id.isBlank()) && manifest.hasCliRuntime()) {
                id = manifest.getRuntime().getCli().getBin();
            }
            if (id != null && !id.isBlank() && !ids.contains(id.trim())) {
                ids.add(id.trim());
            }
        }
        return ids;
    }

    /**
     * 判断版本不一致时该怎样升级。
     * 执行代理插件自身不能通过控制台推送业务 CLI，返回人工升级。
     * 当前通道是执行代理且本包声明了推送制品时，返回推送安装。
     * 当前通道是执行代理但没有推送制品时，返回人工升级。
     * 当前通道是本机直接执行时，返回本机安装脚本。
     */
    private static String upgradeMode(
            PluginManifest manifest,
            EnvExecChannelSupport.ChannelEndpoint channel,
            List<String> productIds
    ) {
        if (manifest.isProvidesExecChannel()) {
            return MANUAL;
        }
        if (channel.getKind() == ExecChannelKind.EXEC_AGENT) {
            return productIds.isEmpty() ? MANUAL : PUSH;
        }
        return LOCAL_INSTALL;
    }
}
