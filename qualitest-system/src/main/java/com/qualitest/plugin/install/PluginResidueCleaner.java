package com.qualitest.plugin.install;

import com.qualitest.common.utils.DateUtils;
import com.qualitest.plugin.enable.PluginEnableService;
import com.qualitest.plugin.manifest.PluginHookName;
import com.qualitest.project.domain.TestFlow;
import com.qualitest.project.domain.TestPluginPackage;
import com.qualitest.project.service.ITestFlowService;
import com.qualitest.project.service.ITestPluginPackageService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * 卸包时在一个事务内清掉质衡库里的插件残留：图上插件步骤（及必要时 snapshotBefore）、项目挂载、环境绑定、包登记。
 */
@Service
@RequiredArgsConstructor
public class PluginResidueCleaner {

    private final ITestFlowService testFlowService;
    private final PluginEnableService enableService;
    private final ITestPluginPackageService packageService;

    /**
     * 清理计数。
     *
     * @param flowsTouched         改写过的流数
     * @param removedPluginActions 删掉的插件步骤数
     * @param clearedSnapshots     关掉的 snapshotBefore 数
     * @param deletedMounts        软删的项目挂载数
     * @param deletedBindings      软删的环境绑定数
     */
    public record PurgeResult(int flowsTouched, int removedPluginActions, int clearedSnapshots,
                              int deletedMounts, int deletedBindings) {
    }

    /**
     * 清理该包在库里的全部残留并软删登记。
     * 仅当本包提供快照挂点、且没有其它已启用插件也提供时，才关掉内置节点上的 snapshotBefore。
     *
     * @param pkg                已登记的插件包
     * @param providesCheckpoint 本包说明书是否声明快照挂点
     */
    @Transactional(rollbackFor = Exception.class)
    public PurgeResult purge(TestPluginPackage pkg, boolean providesCheckpoint) {
        String pluginId = pkg.getPluginId();
        boolean clearSnapshot = providesCheckpoint
                && !enableService.anyOtherEnabledHook(pluginId, PluginHookName.ON_CHECKPOINT);

        int flowsTouched = 0;
        int removedPluginActions = 0;
        int clearedSnapshots = 0;
        List<TestFlow> flows = testFlowService.selectTestFlowList(TestFlow.builder().delStatus(0).build());
        for (TestFlow flow : flows == null ? List.<TestFlow>of() : flows) {
            if (flow == null || flow.getTestFlowId() == null
                    || !PluginGraphUninstallCleanup.mayNeedCleanup(flow.getGraphJson(), pluginId, clearSnapshot)) {
                continue;
            }
            int[] counts = new int[2];
            boolean written = testFlowService.rewriteGraph(flow.getTestFlowId(), graph -> {
                PluginGraphUninstallCleanup.Removed removed =
                        PluginGraphUninstallCleanup.strip(graph, pluginId, clearSnapshot);
                counts[0] = removed.removedPluginActions();
                counts[1] = removed.clearedSnapshots();
                return removed.any();
            });
            if (written) {
                flowsTouched++;
                removedPluginActions += counts[0];
                clearedSnapshots += counts[1];
            }
        }

        int deletedMounts = enableService.softDeleteAllMounts(pluginId);
        int deletedBindings = enableService.softDeleteAllBindings(pluginId);

        pkg.setDelStatus(1);
        pkg.setUpdateTime(DateUtils.getNowDate());
        packageService.updateTestPluginPackage(pkg);

        return new PurgeResult(flowsTouched, removedPluginActions, clearedSnapshots, deletedMounts, deletedBindings);
    }
}
