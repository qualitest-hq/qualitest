/**
 * 画布插件调色板 / pluginAction 可用性的纯函数工具。
 * 一颗插件步骤只按 pluginId + paletteNodeId 定位调色板步骤；capability 只做展示，运行时由后端从步骤取。
 * 可用性键形如 pluginId::paletteNodeId，供卡片灰显、属性面板、argsSchema 共用。
 */

/** 节点 data 里的调色板步骤 id */
export function paletteNodeIdOf(data) {
  return String(data?.paletteNodeId || '').trim()
}

/** 拼一条可用性键；任一段为空时返回空串 */
export function availabilityKey(pluginId, paletteNodeId) {
  const a = String(pluginId || '').trim()
  const b = String(paletteNodeId || '').trim()
  if (!a || !b) return ''
  return `${a}::${b}`
}

/** 把调色板节点列表展开成可用性键数组（去重保序） */
export function keysFromPaletteNodes(nodes) {
  const keys = []
  const seen = new Set()
  for (const n of Array.isArray(nodes) ? nodes : []) {
    const k = availabilityKey(n?.pluginId, n?.id)
    if (!k || seen.has(k)) continue
    seen.add(k)
    keys.push(k)
  }
  return keys
}

/** 尚未拉到投影时的可用性：一律中性，不灰显 */
export const AVAILABILITY_UNKNOWN = Object.freeze({ loaded: false, keys: [] })

/** 已拉到投影后的可用性；keys 为空表示确实没有任何可用步骤 */
export function availabilityFromKeys(keys) {
  return { loaded: true, keys: Array.isArray(keys) ? keys : [] }
}

/** 按 pluginId + 调色板步骤 id 匹配调色板节点；无匹配返回 null */
export function findPaletteNode(nodes, data = {}) {
  const key = availabilityKey(data?.pluginId, paletteNodeIdOf(data))
  if (!key) return null
  const list = Array.isArray(nodes) ? nodes : []
  return list.find((n) => availabilityKey(n?.pluginId, n?.id) === key) || null
}

/**
 * schema 是否可交给 PluginSchemaForm：有非空 properties，或声明了 type。
 * 与后端 PluginPaletteNode.hasArgsSchema 同一规则；否则视为无参数步骤。
 */
export function isUsableArgsSchema(schema) {
  if (!schema || typeof schema !== 'object') return false
  if (schema.properties && typeof schema.properties === 'object' && Object.keys(schema.properties).length) {
    return true
  }
  return Boolean(schema.type)
}

/** 从调色板列表解析当前节点应使用的 argsSchema；无参数步骤或未匹配返回 null */
export function resolveArgsSchema(nodes, nodeData) {
  const schema = findPaletteNode(nodes, nodeData)?.argsSchema
  return isUsableArgsSchema(schema) ? schema : null
}

/**
 * 调色板节点 → pluginAction 节点预填（展示名进 name，其余进 data）。
 * 节点库拖入 / 属性面板改选共用；config 一律清空。
 */
export function pluginPaletteToNodeOverride(node) {
  const label = String(node?.label || node?.id || '插件步骤')
  return {
    name: label,
    pluginId: String(node?.pluginId || ''),
    paletteNodeId: String(node?.id || ''),
    capability: String(node?.capability || ''),
    config: {},
  }
}

/**
 * pluginAction 可用状态：
 * - unknown：未填 pluginId，或投影尚未拉到（中性，不提示）
 * - unavailable：缺 paletteNodeId，或键不在可用集合
 * - ok：键在可用集合
 */
export function pluginActionStatus(availability, data = {}) {
  const pid = String(data?.pluginId || '').trim()
  if (!pid) return 'unknown'
  if (!availability?.loaded) return 'unknown'
  const key = availabilityKey(pid, paletteNodeIdOf(data))
  if (!key) return 'unavailable'
  const keys = Array.isArray(availability.keys) ? availability.keys : []
  return keys.includes(key) ? 'ok' : 'unavailable'
}

/** 卡片与属性面板共用：是否提示「插件不可用」 */
export function isPluginActionUnavailable(availability, data) {
  return pluginActionStatus(availability, data) === 'unavailable'
}

/** 插件步骤一行摘要：「pluginId · capability」，缺能力名时退回步骤 id；未配置返回空串 */
export function pluginActionSummary(data = {}) {
  const pluginId = String(data?.pluginId || '').trim()
  const capability = String(data?.capability || '').trim()
  const paletteNodeId = paletteNodeIdOf(data)
  if (!pluginId) return ''
  const tail = capability || paletteNodeId
  return tail ? `${pluginId} · ${tail}` : pluginId
}
