/**
 * 画布节点标题展示：区分「类型默认名」与「用户自定义名」。
 */
import { nodeTypeLabel } from '@/utils/flow/nodeTypes'

/** 该 name 是否仍算「类型默认名」 */
export function isDefaultNodeName(type: string | undefined | null, name: string | undefined | null): boolean {
  const trimmed = String(name ?? '').trim()
  if (!trimmed) return true
  if (!type) return false
  return trimmed === nodeTypeLabel(type)
}

export type NodeDisplayNameResult = {
  /** 卡片主标题 */
  title: string
  /** 类型中文名（徽章悬停等） */
  typeLabel: string
}

/**
 * 解析卡片标题。
 * 自定义名 → 原样；空或类型默认名 → 当前中文类型 label。
 */
export function resolveNodeDisplayName(
  type: string | undefined | null,
  name: string | undefined | null,
): NodeDisplayNameResult {
  const typeLabel = nodeTypeLabel(type) || String(type || '')
  const trimmed = String(name ?? '').trim()
  if (!trimmed || isDefaultNodeName(type, trimmed)) {
    return { title: typeLabel, typeLabel }
  }
  return { title: trimmed, typeLabel }
}
