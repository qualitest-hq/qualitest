/**
 * 画布选中项删除：按当前选中删除节点或边。
 * 删除节点时，若有 condition 指向它，先清掉对应 branches[].target 并重建出边；
 * 删除 condition 发出的边时，同样清 target 并投影，而不是只从边表移除。
 */
import { useFlowHistory } from './useFlowHistory';
import { useFlowCanvasStore } from '../stores/flowCanvasStore';
import { clearConditionBranchTargetsByTarget } from '../utils/conditionTopology';

export function useFlowDelete() {
  const store = useFlowCanvasStore();
  const { pushHistory } = useFlowHistory();

  /** 按 id 删除节点及其所有入边/出边 */
  function deleteNodeById(nodeId: string) {
    const node = store.nodes.find((n) => n.id === nodeId);
    if (!node) return;

    // 被删节点若是某 condition 的下游，先清对应 target 再投影
    const inbound = store.edges.filter((e) => e.target === nodeId);
    for (const e of inbound) {
      const src = store.nodes.find((n) => n.id === e.source);
      if (src?.type === 'condition') {
        clearConditionBranchTargetsByTarget(store, e.source, nodeId);
      }
    }

    store.nodes = store.nodes.filter((n) => n.id !== nodeId);
    store.edges = store.edges.filter((e) => e.source !== nodeId && e.target !== nodeId);

    if (store.selected?.kind === 'node' && store.selected.id === nodeId) {
      store.clearSelection();
    }
    store.markDirty();
    pushHistory();
  }

  /** 按 id 删除边；condition 源经同步器清 target 并投影 */
  function deleteEdgeById(edgeId: string) {
    const edge = store.edges.find((e) => e.id === edgeId);
    if (!edge) return;

    if (edge.source) {
      const srcNode = store.nodes.find((n) => n.id === edge.source);
      if (srcNode?.type === 'condition' && edge.target) {
        clearConditionBranchTargetsByTarget(store, edge.source, edge.target);
      } else {
        store.edges = store.edges.filter((e) => e.id !== edgeId);
      }
    } else {
      store.edges = store.edges.filter((e) => e.id !== edgeId);
    }
    if (store.selected?.kind === 'edge' && store.selected.id === edgeId) {
      store.clearSelection();
    }
    store.markDirty();
    pushHistory();
  }

  /** 删除 store.selected 指向的节点或边；无选中时静默返回 */
  function deleteSelection() {
    const sel = store.selected;
    if (!sel) return;

    if (sel.kind === 'node') {
      deleteNodeById(sel.id);
    } else {
      deleteEdgeById(sel.id);
    }
  }

  return {
    deleteSelection,
    deleteNodeById,
    deleteEdgeById,
  };
}
