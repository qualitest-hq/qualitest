/**
 * 环境变量保留键。
 * baseUrl 只由环境的 Base URL（env_url）提供，跑流时注入只读 {{env.baseUrl}}。
 * 禁止写入环境变量，也禁止经 extract 写入 env.baseUrl 及其子路径。
 */

/** 保留键名 */
export const ENV_BASE_URL_KEY = 'baseUrl'

/**
 * 点分相对路径的首段是否为保留键。
 * baseUrl、baseUrl.x 均视为保留。
 */
export function isReservedEnvRelativePath(relativeDotPath: string): boolean {
  const trimmed = String(relativeDotPath ?? '').trim()
  if (!trimmed) return false
  const dot = trimmed.indexOf('.')
  const head = (dot < 0 ? trimmed : trimmed.slice(0, dot)).trim()
  return !!head && head.toLowerCase() === ENV_BASE_URL_KEY.toLowerCase()
}
