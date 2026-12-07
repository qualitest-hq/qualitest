/**
 * 项目插件挂载：把后端已解析的 projectMount.fields 收成 JSON Schema，供 PluginSchemaForm 使用。
 * 说明书由后端统一解析（/packages 返回 projectMount），前端不再自行解析 manifestJson。
 */

/**
 * 把正则收成全匹配：后端按整串匹配校验，JSON Schema 的 pattern 是子串搜索。
 * 去掉已有首尾锚点后整体包成 ^(?:…)$，含 | 的模式也按整串匹配。
 *
 * @param {string} pattern
 * @returns {string}
 */
export function anchorPattern(pattern) {
  const p = String(pattern || '')
  if (!p) return p
  const core = p.replace(/^\^/, '').replace(/(?<!\\)\$$/, '')
  return `^(?:${core})$`
}

/**
 * 把 projectMount.fields 收成 JSON Schema 对象。
 *
 * @param {object|null|undefined} projectMount
 * @returns {object|null}
 */
export function mountFieldsToSchema(projectMount) {
  const fields = Array.isArray(projectMount?.fields) ? projectMount.fields : []
  if (!fields.length) return null
  const properties = {}
  const required = []
  for (const f of fields) {
    if (!f?.name) continue
    properties[f.name] = {
      type: 'string',
      title: f.name,
      ...(f.pattern ? { pattern: anchorPattern(f.pattern) } : {}),
    }
    if (f.required) required.push(f.name)
  }
  return { type: 'object', properties, required }
}

/**
 * 从已登记包列表得到需要挂载编辑的卡片。
 *
 * @param {Array<{ pluginId: string, displayName?: string, projectMount?: object }>} packages
 * @returns {Array<{ pluginId: string, displayName: string, projectMount: object, mountSchema: object }>}
 */
export function buildMountCards(packages) {
  return (packages || [])
    .map((pkg) => {
      const projectMount = pkg?.projectMount || null
      const mountSchema = mountFieldsToSchema(projectMount)
      if (!mountSchema) return null
      return {
        pluginId: pkg.pluginId,
        displayName: pkg.displayName || pkg.pluginId,
        projectMount,
        mountSchema,
      }
    })
    .filter(Boolean)
}
