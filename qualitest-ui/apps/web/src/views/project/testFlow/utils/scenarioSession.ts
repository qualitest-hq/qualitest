/**
 * 场景入口与跑流入口的会话层。
 *
 * 职责：
 * - 编辑中的场景列表只放在 store.runConfig，属性面板与运行配置直接改这里
 * - 场景入口节点 data.scenarios 是落盘副本；只有切入口载入、命令式写回、序列化叠加时才会碰到
 * - 当前跑流入口 id 只通过 bindScenarioEntry / ensureSelectedRunEntry 变更，避免各处散写
 */
import type { GraphRunScenario } from '@/utils/flow/graphTypes';
import { isPlatformEntryType } from '@/utils/flow/nodeTypes';

import { writeScenariosToScenarioEntry } from '../graphAdapter';
import type { useFlowCanvasStore } from '../stores/flowCanvasStore';

type FlowCanvasStore = ReturnType<typeof useFlowCanvasStore>;

/** 平台入口类型判定（场景 / HTTP / 子流入口） */
export { isPlatformEntryType };

/** 列出画布上全部平台入口节点 */
export function listPlatformEntryNodes(store: FlowCanvasStore) {
  return store.nodes.filter((n) => isPlatformEntryType(n?.type));
}

/**
 * 解析当前跑流选中的「场景入口」节点 id。
 * 未选中、或选中的不是 scenario-entry 时返回 null（HTTP/子流入口不算）。
 */
export function resolveSelectedScenarioEntryId(store: FlowCanvasStore): string | null {
  const selected = store.selectedRunEntryNodeId;
  if (!selected) return null;
  return store.nodes.some((n) => n.id === selected && n.type === 'scenario-entry')
    ? selected
    : null;
}

/**
 * 把编辑中的 runConfig.scenarios 写回当前选中的场景入口节点 data.scenarios。
 * 只在切换入口、保存、开跑等命令式路径调用；不要放进 computed，以免反复写节点。
 * @returns 是否实际改写了节点
 */
export function flushRunConfigToSelectedScenarioEntry(store: FlowCanvasStore): boolean {
  const entryId = resolveSelectedScenarioEntryId(store);
  if (!entryId) return false;
  const wrote = writeScenariosToScenarioEntry(store.nodes, entryId, store.runConfig.scenarios);
  if (wrote) {
    // 换数组引用，让依赖 nodes 的视图刷新
    store.nodes = [...store.nodes];
  }
  return wrote;
}

export type BindScenarioEntryOptions = {
  /**
   * 为 true 且目标是场景入口时，同时把画布选中设到该节点。
   * 从运行配置切入口时需要；属性面板已打开时画布往往已选中，可省略。
   */
  selectOnCanvas?: boolean;
};

/**
 * 切换当前跑流入口：
 * 1. 若上一入口是场景入口，先把 runConfig 写回其 data.scenarios
 * 2. 写入 selectedRunEntryNodeId
 * 3. 若新入口是场景入口，深拷贝其 data.scenarios 载入 runConfig 供编辑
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
 * 校正 selectedRunEntryNodeId，必要时自动 bind。
 * - 已选入口仍在图上 → 保持不动
 * - 否则优先采用画布当前选中的平台入口
 * - 图上恰好一个入口 → 自动选中
 * - 多个入口且都未选 → 置空，不静默落到第一个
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

/** 只读读取某场景入口节点上落盘的 scenarios 副本 */
function readPersistedEntryScenarios(
  store: FlowCanvasStore,
  entryNodeId: string,
): GraphRunScenario[] {
  const entry = store.nodes.find((n) => n.id === entryNodeId && n.type === 'scenario-entry');
  const raw = entry?.data?.scenarios;
  return Array.isArray(raw) ? (raw as GraphRunScenario[]) : [];
}

/**
 * 某场景入口对外展示用的场景列表。
 * 当前跑流选中的入口读 runConfig（含未写回的编辑）；其它入口读节点上的落盘副本。
 */
export function resolveScenariosForEntryView(
  store: FlowCanvasStore,
  entryNodeId: string,
): GraphRunScenario[] {
  if (resolveSelectedScenarioEntryId(store) === entryNodeId) {
    return store.runConfig.scenarios ?? [];
  }
  return readPersistedEntryScenarios(store, entryNodeId);
}

/**
 * 场景入口卡片摘要文案。
 * 当前选中入口按 runConfig 计数，避免尚未 flush 时仍显示旧落盘数量。
 */
export function formatScenarioEntrySummary(store: FlowCanvasStore, entryNodeId: string): string {
  const n = resolveScenariosForEntryView(store, entryNodeId).length;
  return n ? `${n} 个场景` : '未配置场景';
}

/**
 * 按 scenarioId 查找所属场景入口节点 id。
 * 先看当前会话 runConfig，再扫描各入口落盘 scenarios；都找不到时回退到当前选中或第一个场景入口。
 */
export function findScenarioEntryIdByScenarioId(
  store: FlowCanvasStore,
  scenarioId: string,
): string | null {
  const sid = String(scenarioId ?? '').trim();
  if (!sid) return null;
  const selected = resolveSelectedScenarioEntryId(store);
  if (selected && (store.runConfig.scenarios ?? []).some((s) => String(s?.id ?? '') === sid)) {
    return selected;
  }
  for (const n of store.nodes) {
    if (n.type !== 'scenario-entry') continue;
    const list = n.data?.scenarios;
    if (Array.isArray(list) && list.some((s: { id?: string }) => String(s?.id ?? '') === sid)) {
      return n.id;
    }
  }
  return selected || store.nodes.find((n) => n.type === 'scenario-entry')?.id || null;
}
