/**
 * 场景运行：脏图可先保存 → 就绪检查 → POST 触发。
 * 触发回执若为 queued，则先等待排队开跑拿到 runId，再交给 followRun 跟随。
 */
import { computed } from 'vue';
import { ElMessage } from 'element-plus';

import { getEnvPluginUi } from '@/api/project/pluginHost';
import { triggerTestFlowRun } from '@/api/project/testFlowRun';
import { validateSnapshotPreRun } from '@/utils/flow/snapshotPreRunValidate';

import { toGraphJson } from '../graphAdapter';
import {
  buildFlowGraphInput,
  flushRunConfigToSelectedScenarioEntry,
} from '../utils/stagingGraphInput';
import { useFlowCanvasStore } from '../stores/flowCanvasStore';
import { useRunLibraryStore } from '../stores/runLibraryStore';
import { collectRunBlockingErrors } from '../utils/runReadiness';
import { followRun } from './followActiveRun';
import { endRunReplay } from './usePlayback';
import { useFlowGraph } from './useFlowGraph';
import { useFlowSimulate } from './useFlowSimulate';
import { useRunConfig } from './useRunConfig';
import { resolveRunIdAfterTrigger } from './waitQueuedRun';

export function useFlowScenarioRun() {
  const store = useFlowCanvasStore();
  const runLib = useRunLibraryStore();
  const { saveFlow } = useFlowGraph();
  const { abortSimulate } = useFlowSimulate();
  const { getActiveScenario, loadProjectEnvs, envOptions } = useRunConfig();

  const isScenarioRunActive = computed(() => !!runLib.scenarioRunLive);

  /**
   * 运行当前选中场景。
   * 触发接口立刻返回 runId 后开始轮询高亮；就绪检查未通过则 toast 首条错误并中止。
   */
  async function runActiveScenario() {
    if (runLib.scenarioRunLive) return null;

    await store.ensureEdgesHydrated();
    // 跑流前强制刷新环境，拿到最新的允许还原等字段
    await loadProjectEnvs(true);
    const scenario = getActiveScenario();
    // 场景条目上的 envId 存的是项目环境主键，用来查环境下拉与触发跑流
    const envId = scenario?.envId ? String(scenario.envId).trim() : '';
    const env = envId
      ? envOptions.value.find((e) => e.testProjectEnvId === envId)
      : undefined;

    if (store.dirty) {
      const saved = await saveFlow({ quiet: true });
      if (!saved) {
        // saveFlow 已 toast 具体原因（含 method+path 占用方）；此处不再叠泛化提示
        return null;
      }
    }

    // 运行前对齐 store 入口 scenarios；序列化仍走拷贝叠加，校验 computed 不受影响
    flushRunConfigToSelectedScenarioEntry(store);
    // 运行前的图带上当前排版方式，避免随后保存的运行快照丢掉这项
    const graphForRun = toGraphJson(buildFlowGraphInput(store));
    /**
     * 环境已开还原总闸时拉 UI 投影，判断是否已启用声明 onCheckpoint 的插件；
     * 拉取失败视为未启用，由后续静态校验拦下跑流。
     */
    let checkpointPluginEnabled = false;
    if (envId && Number(env?.allowDestructiveReset) === 1) {
      try {
        const uiRes = await getEnvPluginUi(envId);
        const envPlugins = Array.isArray(uiRes?.data?.env) ? uiRes.data.env : [];
        checkpointPluginEnabled = envPlugins.some(
          (p: { enabled?: boolean; hooks?: Array<{ name?: string }> }) =>
            !!p?.enabled &&
            Array.isArray(p.hooks) &&
            p.hooks.some((h) => h?.name === 'onCheckpoint'),
        );
      } catch {
        checkpointPluginEnabled = false;
      }
    }
    const snapshotCheck = validateSnapshotPreRun(graphForRun, {
      ...env,
      checkpointPluginEnabled,
    });
    if (!snapshotCheck.ok) {
      ElMessage.error(snapshotCheck.message);
      return null;
    }

    const { errors: blocking } = await collectRunBlockingErrors({
      graph: graphForRun,
      testProjectId: store.testProjectId,
      testFlowId: store.testFlowId,
      testProjectEnvId: envId || undefined,
    });
    if (blocking.length) {
      ElMessage.error(`${blocking[0]}（请查看左上角校验条）`);
      return null;
    }

    if (!store.testFlowId) {
      ElMessage.error('缺少 testFlowId');
      return null;
    }

    abortSimulate();
    endRunReplay();

    const placeholderId = `pending-${Date.now()}`;
    runLib.scenarioRunLive = { abort: false, recordId: placeholderId, phase: 'running' };

    try {
      // 画布点跑只走场景入口：优先选中的场景入口；唯一场景入口可自动；多入口未选则拦下
      const scenarioEntries = store.nodes.filter((n) => n.type === 'scenario-entry');
      const selectedIsScenario = scenarioEntries.some((n) => n.id === store.selectedRunEntryNodeId);
      const entryNodeId =
        (selectedIsScenario ? store.selectedRunEntryNodeId : undefined)
        || (scenarioEntries.length === 1 ? scenarioEntries[0]?.id : undefined)
        || undefined;
      if (!entryNodeId) {
        ElMessage.warning(
          scenarioEntries.length > 1 ? '请先选择场景入口' : '请先添加并选择场景入口后再运行',
        );
        runLib.scenarioRunLive = null;
        return null;
      }
      const triggerRes = await triggerTestFlowRun({
        testFlowId: store.testFlowId,
        testProjectEnvId: envId || undefined,
        entryNodeId: entryNodeId || undefined,
        runScenarioId: scenario?.id || undefined,
        // 来自画布点击运行
        triggerType: 'ui',
      });

      if (runLib.scenarioRunLive?.abort) return null;

      const { runId, outcome } = await resolveRunIdAfterTrigger(triggerRes?.data, {
        testProjectId: store.testProjectId,
        shouldAbort: () => !!runLib.scenarioRunLive?.abort,
        onQueued: (o) => ElMessage.info(o.message || '环境有任务在跑，已排队等待…'),
      });
      if (!runId) {
        ElMessage.error(outcome.message || '触发运行失败：未返回 runId');
        return null;
      }

      return await followRun(runId, { replacePending: true });
    } catch (e) {
      ElMessage.error((e as Error)?.message ?? '运行失败');
      runLib.scenarioRunLive = null;
      return null;
    }
  }

  /**
   * 中止画布侧轮询/高亮。后台图执行无法取消，仅忽略后续 UI 更新。
   */
  function abortScenarioRun() {
    if (runLib.scenarioRunLive) runLib.scenarioRunLive.abort = true;
  }

  return {
    runActiveScenario,
    abortScenarioRun,
    isScenarioRunActive,
  };
}
