package com.qualitest.plugin.invoke;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.qualitest.plugin.PluginDestructiveGate;
import com.qualitest.plugin.PluginErrorCode;
import com.qualitest.plugin.PluginException;
import com.qualitest.plugin.audit.PluginAuditRecorder;
import com.qualitest.plugin.channel.EnvExecChannelSupport;
import com.qualitest.plugin.channel.ExecAgentChannel;
import com.qualitest.plugin.channel.ExecChannelKind;
import com.qualitest.plugin.channel.LocalExecChannel;
import com.qualitest.plugin.config.PluginConfigJson;
import com.qualitest.plugin.config.PluginProperties;
import com.qualitest.plugin.enable.PluginEnableService;
import com.qualitest.plugin.manifest.PluginHookName;
import com.qualitest.plugin.manifest.PluginManifest;
import com.qualitest.project.domain.TestProjectEnv;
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
 * 校验插件在环境里可用、能力归属、破坏性总闸后，要求说明书声明 runtime.cli；
 * 组装临时 config，先 ping 再按能力起 CLI；通道由环境推断为本机或执行代理。
 * 写效应同一环境串行，避免并发改被测状态。成功返回结果，失败一律抛 PluginException。
 * 成功与失败都写入插件审计表；写库失败不阻断调用。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PluginInvoker {

    private final PluginEnableService enableService;
    private final ITestProjectEnvService envService;
    private final LocalExecChannel localExecChannel;
    private final ExecAgentChannel execAgentChannel;
    private final EnvExecChannelSupport channelSupport;
    private final PluginProperties pluginProperties;
    /** 能力调用成功或失败时追加审计 */
    private final PluginAuditRecorder auditRecorder;

    /** 同环境写能力互斥锁，键为环境 id */
    private final ConcurrentHashMap<Long, Object> envWriteLocks = new ConcurrentHashMap<>();

    /**
     * 调用环境里可用插件的某项能力。
     * 未启用、未登记、hostVersion 不兼容、能力不属于本包、总闸未开、未声明 runtime.cli 时直接失败。
     * 无论成败都记一条 kind=invoke 审计。
     */
    public PluginInvokeResult invoke(PluginInvokeRequest request) {
        long started = System.currentTimeMillis();
        PluginAuditRecorder.InvokeScratch scratch = new PluginAuditRecorder.InvokeScratch();
        scratch.request = request;
        boolean ok = false;
        PluginException pluginError = null;
        RuntimeException otherError = null;
        try {
            PluginInvokeResult result = invokeInternal(request, scratch);
            ok = true;
            return result;
        } catch (PluginException e) {
            pluginError = e;
            throw e;
        } catch (RuntimeException e) {
            otherError = e;
            throw e;
        } finally {
            // 无论校验失败、CLI 失败还是成功，都按当时底稿记一条调用审计
            scratch.durationMs = System.currentTimeMillis() - started;
            auditRecorder.recordInvoke(scratch, ok, pluginError, otherError);
        }
    }

    /**
     * 执行调用主体：校验环境、插件可用性和能力后真正跑 CLI。
     * 过程中把已确认的环境、说明书、能力写入 scratch，失败时审计仍能带上这些字段。
     */
    private PluginInvokeResult invokeInternal(PluginInvokeRequest request, PluginAuditRecorder.InvokeScratch scratch) {
        if (request == null || request.getEnvId() == null || request.getPluginId() == null
                || request.getCapability() == null) {
            throw new PluginException(PluginErrorCode.INVOKE_FAILED, "invoke 参数不完整");
        }
        TestProjectEnv env = envService.selectTestProjectEnvById(request.getEnvId());
        if (env == null || !PluginEnableService.isLive(env.getDelStatus())) {
            throw new PluginException(PluginErrorCode.PROVIDER_NOT_FOUND, "环境不存在");
        }
        scratch.env = env;
        PluginEnableService.ActivePlugin active = enableService.requireActive(request.getEnvId(), request.getPluginId());
        PluginManifest manifest = active.manifest();
        scratch.manifest = manifest;
        PluginManifest.Capability capability = manifest.findCapability(request.getCapability());
        if (capability == null) {
            throw new PluginException(PluginErrorCode.UNKNOWN_CAPABILITY,
                    "能力不属于插件 " + request.getPluginId() + ": " + request.getCapability());
        }
        scratch.capability = capability;
        if (capability.isDestructive() && !PluginDestructiveGate.isAllowed(env)) {
            throw new PluginException(PluginErrorCode.GATE_DENIED, "破坏性总闸未开");
        }
        if (!manifest.hasCliRuntime()) {
            throw new PluginException(PluginErrorCode.INVOKE_FAILED,
                    "插件未声明 runtime.cli，无法 Invoke: " + request.getPluginId());
        }
        if ("write".equalsIgnoreCase(capability.getEffect())) {
            Object lock = envWriteLocks.computeIfAbsent(request.getEnvId(), id -> new Object());
            synchronized (lock) {
                return doInvoke(request, env, active, scratch);
            }
        }
        return doInvoke(request, env, active, scratch);
    }

    /**
     * 实际执行：拼 config → 解析通道 → ping → 版本比对 → 能力参数 → 再跑一次 CLI。
     */
    private PluginInvokeResult doInvoke(
            PluginInvokeRequest request,
            TestProjectEnv env,
            PluginEnableService.ActivePlugin active,
            PluginAuditRecorder.InvokeScratch scratch
    ) {
        PluginManifest manifest = active.manifest();
        PluginManifest.CliSpec cli = manifest.getRuntime().getCli();
        String configText = buildConfig(request, active, env);
        try {
            scratch.config = JSON.parseObject(configText);
        } catch (RuntimeException ignored) {
            scratch.config = null;
        }
        EnvExecChannelSupport.ChannelEndpoint channel = channelSupport.resolve(request.getEnvId());
        scratch.channel = channel.getKind().getWire();

        List<String> pingArgs = new ArrayList<>(cli.getPingArgs() == null ? List.of("ping") : cli.getPingArgs());
        LocalExecChannel.ExecResult ping = execViaChannel(channel, cli.getBin(), pingArgs, configText,
                pluginProperties.getPingTimeoutMs());
        // ping 结果写入底稿：能力尚未执行就失败时，审计仍能看到 ping 输出
        scratch.pingExit = ping.getExitCode();
        scratch.pingStdout = ping.getStdout();
        scratch.pingStderr = ping.getStderr();
        if (ping.getExitCode() != 0) {
            throw new PluginException(PluginErrorCode.CLI_UNREACHABLE,
                    "CLI ping 失败: " + trim(ping.getStdout(), ping.getStderr()));
        }
        assertCliVersion(ping.getStdout(), manifest);

        List<String> args = buildCapabilityArgs(request, cli);
        LocalExecChannel.ExecResult result = execViaChannel(channel, cli.getBin(), args, configText,
                pluginProperties.getExecTimeoutMs());
        // 能力 CLI 输出写入底稿，成功和失败审计都用这份证据
        scratch.exec = result;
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
                .exitCode(result.getExitCode())
                .stdout(result.getStdout())
                .stderr(result.getStderr())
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
     * 若 ping 标准输出是 JSON 且含 version，则须与说明书版本相同，否则视为不可达。
     * 非 JSON 输出时跳过比对。
     */
    private void assertCliVersion(String pingStdout, PluginManifest manifest) {
        String expected = manifest.getPluginVersion();
        if (expected == null || expected.isBlank() || pingStdout == null || pingStdout.isBlank()) {
            return;
        }
        String cliVersion;
        try {
            Object parsed = JSON.parse(pingStdout.trim());
            cliVersion = parsed instanceof JSONObject json ? json.getString("version") : null;
        } catch (RuntimeException e) {
            return;
        }
        if (cliVersion != null && !cliVersion.isBlank() && !cliVersion.equals(expected)) {
            throw new PluginException(PluginErrorCode.CLI_UNREACHABLE,
                    "被测端 CLI 版本 " + cliVersion + " 不同于登记版本 " + expected + "，请升级被测端");
        }
    }

    /**
     * 拼给 CLI 的临时配置 JSON 字符串。
     * 底稿是环境绑定里的 configJson（严格解析），再合并当前项目对该插件的挂载字段；挂载不合格直接失败。
     * 平台固定再写入：pluginId、projectId、envId、runId（有则写）、allowDestructive；
     * 由 onRunFinalize 挂点调度且带了非空 runOutcome 时，再写入 runOutcome。
     * 能力参数不整包塞进本 JSON（参数走命令行）。
     */
    private String buildConfig(
            PluginInvokeRequest request,
            PluginEnableService.ActivePlugin active,
            TestProjectEnv env
    ) {
        JSONObject config = PluginConfigJson.parseStrict(active.binding().getConfigJson());
        enableService.mergeMountIntoConfig(env.getTestProjectId(), active.manifest(), config);
        config.put("pluginId", request.getPluginId());
        config.put("projectId", String.valueOf(request.getProjectId() != null ? request.getProjectId() : env.getTestProjectId()));
        config.put("envId", String.valueOf(request.getEnvId()));
        if (request.getRunId() != null) {
            config.put("runId", String.valueOf(request.getRunId()));
        }
        config.put("allowDestructive", PluginDestructiveGate.isAllowed(env));
        if (request.getHookName() == PluginHookName.ON_RUN_FINALIZE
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
