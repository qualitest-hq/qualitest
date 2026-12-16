package com.qualitest.plugin.audit;

import com.alibaba.fastjson2.JSONObject;
import com.qualitest.common.utils.DateUtils;
import com.qualitest.common.utils.SecurityUtils;
import com.qualitest.plugin.PluginException;
import com.qualitest.plugin.channel.LocalExecChannel;
import com.qualitest.plugin.invoke.PluginInvokeRequest;
import com.qualitest.plugin.manifest.PluginManifest;
import com.qualitest.plugin.manifest.PluginPaletteNode;
import com.qualitest.plugin.manifest.PluginPaletteSupport;
import com.qualitest.project.domain.TestPluginAudit;
import com.qualitest.project.domain.TestProjectEnv;
import com.qualitest.project.service.ITestPluginAuditService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 插件审计落库入口。
 * Invoke 和生命周期写操作都经这里追加一行审计。
 * 写库失败只打警告，不改变业务成败。
 * 插入走独立事务：外层业务失败回滚时，失败审计行仍保留。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PluginAuditRecorder {

    private final ITestPluginAuditService auditService;
    private final PlatformTransactionManager transactionManager;

    /** 独立事务模板。懒创建，单测注入字段后仍能第一次落库时建好。 */
    private TransactionTemplate requiresNewTx;

    /**
     * 记录一次能力调用，成功或失败都写。
     * scratch 里已经攒到的环境、说明书、通道、CLI 输出会尽量填进审计行。
     */
    public void recordInvoke(InvokeScratch scratch, boolean ok, PluginException pluginError, RuntimeException otherError) {
        try {
            TestPluginAudit row = buildInvokeRow(scratch, ok, pluginError, otherError);
            persist(row);
        } catch (Exception e) {
            log.warn("插件 Invoke 审计落库失败 pluginId={} capability={}: {}",
                    scratch == null || scratch.request == null ? null : scratch.request.getPluginId(),
                    scratch == null || scratch.request == null ? null : scratch.request.getCapability(),
                    e.getMessage());
        }
    }

    /**
     * 记录生命周期写操作，例如装包、发现、卸包、启停、保存挂载、推送安装、推送 bind。
     * 详情 JSON 会先剥密钥。这类操作没有 Invoke 入参摘要，只把详情写入 detailJson。
     */
    public void recordLifecycle(
            String kind,
            Long projectId,
            Long envId,
            String pluginId,
            String displayName,
            boolean ok,
            String errorCode,
            String errorMessage,
            Map<String, Object> detail,
            long durationMs
    ) {
        try {
            String detailJson = PluginAuditSupport.redactJson(detail);
            TestPluginAudit row = TestPluginAudit.builder()
                    .kind(kind)
                    .testProjectId(projectId)
                    .testProjectEnvId(envId)
                    .pluginId(blankToNull(pluginId))
                    .ok(ok ? 1 : 0)
                    .errorCode(PluginAuditSupport.truncate(errorCode, 64))
                    .errorMessage(PluginAuditSupport.truncate(errorMessage, PluginAuditSupport.ERROR_MAX))
                    .headline(PluginAuditSupport.lifecycleHeadline(kind, displayName, ok, errorMessage))
                    .operName(currentOperName())
                    .durationMs(durationMs)
                    .detailJson(detailJson)
                    .build();
            persist(row);
        } catch (Exception e) {
            log.warn("插件生命周期审计落库失败 kind={} pluginId={}: {}", kind, pluginId, e.getMessage());
        }
    }

    /**
     * 包住只抛运行时异常的生命周期写操作。
     * 成功记一条成功审计；失败记一条失败审计后把原异常继续抛出。
     * 做成静态方法，单测把实例 mock 掉时业务仍会执行，并能校验是否记了失败审计。
     */
    public static <T> T aroundUnchecked(PluginAuditRecorder recorder, LifecycleTicket ticket, LifecycleCall<T> action) {
        try {
            return around(recorder, ticket, action);
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    /**
     * 包住可能抛 IOException 的生命周期写操作，语义与 aroundUnchecked 相同，
     * 但把 IOException 和运行时异常按原类型抛出。
     */
    public static <T> T aroundIo(PluginAuditRecorder recorder, LifecycleTicket ticket, LifecycleCall<T> action)
            throws IOException {
        try {
            return around(recorder, ticket, action);
        } catch (IOException | RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException(e);
        }
    }

    /** 记时执行业务：成功按票面落库；失败抽出原因码后再落库并重抛。 */
    private static <T> T around(PluginAuditRecorder recorder, LifecycleTicket ticket, LifecycleCall<T> action)
            throws Exception {
        long started = System.currentTimeMillis();
        try {
            T result = action.run();
            record(recorder, ticket, true, null, null, started);
            return result;
        } catch (Exception e) {
            String fallback = ticket == null ? "INVOKE_FAILED" : ticket.failCode;
            record(recorder, ticket, false, PluginAuditSupport.errorCodeOf(e, fallback), e.getMessage(), started);
            throw e;
        }
    }

    /** 把票面上已补全的字段交给 recordLifecycle；recorder 为空时跳过落库。 */
    private static void record(
            PluginAuditRecorder recorder,
            LifecycleTicket ticket,
            boolean ok,
            String errorCode,
            String errorMessage,
            long started
    ) {
        if (recorder == null || ticket == null) {
            return;
        }
        recorder.recordLifecycle(
                ticket.kind,
                ticket.projectId,
                ticket.envId,
                ticket.pluginId,
                ticket.displayName,
                ok,
                errorCode,
                errorMessage,
                ticket.detail,
                System.currentTimeMillis() - started);
    }

    /** 有登录态则取登录名；异步跑流或启动时自动发现没有登录态，操作者可空。 */
    public static String currentOperName() {
        try {
            return SecurityUtils.getUsername();
        } catch (Exception e) {
            return null;
        }
    }

    /** 补创建时间后，在独立事务里插入审计行。 */
    private void persist(TestPluginAudit row) {
        if (row.getCreateTime() == null) {
            row.setCreateTime(DateUtils.getNowDate());
        }
        requiresNewTx().executeWithoutResult(status -> auditService.insertTestPluginAudit(row));
    }

    /** 取得 REQUIRES_NEW 事务模板，保证审计插入不跟着外层业务一起回滚。 */
    private TransactionTemplate requiresNewTx() {
        TransactionTemplate tx = requiresNewTx;
        if (tx == null) {
            tx = new TransactionTemplate(transactionManager);
            tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
            requiresNewTx = tx;
        }
        return tx;
    }

    /**
     * 把 Invoke 过程底稿收成一行审计。
     * 若能力调用尚未跑到，就用 ping 的输出、退出码作为 CLI 证据。
     * 主句按 CLI 摘要、说明书模板、系统默认句的顺序生成。
     */
    private TestPluginAudit buildInvokeRow(
            InvokeScratch scratch,
            boolean ok,
            PluginException pluginError,
            RuntimeException otherError
    ) {
        PluginInvokeRequest request = scratch.request;
        PluginManifest manifest = scratch.manifest;
        PluginManifest.Capability capability = scratch.capability;
        String displayName = PluginAuditSupport.displayNameOf(
                manifest == null ? null : manifest.getDisplayName(),
                request == null ? "插件" : request.getPluginId());
        String actionLabel = resolveActionLabel(manifest, request == null ? null : request.getCapability());
        String template = capability == null ? null : capability.getAuditTemplate();

        // 能力 CLI 已跑过就用能力输出；否则退回 ping 输出，失败路径也能留下证据
        String stdout = scratch.exec == null ? scratch.pingStdout : scratch.exec.getStdout();
        String stderr = scratch.exec == null ? scratch.pingStderr : scratch.exec.getStderr();
        Integer exitCode = scratch.exec == null ? scratch.pingExit : scratch.exec.getExitCode();

        PluginAuditSupport.ParsedStdout parsed = PluginAuditSupport.parseStdout(stdout);
        String errorCode = pluginError != null && pluginError.getErrorCode() != null
                ? pluginError.getErrorCode().getCode()
                : (otherError == null ? null : "INVOKE_FAILED");
        String errorMessage = pluginError != null ? pluginError.getMessage()
                : (otherError == null ? null : otherError.getMessage());

        Map<String, Object> args = request == null || request.getArgs() == null ? Map.of() : request.getArgs();
        Map<String, Object> configMap = scratch.config == null ? Map.of() : scratch.config;

        String headline = PluginAuditSupport.invokeHeadline(
                parsed.pluginSummary(),
                template,
                displayName,
                actionLabel,
                args,
                configMap,
                parsed.stdoutObject(),
                ok,
                errorMessage
        );

        Map<String, Object> detail = new LinkedHashMap<>();
        if (!configMap.isEmpty()) {
            detail.put("config", PluginAuditSupport.redactValue(configMap));
        }
        if (scratch.env != null) {
            detail.put("envName", scratch.env.getEnvName());
        }
        detail.put("displayName", displayName);
        detail.put("actionLabel", actionLabel);

        return TestPluginAudit.builder()
                .kind("invoke")
                .testProjectId(request != null && request.getProjectId() != null
                        ? request.getProjectId()
                        : (scratch.env == null ? null : scratch.env.getTestProjectId()))
                .testProjectEnvId(request == null ? null : request.getEnvId())
                .testFlowRunId(request == null ? null : request.getRunId())
                .pluginId(request == null ? null : request.getPluginId())
                .capability(request == null ? null : request.getCapability())
                .effect(capability == null ? null : capability.getEffect())
                .destructive(capability == null ? null : (capability.isDestructive() ? 1 : 0))
                .source(request == null ? null : request.getSource())
                .channel(scratch.channel)
                .ok(ok ? 1 : 0)
                .exitCode(exitCode)
                .errorCode(errorCode)
                .errorMessage(PluginAuditSupport.truncate(errorMessage, PluginAuditSupport.ERROR_MAX))
                .headline(headline)
                .operName(currentOperName())
                .durationMs(scratch.durationMs)
                .argsSummary(PluginAuditSupport.argsSummary(args))
                .detailJson(PluginAuditSupport.redactJson(detail))
                .stdoutTail(PluginAuditSupport.tail(stdout, PluginAuditSupport.TAIL_MAX))
                .stderrTail(PluginAuditSupport.tail(stderr, PluginAuditSupport.TAIL_MAX))
                .stdoutJson(parsed.stdoutJson())
                .pluginSummary(parsed.pluginSummary())
                .pluginDetailJson(parsed.pluginDetail())
                .build();
    }

    /** 步骤显示名优先取说明书调色板上该能力的标签，没有则退回能力名。 */
    private static String resolveActionLabel(PluginManifest manifest, String capability) {
        if (manifest != null && capability != null) {
            for (PluginPaletteNode node : PluginPaletteSupport.listNodes(manifest)) {
                if (capability.equals(node.getCapability()) && node.getLabel() != null && !node.getLabel().isBlank()) {
                    return node.getLabel();
                }
            }
        }
        return capability;
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s;
    }

    /**
     * Invoke 过程中攒下的底稿。
     * 校验失败、ping 失败、能力失败时，也能带上已经跑到的环境和 CLI 输出。
     */
    public static final class InvokeScratch {
        /** 本次调用请求 */
        public PluginInvokeRequest request;
        /** 目标环境；查到环境后写入 */
        public TestProjectEnv env;
        /** 已解析说明书 */
        public PluginManifest manifest;
        /** 本次能力声明 */
        public PluginManifest.Capability capability;
        /** 实际执行通道，如本机或执行代理 */
        public String channel;
        /** 发给 CLI 的临时配置 */
        public JSONObject config;
        /** 能力 CLI 的执行结果；尚未跑到能力时为空 */
        public LocalExecChannel.ExecResult exec;
        /** ping 退出码 */
        public Integer pingExit;
        /** ping 标准输出 */
        public String pingStdout;
        /** ping 标准错误 */
        public String pingStderr;
        /** 从进入 invoke 到结束的耗时毫秒 */
        public long durationMs;
    }

    /**
     * 生命周期审计底稿。
     * 业务过程中补全项目、插件名和详情；包装层负责记时、抽原因码并落库。
     */
    public static final class LifecycleTicket {
        /** 操作种类，如 enable、install、mount */
        public final String kind;
        /** 非插件异常时写入的兜底原因码 */
        public final String failCode;
        /** 测试项目 ID，宿主级操作可空 */
        public Long projectId;
        /** 测试环境 ID，宿主级操作可空 */
        public Long envId;
        /** 插件标识，发现扫到多包时可空 */
        public String pluginId;
        /** 主句里展示的名称 */
        public String displayName;
        /** 脱敏前的详情对象，成功或失败都可带上当时已知内容 */
        public Map<String, Object> detail = Map.of();

        public LifecycleTicket(String kind, String failCode) {
            this.kind = kind;
            this.failCode = failCode;
        }
    }

    /** 可抛检查异常的生命周期业务回调。 */
    @FunctionalInterface
    public interface LifecycleCall<T> {
        T run() throws Exception;
    }
}
