/**
 * 画布连线与删边的副作用。
 *
 * - 普通节点：直接往 store.edges 追加边记录
 * - condition 源节点：写入对应分支的 target，再按分支投影出边；不能只改边表
 * - 删边时若源是 condition：清掉对应 target 并重新投影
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

  /** 新建连线：condition 走拓扑同步；其它节点直接 push 边 */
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

  /** 边变更：仅处理删除；condition 源需清 target 并投影 */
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

  return { onConnect, onEdgesChange };
}
