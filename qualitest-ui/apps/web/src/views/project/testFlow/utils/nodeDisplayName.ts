/**
 * 画布节点标题展示：区分「类型默认名」与「用户自定义名」。
 * 旧图落库的英文默认名（Assert / Delay…）视为未起名，回落到 NODE_TYPE_LABELS。
 */
import { nodeTypeLabel } from '@/utils/flow/nodeTypes'

/** 历史上曾作为新建默认 name 的英文写法（当前中文 label 由 nodeTypeLabel 覆盖） */
const LEGACY_DEFAULT_NAMES: Record<string, readonly string[]> = {
  http: ['HTTP'],
  assert: ['Assert'],
  delay: ['Delay'],
  condition: ['Condition'],
  assign: ['Assign'],
  script: ['Script'],
  subflow: ['Subflow'],
  input: ['Input'],
  'scenario-entry': ['Scenario Entry'],
  'http-entry': ['HTTP Entry'],
  'subflow-entry': ['Subflow Entry'],
  'http-return': ['HTTP Return'],
  'subflow-return': ['Subflow Return'],
  pluginAction: ['Plugin Action', 'Plugin'],
}

/** 该 name 是否仍算「类型默认名」（含旧英文默认） */
export function isDefaultNodeName(type: string | undefined | null, name: string | undefined | null): boolean {
  const trimmed = String(name ?? '').trim()
  if (!trimmed) return true
  if (!type) return false
  if (trimmed === nodeTypeLabel(type)) return true
  const legacy = LEGACY_DEFAULT_NAMES[type]
  return Boolean(legacy?.some((n) => n === trimmed))
}

export type NodeDisplayNameResult = {
  /** 卡片主标题 */
  title: string
  /** 类型中文名（徽章悬停等） */
  typeLabel: string
}

/**
 * 解析卡片标题。
 * 自定义名 → 原样；空或默认/旧默认 → 当前中文类型 label。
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
