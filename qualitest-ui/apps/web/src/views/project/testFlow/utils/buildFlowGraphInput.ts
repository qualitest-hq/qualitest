/**
 * 从画布 store 组装序列化 graph_json 所需的输入对象。
 *
 * 供保存、脏检查、运行、AI 设计请求、Staging 确认等路径共用：
 * - nodes 浅拷贝，供后续叠加 runConfig.scenarios，不写回 store
 * - edges 取 getEffectiveEdges（含尚未灌入的 pendingEdges）
 * - scenarioEntryNodeId 取当前选中的场景入口，决定 scenarios 叠到哪个节点
 */
import type { useFlowCanvasStore } from '../stores/flowCanvasStore';
import type { ToGraphJsonInput } from '../graphAdapter';
import { resolveSelectedScenarioEntryId } from './scenarioSession';

type FlowCanvasStore = ReturnType<typeof useFlowCanvasStore>;

/**
 * 组装 ToGraphJsonInput。
 * 只读快照：可在校验 computed 中反复调用，不会改 store。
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
