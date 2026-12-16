package com.qualitest.plugin.install;

import com.qualitest.plugin.PluginErrorCode;
import com.qualitest.plugin.PluginException;
import com.qualitest.plugin.audit.PluginAuditRecorder;
import com.qualitest.plugin.audit.PluginAuditSupport;
import com.qualitest.plugin.config.PluginPaths;
import com.qualitest.plugin.enable.PluginEnableService;
import com.qualitest.plugin.manifest.PluginHookName;
import com.qualitest.plugin.push.SutPushService;
import com.qualitest.project.domain.TestPluginEnvBinding;
import com.qualitest.project.domain.TestPluginPackage;
import com.qualitest.project.domain.TestProject;
import com.qualitest.project.domain.TestProjectEnv;
import com.qualitest.project.service.ITestProjectEnvService;
import com.qualitest.project.service.ITestProjectService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 卸已登记插件包：列出可卸被测 CLI 的环境；卸包时先经执行代理卸勾选环境的 CLI，
 * 再清质衡库残留，最后删插件目录中的包文件夹（插件目录是唯一来源，删后重启不会复活）。
 * <p>
 * CLI 卸载走远程调用，放在库事务之外；失败只记入结果，不阻断质衡侧清理。
 * 卸包成功或失败都记一条卸载审计。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PluginPackageUninstallService {

    private final PluginPaths pluginPaths;
    private final PluginEnableService enableService;
    private final SutPushService sutPushService;
    private final ITestProjectEnvService envService;
    private final ITestProjectService projectService;
    private final PluginResidueCleaner residueCleaner;
    /** 卸包成功或失败时追加审计 */
    private final PluginAuditRecorder auditRecorder;

    /**
     * 列出卸包时可勾选的环境：该插件仍有未软删绑定的环境，并标注通道与代理是否可达。
     */
    public List<Map<String, Object>> listUninstallCandidates(String pluginId) {
        String id = requirePluginId(pluginId);
        enableService.requireLivePackage(id);

        List<Map<String, Object>> out = new ArrayList<>();
        Set<Long> seenEnv = new HashSet<>();
        for (TestPluginEnvBinding binding : enableService.listLiveBindings(id)) {
            Long envId = binding.getTestProjectEnvId();
            if (envId == null || !seenEnv.add(envId)) {
                continue;
            }
            TestProjectEnv env = envService.selectTestProjectEnvById(envId);
            if (env == null || !PluginEnableService.isLive(env.getDelStatus())) {
                continue;
            }
            SutPushService.ExecAgentProbe probe = sutPushService.probeExecAgent(envId);
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("envId", String.valueOf(envId));
            row.put("envName", env.getEnvName());
            row.put("projectId", env.getTestProjectId() == null ? null : String.valueOf(env.getTestProjectId()));
            row.put("projectName", resolveProjectName(env.getTestProjectId()));
            row.put("enabled", binding.getEnabled() != null && binding.getEnabled() == 1);
            row.put("channelKind", probe.channelKind());
            row.put("agentReachable", probe.reachable());
            row.put("canUninstallCli", probe.execAgent() && probe.reachable());
            out.add(row);
        }
        return out;
    }

    /**
     * 卸已登记插件包。
     * <p>
     * 顺序：对勾选环境尝试卸被测 CLI → 一个事务内清图、软删挂载绑定与登记 → 删插件目录中的包文件夹。
     * 成功或失败都记一条卸载审计；成功详情含清理计数和 CLI 卸载结果。
     *
     * @param pluginId           插件唯一标识
     * @param uninstallCliEnvIds 要尝试卸 CLI 的环境 id；空则只清质衡侧
     */
    public Map<String, Object> uninstall(String pluginId, Collection<Long> uninstallCliEnvIds) throws IOException {
        PluginAuditRecorder.LifecycleTicket ticket =
                new PluginAuditRecorder.LifecycleTicket("uninstall", "PACKAGE_NOT_FOUND");
        ticket.pluginId = pluginId;
        ticket.displayName = pluginId;
        return PluginAuditRecorder.aroundIo(auditRecorder, ticket, () -> {
            String id = requirePluginId(pluginId);
            ticket.pluginId = id;
            TestPluginPackage pkg = enableService.requireLivePackage(id);
            try {
                ticket.displayName = PluginAuditSupport.displayNameOf(
                        enableService.parseManifest(pkg).getDisplayName(), id);
            } catch (RuntimeException ignored) {
                ticket.displayName = id;
            }

            List<String> cliOk = new ArrayList<>();
            List<Map<String, Object>> cliFailed = new ArrayList<>();
            for (Long envId : uninstallCliEnvIds == null ? List.<Long>of() : uninstallCliEnvIds) {
                if (envId == null) {
                    continue;
                }
                try {
                    sutPushService.pushUninstall(envId, id);
                    cliOk.add(String.valueOf(envId));
                } catch (Exception e) {
                    Map<String, Object> fail = new LinkedHashMap<>();
                    fail.put("envId", String.valueOf(envId));
                    fail.put("error", e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
                    cliFailed.add(fail);
                    log.warn("卸包时卸载被测 CLI 失败 pluginId={} envId={}: {}", id, envId, e.getMessage());
                }
            }

            PluginResidueCleaner.PurgeResult purged = residueCleaner.purge(pkg, providesCheckpoint(pkg));

            Path target = pluginPaths.resolvePackageDir(id);
            boolean removedDir = Files.exists(target);
            PluginInstallDirs.deleteRecursive(target);

            Map<String, Object> result = new LinkedHashMap<>();
            result.put("pluginId", id);
            result.put("version", pkg.getVersion());
            result.put("flowsTouched", purged.flowsTouched());
            result.put("removedPluginActions", purged.removedPluginActions());
            result.put("clearedSnapshots", purged.clearedSnapshots());
            result.put("deletedMounts", purged.deletedMounts());
            result.put("deletedBindings", purged.deletedBindings());
            result.put("removedInstallDir", removedDir);
            result.put("installPath", target.toString());
            result.put("cliUninstalledEnvIds", cliOk);
            result.put("cliUninstallFailed", cliFailed);
            log.info("已卸载插件包 {}@{}，流 {} 步 {}，挂载 {}，绑定 {}，CLI 成功 {} 失败 {}",
                    id, pkg.getVersion(), purged.flowsTouched(), purged.removedPluginActions(),
                    purged.deletedMounts(), purged.deletedBindings(), cliOk.size(), cliFailed.size());
            ticket.detail = result;
            return result;
        });
    }

    /** 说明书损坏时按未声明快照挂点处理，只清插件步骤。 */
    private boolean providesCheckpoint(TestPluginPackage pkg) {
        try {
            return enableService.parseManifest(pkg).hasHook(PluginHookName.ON_CHECKPOINT);
        } catch (PluginException e) {
            return false;
        }
    }

    private String resolveProjectName(Long projectId) {
        if (projectId == null) {
            return null;
        }
        TestProject project = projectService.selectTestProjectById(projectId);
        return project == null ? null : project.getProjectName();
    }

    private static String requirePluginId(String pluginId) {
        if (pluginId == null || pluginId.isBlank()) {
            throw new PluginException(PluginErrorCode.PACKAGE_NOT_FOUND, "缺少插件 id");
        }
        return pluginId.trim();
    }
}
