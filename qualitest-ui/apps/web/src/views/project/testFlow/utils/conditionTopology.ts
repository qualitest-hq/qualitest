/**
 * 条件拓扑同步器（第 2 期）。
 *
 * 真相：condition.data.branches[].target（落盘 / 执行）
 * 投影：store.edges 上自该节点发出的 condition 出边（画布 / 模拟）
 *
 * 连线、删边、删分支只经本模块改边表；禁止属性面板直接 store.edges = …。
 */
import { nextSnowflakeId } from '@/utils/flow/snowflakeId';

import type { useFlowCanvasStore } from '../stores/flowCanvasStore';
import {
  bindConditionBranchTarget,
  clearConditionBranchTarget,
  getConditionBranches,
  hasConditionBranchTarget,
  type ConditionBranch,
} from './conditionUtils';

type FlowCanvasStore = ReturnType<typeof useFlowCanvasStore>;

type CanvasEdge = {
  id: string;
  source: string;
  target: string;
  type?: string;
  sourceHandle?: string | null;
  targetHandle?: string | null;
  [key: string]: unknown;
};

function isConditionNode(
  store: FlowCanvasStore,
  nodeId: string,
): { node: { id: string; type?: string; data: Record<string, unknown> } } | null {
  const node = store.nodes.find((n) => n.id === nodeId);
  if (!node || node.type !== 'condition') return null;
  return { node: node as { id: string; type?: string; data: Record<string, unknown> } };
}

/**
 * 按 branches[].target 重建该 condition 节点的全部出边。
 * 其它节点的边原样保留；尽量复用已有边 id，避免无谓重绘。
 */
export function projectConditionOutEdges(store: FlowCanvasStore, nodeId: string): void {
  const hit = isConditionNode(store, nodeId);
  if (!hit) return;

  const branches = getConditionBranches(hit.node.data);
  const kept = (store.edges as CanvasEdge[]).filter((e) => e.source !== nodeId);
  const previous = (store.edges as CanvasEdge[]).filter((e) => e.source === nodeId);

  const projected: CanvasEdge[] = [];
  for (const branch of branches) {
    if (!hasConditionBranchTarget(branch)) continue;
    const handle = `out-${branch.id}`;
    const target = String(branch.target);
    const reused =
      previous.find((e) => e.sourceHandle === handle && e.target === target) ||
      previous.find((e) => e.target === target && (!e.sourceHandle || e.sourceHandle === handle));
    projected.push({
      id: reused?.id ?? nextSnowflakeId(),
      source: nodeId,
      target,
      type: 'condition',
      sourceHandle: handle,
      targetHandle: reused?.targetHandle ?? undefined,
    });
  }

  store.edges = [...kept, ...projected];
}

/**
 * 写入某分支 target，并投影出边。
 * @returns 是否改动了 branches
 */
export function setConditionBranchTarget(
  store: FlowCanvasStore,
  nodeId: string,
  branchId: string,
  target: string,
): boolean {
  const hit = isConditionNode(store, nodeId);
  if (!hit) return false;
  const ok = bindConditionBranchTarget(hit.node.data, {
    target,
    sourceHandle: `out-${branchId}`,
  });
  if (ok) {
    Object.assign(hit.node.data, { branches: hit.node.data.branches });
  }
  projectConditionOutEdges(store, nodeId);
  return ok;
}

/**
 * 清除指向某 target 的分支绑定，并投影出边。
 * @returns 是否清除了至少一条 target
 */
export function clearConditionBranchTargetsByTarget(
  store: FlowCanvasStore,
  nodeId: string,
  target: string,
): boolean {
  const hit = isConditionNode(store, nodeId);
  if (!hit) return false;
  const changed = clearConditionBranchTarget(hit.node.data, target);
  if (changed) {
    Object.assign(hit.node.data, { branches: hit.node.data.branches });
  }
  projectConditionOutEdges(store, nodeId);
  return changed;
}

/**
 * 删除指定分支（通常为 ELIF），写回 branches 并投影出边。
 * @returns 新的 branches；节点不存在或分支不可删时返回 null
 */
export function removeConditionBranch(
  store: FlowCanvasStore,
  nodeId: string,
  branchId: string,
): ConditionBranch[] | null {
  const hit = isConditionNode(store, nodeId);
  if (!hit) return null;
  const current = getConditionBranches(hit.node.data);
  const branch = current.find((b) => b.id === branchId);
  if (!branch || branch.kind !== 'elif') return null;

  const next = current.filter((b) => b.id !== branchId).map((b) => ({ ...b }));
  hit.node.data.branches = next;
  projectConditionOutEdges(store, nodeId);
  return next;
}
