/**
 * 组装画布 graph_json 输入（保存、脏检查、运行、设计请求与 confirm 共用）。
 * 边取 getEffectiveEdges（含 pendingEdges）；序列化只读：runConfig.scenarios
 * 叠到 nodes 浅拷贝，不写回 store。
 */
import type { useFlowCanvasStore } from '../stores/flowCanvasStore';
import type { ToGraphJsonInput } from '../graphAdapter';
import { resolveSelectedScenarioEntryId } from './scenarioSession';

type FlowCanvasStore = ReturnType<typeof useFlowCanvasStore>;

/**
 * 由画布 store 组装序列化 graph_json 所需的输入。
 * nodes 浅拷贝供 toGraphJson 叠 scenarios；校验 computed 可安全反复求值。
 */
export function buildFlowGraphInput(store: FlowCanvasStore): ToGraphJsonInput {
  const scenarioEntryNodeId = resolveSelectedScenarioEntryId(store);
  return {
    nodes: store.nodes.slice(),
    edges: store.getEffectiveEdges(),
    viewport: store.viewport,
    runConfig: store.runConfig,
    layoutPreset: store.layoutPresetId,
    scenarioEntryNodeId,
  };
}
