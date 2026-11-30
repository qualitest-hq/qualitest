/**
 * 点分路径在普通对象上的嵌套读写。
 * 供调试台 extract 写入、占位下钻等使用。路径按 . 切段，空段跳过。
 */

/**
 * 按点分路径写入。
 * 中间段若不存在或不是普通对象则新建；已有对象则浅拷贝后再下钻。
 * 末段写入 value；整路径空白不写。
 */
export function putDotPath(
  root: Record<string, unknown>,
  dotPath: string,
  value: unknown,
): void {
  const trimmed = String(dotPath ?? '').trim()
  if (!trimmed) return
  const segments = trimmed.split('.')
  let cursor: Record<string, unknown> = root
  for (let i = 0; i < segments.length - 1; i++) {
    const seg = segments[i]
    if (!seg) continue
    const next = cursor[seg]
    const child: Record<string, unknown> =
      next && typeof next === 'object' && !Array.isArray(next)
        ? { ...(next as Record<string, unknown>) }
        : {}
    cursor[seg] = child
    cursor = child
  }
  const leaf = segments[segments.length - 1]
  if (leaf) cursor[leaf] = value
}

/**
 * 从根对象按点分下钻取值。
 * 根为空、中途不是对象或键不存在则返回 undefined。
 */
export function getDotPath(
  root: Record<string, unknown> | null | undefined,
  dotPath: string,
): unknown {
  if (root == null) return undefined
  const trimmed = String(dotPath ?? '').trim()
  if (!trimmed) return undefined
  let cur: unknown = root
  for (const part of trimmed.split('.')) {
    if (!part) continue
    if (cur == null || typeof cur !== 'object') return undefined
    cur = (cur as Record<string, unknown>)[part]
  }
  return cur
}

/** 点分路径第一段；空白返回空串。 */
export function firstSegment(dotPath: string): string {
  const trimmed = String(dotPath ?? '').trim()
  if (!trimmed) return ''
  const dot = trimmed.indexOf('.')
  return (dot < 0 ? trimmed : trimmed.slice(0, dot)).trim()
}
