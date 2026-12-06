/**
 * 画布壳层挂载用：入口节点增删、或用户点选入口时，自动校正跑流入口 id。
 *
 * - 入口列表变化 → ensureSelectedRunEntry
 * - 画布选中切到平台入口且与当前跑流入口不同 → bindScenarioEntry（会先 flush 上一入口）
 */
import { computed, watch } from 'vue';

import { useFlowCanvasStore } from '../stores/flowCanvasStore';
import {
  bindScenarioEntry,
  ensureSelectedRunEntry,
  isPlatformEntryType,
  listPlatformEntryNodes,
} from '../utils/scenarioSession';

/** 在 Flow 画布布局挂载时调用一次即可 */
export function useEnsureSelectedRunEntry() {
  const store = useFlowCanvasStore();
  const entryNodes = computed(() => listPlatformEntryNodes(store));

  // 入口增删或类型变化时校正选中
  watch(entryNodes, () => ensureSelectedRunEntry(store), { immediate: true });

  // 用户在画布点选入口节点时，同步跑流入口会话
  watch(
    () => (store.selected?.kind === 'node' ? store.selected.id : null),
    (nodeId) => {
      if (!nodeId) return;
      const node = store.nodes.find((n) => n.id === nodeId);
      if (node && isPlatformEntryType(node.type) && store.selectedRunEntryNodeId !== nodeId) {
        bindScenarioEntry(store, nodeId);
      }
    },
  );
}
