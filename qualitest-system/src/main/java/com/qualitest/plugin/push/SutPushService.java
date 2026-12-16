package com.qualitest.plugin.push;

import com.alibaba.fastjson2.JSONObject;
import com.qualitest.plugin.PluginErrorCode;
import com.qualitest.plugin.PluginException;
import com.qualitest.plugin.audit.PluginAuditRecorder;
import com.qualitest.plugin.channel.EnvExecChannelSupport;
import com.qualitest.plugin.channel.ExecAgentChannel;
import com.qualitest.plugin.channel.ExecChannelKind;
import com.qualitest.plugin.config.PluginPaths;
import com.qualitest.plugin.config.PluginProperties;
import com.qualitest.plugin.enable.PluginEnableService;
import com.qualitest.plugin.manifest.PluginManifest;
import com.qualitest.project.domain.TestPluginPackage;
import com.qualitest.project.domain.TestProjectEnv;
import com.qualitest.project.service.ITestProjectEnvService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.BiFunction;

/**
 * Web 控制台对被测旁执行代理的推送编排。
 * 解析各登记包说明书中的 push.products，签发短时制品下载地址，经代理完成安装或写 bind；
 * 也可探活当前环境通道是本机还是执行代理。
 * 推送安装和推送 bind 成功或失败都记审计。
 */
@Service
@RequiredArgsConstructor
public class SutPushService {

    private final EnvExecChannelSupport channelSupport;
    private final ExecAgentChannel execAgentChannel;
    private final PluginProperties pluginProperties;
    private final PluginPaths pluginPaths;
    private final ArtifactTokenStore artifactTokenStore;
    private final ITestProjectEnvService envService;
    private final PluginEnableService enableService;
    /** 推送安装、推送 bind 成功或失败时追加审计 */
    private final PluginAuditRecorder auditRecorder;

    /**
     * 经执行代理安装被测端产品二进制。
     * productId 须出现在某一登记包的 push.products；返回含哈希与代理原始响应。
     * 成功或失败都记一条推送安装审计。
     */
    public Map<String, Object> pushInstall(Long envId, String productId, String publicBaseUrl) {
        PluginAuditRecorder.LifecycleTicket ticket =
                new PluginAuditRecorder.LifecycleTicket("push_install", "INVOKE_FAILED");
        ticket.projectId = projectIdOf(envId);
        ticket.envId = envId;
        ticket.displayName = productId;
        return PluginAuditRecorder.aroundUnchecked(auditRecorder, ticket, () -> {
            if (productId == null || productId.isBlank()) {
                throw new PluginException(PluginErrorCode.CONFIG_SCHEMA_INVALID, "productId 必填");
            }
            EnvExecChannelSupport.ChannelEndpoint ep = requireReachableExecAgent(envId);

            ProductArtifact artifact = resolveArtifact(productId.trim());
            String base = resolvePublicBase(publicBaseUrl);
            String token = artifactTokenStore.issue(artifact.path(), "application/octet-stream",
                    pluginProperties.getArtifactTokenTtlMs());
            String artifactUrl = base + "/project/pluginHost/artifact/" + token;

            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("productId", productId.trim());
            payload.put("version", artifact.version());
            payload.put("artifactUrl", artifactUrl);
            payload.put("sha256", artifact.sha256());

            JSONObject resp = execAgentChannel.install(ep.getBaseUrl(), ep.getToken(), payload);
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("ok", true);
            out.put("productId", productId.trim());
            out.put("version", artifact.version());
            out.put("sha256", artifact.sha256());
            out.put("execAgent", resp);
            ticket.displayName = productId.trim();
            ticket.detail = out;
            return out;
        });
    }

    /**
     * 经执行代理卸载该插件的被测端产品二进制（删除代理侧 opt/bin 下制品）。
     * 制品 id 取说明书 push.products[0]，否则 runtime.cli.bin；代理不可达或无制品时抛错。
     */
    public void pushUninstall(Long envId, String pluginId) {
        if (pluginId == null || pluginId.isBlank()) {
            throw new PluginException(PluginErrorCode.CONFIG_SCHEMA_INVALID, "pluginId 必填");
        }
        EnvExecChannelSupport.ChannelEndpoint ep = requireReachableExecAgent(envId);
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("productId", resolveProductIdForPlugin(pluginId.trim()));
        execAgentChannel.uninstall(ep.getBaseUrl(), ep.getToken(), payload);
    }

    /**
     * 探测环境执行通道：返回通道种类，执行代理时附带是否 ping 通；不抛错。
     */
    public ExecAgentProbe probeExecAgent(Long envId) {
        EnvExecChannelSupport.ChannelEndpoint ep = channelSupport.resolve(envId);
        if (ep.getKind() != ExecChannelKind.EXEC_AGENT) {
            return new ExecAgentProbe(ep.getKind().getWire(), false, false);
        }
        boolean reachable;
        try {
            execAgentChannel.ping(ep.getBaseUrl(), ep.getToken());
            reachable = true;
        } catch (Exception e) {
            reachable = false;
        }
        return new ExecAgentProbe(ep.getKind().getWire(), true, reachable);
    }

    /**
     * 执行通道探测结果。
     *
     * @param channelKind 通道种类 wire 值
     * @param execAgent   是否为执行代理通道
     * @param reachable   执行代理是否 ping 通；本机通道恒为 false
     */
    public record ExecAgentProbe(String channelKind, boolean execAgent, boolean reachable) {
    }

    /**
     * 经执行代理写入 bind。
     * 未传 bindAlias 时从项目挂载里找 bindAlias；未传 body 时用最小骨架；
     * 未传 productId 时取登记包中第一个 push 制品 id。
     * 成功或失败都记一条推送 bind 审计。
     */
    public Map<String, Object> pushBind(Long envId, String productId, String bindAlias, Object body) {
        PluginAuditRecorder.LifecycleTicket ticket =
                new PluginAuditRecorder.LifecycleTicket("push_bind", "INVOKE_FAILED");
        ticket.projectId = projectIdOf(envId);
        ticket.envId = envId;
        ticket.displayName = bindAlias;
        Map<String, Object> failDetail = new LinkedHashMap<>();
        if (body != null) {
            failDetail.put("body", body);
        }
        ticket.detail = failDetail;
        return PluginAuditRecorder.aroundUnchecked(auditRecorder, ticket, () -> {
            EnvExecChannelSupport.ChannelEndpoint ep = requireReachableExecAgent(envId);

            TestProjectEnv env = envService.selectTestProjectEnvById(envId);
            if (env == null) {
                throw new PluginException(PluginErrorCode.CONFIG_SCHEMA_INVALID, "环境不存在");
            }
            ticket.projectId = env.getTestProjectId();
            String alias = bindAlias;
            if (alias == null || alias.isBlank()) {
                alias = loadDefaultBindAlias(env.getTestProjectId());
            }
            alias = alias.trim();
            ticket.displayName = alias;
            if (alias.isBlank()) {
                throw new PluginException(PluginErrorCode.PROJECT_MOUNT_REQUIRED, "请先在项目设置挂载 bindAlias");
            }

            Object bindBody = body;
            if (bindBody == null) {
                JSONObject skeleton = new JSONObject();
                skeleton.put("bindAlias", alias);
                skeleton.put("projectId", String.valueOf(env.getTestProjectId()));
                skeleton.put("targets", new JSONObject());
                bindBody = skeleton;
            }

            String resolvedProduct = productId == null || productId.isBlank()
                    ? resolveDefaultProductId()
                    : productId.trim();

            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("productId", resolvedProduct);
            payload.put("bindAlias", alias);
            payload.put("body", bindBody);

            JSONObject resp = execAgentChannel.bindWrite(ep.getBaseUrl(), ep.getToken(), payload);
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("ok", true);
            out.put("bindAlias", alias);
            out.put("execAgent", resp);
            ticket.detail = new LinkedHashMap<>(payload);
            return out;
        });
    }

    /** 按环境查出所属项目，供推送审计填写项目 ID；环境不存在时返回空。 */
    private Long projectIdOf(Long envId) {
        if (envId == null) {
            return null;
        }
        TestProjectEnv env = envService.selectTestProjectEnvById(envId);
        return env == null ? null : env.getTestProjectId();
    }

    /**
     * 探活当前环境执行通道，供界面展示。
     * 本机通道返回不可达说明；执行代理通道则真实 ping 并带回版本与主机名。
     */
    public Map<String, Object> pingExecChannel(Long envId) {
        EnvExecChannelSupport.ChannelEndpoint ep = channelSupport.resolve(envId);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("kind", ep.getKind().getWire());
        out.put("baseUrl", ep.getBaseUrl());
        out.put("pluginId", ep.getPluginId());
        if (ep.getKind() != ExecChannelKind.EXEC_AGENT) {
            out.put("ok", false);
            out.put("reachable", false);
            out.put("message", "当前为 local-exec（未启用执行通道插件）");
            return out;
        }
        ExecAgentChannel.PingResult ping = execAgentChannel.ping(ep.getBaseUrl(), ep.getToken());
        out.put("ok", true);
        out.put("reachable", true);
        out.put("version", ping.getVersion());
        out.put("hostname", ping.getHostname());
        return out;
    }

    /** 要求已配置执行代理且 ping 成功，供安装与写 bind 共用。 */
    private EnvExecChannelSupport.ChannelEndpoint requireReachableExecAgent(Long envId) {
        EnvExecChannelSupport.ChannelEndpoint ep = channelSupport.requireExecAgent(envId);
        execAgentChannel.ping(ep.getBaseUrl(), ep.getToken());
        return ep;
    }

    /**
     * 解析制品公网基址：请求覆盖优先，否则用宿主配置 artifact-public-base-url；去尾斜杠。
     */
    private String resolvePublicBase(String override) {
        String base = override != null && !override.isBlank()
                ? override.trim()
                : pluginProperties.getArtifactPublicBaseUrl();
        if (base == null || base.isBlank()) {
            throw new PluginException(PluginErrorCode.CONFIG_SCHEMA_INVALID,
                    "未配置 qualitest.plugin.artifact-public-base-url，且请求未提供 artifactPublicBaseUrl");
        }
        return base.replaceAll("/+$", "");
    }

    /**
     * 在登记包中按 productId 定位制品文件，计算 sha256 与版本。
     */
    private ProductArtifact resolveArtifact(String productId) {
        ProductArtifact found = forEachRegisteredManifest((pkg, manifest) -> {
            for (PluginManifest.PushProduct product : manifest.getPushProducts()) {
                if (!productId.equals(product.getProductId())) {
                    continue;
                }
                Path bin = findProductBinary(pkg.getPluginId(), product);
                String sha;
                try {
                    sha = sha256Hex(bin);
                } catch (IOException e) {
                    throw new PluginException(PluginErrorCode.INVOKE_FAILED, "计算制品哈希失败: " + e.getMessage(), e);
                }
                String version = pkg.getVersion() != null ? pkg.getVersion() : "0.1.0";
                return new ProductArtifact(bin, sha, version);
            }
            return null;
        });
        if (found == null) {
            throw new PluginException(PluginErrorCode.CONFIG_SCHEMA_INVALID, "不支持的 productId: " + productId);
        }
        return found;
    }

    /**
     * 从声明了 bindAlias 挂载字段的登记包中，读取该项目已保存的 bindAlias。
     */
    private String loadDefaultBindAlias(Long projectId) {
        return forEachRegisteredManifest((pkg, manifest) -> {
            if (manifest.getProjectMount() == null) {
                return null;
            }
            boolean hasBindAlias = manifest.getProjectMount().getFields().stream()
                    .anyMatch(f -> "bindAlias".equals(f.getName()));
            if (!hasBindAlias) {
                return null;
            }
            PluginEnableService.MountState state = enableService.readMount(projectId, manifest);
            if (state.status() != PluginEnableService.MountStatus.OK) {
                return null;
            }
            String alias = state.mount().getString("bindAlias");
            return alias != null && !alias.isBlank() ? alias.trim() : null;
        });
    }

    /**
     * 解析某插件的推送卸载 productId：优先 push.products[0]，否则 runtime.cli.bin。
     */
    private String resolveProductIdForPlugin(String pluginId) {
        PluginManifest manifest = enableService.requireManifest(pluginId);
        if (!manifest.getPushProducts().isEmpty()) {
            String id = manifest.getPushProducts().get(0).getProductId();
            if (id != null && !id.isBlank()) {
                return id.trim();
            }
        }
        if (manifest.hasCliRuntime()) {
            String bin = manifest.getRuntime().getCli().getBin();
            if (bin != null && !bin.isBlank()) {
                return bin.trim();
            }
        }
        throw new PluginException(PluginErrorCode.CONFIG_SCHEMA_INVALID,
                "插件无 push.products / runtime.cli.bin，无法卸载被测 CLI: " + pluginId);
    }

    /** 取第一个仍声明 push.products 的登记包中的首个 productId。 */
    private String resolveDefaultProductId() {
        String found = forEachRegisteredManifest((pkg, manifest) -> {
            if (manifest.getPushProducts().isEmpty()) {
                return null;
            }
            return manifest.getPushProducts().get(0).getProductId();
        });
        if (found == null || found.isBlank()) {
            throw new PluginException(PluginErrorCode.CONFIG_SCHEMA_INVALID, "无可用 push.products，请指定 productId");
        }
        return found;
    }

    /**
     * 遍历已登记且说明书可解析的包；visitor 返回非 null 时提前结束。
     */
    private <T> T forEachRegisteredManifest(BiFunction<TestPluginPackage, PluginManifest, T> visitor) {
        for (PluginEnableService.LivePackage live : enableService.listLivePackages()) {
            T hit = visitor.apply(live.pkg(), live.manifest());
            if (hit != null) {
                return hit;
            }
        }
        return null;
    }

    /**
     * 定位制品文件：优先 cli-bin-dir 下按文件名，再查插件目录下该包的 artifact / artifactWin 相对路径。
     */
    private Path findProductBinary(String pluginId, PluginManifest.PushProduct product) {
        String dir = pluginProperties.getCliBinDir();
        String winName = product.getArtifactWin();
        String unixName = product.getArtifact();
        if (dir != null && !dir.isBlank()) {
            if (unixName != null) {
                Path simple = Path.of(dir, Path.of(unixName).getFileName().toString());
                if (Files.isRegularFile(simple)) {
                    return simple;
                }
            }
            if (winName != null) {
                Path simpleWin = Path.of(dir, Path.of(winName).getFileName().toString());
                if (Files.isRegularFile(simpleWin)) {
                    return simpleWin;
                }
            }
        }
        Path installRoot = pluginPaths.resolvePackageDir(pluginId);
        Path[] candidates = {
                unixName == null ? null : installRoot.resolve(unixName),
                winName == null ? null : installRoot.resolve(winName),
                unixName == null ? null : installRoot.resolve(Path.of(unixName).getFileName().toString()),
                winName == null ? null : installRoot.resolve(Path.of(winName).getFileName().toString()),
        };
        for (Path c : candidates) {
            if (c != null && Files.isRegularFile(c)) {
                return c;
            }
        }
        throw new PluginException(PluginErrorCode.PACKAGE_NOT_FOUND,
                "未找到制品 " + productIdLabel(product) + "：请配置 qualitest.plugin.cli-bin-dir 或放入 "
                        + installRoot);
    }

    /** 错误文案用的制品标签：productId 加 Unix 制品路径。 */
    private static String productIdLabel(PluginManifest.PushProduct product) {
        return product.getProductId() + " (" + product.getArtifact() + ")";
    }

    /** 计算文件内容的 SHA-256 十六进制串。 */
    private static String sha256Hex(Path file) throws IOException {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            md.update(Files.readAllBytes(file));
            return HexFormat.of().formatHex(md.digest());
        } catch (Exception e) {
            if (e instanceof IOException io) {
                throw io;
            }
            throw new IOException(e);
        }
    }

    /** 已解析的本地制品：路径、哈希、随包版本。 */
    private record ProductArtifact(Path path, String sha256, String version) {
    }
}
