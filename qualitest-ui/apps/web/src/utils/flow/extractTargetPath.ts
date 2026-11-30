/**
 * 解析 HTTP 节点 extract 的写入目标。
 * name 必须是完整路径：首段 flow / env / asset，其后为点分相对路径
 *（例：flow.token、env.region、asset.adminAuth.token）。
 * 可带一层双花括号；非法路径时 scope/relativePath 为空。
 */

/** 解析结果：作用域、相对路径、规范化完整路径 */
export type ResolvedExtractTarget = {
  scope: string
  relativePath: string
  displayPath: string
}

/**
 * 若首尾是一对 {{…}}，去掉这一层并 trim；否则原样 trim。
 * 只剥一层。
 */
export function peelMustache(raw: string): string {
  const s = String(raw ?? '').trim()
  if (s.startsWith('{{') && s.endsWith('}}') && s.length >= 4) {
    return s.slice(2, -2).trim()
  }
  return s
}

/**
 * 解析完整路径。
 * 入参可以是路径字符串，或带 name 字段的 extract 行对象。
 * 非法时返回空 scope / relativePath / displayPath。
 */
export function resolveExtractTarget(
  row: Record<string, unknown> | string | null | undefined,
): ResolvedExtractTarget {
  const rawName = typeof row === 'string'
    ? row
    : String(row?.name ?? '').trim()
  const peeled = peelMustache(rawName)
  if (!peeled) return { scope: '', relativePath: '', displayPath: '' }
  const dot = peeled.indexOf('.')
  if (dot <= 0 || dot >= peeled.length - 1) {
    return { scope: '', relativePath: '', displayPath: '' }
  }
  const head = peeled.slice(0, dot).trim().toLowerCase()
  if (head !== 'flow' && head !== 'env' && head !== 'asset') {
    return { scope: '', relativePath: '', displayPath: '' }
  }
  const relative = peeled.slice(dot + 1).trim()
  if (!relative) return { scope: '', relativePath: '', displayPath: '' }
  return { scope: head, relativePath: relative, displayPath: `${head}.${relative}` }
}

/** 作用域与相对路径均非空时有效。 */
export function isValidExtractTarget(t: ResolvedExtractTarget): boolean {
  return !!t.scope && !!t.relativePath
}

/**
 * UI 展示用路径：能解析则返回规范化 displayPath；
 * 否则退回剥花括号后的 name，再空则给「flow.」占位前缀。
 */
export function toDisplayExtractPath(row: Record<string, unknown>): string {
  const resolved = resolveExtractTarget(row)
  if (isValidExtractTarget(resolved)) return resolved.displayPath
  const name = peelMustache(String(row.name ?? '').trim())
  return name || 'flow.'
}
