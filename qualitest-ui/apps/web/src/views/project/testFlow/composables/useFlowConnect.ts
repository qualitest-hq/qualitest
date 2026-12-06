/**
 * 画布连线与删边的副作用处理。
 *
 * 普通节点：仅追加边记录。
 * condition 节点：经 conditionTopology 写 branches[].target 并投影出边
 *（禁止旁路直接改 edges 而不改 branches）。
 */
import type { Connection, EdgeChange } from '@vue-flow/core';

import { nextSnowflakeId } from '@/utils/flow/snowflakeId';

import { useFlowCanvasStore } from '../stores/flowCanvasStore';
import { resolveBranchFromHandle } from '../utils/conditionUtils';
import {
  clearConditionBranchTargetsByTarget,
  setConditionBranchTarget,
} from '../utils/conditionTopology';
import { useFlowHistory } from './useFlowHistory';

export function useFlowConnect() {
  const store = useFlowCanvasStore();
  const { pushHistory } = useFlowHistory();

  /** @deprecated 请用 clearConditionBranchTargetsByTarget；保留别名供旧调用方 */
  function clearBranchTarget(nodeId: string, target: string) {
    clearConditionBranchTargetsByTarget(store, nodeId, target);
  }

  /** @deprecated 请用 setConditionBranchTarget；保留别名供旧调用方 */
  function setBranchTarget(nodeId: string, branchId: string, target: string) {
    return setConditionBranchTarget(store, nodeId, branchId, target);
  }

  /** 新建边：condition 源节点经同步器写 target 并投影；普通节点直接追加 */
  function onConnect(connection: Connection) {
    if (!connection.source || !connection.target) return;

    const srcNode = store.nodes.find((n) => n.id === connection.source);
    const isCondition = srcNode?.type === 'condition';
    const branchId = isCondition ? resolveBranchFromHandle(connection.sourceHandle) : null;

    if (isCondition && branchId) {
      setConditionBranchTarget(store, connection.source, branchId, connection.target);
      store.markDirty();
      pushHistory();
      return;
    }

    const id = nextSnowflakeId();
    store.edges.push({
      id,
      source: connection.source,
      target: connection.target,
      sourceHandle: connection.sourceHandle ?? undefined,
      targetHandle: connection.targetHandle ?? undefined,
    });
    store.markDirty();
    pushHistory();
  }

  /** 边变更回调：删边时清空 condition 分支 target 并重新投影 */
  function onEdgesChange(changes: EdgeChange[]) {
    let removed = false;
    for (const change of changes) {
      if (change.type !== 'remove') continue;
      removed = true;
      const { source, target } = change;
      if (!source || !target) continue;
      const srcNode = store.nodes.find((n) => n.id === source);
      if (srcNode?.type === 'condition') {
        clearConditionBranchTargetsByTarget(store, source, target);
      }
    }
    if (removed) {
      store.markDirty();
      pushHistory();
    }
  }

  return { onConnect, onEdgesChange, clearBranchTarget, setBranchTarget };
}
