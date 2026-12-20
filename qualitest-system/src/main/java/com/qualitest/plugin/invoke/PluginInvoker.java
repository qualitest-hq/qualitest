package com.qualitest.plugin.invoke;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.qualitest.plugin.PluginDestructiveGate;
import com.qualitest.plugin.PluginErrorCode;
import com.qualitest.plugin.PluginException;
import com.qualitest.plugin.audit.PluginAuditRecorder;
import com.qualitest.plugin.channel.EnvExecChannelSupport;
import com.qualitest.plugin.channel.LocalExecChannel;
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
 * 平台插件的能力调用入口。
 * 先确认环境存在、插件在该环境可用、能力属于该插件、破坏性总闸已打开，并且说明书声明了 CLI。
 * 然后组装临时配置，按环境当前通道先探活再执行能力。探活输出带版本且与包版本不同时拒绝调用。
 * 同一环境里的写操作串行执行。成功和失败都会写入插件审计；审计写入失败不影响本次调用结果。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PluginInvoker {

    private final PluginEnableService enableService;
    private final ITestProjectEnvService envService;
    /** 按环境通道执行 CLI，并提供探活参数、输出截断和临时配置组装 */
    private final PluginCliExecSupport cliExecSupport;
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
     * 组装临时配置后，先按当前通道探活，再执行能力对应的 CLI。
     * 探活退出码非 0 时视为 CLI 不可达；探活成功但回报版本与包版本不同时也拒绝继续。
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

        // 探活参数取说明书声明值；说明书未给出时使用 ping
        LocalExecChannel.ExecResult ping = cliExecSupport.exec(channel, cli.getBin(),
                PluginCliExecSupport.pingArgs(cli), configText, pluginProperties.getPingTimeoutMs());
        // ping 结果写入底稿：能力尚未执行就失败时，审计仍能看到 ping 输出
        scratch.pingExit = ping.getExitCode();
        scratch.pingStdout = ping.getStdout();
        scratch.pingStderr = ping.getStderr();
        if (ping.getExitCode() != 0) {
            throw new PluginException(PluginErrorCode.CLI_UNREACHABLE,
                    "CLI ping 失败: " + PluginCliExecSupport.trimOutput(ping.getStdout(), ping.getStderr()));
        }
        assertCliVersion(ping.getStdout(), manifest);

        // 能力名和入参编成命令行参数；临时配置仍作为单独文本交给当前通道
        List<String> args = buildCapabilityArgs(request, cli);
        LocalExecChannel.ExecResult result = cliExecSupport.exec(channel, cli.getBin(), args, configText,
                pluginProperties.getExecTimeoutMs());
        // 能力 CLI 输出写入底稿，成功和失败审计都用这份证据
        scratch.exec = result;
        boolean ok = result.getExitCode() == 0;
        // 手工 Invoke 与挂点共用的审计日志行
        log.info("plugin.audit pluginId={} capability={} channel={} source={} ok={} exit={} runId={} envId={} summary={}",
                request.getPluginId(), request.getCapability(), channel.getKind().getWire(),
                request.getSource(), ok, result.getExitCode(), request.getRunId(), request.getEnvId(),
                PluginCliExecSupport.trimOutput(result.getStdout(), result.getStderr()));
        if (!ok) {
            throw new PluginException(PluginErrorCode.INVOKE_FAILED,
                    "CLI 失败: " + PluginCliExecSupport.trimOutput(result.getStdout(), result.getStderr()));
        }
        return PluginInvokeResult.builder()
                .exitCode(result.getExitCode())
                .stdout(result.getStdout())
                .stderr(result.getStderr())
                .build();
    }

    /**
     * 探活成功后核对 CLI 版本。
     * 只有输出是 JSON 对象、version 非空、说明书版本也非空，且两者字符串不完全相同时才拒绝调用。
     * 输出不是 JSON，或没有回报版本时，不因版本差异中断调用。
     */
    private void assertCliVersion(String pingStdout, PluginManifest manifest) {
        String expected = manifest.getPluginVersion();
        // 只解析一次探活输出，避免重复读取版本
        String cliVersion = PluginCliVersionSupport.readVersion(pingStdout);
        if (cliVersion != null && expected != null && !expected.isBlank() && !cliVersion.equals(expected)) {
            throw new PluginException(PluginErrorCode.CLI_UNREACHABLE,
                    "被测端 CLI 版本 " + cliVersion + " 不同于登记版本 " + expected + "，请升级被测端");
        }
    }

    /**
     * 组装本次能力调用传给 CLI 的临时配置。
     * 严格解析环境绑定配置，合并当前项目对该插件的挂载；配置无效或挂载不合格时直接失败。
     * 写入插件标识、项目标识、环境标识和是否允许破坏性操作。请求带了运行标识时再写入 runId。
     * 本次调用由跑流结束挂点触发，并且带了非空的运行结果时，再写入 runOutcome。
     * 能力参数不放进这份配置，而是作为命令行参数传递。
     */
    private String buildConfig(
            PluginInvokeRequest request,
            PluginEnableService.ActivePlugin active,
            TestProjectEnv env
    ) {
        // 请求没有带项目标识时，使用当前环境所属项目
        String projectId = String.valueOf(request.getProjectId() != null
                ? request.getProjectId() : env.getTestProjectId());
        JSONObject config = JSON.parseObject(PluginCliExecSupport.buildConfig(
                enableService, env, request.getPluginId(), active.manifest(),
                active.binding().getConfigJson(), projectId));
        if (request.getRunId() != null) {
            config.put("runId", String.valueOf(request.getRunId()));
        }
        // 只有跑流结束挂点需要把本次运行结果交给 CLI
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
}
