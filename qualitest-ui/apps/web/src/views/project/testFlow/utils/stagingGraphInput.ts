/**
 * 组装画布 graph_json 输入（保存、脏检查、运行、设计请求与 confirm 共用）。
 * 边取 getEffectiveEdges：含 pendingEdges，避免边尚未灌入时把边表丢掉。
 * 序列化路径只读：把 runConfig.scenarios 叠到 nodes 浅拷贝上，不写回 store
 *（避免 useFlowValidation 等 computed 触发递归更新）。
 *
 * 场景入口会话 API 已收敛到 scenarioSession；此处再导出以保持旧 import 路径。
 */
import type { useFlowCanvasStore } from '../stores/flowCanvasStore';
import type { ToGraphJsonInput } from '../graphAdapter';
import { resolveSelectedScenarioEntryId } from './scenarioSession';

export {
  bindScenarioEntry,
  flushRunConfigToSelectedScenarioEntry,
  resolveSelectedScenarioEntryId,
  type BindScenarioEntryOptions,
} from './scenarioSession';

type FlowCanvasStore = ReturnType<typeof useFlowCanvasStore>;

/**
 * 由画布 store 组装序列化 graph_json 所需的输入（节点、边、视口、场景配置、排版等）。
 * 不写 store：nodes 用浅拷贝，供 toGraphJson 叠 scenarios；校验 computed 可安全反复求值。
 */
export function buildFlowGraphInput(store: FlowCanvasStore): ToGraphJsonInput {
  const scenarioEntryNodeId = resolveSelectedScenarioEntryId(store);
  return {
    // 浅拷贝：toGraphJson 会 writeScenarios 到入口槽位，勿改 store.nodes 数组引用
    nodes: store.nodes.slice(),
    edges: store.getEffectiveEdges(),
    viewport: store.viewport,
    runConfig: store.runConfig,
    // 当前排版方式，保存、运行和脏检查都带着它，避免落盘时被写成默认排版
    layoutPreset: store.layoutPresetId,
    scenarioEntryNodeId,
  };
}
