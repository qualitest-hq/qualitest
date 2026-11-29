/**
 * 画布 HTTP 节点鉴权短文案计算。
 *
 * 只根据节点上已保存的配置生成标签，不按接口 path 猜测会命中哪套登录：
 * - apiAuthMode=none →「免登」
 * - inherit 且写了 authProfileId →「项目鉴权 · {Profile 显示名}」（按 id 在项目鉴权配置里查名）
 * - inherit 未写 authProfileId →「项目鉴权」（开跑再按项目规则匹配，卡片不宣称具体凭证）
 * - override →「接口覆盖」
 * - 无 mode 但有鉴权类画布 error →「鉴权风险」
 *
 * 设计期图上不落托管鉴权头；真正补头发生在开跑。conflict 只统计传入的鉴权类 error 级画布问题。
 */

import { parseJsonMaybe } from '@/views/project/testProject/utils/projectAuthConfig'

import type { FlowCanvasValidationIssue } from './flowValidationIssues'
import { isAuthRiskMessage } from './runReadiness'

/** 节点鉴权展示结果：短文案 + 是否鉴权冲突 */
export interface NodeAuthScope {
  /** 卡片/属性面板短文案；无信息时为空串 */
  label: string
  /** 显式绑定 Profile 时的显示名；未绑为空串 */
  profileName: string
  /** 本节点是否挂有鉴权类画布错误 */
  conflict: boolean
  /** conflict 时去掉 AUTH_ 码前缀后的可读原因 */
  conflictReason: string
}

/** 去掉 message 开头的 AUTH_XXX: 前缀，只留人类可读部分 */
function stripAuthCodePrefix(message: string): string {
  const text = String(message || '').trim()
  const idx = text.indexOf(':')
  if (idx > 0 && /^AUTH_[A-Z0-9_]+$/.test(text.slice(0, idx))) {
    return text.slice(idx + 1).trim() || text
  }
  return text
}

/**
 * 是否算「鉴权相关」画布问题。
 * RUN_READINESS_AUTH、AUTH_LOGIN_*、以及鉴权风险文案为是；HTTP 必填类不算。
 */
function isAuthCanvasIssue(issue: FlowCanvasValidationIssue): boolean {
  const code = String(issue.code || '').trim()
  if (code === 'RUN_READINESS_AUTH') return true
  if (code === 'RUN_READINESS_HTTP_PARAM') return false
  if (code.startsWith('AUTH_LOGIN_')) return true
  return isAuthRiskMessage(String(issue.message || ''))
}

/** 用局部字段拼出完整 NodeAuthScope，缺省补空串/false */
function buildScope(partial: Partial<NodeAuthScope> & { label?: string }): NodeAuthScope {
  return {
    label: partial.label || '',
    profileName: partial.profileName || '',
    conflict: !!partial.conflict,
    conflictReason: partial.conflictReason || '',
  }
}

/** 空作用域：无文案、无鉴权错误 */
export function emptyNodeAuthScope(): NodeAuthScope {
  return buildScope({
    label: '',
    profileName: '',
    conflict: false,
    conflictReason: '',
  })
}

/**
 * 在项目鉴权配置的 authProfiles 里按 id 取显示名。
 * 找不到同 id 时返回原 id 字符串，方便卡片仍能看出绑了谁；id 为空则返回空串。
 * 不做任何 path 前缀匹配。
 */
export function resolveProfileNameById(
  projectAuthConfig: unknown,
  authProfileId: unknown,
): string {
  const id = String(authProfileId || '').trim()
  if (!id) return ''
  const root = parseJsonMaybe(projectAuthConfig)
  const profiles = Array.isArray(root?.authProfiles) ? root.authProfiles : []
  for (const p of profiles) {
    if (!p || typeof p !== 'object') continue
    if (String(p.id || '').trim() !== id) continue
    return String(p.name || p.id || '').trim()
  }
  return id
}

/**
 * 根据节点鉴权配置与画布鉴权问题，算出卡片/面板短文案。
 * conflict 仅统计 error 级、且挂到本节点（或未标节点）的鉴权类 issue。
 */
export function resolveNodeAuthScope(input: {
  nodeId?: string
  /** 绑接口时写入节点的 auth.mode：none / inherit / override */
  apiAuthMode?: unknown
  /** 绑接口时写入的显式 Profile id；inherit 时用于展示「项目鉴权 · 名」 */
  authProfileId?: unknown
  /** 项目鉴权 JSON（含 authProfiles），用于按 id 查 Profile 显示名 */
  projectAuthConfig?: unknown
  /** 当前画布校验问题列表 */
  authIssues?: FlowCanvasValidationIssue[]
}): NodeAuthScope {
  const nodeId = String(input.nodeId || '').trim()
  const apiAuthMode = String(input.apiAuthMode || '').trim().toLowerCase()
  const related = (input.authIssues || []).filter((issue) => {
    if (issue.level !== 'error') return false
    if (!isAuthCanvasIssue(issue)) return false
    if (!nodeId) return true
    const ids = issue.nodeIds || []
    if (!ids.length) return true
    return ids.includes(nodeId)
  })
  const conflict = related.length > 0
  const conflictReason = conflict ? stripAuthCodePrefix(related[0].message) : ''
  const profileName = resolveProfileNameById(input.projectAuthConfig, input.authProfileId)

  if (apiAuthMode === 'none') {
    return buildScope({
      label: '免登',
      conflict,
      conflictReason,
    })
  }
  if (apiAuthMode === 'override') {
    return buildScope({
      label: '接口覆盖',
      conflict,
      conflictReason,
    })
  }
  if (apiAuthMode === 'inherit') {
    if (profileName) {
      return buildScope({
        label: `项目鉴权 · ${profileName}`,
        profileName,
        conflict,
        conflictReason,
      })
    }
    return buildScope({
      label: '项目鉴权',
      conflict,
      conflictReason,
    })
  }
  if (conflict) {
    return buildScope({
      label: '鉴权风险',
      conflict: true,
      conflictReason,
    })
  }
  return emptyNodeAuthScope()
}
