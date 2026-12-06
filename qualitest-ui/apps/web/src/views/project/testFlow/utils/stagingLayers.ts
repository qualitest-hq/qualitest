/**
 * Staging 四层边界（第 3 期对外表面）。
 *
 * | 层 | 职责 | 入口 |
 * |----|------|------|
 * | hydrate | patch → Staging store（预览，不写库） | hydratePatchToStaging / createAiStagingHydration |
 * | confirm | 串行合并单单元；半自动不自动保存 test_flow | useAiStagingConfirm / stagingConfirmRequest |
 * | canvas-apply | pending 单元投影到画布 nodes/edges/runConfig | useAiStagingCanvas / useAiStagingScenario |
 * | cleanup | 放弃/切会话：回滚画布痕迹并 reset store | stagingCleanup |
 *
 * 硬契约：
 * - persist filter（buildCanvasPersistGraph 默认）只描述「将落盘的图」；实画布草稿用 applyPersistFilter:false
 * - confirm 经串行队列；成功只改内存画布 + history，不调用 saveFlow
 * - history 正式纳入 stagingUnits（撤销须与单元状态一致）
 * - 确认一条单元时合并保留其它 pending 节点/边/场景，禁止整表覆盖丢叠写
 */

export { hydratePatchToStaging } from './hydratePatchToStaging';
export type { HydratePatchToStagingOptions } from './hydratePatchToStaging';

export {
  clearAllStagingState,
  hasPendingStagingFromMessageIndex,
  revertAllPendingStagingOnCanvas,
  revertPendingStagingForMessageIds,
} from './stagingCleanup';

/** 半自动 confirm 永不隐式保存 test_flow（契约钉死，单测断言此常量） */
export const STAGING_CONFIRM_NEVER_AUTOSAVES = true as const;
