package com.qualitest.plugin.invoke;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.qualitest.plugin.PluginDestructiveGate;
import com.qualitest.plugin.PluginErrorCode;
import com.qualitest.plugin.PluginException;
import com.qualitest.plugin.PluginHostVersion;
import com.qualitest.plugin.channel.EnvExecChannelSupport;
import com.qualitest.plugin.channel.ExecAgentChannel;
import com.qualitest.plugin.channel.ExecChannelKind;
import com.qualitest.plugin.channel.LocalExecChannel;
import com.qualitest.plugin.config.PluginProperties;
import com.qualitest.plugin.enable.PluginEnableService;
import com.qualitest.plugin.manifest.PluginManifest;
import com.qualitest.project.domain.TestPluginEnvBinding;
import com.qualitest.project.domain.TestPluginPackage;
import com.qualitest.project.domain.TestProjectEnv;
import com.qualitest.project.params.TestPluginPackageParams;
import com.qualitest.project.service.ITestPluginPackageService;
import com.qualitest.project.service.ITestProjectEnvService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 平台插件唯一运行入口。
 * 校验环境已启用、说明书 hostVersion 接纳当前宿主、能力归属、破坏性总闸后，
 * 要求说明书声明 runtime.cli；组装临时 config，先 ping 再按能力起 CLI；
 * 通道由环境推断为本机或执行代理。写效应同一环境串行，避免并发改被测状态。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PluginInvoker {

    private final PluginEnableService enableService;
    private final ITestProjectEnvService envService;
    private final ITestPluginPackageService packageService;
    private final LocalExecChannel localExecChannel;
    private final ExecAgentChannel execAgentChannel;
    private final EnvExecChannelSupport channelSupport;
    private final PluginProperties pluginProperties;

    /** 同环境写能力互斥锁，键为环境 id */
    private final ConcurrentHashMap<Long, Object> envWriteLocks = new ConcurrentHashMap<>();

    /**
     * 调用已启用插件的某项能力。
     * 已启用但 hostVersion 不接纳当前宿主时抛 HOST_VERSION_MISMATCH（不修改启用标记）；
     * 未声明 runtime.cli 时直接失败；破坏性能力须环境总闸已开。
     */
    public PluginInvokeResult invoke(PluginInvokeRequest request) {
        if (request == null || request.getEnvId() == null || request.getPluginId() == null
                || request.getCapability() == null) {
            throw new PluginException(PluginErrorCode.INVOKE_FAILED, "invoke 参数不完整");
        }
        TestProjectEnv env = envService.selectTestProjectEnvById(request.getEnvId());
        if (env == null) {
            throw new PluginException(PluginErrorCode.PROVIDER_NOT_FOUND, "环境不存在");
        }
        TestPluginEnvBinding binding = enableService.requireEnabledBinding(request.getEnvId(), request.getPluginId());
        PluginManifest manifest = enableService.requireManifest(request.getPluginId());
        // 宿主代际不兼容则拒绝调用
        PluginHostVersion.requireCompatible(manifest);
        PluginManifest.Capability capability = manifest.findCapability(request.getCapability());
        if (capability == null) {
            throw new PluginException(PluginErrorCode.UNKNOWN_CAPABILITY,
                    "能力不属于插件 " + request.getPluginId() + ": " + request.getCapability());
        }
        if ("destructive".equals(capability.resolvedGate()) && !PluginDestructiveGate.isAllowed(env)) {
            throw new PluginException(PluginErrorCode.GATE_DENIED, "破坏性总闸未开");
        }

        if (!manifest.hasCliRuntime()) {
            throw new PluginException(PluginErrorCode.INVOKE_FAILED,
                    "插件未声明 runtime.cli，无法 Invoke: " + request.getPluginId());
        }
        boolean writeEffect = "write".equalsIgnoreCase(capability.getEffect());
        if (writeEffect) {
            Object lock = envWriteLocks.computeIfAbsent(request.getEnvId(), id -> new Object());
            synchronized (lock) {
                return doInvoke(request, env, binding, manifest, capability);
            }
        }
        return doInvoke(request, env, binding, manifest, capability);
    }

    /**
     * 实际执行：拼 config → 解析通道 → ping → 版本比对 → 能力参数 → 再跑一次 CLI。
     */
    private PluginInvokeResult doInvoke(
            PluginInvokeRequest request,
            TestProjectEnv env,
            TestPluginEnvBinding binding,
            PluginManifest manifest,
            PluginManifest.Capability capability
    ) {
        PluginManifest.CliSpec cli = manifest.getRuntime().getCli();
        String configText = buildConfig(request, binding, env, manifest);
        EnvExecChannelSupport.ChannelEndpoint channel = channelSupport.resolve(request.getEnvId());

        List<String> pingArgs = new ArrayList<>(cli.getPingArgs() == null ? List.of("ping") : cli.getPingArgs());
        LocalExecChannel.ExecResult ping = execViaChannel(channel, cli.getBin(), pingArgs, configText,
                Math.min(30_000L, pluginProperties.getExecTimeoutMs()));
        if (ping.getExitCode() != 0) {
            throw new PluginException(PluginErrorCode.CLI_UNREACHABLE,
                    "CLI ping 失败: " + trim(ping.getStdout(), ping.getStderr()));
        }
        assertCliVersion(ping.getStdout(), request.getPluginId());

        List<String> args = buildCapabilityArgs(request, cli);
        LocalExecChannel.ExecResult result = execViaChannel(channel, cli.getBin(), args, configText,
                pluginProperties.getExecTimeoutMs());
        boolean ok = result.getExitCode() == 0;
        // 手工 Invoke 与挂点共用的审计日志行
        log.info("plugin.audit pluginId={} capability={} channel={} source={} ok={} exit={} runId={} envId={} summary={}",
                request.getPluginId(), request.getCapability(), channel.getKind().getWire(),
                request.getSource(), ok, result.getExitCode(), request.getRunId(), request.getEnvId(),
                trim(result.getStdout(), result.getStderr()));
        if (!ok) {
            throw new PluginException(PluginErrorCode.INVOKE_FAILED,
                    "CLI 失败: " + trim(result.getStdout(), result.getStderr()));
        }
        return PluginInvokeResult.builder()
                .ok(true)
                .exitCode(result.getExitCode())
                .stdout(result.getStdout())
                .stderr(result.getStderr())
                .parsedJson(result.getStdout())
                .build();
    }

    /**
     * 按通道种类分发：执行代理走 HTTP 代跑，否则本机起进程。
     */
    private LocalExecChannel.ExecResult execViaChannel(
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
     * 若 ping 标准输出是 JSON 且含 version，则须与登记包版本相同，否则视为不可达。
     * 非 JSON 输出时跳过比对。
     */
    private void assertCliVersion(String pingStdout, String pluginId) {
        TestPluginPackage pkg = packageService.selectTestPluginPackageOne(
                TestPluginPackageParams.builder().pluginId(pluginId).build());
        if (pkg == null || pingStdout == null || pingStdout.isBlank()) {
            return;
        }
        try {
            JSONObject json = JSON.parseObject(pingStdout.trim());
            if (json == null) {
                return;
            }
            String cliVersion = json.getString("version");
            if (cliVersion != null && !cliVersion.isBlank() && !cliVersion.equals(pkg.getVersion())) {
                throw new PluginException(PluginErrorCode.CLI_UNREACHABLE,
                        "被测端 CLI 版本 " + cliVersion + " 不同于登记版本 " + pkg.getVersion() + "，请升级被测端");
            }
        } catch (PluginException e) {
            throw e;
        } catch (Exception ignored) {
            // ping 输出不是 JSON 时不做版本校验
        }
    }

    /**
     * 拼给 CLI 的临时配置 JSON 字符串。
     * 底稿是环境绑定里的 configJson，再合并当前项目对该插件的挂载字段；
     * 调用时若项目挂载缺失，不中断，继续用绑定里已有字段。
     * 平台固定再写入：pluginId、projectId、envId、runId（有则写）、allowDestructive。
     * 当调用来源是 onRunFinalize 且请求带了非空 runOutcome 时，再写入 runOutcome；
     * 其它来源不会写入该键，能力参数也不整包塞进本 JSON（参数走命令行）。
     */
    private String buildConfig(
            PluginInvokeRequest request,
            TestPluginEnvBinding binding,
            TestProjectEnv env,
            PluginManifest manifest
    ) {
        JSONObject config = new JSONObject();
        if (binding.getConfigJson() != null && !binding.getConfigJson().isBlank()) {
            JSONObject parsed = JSON.parseObject(binding.getConfigJson());
            if (parsed != null) {
                config.putAll(parsed);
            }
        }
        if (env.getTestProjectId() != null) {
            try {
                enableService.mergeMountIntoConfig(env.getTestProjectId(), manifest, config);
            } catch (PluginException ignored) {
                // 调用时项目挂载缺失：不中断，沿用绑定里已写入的配置
            }
        }
        config.put("pluginId", request.getPluginId());
        config.put("projectId", String.valueOf(request.getProjectId() != null ? request.getProjectId() : env.getTestProjectId()));
        config.put("envId", String.valueOf(request.getEnvId()));
        if (request.getRunId() != null) {
            config.put("runId", String.valueOf(request.getRunId()));
        }
        config.put("allowDestructive", PluginDestructiveGate.isAllowed(env));
        // 仅跑后挂点把结局写入临时配置，其它 Invoke 不带该键
        if ("onRunFinalize".equals(request.getSource())
                && request.getRunOutcome() != null
                && !request.getRunOutcome().isBlank()) {
            config.put("runOutcome", request.getRunOutcome().trim());
        }
        return config.toJSONString();
    }

    /**
     * 把能力名与请求入参编成 CLI 参数列表。
     * 首参为能力名；有说明书 argMap 时按映射展开，否则识别 saveId/scenarioId、storeKey；
     * force、noReset 为真时追加对应开关。
     */
    private List<String> buildCapabilityArgs(PluginInvokeRequest request, PluginManifest.CliSpec cli) {
        List<String> args = new ArrayList<>();
        args.add(request.getCapability());
        Map<String, Object> map = request.getArgs() == null ? Map.of() : request.getArgs();
        Map<String, String> argMap = cli == null ? Map.of() : cli.getArgMap();

        if (!argMap.isEmpty()) {
            for (Map.Entry<String, String> e : argMap.entrySet()) {
                Object val = map.get(e.getKey());
                if (val == null || String.valueOf(val).isBlank()) {
                    continue;
                }
                args.add(e.getValue());
                args.add(String.valueOf(val));
            }
        } else {
            Object id = map.get("saveId");
            if (id == null) {
                id = map.get("scenarioId");
            }
            if (id != null) {
                args.add("--id");
                args.add(String.valueOf(id));
            }
            Object storeKey = map.get("storeKey");
            if (storeKey != null && !String.valueOf(storeKey).isBlank()) {
                args.add("--db");
                args.add(String.valueOf(storeKey));
            }
        }

        Object force = map.get("force");
        if (Boolean.TRUE.equals(force) || "true".equalsIgnoreCase(String.valueOf(force))) {
            args.add("--force");
        }
        Object noReset = map.get("noReset");
        if (Boolean.TRUE.equals(noReset) || "true".equalsIgnoreCase(String.valueOf(noReset))) {
            args.add("--no-reset");
        }
        return args;
    }

    /** 优先取标准输出摘要，空则用标准错误；超长截断到 500 字符。 */
    private String trim(String stdout, String stderr) {
        String s = (stdout == null ? "" : stdout.trim());
        if (s.isBlank()) {
            s = stderr == null ? "" : stderr.trim();
        }
        if (s.length() > 500) {
            return s.substring(0, 500);
        }
        return s;
    }
}
