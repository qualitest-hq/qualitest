/**
 * 画布节点装饰高亮优先级解析。
 *
 * 同一节点上多种高亮可能同时想生效，按从高到低只保留一层主装饰：
 * 1. run：正式跑流 / 回放 / 路径模拟的步骤着色
 * 2. externalSync：外部图同步带来的差分描边
 * 3. aiConfirm：Staging 确认后的短暂脉冲高亮
 *
 * 已有 run 着色时，不再叠外部同步或 AI 确认描边。
 * Staging 提案虚线框走另一套标记，不经过本函数。
 */

export type CanvasHighlightKind = 'run' | 'externalSync' | 'aiConfirm' | 'none';

/** 高亮种类从高到低的固定顺序 */
export const CANVAS_HIGHLIGHT_PRIORITY: readonly CanvasHighlightKind[] = [
  'run',
  'externalSync',
  'aiConfirm',
] as const;

/** 解析单节点高亮所需的输入 */
export type CanvasHighlightInput = {
  /** 当前节点 id */
  nodeId: string;
  /** 运行中高亮的当前步骤节点 */
  runHighlightNodeId: string | null | undefined;
  /** 本轮运行已访问节点及其结果态 */
  runVisitedNodeIds: Record<string, string | undefined>;
  /** AI / Staging 确认脉冲节点 id 列表 */
  aiHighlightNodeIds: readonly string[];
  /** 外部同步差分描边节点 id 列表 */
  externalSyncHighlightNodeIds: readonly string[];
};

/** 单节点应展示的高亮旗标 */
export type CanvasHighlightFlags = {
  /** 主装饰层种类；无高亮时为 none */
  primary: CanvasHighlightKind;
  /** 是否为当前运行步骤 */
  isRunning: boolean;
  /** 是否曾在本轮运行中访问过 */
  hasRunVisit: boolean;
  /** 是否显示 AI 确认脉冲（仅 primary 允许时为 true） */
  isAiHighlight: boolean;
  /** 是否显示外部同步描边（仅 primary 允许时为 true） */
  isExternalSyncHighlight: boolean;
};

/** 按优先级解析单节点的高亮旗标，供节点卡片挂 class */
export function resolveCanvasHighlightFlags(input: CanvasHighlightInput): CanvasHighlightFlags {
  const id = input.nodeId;
  const isRunning = input.runHighlightNodeId === id;
  const hasRunVisit = !!input.runVisitedNodeIds[id];
  const underRun = isRunning || hasRunVisit;

  const wantsExternal = input.externalSyncHighlightNodeIds.includes(id);
  const wantsAi = input.aiHighlightNodeIds.includes(id);

  if (underRun) {
    return {
      primary: 'run',
      isRunning,
      hasRunVisit,
      isAiHighlight: false,
      isExternalSyncHighlight: false,
    };
  }
  if (wantsExternal) {
    return {
      primary: 'externalSync',
      isRunning: false,
      hasRunVisit: false,
      isAiHighlight: false,
      isExternalSyncHighlight: true,
    };
  }
  if (wantsAi) {
    return {
      primary: 'aiConfirm',
      isRunning: false,
      hasRunVisit: false,
      isAiHighlight: true,
      isExternalSyncHighlight: false,
    };
  }
  return {
    primary: 'none',
    isRunning: false,
    hasRunVisit: false,
    isAiHighlight: false,
    isExternalSyncHighlight: false,
  };
}
