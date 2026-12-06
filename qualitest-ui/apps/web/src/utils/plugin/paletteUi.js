/**
 * 画布插件调色板 / 可用性键的纯函数工具。
 * 键形如 pluginId::贡献id 或 pluginId::能力名，供顶栏投影、节点灰显、属性面板 argsSchema 共用。
 */

/** 拼一条可用性键；任一段为空时返回空串 */
export function availabilityKey(pluginId, part) {
  const a = String(pluginId || '').trim()
  const b = String(part || '').trim()
  if (!a || !b) return ''
  return `${a}::${b}`
}

/**
 * 把调色板节点列表展开成可用性键数组（去重保序）。
 * 每项同时可贡献 id 键与 capability 键。
 */
export function keysFromPaletteNodes(nodes) {
  const keys = []
  const seen = new Set()
  for (const n of Array.isArray(nodes) ? nodes : []) {
    for (const k of [availabilityKey(n?.pluginId, n?.id), availabilityKey(n?.pluginId, n?.capability)]) {
      if (!k || seen.has(k)) continue
      seen.add(k)
      keys.push(k)
    }
  }
  return keys
}

/**
 * 按 pluginId + contributionId（优先）或 capability 匹配调色板贡献。
 * 无匹配返回 null。
 */
export function findPaletteContribution(nodes, { pluginId, contributionId, capability } = {}) {
  const pid = String(pluginId || '').trim()
  if (!pid) return null
  const cid = String(contributionId || '').trim()
  const cap = String(capability || '').trim()
  const list = Array.isArray(nodes) ? nodes : []
  return (
    list.find((n) => String(n?.pluginId || '') === pid && cid && String(n?.id || '') === cid)
    || list.find((n) => String(n?.pluginId || '') === pid && cap && String(n?.capability || '') === cap)
    || null
  )
}

/**
 * 判断 schema 是否可交给 PluginSchemaForm。
 * 有非空 properties，或声明了 type 即可；否则视为不可用。
 */
export function isUsableArgsSchema(schema) {
  if (!schema || typeof schema !== 'object') return false
  if (schema.properties && typeof schema.properties === 'object' && Object.keys(schema.properties).length) {
    return true
  }
  return Boolean(schema.type)
}

/**
 * 从调色板列表解析当前节点应使用的 argsSchema；不可用时返回 null。
 */
export function resolveArgsSchema(nodes, nodeData) {
  const hit = findPaletteContribution(nodes, {
    pluginId: nodeData?.pluginId,
    contributionId: nodeData?.contributionId,
    capability: nodeData?.capability,
  })
  const schema = hit?.argsSchema
  return isUsableArgsSchema(schema) ? schema : null
}

/**
 * 调色板贡献 → pluginAction 节点预填（展示名进 name，其余进 data）。
 * 节点库拖入 / 属性面板改选贡献共用。
 */
export function pluginPaletteToNodeOverride(node) {
  const label = String(node?.label || node?.id || '插件步骤')
  return {
    name: label,
    pluginId: String(node?.pluginId || ''),
    contributionId: String(node?.id || ''),
    capability: String(node?.capability || ''),
    config: {},
  }
}

/**
 * 节点是否仍算「可用」。
 * 未填 pluginId、或 keys 尚未拉到（空数组）时不判不可用，避免误报。
 */
export function isPluginActionUnavailable(keys, { pluginId, contributionId, capability } = {}) {
  const pid = String(pluginId || '').trim()
  if (!pid) return false
  const list = Array.isArray(keys) ? keys : []
  if (list.length === 0) return false
  const cid = String(contributionId || '').trim()
  const cap = String(capability || '').trim()
  if (cid && list.includes(availabilityKey(pid, cid))) return false
  if (cap && list.includes(availabilityKey(pid, cap))) return false
  return true
}
