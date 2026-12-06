/**
 * 校正画布「当前跑流入口」selectedRunEntryNodeId。
 * 已选仍有效则保持；否则优先画布当前选中的入口节点；
 * 恰好一个入口时可自动选；多个入口未选时不静默落到第一个。
 */
import { PLATFORM_ENTRY_TYPES } from '@/utils/flow/nodeTypes';

import type { useFlowCanvasStore } from '../stores/flowCanvasStore';
import { bindScenarioEntry } from './stagingGraphInput';

type FlowCanvasStore = ReturnType<typeof useFlowCanvasStore>;

const ENTRY_TYPES = new Set(PLATFORM_ENTRY_TYPES);

/** 画布上可选的平台入口节点 */
export function listPlatformEntryNodes(store: FlowCanvasStore) {
  return store.nodes.filter((n) => n?.type && ENTRY_TYPES.has(n.type));
}

/** 是否为平台入口节点类型 */
export function isPlatformEntryType(type: string | undefined | null): boolean {
  return !!type && ENTRY_TYPES.has(type);
}

/**
 * 校正 selectedRunEntryNodeId；必要时 bindScenarioEntry。
 * @param selectOnCanvas 自动选中唯一入口时是否同步画布选中（默认 false，避免抢焦点）
 */
export function ensureSelectedRunEntry(
  store: FlowCanvasStore,
  options: { selectOnCanvas?: boolean } = {},
): void {
  const entries = listPlatformEntryNodes(store);
  if (!entries.length) {
    store.selectedRunEntryNodeId = null;
    return;
  }
  const current = store.selectedRunEntryNodeId;
  if (current && entries.some((e) => e.id === current)) {
    return;
  }
  const selectedNode =
    store.selected?.kind === 'node'
      ? store.nodes.find((n) => n.id === store.selected!.id)
      : null;
  if (selectedNode && isPlatformEntryType(selectedNode.type)) {
    bindScenarioEntry(store, selectedNode.id, {
      selectOnCanvas: options.selectOnCanvas === true,
    });
    return;
  }
  if (entries.length === 1) {
    bindScenarioEntry(store, entries[0].id, {
      selectOnCanvas: options.selectOnCanvas === true,
    });
    return;
  }
  store.selectedRunEntryNodeId = null;
}
