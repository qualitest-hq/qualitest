/**
 * 组装画布 graph_json 输入（保存、脏检查、运行、设计请求与 confirm 共用）。
 * 边取 getEffectiveEdges：含 pendingEdges，避免边尚未灌入时把边表丢掉。
 * 序列化路径只读：把 runConfig.scenarios 叠到 nodes 浅拷贝上，不写回 store
 *（避免 useFlowValidation 等 computed 触发递归更新）。
 * 切入口 / 保存 / 跑流等命令式路径再显式 flush。
 */
import { writeScenariosToScenarioEntry } from '../graphAdapter';
import type { useFlowCanvasStore } from '../stores/flowCanvasStore';
import type { ToGraphJsonInput } from '../graphAdapter';

type FlowCanvasStore = ReturnType<typeof useFlowCanvasStore>;

/** 当前选中的场景入口 id；未选中或非场景入口时为 null */
export function resolveSelectedScenarioEntryId(store: FlowCanvasStore): string | null {
  const selected = store.selectedRunEntryNodeId;
  if (!selected) return null;
  return store.nodes.some((n) => n.id === selected && n.type === 'scenario-entry')
    ? selected
    : null;
}

/**
 * 把编辑中的 runConfig.scenarios 写回当前选中的场景入口节点。
 * 仅切入口 / 保存 / 跑流等命令式路径调用，禁止放进 computed。
 */
export function flushRunConfigToSelectedScenarioEntry(store: FlowCanvasStore): boolean {
  const entryId = resolveSelectedScenarioEntryId(store);
  if (!entryId) return false;
  const wrote = writeScenariosToScenarioEntry(store.nodes, entryId, store.runConfig.scenarios);
  if (wrote) {
    // 触发 nodes 引用更新，便于脏检查与 Vue 追踪
    store.nodes = [...store.nodes];
  }
  return wrote;
}

export type BindScenarioEntryOptions = {
  /**
   * 为 true 且目标为场景入口时，同步画布选中该节点
   *（切换场景入口时用；属性面板打开时画布已选中，无需再设）。
   */
  selectOnCanvas?: boolean;
};

/**
 * 切到指定跑流入口：先刷回上一场景入口编辑，再设 selectedRunEntryNodeId；
 * 若目标为场景入口则载入其 data.scenarios。
 */
export function bindScenarioEntry(
  store: FlowCanvasStore,
  entryId: string,
  options: BindScenarioEntryOptions = {},
): void {
  if (!entryId) return;
  const prevId = store.selectedRunEntryNodeId;
  if (prevId === entryId) return;
  if (prevId) {
    flushRunConfigToSelectedScenarioEntry(store);
  }
  store.selectedRunEntryNodeId = entryId;
  const entry = store.nodes.find((n) => n.id === entryId);
  if (entry?.type === 'scenario-entry') {
    const raw = Array.isArray(entry.data?.scenarios) ? entry.data.scenarios : [];
    store.runConfig = {
      activeScenarioId: raw[0]?.id ?? '',
      scenarios: JSON.parse(JSON.stringify(raw)),
    };
    if (options.selectOnCanvas) {
      store.selected = { kind: 'node', id: entryId };
    }
  }
}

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
