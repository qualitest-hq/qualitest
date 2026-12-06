/**
 * 画布「可序列化图」唯一组装出口。
 *
 * 业务路径（保存 / 校验 / 导出 / 开跑 / 脏检查 / AI 设计）应走本函数，
 * 禁止再手写 `toGraphJson({ nodes, edges, runConfig })`（易丢 scenarioEntryNodeId / 有效边）。
 *
 * Staging 边界（第 3 期）：
 * - 默认 persist filter = 「预览将落盘的图」（排除 pending 增项、update 回 baseline）
 * - 实画布草稿另册：`applyPersistFilter: false`（脏检查 / 导出 / 开跑 / 回放对比）
 * - confirm 用 `buildConfirmPersistFilter` 显式传入，勿与默认 persist 混用
 */
import type { GraphJson } from '@/utils/flow/graphTypes'

import { toGraphJson } from '../graphAdapter'
import type { StagingPersistFilter } from '../types/aiStagingTypes'
import { buildFlowGraphInput } from '../utils/stagingGraphInput'
import { useAiStagingStore } from '../stores/aiStagingStore'
import { useFlowCanvasStore } from '../stores/flowCanvasStore'

export type BuildCanvasPersistGraphOptions = {
  /** 默认 true。false=不做 Staging 排除 */
  applyPersistFilter?: boolean
  /** 显式 filter；传 null 表示强制不加 */
  stagingFilter?: StagingPersistFilter | null
}

/** @returns 当前画布对应的 GraphJson 对象 */
export function buildCanvasPersistGraph(options: BuildCanvasPersistGraphOptions = {}): GraphJson {
  const store = useFlowCanvasStore()
  const stagingStore = useAiStagingStore()
  const input = buildFlowGraphInput(store)

  let stagingFilter: StagingPersistFilter | undefined
  if (options.stagingFilter === null) {
    stagingFilter = undefined
  } else if (options.stagingFilter !== undefined) {
    stagingFilter = options.stagingFilter
  } else if (options.applyPersistFilter === false) {
    stagingFilter = undefined
  } else {
    stagingFilter = stagingStore.buildPersistFilter()
  }

  return toGraphJson({
    ...input,
    ...(stagingFilter ? { stagingFilter } : {}),
  })
}
