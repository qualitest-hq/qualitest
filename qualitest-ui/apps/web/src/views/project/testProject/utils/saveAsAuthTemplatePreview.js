/**
 * 另存项目模板对话框的本地预览工具（不写库）。
 * 从流图收集 HTTP 绑定接口 id、{{asset.key}} 素材入口；
 * 按端的路径前缀最长命中判断接口归属哪一端，用于勾选端后筛选免登口与流。
 */

import { splitPathLines } from './projectAuthProfiles.js'

const ASSET_KEY_RE = /\{\{\s*asset\.([a-zA-Z0-9_]+)/g

/** 从文本中收集 {{asset.key...}} 的入口 key */
export function collectAssetKeysFromText(text, into = new Set()) {
  if (!text) return into
  const src = typeof text === 'string' ? text : JSON.stringify(text)
  ASSET_KEY_RE.lastIndex = 0
  let m
  while ((m = ASSET_KEY_RE.exec(src)) !== null) {
    if (m[1]) into.add(m[1])
  }
  return into
}

/** 收集项目 HTTP 节点 testProjectApiId（去重保序；不含 http-external） */
export function collectGraphHttpApiIds(graphJson) {
  const ids = []
  if (!graphJson) return ids
  try {
    const graph = typeof graphJson === 'string' ? JSON.parse(graphJson) : graphJson
    for (const node of graph?.nodes || []) {
      if (String(node?.type || '').toLowerCase() !== 'http') continue
      const data = node.data || {}
      const id = data.testProjectApiId != null ? String(data.testProjectApiId).trim() : ''
      if (id && !ids.includes(id)) ids.push(id)
    }
  } catch {
    /* ignore */
  }
  return ids
}

export function apiMethodOf(api) {
  try {
    const cfg = typeof api?.requestConfig === 'string' ? JSON.parse(api.requestConfig) : api?.requestConfig
    return String(cfg?.method || 'GET').trim().toUpperCase() || 'GET'
  } catch {
    return 'GET'
  }
}

export function apiIdentityOf(api) {
  return `${apiMethodOf(api)} ${String(api?.apiPath || '').trim()}`
}

/** 接口 requestValue.auth.mode；requestValue 可为 JSON 字符串，缺省返回空串 */
export function apiAuthModeOf(api) {
  try {
    const rv = typeof api?.requestValue === 'string' ? JSON.parse(api.requestValue) : api?.requestValue
    return String(rv?.auth?.mode || '').trim().toLowerCase()
  } catch {
    return ''
  }
}

/**
 * 按路径前缀最长命中判断接口归属哪个端，返回该端 id。
 * profiles 为设置页端行（pathPrefixText 支持换行或逗号分隔）；都不命中时返回 null。
 */
export function matchProfileIdByPath(apiPath, profiles) {
  const path = String(apiPath || '').trim()
  let best = null
  let bestLen = -1
  for (const p of profiles || []) {
    const prefixes = splitPathLines(p?.pathPrefixText)
    for (const prefix of prefixes) {
      if (path.startsWith(prefix) && prefix.length > bestLen) {
        best = String(p.id)
        bestLen = prefix.length
      }
    }
  }
  return best
}

export function apiLabelOf(api) {
  const method = apiMethodOf(api)
  const path = api?.apiPath || ''
  const name = api?.apiName ? ` ${api.apiName}` : ''
  return `${method} ${path}${name}`
}
