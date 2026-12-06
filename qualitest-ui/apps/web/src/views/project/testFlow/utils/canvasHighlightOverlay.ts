/**
 * 画布节点高亮 overlay 单一优先级（第 4 期）。
 *
 * 优先级（高 → 低）：
 * 1. run（当前步 / 已访问着色）——回放、模拟、正式 Run
 * 2. externalSync（MCP 等外部差分）
 * 3. aiConfirm（Staging 确认后的紫色脉冲）
 *
 * 同节点若已有 run 着色，禁止再叠 AI / 外部同步描边，避免回放时被抢色。
 */

export type CanvasHighlightKind = 'run' | 'externalSync' | 'aiConfirm' | 'none';

/** 对外文档化的优先级表（单测钉死顺序） */
export const CANVAS_HIGHLIGHT_PRIORITY: readonly CanvasHighlightKind[] = [
  'run',
  'externalSync',
  'aiConfirm',
] as const;

export type CanvasHighlightInput = {
  nodeId: string;
  runHighlightNodeId: string | null | undefined;
  runVisitedNodeIds: Record<string, string | undefined>;
  aiHighlightNodeIds: readonly string[];
  externalSyncHighlightNodeIds: readonly string[];
};

export type CanvasHighlightFlags = {
  /** 主装饰层种类（不含 staging 虚线框，那是提案态另轨） */
  primary: CanvasHighlightKind;
  isRunning: boolean;
  hasRunVisit: boolean;
  /** 仅当 primary 允许时为 true */
  isAiHighlight: boolean;
  isExternalSyncHighlight: boolean;
};

/** 解析单节点应展示的高亮旗标 */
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
