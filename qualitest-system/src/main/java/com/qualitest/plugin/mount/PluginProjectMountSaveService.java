package com.qualitest.plugin.mount;

import com.alibaba.fastjson2.JSONObject;
import com.qualitest.plugin.PluginErrorCode;
import com.qualitest.plugin.PluginException;
import com.qualitest.plugin.audit.PluginAuditRecorder;
import com.qualitest.plugin.audit.PluginAuditSupport;
import com.qualitest.plugin.enable.PluginEnableService;
import com.qualitest.plugin.manifest.PluginManifest;
import com.qualitest.project.domain.TestPluginProjectMount;
import com.qualitest.project.params.TestPluginProjectMountParams;
import com.qualitest.project.service.ITestPluginProjectMountService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 项目级插件挂载写入。
 * 按说明书声明的挂载字段校验后写入挂载表，成功或失败都记一条保存挂载审计。
 */
@Service
@RequiredArgsConstructor
public class PluginProjectMountSaveService {

    private final PluginEnableService enableService;
    private final ITestPluginProjectMountService mountService;
    private final PluginAuditRecorder auditRecorder;

    /**
     * 保存或覆盖某个项目对某个插件的挂载 JSON。
     * 无挂载行则新增，已有行则覆盖内容并恢复为未删除。
     *
     * @param projectId 测试项目 ID
     * @param pluginId  插件标识
     * @param mountJson 挂载字段；空则按空对象处理
     * @param storeKeys 可选；传入时写入挂载里的 storeKeys，限定可存档的库键
     * @return 写入后的挂载行
     */
    public TestPluginProjectMount save(
            Long projectId,
            String pluginId,
            Map<String, Object> mountJson,
            List<String> storeKeys
    ) {
        // 失败时先带上原始挂载内容；非插件异常兜底为配置无效
        PluginAuditRecorder.LifecycleTicket ticket =
                new PluginAuditRecorder.LifecycleTicket("mount", "CONFIG_SCHEMA_INVALID");
        ticket.projectId = projectId;
        String id = pluginId == null ? null : pluginId.trim();
        ticket.pluginId = id;
        ticket.displayName = id;
        Map<String, Object> failDetail = new LinkedHashMap<>();
        if (mountJson != null) {
            failDetail.put("mountJson", mountJson);
        }
        ticket.detail = failDetail;
        return PluginAuditRecorder.aroundUnchecked(auditRecorder, ticket, () -> {
            if (id == null || id.isBlank()) {
                throw new PluginException(PluginErrorCode.MANIFEST_INVALID, "pluginId 必填");
            }
            PluginManifest manifest = enableService.requireManifest(id);
            ticket.displayName = PluginAuditSupport.displayNameOf(manifest.getDisplayName(), id);
            JSONObject parsed = mountJson != null ? new JSONObject(mountJson) : new JSONObject();
            if (storeKeys != null) {
                parsed.put("storeKeys", storeKeys);
            }
            // 说明书声明了挂载字段时，检查必填和格式
            if (manifest.getProjectMount() != null) {
                parsed = ProjectMountSupport.requireValidMount(manifest.getProjectMount(), parsed);
            }
            TestPluginProjectMount existing = mountService.selectTestPluginProjectMountOne(
                    TestPluginProjectMountParams.builder().testProjectId(projectId).pluginId(id).build());
            TestPluginProjectMount saved;
            if (existing == null) {
                saved = TestPluginProjectMount.builder()
                        .testProjectId(projectId)
                        .pluginId(id)
                        .mountJson(parsed.toJSONString())
                        .delStatus(0)
                        .build();
                mountService.insertTestPluginProjectMount(saved);
            } else {
                existing.setMountJson(parsed.toJSONString());
                existing.setDelStatus(0);
                mountService.updateTestPluginProjectMount(existing);
                saved = existing;
            }
            // 成功审计改用校验后的挂载对象
            ticket.detail = parsed;
            return saved;
        });
    }
}
