/**
 * 入口节点增删或画布点选入口时，校正 selectedRunEntryNodeId。
 */
import { computed, watch } from 'vue';

import { useFlowCanvasStore } from '../stores/flowCanvasStore';
import {
  ensureSelectedRunEntry,
  isPlatformEntryType,
  listPlatformEntryNodes,
} from '../utils/ensureSelectedRunEntry';
import { bindScenarioEntry } from '../utils/stagingGraphInput';

/** 在画布壳层挂载：跟入口列表与画布选中同步跑流入口 id */
export function useEnsureSelectedRunEntry() {
  const store = useFlowCanvasStore();
  const entryNodes = computed(() => listPlatformEntryNodes(store));

  watch(entryNodes, () => ensureSelectedRunEntry(store), { immediate: true });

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
