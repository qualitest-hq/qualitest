/**
 * 场景 / 跑流入口会话层（第 1 期单一真相）。
 *
 * - 编辑中的场景列表只在 store.runConfig
 * - scenario-entry.data.scenarios 是落盘副本；仅 bind 载入 / flush 写回 / 序列化叠加时碰
 * - 入口选中只经 bindScenarioEntry / ensureSelectedRunEntry
 */
import { PLATFORM_ENTRY_TYPES } from '@/utils/flow/nodeTypes';
import type { GraphRunScenario } from '@/utils/flow/graphTypes';

import { writeScenariosToScenarioEntry } from '../graphAdapter';
import type { useFlowCanvasStore } from '../stores/flowCanvasStore';

type FlowCanvasStore = ReturnType<typeof useFlowCanvasStore>;

const ENTRY_TYPES = new Set(PLATFORM_ENTRY_TYPES);

/** 画布上可选的平台入口节点 */
export function listPlatformEntryNodes(store: FlowCanvasStore) {
  return store.nodes.filter((n) => n?.type && ENTRY_TYPES.has(n.type));
}

/** 是否为平台入口节点类型 */
export function isPlatformEntryType(type: string | undefined | null): boolean {
  return !!type && ENTRY_TYPES.has(type);
}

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
 * 校正 selectedRunEntryNodeId；必要时 bindScenarioEntry。
 * 已选仍有效则保持；否则优先画布当前选中的入口；恰好一个入口时可自动选；
 * 多个入口未选时不静默落到第一个。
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

/** 入口节点上落盘的 scenarios 副本（只读视图；当前编辑入口请用 resolveScenariosForEntryView） */
export function readPersistedEntryScenarios(
  store: FlowCanvasStore,
  entryNodeId: string,
): GraphRunScenario[] {
  const entry = store.nodes.find((n) => n.id === entryNodeId && n.type === 'scenario-entry');
  const raw = entry?.data?.scenarios;
  return Array.isArray(raw) ? (raw as GraphRunScenario[]) : [];
}

/**
 * 某场景入口的「展示用」场景列表：
 * 当前跑流选中入口 → runConfig（编辑态）；其它入口 → 节点 data.scenarios（落盘副本）。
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

/** 场景入口卡片摘要：当前选中入口跟 runConfig 计数，避免未 flush 时仍显示旧 data.scenarios */
export function formatScenarioEntrySummary(store: FlowCanvasStore, entryNodeId: string): string {
  const n = resolveScenariosForEntryView(store, entryNodeId).length;
  return n ? `${n} 个场景` : '未配置场景';
}

/**
 * 按 scenarioId 找所属场景入口：优先当前会话 runConfig，再扫各入口落盘副本。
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
