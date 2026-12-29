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

/** 从接口 requestConfig 读 HTTP 方法；缺省 GET，并转成大写。 */
export function apiMethodOf(api) {
  try {
    const cfg = typeof api?.requestConfig === 'string' ? JSON.parse(api.requestConfig) : api?.requestConfig
    return String(cfg?.method || 'GET').trim().toUpperCase() || 'GET'
  } catch {
    return 'GET'
  }
}

/** 接口身份键：方法 + 路径。 */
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

/** 补前导斜杠，去掉末尾斜杠；空路径当成根路径 /。根路径保留。 */
function normalizeApiPath(apiPath) {
  let p = String(apiPath || '').trim()
  if (!p) return '/'
  if (!p.startsWith('/')) p = '/' + p
  while (p.length > 1 && p.endsWith('/')) p = p.slice(0, -1)
  return p
}

/**
 * 把端上的 path 前缀收成匹配用前缀：空或根路径不参与匹配；
 * 其余补前导斜杠和尾斜杠，避免 /api 误打到 /apix。
 */
function toMatchPrefix(rawPrefix) {
  const raw = String(rawPrefix || '').trim()
  if (!raw || raw === '/') return null
  let p = raw.startsWith('/') ? raw : '/' + raw
  if (!p.endsWith('/')) p = p + '/'
  return p
}

/**
 * 按路径前缀最长命中判断接口归属哪个端，返回该端 id。
 * 先把接口路径和各端前缀整理成可比较形态，再用「路径 + /」去匹配带尾斜杠的前缀。
 * profiles 为设置页端行（pathPrefixText 支持换行或逗号分隔）；都不命中时返回 null。
 */
export function matchProfileIdByPath(apiPath, profiles) {
  const path = normalizeApiPath(apiPath)
  let best = null
  let bestLen = -1
  for (const p of profiles || []) {
    const prefixes = splitPathLines(p?.pathPrefixText)
    for (const prefix of prefixes) {
      const matchPrefix = toMatchPrefix(prefix)
      if (!matchPrefix) continue
      if ((path + '/').startsWith(matchPrefix) && matchPrefix.length > bestLen) {
        best = String(p.id)
        bestLen = matchPrefix.length
      }
    }
  }
  return best
}

/** 下拉/列表展示用：方法、路径，有名称时再附上名称。 */
export function apiLabelOf(api) {
  const method = apiMethodOf(api)
  const path = api?.apiPath || ''
  const name = api?.apiName ? ` ${api.apiName}` : ''
  return `${method} ${path}${name}`
}
