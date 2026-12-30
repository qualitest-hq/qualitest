/**
 * 项目权限判断。
 * 从当前用户项目上下文接口取出权限编码列表，并判断是否包含某个编码。
 * 列表和 Set 都可以传入；编码为空时视为不具备。
 */

/**
 * 从「当前用户项目上下文」接口的 data 中取出权限 code 列表。
 * 无 perms 字段或非数组时返回空数组，调用方按无权限处理。
 * @param {unknown} data 接口 data 载荷
 * @returns {string[]}
 */
export function parseProjectPerms(data) {
  return Array.isArray(data?.perms) ? data.perms : []
}

/**
 * 是否具备指定项目权限。
 * @param {string[]|Set<string>|null|undefined} perms
 * @param {string} code
 * @returns {boolean}
 */
export function hasProjectPerm(perms, code) {
  if (!code) return false
  if (perms instanceof Set) return perms.has(code)
  return Array.isArray(perms) && perms.includes(code)
}
