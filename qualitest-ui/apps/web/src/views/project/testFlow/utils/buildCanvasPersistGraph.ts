/**
 * 画布可序列化图的统一组装出口。
 *
 * 保存、校验、导出、开跑、脏检查、AI 设计等业务路径都应调用本函数拿到 GraphJson，
 * 不要各自拼 nodes/edges/runConfig，以免漏掉 scenarioEntryNodeId 或有效边。
 *
 * 过滤行为：
 * - 默认带 Staging persist 过滤：预览「将要落盘」的图（排除未确认增项，update 回退到 baseline）
 * - applyPersistFilter: false → 实画布草稿全貌（脏检查 / 导出 / 开跑 / 回放对比）
 * - stagingFilter 显式传入 → 按调用方规则过滤（例如确认单单元时的 confirm 过滤）
 * - stagingFilter: null → 强制不加任何 Staging 过滤
 */
import type { GraphJson } from '@/utils/flow/graphTypes'

import { toGraphJson } from '../graphAdapter'
import type { StagingPersistFilter } from '../types/aiStagingTypes'
import { useAiStagingStore } from '../stores/aiStagingStore'
import { useFlowCanvasStore } from '../stores/flowCanvasStore'
import { buildFlowGraphInput } from './buildFlowGraphInput'

export type BuildCanvasPersistGraphOptions = {
  /** 默认 true。为 false 时不做 Staging 排除，输出实画布草稿 */
  applyPersistFilter?: boolean
  /** 显式 Staging 过滤；传 null 表示强制不加过滤 */
  stagingFilter?: StagingPersistFilter | null
}

/** 按选项组装当前画布对应的 GraphJson */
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
