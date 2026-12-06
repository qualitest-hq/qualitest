/**
 * 项目插件挂载：从说明书 projectMount.fields 收成 JSON Schema，供 PluginSchemaForm 使用。
 */

/**
 * 去掉 JSONC 风格行注释，便于 JSON.parse。
 *
 * @param {string} text
 * @returns {string}
 */
export function stripJsonc(text) {
  return String(text || '')
    .split('\n')
    .map((line) => {
      const trimmed = line.trim()
      if (trimmed.startsWith('//')) return ''
      const idx = line.indexOf('//')
      if (idx >= 0) {
        const before = line.slice(0, idx)
        const quotes = (before.match(/"/g) || []).length
        if (quotes % 2 === 0) return before
      }
      return line
    })
    .join('\n')
}

/**
 * 从已登记包的 manifestJson 取出 projectMount；失败返回 null。
 *
 * @param {{ manifestJson?: string|object }} pkg
 * @returns {object|null}
 */
export function parseProjectMount(pkg) {
  const text = pkg?.manifestJson
  if (!text) return null
  try {
    const obj = typeof text === 'string' ? JSON.parse(stripJsonc(text)) : text
    return obj?.projectMount || null
  } catch {
    return null
  }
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
      ...(f.pattern ? { pattern: f.pattern } : {}),
    }
    if (f.required) required.push(f.name)
  }
  return { type: 'object', properties, required }
}

/**
 * 从已登记包列表得到需要挂载编辑的卡片。
 *
 * @param {Array} packages
 * @returns {Array<{ pluginId: string, displayName: string, projectMount: object, mountSchema: object }>}
 */
export function buildMountCards(packages) {
  return (packages || [])
    .map((pkg) => {
      const projectMount = parseProjectMount(pkg)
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
