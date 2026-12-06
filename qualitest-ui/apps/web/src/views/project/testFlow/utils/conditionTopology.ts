/**
 * 条件节点拓扑同步。
 *
 * 落盘与执行以 condition 节点 data.branches[].target 为准；
 * 画布展示与路径模拟用的出边是按 target 投影出来的边表副本。
 * 连线、删边、删分支都应经本模块改 branches 并重建出边，不要只改 store.edges。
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

/** 若 nodeId 对应 condition 节点则返回该节点，否则 null */
function isConditionNode(
  store: FlowCanvasStore,
  nodeId: string,
): { node: { id: string; type?: string; data: Record<string, unknown> } } | null {
  const node = store.nodes.find((n) => n.id === nodeId);
  if (!node || node.type !== 'condition') return null;
  return { node: node as { id: string; type?: string; data: Record<string, unknown> } };
}

/**
 * 按 branches[].target 重建该 condition 的全部出边。
 * 其它节点发出的边原样保留；同源同柄同目标时尽量复用旧边 id，减少无谓重绘。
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
 * 写入指定分支的下游 target，并投影出边。
 * @returns 是否实际改动了 branches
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
  projectConditionOutEdges(store, nodeId);
  return ok;
}

/**
 * 清除该 condition 上指向指定 target 的全部分支绑定，并投影出边。
 * 用于删边、删除下游节点等场景。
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
  projectConditionOutEdges(store, nodeId);
  return changed;
}

/**
 * 删除指定 ELIF 分支，写回 branches 并投影出边。
 * IF / ELSE 不可删；节点不存在或分支不可删时返回 null。
 * @returns 删除后的 branches，或 null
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
