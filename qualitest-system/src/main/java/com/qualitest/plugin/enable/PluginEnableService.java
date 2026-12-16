package com.qualitest.plugin.enable;

import cn.hutool.core.util.IdUtil;
import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.qualitest.common.utils.DateUtils;
import com.qualitest.plugin.PluginDestructiveGate;
import com.qualitest.plugin.PluginErrorCode;
import com.qualitest.plugin.PluginException;
import com.qualitest.plugin.audit.PluginAuditRecorder;
import com.qualitest.plugin.audit.PluginAuditSupport;
import com.qualitest.plugin.PluginHostVersion;
import com.qualitest.plugin.channel.EnvExecChannelSupport;
import com.qualitest.plugin.channel.ExecAgentChannel;
import com.qualitest.plugin.config.PluginConfigJson;
import com.qualitest.plugin.manifest.PluginConfigSchemaValidator;
import com.qualitest.plugin.manifest.PluginHookName;
import com.qualitest.plugin.manifest.PluginManifest;
import com.qualitest.plugin.manifest.PluginManifestParser;
import com.qualitest.plugin.mount.ProjectMountSupport;
import com.qualitest.plugin.uislot.UiSlotMutex;
import com.qualitest.project.domain.TestPluginEnvBinding;
import com.qualitest.project.domain.TestPluginPackage;
import com.qualitest.project.domain.TestPluginProjectMount;
import com.qualitest.project.domain.TestProjectEnv;
import com.qualitest.project.params.TestPluginEnvBindingParams;
import com.qualitest.project.params.TestPluginPackageParams;
import com.qualitest.project.params.TestPluginProjectMountParams;
import com.qualitest.project.service.ITestPluginEnvBindingService;
import com.qualitest.project.service.ITestPluginPackageService;
import com.qualitest.project.service.ITestPluginProjectMountService;
import com.qualitest.project.service.ITestProjectEnvService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 环境级插件启用与停用，以及「插件在环境里是否可用」「说明书」「项目挂载」的唯一判定入口。
 * <p>
 * 可用（active）= 绑定未软删且 enabled=1、包已登记且未软删、说明书可解析、hostVersion 接纳当前宿主。
 * 挂点调度、通道推断、能力调用、AI 工具目录、流检查、环境 UI 投影都以此为准。
 * 启用和停用成功或失败都记审计。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PluginEnableService {

    private final ITestPluginPackageService packageService;
    private final ITestPluginEnvBindingService bindingService;
    private final ITestPluginProjectMountService mountService;
    private final ITestProjectEnvService envService;
    private final PluginManifestParser manifestParser;
    private final PluginConfigSchemaValidator configSchemaValidator;
    private final ExecAgentChannel execAgentChannel;
    /** 启用、停用成功或失败时追加审计 */
    private final PluginAuditRecorder auditRecorder;

    /**
     * 环境里可用的一个插件：绑定行与已解析说明书。
     *
     * @param binding  环境绑定行（未软删、已启用）
     * @param manifest 已解析且 hostVersion 兼容的说明书
     */
    public record ActivePlugin(TestPluginEnvBinding binding, PluginManifest manifest) {
        public String pluginId() {
            return binding.getPluginId();
        }

        /** 绑定 config 的宽松解析结果 */
        public JSONObject config() {
            return PluginConfigJson.parseLenient(binding.getConfigJson());
        }
    }

    /**
     * 已登记且未软删的包与其已解析说明书。
     */
    public record LivePackage(TestPluginPackage pkg, PluginManifest manifest) {
    }

    /** 项目挂载读取结果的状态。 */
    public enum MountStatus {
        /** 说明书未声明 projectMount */
        NOT_DECLARED,
        /** 无挂载行或内容为空 */
        MISSING,
        /** 挂载 JSON 无法解析 */
        BROKEN,
        /** 字段缺必填或不符合 pattern */
        INVALID,
        /** 校验通过 */
        OK
    }

    /**
     * 项目挂载读取结果。
     *
     * @param status  状态
     * @param mount   校验通过的挂载对象；仅 OK 时非空
     * @param message 非 OK 时给用户看的原因
     */
    public record MountState(MountStatus status, JSONObject mount, String message) {
    }

    /**
     * 启用插件并写入环境绑定。
     * hostVersion 不接纳当前宿主时抛 HOST_VERSION_MISMATCH；同一环境只允许一个执行通道插件。
     * 成功或失败都记一条启用审计；失败时外层事务回滚，审计行仍单独落库。
     *
     * @param configJson 环境侧附加配置 JSON，可为 null 或空对象字符串
     * @return 启用后的绑定行
     */
    @Transactional(rollbackFor = Exception.class)
    public TestPluginEnvBinding enable(Long testProjectEnvId, String pluginId, String configJson) {
        PluginAuditRecorder.LifecycleTicket ticket = new PluginAuditRecorder.LifecycleTicket("enable", "INVOKE_FAILED");
        ticket.envId = testProjectEnvId;
        ticket.pluginId = pluginId;
        ticket.displayName = pluginId;
        Map<String, Object> detail = new HashMap<>();
        // 配置尚未解析成功时，失败审计先保留原始 JSON
        if (configJson != null && !configJson.isBlank()) {
            detail.put("configJson", configJson);
        }
        ticket.detail = detail;
        return PluginAuditRecorder.aroundUnchecked(auditRecorder, ticket, () -> {
            TestProjectEnv env = requireEnv(testProjectEnvId);
            ticket.projectId = env.getTestProjectId();
            PluginManifest manifest = requireManifest(pluginId);
            ticket.displayName = PluginAuditSupport.displayNameOf(manifest.getDisplayName(), pluginId);
            PluginHostVersion.requireCompatible(manifest);

            List<ActivePlugin> others = listActive(testProjectEnvId).stream()
                    .filter(a -> !a.pluginId().equals(pluginId))
                    .toList();
            requireUiSlotFree(manifest, others);
            requireSingleExecChannel(manifest, others);

            JSONObject config = PluginConfigJson.parseStrict(configJson);
            mergeMountIntoConfig(env.getTestProjectId(), manifest, config);
            configSchemaValidator.validate(manifest.getConfigSchema(), config);
            // 跑前挂点若会设钟，环境必须给出绝对时间 prepareAt
            requirePrepareAtIfNeeded(manifest, config);
            requireGates(env, manifest);

            if (manifest.isProvidesExecChannel()) {
                probeChannelProvider(config);
            }

            String normalizedConfig = config.isEmpty() ? "{}" : config.toJSONString();
            // 启用成功后详情改为解析并合并挂载后的配置
            detail.remove("configJson");
            detail.put("config", config);
            TestPluginEnvBinding existing = findBinding(testProjectEnvId, pluginId);
            TestPluginEnvBinding row;
            if (existing == null) {
                row = TestPluginEnvBinding.builder()
                        .testPluginEnvBindingId(IdUtil.getSnowflakeNextId())
                        .testProjectId(env.getTestProjectId())
                        .testProjectEnvId(testProjectEnvId)
                        .pluginId(pluginId)
                        .enabled(1)
                        .configJson(normalizedConfig)
                        .delStatus(0)
                        .build();
                row.setCreateTime(DateUtils.getNowDate());
                bindingService.insertTestPluginEnvBinding(row);
            } else {
                existing.setEnabled(1);
                existing.setConfigJson(normalizedConfig);
                existing.setDelStatus(0);
                existing.setUpdateTime(DateUtils.getNowDate());
                bindingService.updateTestPluginEnvBinding(existing);
                row = existing;
            }
            return row;
        });
    }

    /**
     * 停用插件：将绑定行 enabled 置 0，保留配置便于再次启用。
     * 包已卸载时仍允许停用残留绑定。成功或失败都记一条停用审计。
     */
    @Transactional(rollbackFor = Exception.class)
    public void disable(Long testProjectEnvId, String pluginId) {
        PluginAuditRecorder.LifecycleTicket ticket = new PluginAuditRecorder.LifecycleTicket("disable", "INVOKE_FAILED");
        ticket.envId = testProjectEnvId;
        ticket.pluginId = pluginId;
        ticket.displayName = pluginId;
        PluginAuditRecorder.aroundUnchecked(auditRecorder, ticket, () -> {
            TestProjectEnv env = envService.selectTestProjectEnvById(testProjectEnvId);
            if (env != null) {
                ticket.projectId = env.getTestProjectId();
            }
            try {
                PluginManifest manifest = requireManifest(pluginId);
                ticket.displayName = PluginAuditSupport.displayNameOf(manifest.getDisplayName(), pluginId);
            } catch (RuntimeException ignored) {
                // 包已卸时仍允许停用残留绑定
            }
            TestPluginEnvBinding existing = findBinding(testProjectEnvId, pluginId);
            if (existing != null) {
                existing.setEnabled(0);
                existing.setUpdateTime(DateUtils.getNowDate());
                bindingService.updateTestPluginEnvBinding(existing);
            }
            return null;
        });
    }

    /**
     * 列出环境里可用的插件，保持库中顺序；不可用的绑定静默跳过。
     */
    public List<ActivePlugin> listActive(Long testProjectEnvId) {
        if (testProjectEnvId == null) {
            return List.of();
        }
        return resolveActive(bindingService.selectTestPluginEnvBindingList(
                TestPluginEnvBinding.builder().testProjectEnvId(testProjectEnvId).enabled(1).delStatus(0).build()));
    }

    /**
     * 列出项目任一未软删环境里可用的插件（同一插件在多个环境各出现一次）。
     */
    public List<ActivePlugin> listActiveOnProject(Long testProjectId) {
        if (testProjectId == null) {
            return List.of();
        }
        List<TestPluginEnvBinding> rows = bindingService.selectTestPluginEnvBindingList(
                TestPluginEnvBinding.builder().testProjectId(testProjectId).enabled(1).delStatus(0).build());
        Map<Long, Boolean> envLive = new HashMap<>();
        List<TestPluginEnvBinding> kept = new ArrayList<>();
        for (TestPluginEnvBinding row : rows == null ? List.<TestPluginEnvBinding>of() : rows) {
            if (row == null || row.getTestProjectEnvId() == null) {
                continue;
            }
            boolean live = envLive.computeIfAbsent(row.getTestProjectEnvId(), id -> {
                TestProjectEnv env = envService.selectTestProjectEnvById(id);
                return env != null && isLive(env.getDelStatus());
            });
            if (live) {
                kept.add(row);
            }
        }
        return resolveActive(kept);
    }

    /**
     * 取环境里可用的某插件；不可用时按原因抛出：
     * 未启用 PROVIDER_NOT_FOUND，未登记 PACKAGE_NOT_FOUND，宿主代际不兼容 HOST_VERSION_MISMATCH。
     */
    public ActivePlugin requireActive(Long testProjectEnvId, String pluginId) {
        TestPluginEnvBinding binding = findBinding(testProjectEnvId, pluginId);
        if (!isEnabledBinding(binding)) {
            throw new PluginException(PluginErrorCode.PROVIDER_NOT_FOUND, "插件未启用: " + pluginId);
        }
        PluginManifest manifest = requireManifest(pluginId);
        PluginHostVersion.requireCompatible(manifest);
        return new ActivePlugin(binding, manifest);
    }

    /**
     * 除 excludePluginId 外，是否仍有任一环境可用的插件声明了指定挂点。
     */
    public boolean anyOtherEnabledHook(String excludePluginId, PluginHookName hook) {
        String exclude = excludePluginId == null ? "" : excludePluginId.trim();
        return resolveActive(bindingService.selectTestPluginEnvBindingList(
                        TestPluginEnvBinding.builder().enabled(1).delStatus(0).build()))
                .stream()
                .anyMatch(a -> !exclude.equals(a.pluginId()) && a.manifest().hasHook(hook));
    }

    /**
     * 按插件 id 软删全部环境绑定（含已停用）：del_status=1、enabled=0。
     *
     * @return 本次软删行数
     */
    @Transactional(rollbackFor = Exception.class)
    public int softDeleteAllBindings(String pluginId) {
        List<TestPluginEnvBinding> rows = listLiveBindings(pluginId);
        for (TestPluginEnvBinding row : rows) {
            row.setEnabled(0);
            row.setDelStatus(1);
            row.setUpdateTime(DateUtils.getNowDate());
            bindingService.updateTestPluginEnvBinding(row);
        }
        return rows.size();
    }

    /**
     * 按插件 id 软删全部项目挂载行。
     *
     * @return 本次软删行数
     */
    @Transactional(rollbackFor = Exception.class)
    public int softDeleteAllMounts(String pluginId) {
        if (pluginId == null || pluginId.isBlank()) {
            return 0;
        }
        List<TestPluginProjectMount> rows = mountService.selectTestPluginProjectMountList(
                TestPluginProjectMount.builder().pluginId(pluginId.trim()).delStatus(0).build());
        int count = 0;
        for (TestPluginProjectMount row : rows == null ? List.<TestPluginProjectMount>of() : rows) {
            if (row == null) {
                continue;
            }
            row.setDelStatus(1);
            row.setUpdateTime(DateUtils.getNowDate());
            mountService.updateTestPluginProjectMount(row);
            count++;
        }
        return count;
    }

    /**
     * 列出该插件尚未软删的环境绑定（含停用）。
     */
    public List<TestPluginEnvBinding> listLiveBindings(String pluginId) {
        if (pluginId == null || pluginId.isBlank()) {
            return List.of();
        }
        List<TestPluginEnvBinding> rows = bindingService.selectTestPluginEnvBindingList(
                TestPluginEnvBinding.builder().pluginId(pluginId.trim()).delStatus(0).build());
        return rows == null ? List.of() : rows.stream().filter(r -> r != null).toList();
    }

    /**
     * 取已登记且未软删的包；不存在时抛 PACKAGE_NOT_FOUND。
     */
    public TestPluginPackage requireLivePackage(String pluginId) {
        TestPluginPackage pkg = pluginId == null ? null : packageService.selectTestPluginPackageOne(
                TestPluginPackageParams.builder().pluginId(pluginId.trim()).build());
        if (pkg == null || !isLive(pkg.getDelStatus())) {
            throw new PluginException(PluginErrorCode.PACKAGE_NOT_FOUND, "插件未登记: " + pluginId);
        }
        return pkg;
    }

    /**
     * 按插件 id 读取登记包并解析说明书；未登记抛 PACKAGE_NOT_FOUND，说明书坏抛 MANIFEST_INVALID。
     */
    public PluginManifest requireManifest(String pluginId) {
        return parseManifest(requireLivePackage(pluginId));
    }

    /**
     * 按插件 id 读取说明书；未登记或说明书损坏返回空。
     */
    public Optional<PluginManifest> findManifest(String pluginId) {
        try {
            return Optional.of(requireManifest(pluginId));
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }

    /**
     * 解析已查到的包行中的说明书；任何解析错误统一转为 MANIFEST_INVALID。
     */
    public PluginManifest parseManifest(TestPluginPackage pkg) {
        try {
            return manifestParser.parse(pkg.getManifestJson());
        } catch (PluginException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new PluginException(PluginErrorCode.MANIFEST_INVALID,
                    "说明书无效: " + pkg.getPluginId(), e);
        }
    }

    /**
     * 列出全部已登记且未软删、说明书可解析的包；说明书损坏的包记日志后跳过。
     */
    public List<LivePackage> listLivePackages() {
        List<TestPluginPackage> rows = packageService.selectTestPluginPackageList(
                TestPluginPackage.builder().delStatus(0).build());
        List<LivePackage> out = new ArrayList<>();
        for (TestPluginPackage pkg : rows == null ? List.<TestPluginPackage>of() : rows) {
            if (pkg == null) {
                continue;
            }
            try {
                out.add(new LivePackage(pkg, parseManifest(pkg)));
            } catch (PluginException e) {
                log.warn("跳过说明书无效的插件包 {}: {}", pkg.getPluginId(), e.getMessage());
            }
        }
        return out;
    }

    /**
     * 读取并校验本包项目挂载，返回结构化状态，不抛错。
     */
    public MountState readMount(Long projectId, PluginManifest manifest) {
        if (manifest == null || manifest.getProjectMount() == null) {
            return new MountState(MountStatus.NOT_DECLARED, null, null);
        }
        String missing = "请先在项目设置挂载插件: " + manifest.getPluginId();
        if (projectId == null) {
            return new MountState(MountStatus.MISSING, null, missing);
        }
        TestPluginProjectMount mount = mountService.selectTestPluginProjectMountOne(
                TestPluginProjectMountParams.builder()
                        .testProjectId(projectId)
                        .pluginId(manifest.getPluginId())
                        .build());
        if (mount == null || !isLive(mount.getDelStatus())
                || mount.getMountJson() == null || mount.getMountJson().isBlank()) {
            return new MountState(MountStatus.MISSING, null, missing);
        }
        JSONObject mountObj;
        try {
            mountObj = JSON.parseObject(mount.getMountJson());
        } catch (RuntimeException e) {
            mountObj = null;
        }
        if (mountObj == null) {
            return new MountState(MountStatus.BROKEN, null, "项目挂载内容损坏，请重新保存: " + manifest.getPluginId());
        }
        try {
            return new MountState(MountStatus.OK,
                    ProjectMountSupport.requireValidMount(manifest.getProjectMount(), mountObj), null);
        } catch (PluginException e) {
            return new MountState(MountStatus.INVALID, null, e.getMessage());
        }
    }

    /**
     * 读取本包项目挂载并校验；无 projectMount 声明时返回 null，否则不合格一律抛 PROJECT_MOUNT_REQUIRED。
     */
    public JSONObject loadMountForPlugin(Long projectId, PluginManifest manifest) {
        MountState state = readMount(projectId, manifest);
        return switch (state.status()) {
            case NOT_DECLARED -> null;
            case OK -> state.mount();
            default -> throw new PluginException(PluginErrorCode.PROJECT_MOUNT_REQUIRED, state.message());
        };
    }

    /**
     * 把本包项目挂载按说明书 inject 写入环境 config；启用与调用都走此方法，挂载不合格时抛错。
     */
    public void mergeMountIntoConfig(Long projectId, PluginManifest manifest, JSONObject config) {
        if (manifest == null || manifest.getProjectMount() == null || config == null) {
            return;
        }
        JSONObject mountObj = loadMountForPlugin(projectId, manifest);
        ProjectMountSupport.applyMountToConfig(config, mountObj, manifest.getProjectMount());
    }

    /** del_status 缺省或为 0 视为未软删。 */
    public static boolean isLive(Integer delStatus) {
        return delStatus == null || delStatus == 0;
    }

    /** 绑定行未软删且 enabled=1（只看开关，不含包与 hostVersion 判定） */
    public static boolean isEnabledBinding(TestPluginEnvBinding row) {
        return row != null && isLive(row.getDelStatus()) && row.getEnabled() != null && row.getEnabled() == 1;
    }

    /**
     * 把绑定行解析成可用插件：同一次调用内同一插件说明书只解析一次；不可用的跳过。
     */
    private List<ActivePlugin> resolveActive(List<TestPluginEnvBinding> rows) {
        if (rows == null || rows.isEmpty()) {
            return List.of();
        }
        Map<String, Optional<PluginManifest>> manifests = new HashMap<>();
        List<ActivePlugin> out = new ArrayList<>();
        for (TestPluginEnvBinding row : rows) {
            if (!isEnabledBinding(row) || row.getPluginId() == null || row.getPluginId().isBlank()) {
                continue;
            }
            Optional<PluginManifest> manifest = manifests.computeIfAbsent(row.getPluginId(), id -> {
                Optional<PluginManifest> found = findManifest(id);
                if (found.isEmpty()) {
                    log.warn("插件 {} 未登记或说明书无效，按不可用处理", id);
                    return found;
                }
                if (!PluginHostVersion.isCompatible(found.get())) {
                    log.warn("插件 {} hostVersion 不接纳当前宿主，按不可用处理", id);
                    return Optional.empty();
                }
                return found;
            });
            manifest.ifPresent(m -> out.add(new ActivePlugin(row, m)));
        }
        return out;
    }

    /** 按环境 id + 插件 id 取绑定行，不存在则 null。 */
    private TestPluginEnvBinding findBinding(Long testProjectEnvId, String pluginId) {
        return bindingService.selectTestPluginEnvBindingOne(
                TestPluginEnvBindingParams.builder()
                        .testProjectEnvId(testProjectEnvId)
                        .pluginId(pluginId)
                        .build());
    }

    /**
     * 待启用包的 UI 槽不得与本环境其它可用插件占用的槽冲突。
     */
    private void requireUiSlotFree(PluginManifest manifest, List<ActivePlugin> others) {
        List<String> mySlots = UiSlotMutex.slotsOf(manifest);
        if (mySlots.isEmpty()) {
            return;
        }
        Map<String, List<String>> occupied = new HashMap<>();
        for (ActivePlugin a : others) {
            occupied.put(a.pluginId(), UiSlotMutex.slotsOf(a.manifest()));
        }
        UiSlotMutex.requireFree(manifest.getPluginId(), mySlots, occupied);
    }

    /**
     * 同一环境只允许一个执行通道插件，避免通道推断取决于库返回顺序。
     */
    private void requireSingleExecChannel(PluginManifest manifest, List<ActivePlugin> others) {
        if (!manifest.isProvidesExecChannel()) {
            return;
        }
        for (ActivePlugin a : others) {
            if (a.manifest().isProvidesExecChannel()) {
                throw new PluginException(PluginErrorCode.CONFIG_SCHEMA_INVALID,
                        "本环境已启用执行通道插件 " + a.pluginId() + "，请先停用");
            }
        }
    }

    /**
     * 通道提供者启用前：规范化 baseUrl/token，并对执行代理发起 ping；缺 baseUrl 则拒启用。
     */
    private void probeChannelProvider(JSONObject config) {
        String baseUrl = EnvExecChannelSupport.resolveBaseUrl(config);
        if (baseUrl == null) {
            throw new PluginException(PluginErrorCode.CONFIG_SCHEMA_INVALID,
                    "通道插件须配置 baseUrl");
        }
        config.put("baseUrl", baseUrl);
        String token = EnvExecChannelSupport.resolveToken(config);
        if (token != null) {
            config.put("token", token);
        }
        execAgentChannel.ping(baseUrl, token == null ? "" : token);
    }

    /** 校验环境存在且未软删。 */
    private TestProjectEnv requireEnv(Long testProjectEnvId) {
        TestProjectEnv env = envService.selectTestProjectEnvById(testProjectEnvId);
        if (env == null || !isLive(env.getDelStatus())) {
            throw new PluginException(PluginErrorCode.CONFIG_SCHEMA_INVALID, "环境不存在");
        }
        return env;
    }

    /**
     * 跑前挂点若包含 clock.set，则环境配置必须提供非空白的 prepareAt。
     * prepareAt 是否必填取决于挂点是否设钟，不能只靠配置 schema 的 required 列表判断。
     */
    private void requirePrepareAtIfNeeded(PluginManifest manifest, JSONObject config) {
        // 只有跑前挂点声明了 clock.set 时，才把 prepareAt 当作启用必填项
        boolean prepareSet = manifest.hooksOf(PluginHookName.ON_RUN_PREPARE).stream()
                .anyMatch(h -> h.getInvoke().contains("clock.set"));
        if (!prepareSet) {
            return;
        }
        String prepareAt = config == null ? null : config.getString("prepareAt");
        if (prepareAt == null || prepareAt.isBlank()) {
            throw new PluginException(PluginErrorCode.CONFIG_SCHEMA_INVALID,
                    "启用本插件须配置 prepareAt（Prepare 将按该绝对时间设钟）");
        }
    }

    /**
     * 说明书任一项能力为破坏性总闸时，要求环境 allowDestructiveReset=1，否则拒绝启用。
     */
    private void requireGates(TestProjectEnv env, PluginManifest manifest) {
        boolean destructive = manifest.getCapabilities().stream()
                .anyMatch(PluginManifest.Capability::isDestructive);
        if (destructive && !PluginDestructiveGate.isAllowed(env)) {
            throw new PluginException(PluginErrorCode.GATE_DENIED, "启用本插件须开启环境破坏性总闸");
        }
    }
}
