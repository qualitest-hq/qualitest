/**
 * 从 HTTP 节点 extract 行解析将写出的凭证占位路径。
 * 只认 name 为完整路径 flow.… / asset.…；env 目标不视为凭证路径。
 */
import { isValidExtractTarget, resolveExtractTarget } from './extractTargetPath'

/**
 * 单行 extract 写出的展示路径。
 * 无效或 env 作用域返回空串。
 */
export function credentialDisplayPathFromExtractRow(row: Record<string, unknown>): string {
  const resolved = resolveExtractTarget(row)
  if (!isValidExtractTarget(resolved)) return ''
  if (resolved.scope === 'env') return ''
  return resolved.displayPath
}

/** 列出 extracts 写出的凭证占位路径（去重、保序）。 */
export function listExtractCredentialPaths(extracts: unknown): string[] {
  if (!Array.isArray(extracts)) return []
  const keys: string[] = []
  for (const row of extracts) {
    if (!row || typeof row !== 'object') continue
    const path = credentialDisplayPathFromExtractRow(row as Record<string, unknown>)
    if (path && !keys.includes(path)) keys.push(path)
  }
  return keys
}
