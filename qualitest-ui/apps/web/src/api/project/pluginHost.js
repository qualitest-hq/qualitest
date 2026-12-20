import request from '@/utils/request'

/**
 * 查询已登记的插件包列表；每行带后端已解析的 hostCompatible / projectMount。
 */
export function listPluginPackages() {
  return request({
    url: '/project/pluginHost/packages',
    method: 'get',
  })
}

/**
 * 上传 zip，在质衡本机解压安装并登记插件包。
 * 字段名 file；关闭防重复提交；超时 60 秒。
 * 只装质衡宿主侧，不装被测机 CLI。
 *
 * @param {File|Blob} file 插件 zip 文件
 */
export function installPluginPackage(file) {
  const form = new FormData()
  form.append('file', file)
  return request({
    url: '/project/pluginHost/install',
    method: 'post',
    data: form,
    timeout: 60000,
    headers: {
      'Content-Type': 'multipart/form-data',
      repeatSubmit: false,
    },
  })
}

/**
 * 卸包候选环境（该插件仍有绑定），供勾选是否卸被测 CLI。
 *
 * @param {string} pluginId 插件标识
 */
export function listPluginUninstallCandidates(pluginId) {
  return request({
    url: '/project/pluginHost/uninstall-candidates',
    method: 'get',
    params: { pluginId },
  })
}

/**
 * 卸载已登记插件包：清图上残留、软删挂载/绑定与登记，可选对勾选环境卸被测 CLI。
 *
 * @param {string} pluginId 插件标识
 * @param {Array<string|number>} [uninstallCliEnvIds] 要卸 CLI 的环境 id
 */
export function uninstallPluginPackage(pluginId, uninstallCliEnvIds = []) {
  return request({
    url: '/project/pluginHost/uninstall',
    method: 'post',
    data: {
      pluginId,
      uninstallCliEnvIds: Array.isArray(uninstallCliEnvIds) ? uninstallCliEnvIds : [],
    },
    timeout: 120000,
  })
}

/**
 * 手动再跑插件发现（扫描插件目录并 upsert 登记表）。
 */
export function discoverPluginPackages() {
  return request({
    url: '/project/pluginHost/discover',
    method: 'post',
  })
}

/**
 * 在指定环境启用插件。
 *
 * @param {string|number} envId 环境 ID
 * @param {{ pluginId: string, configJson?: string }} data 启用参数
 */
export function enableEnvPlugin(envId, data) {
  return request({
    url: `/project/pluginHost/env/${envId}/enable`,
    method: 'post',
    data,
  })
}

/**
 * 在指定环境停用插件。
 *
 * @param {string|number} envId 环境 ID
 * @param {{ pluginId: string }} data 停用参数
 */
export function disableEnvPlugin(envId, data) {
  return request({
    url: `/project/pluginHost/env/${envId}/disable`,
    method: 'post',
    data,
  })
}

/**
 * 查询某环境下的插件 UI 投影。
 * 含已启用包的顶栏徽章 / 横幅 / 调色板节点，以及各登记包的环境页行。
 *
 * @param {string|number} envId 环境 ID
 */
export function getEnvPluginUi(envId) {
  return request({
    url: `/project/pluginHost/env/${envId}/ui`,
    method: 'get',
  })
}

/**
 * 拉取宿主级插件 UI 目录（不绑某个环境）。
 * 返回已登记且宿主兼容的各包调色板节点；
 * 模板画布没有场景环境 id 时，用它判断 pluginAction 是否应显示「插件不可用」。
 */
export function getPluginUiCatalog() {
  return request({
    url: '/project/pluginHost/uiCatalog',
    method: 'get',
  })
}

/**
 * 保存项目对某插件的挂载配置。
 *
 * @param {string|number} projectId 项目 ID
 * @param {{ pluginId: string, bindAlias?: string, storeKeys?: string[], mountJson?: object }} data 挂载内容
 */
export function saveProjectPluginMount(projectId, data) {
  return request({
    url: `/project/pluginHost/project/${projectId}/mount`,
    method: 'put',
    data,
  })
}

/**
 * 列出项目下全部插件挂载。
 *
 * @param {string|number} projectId 项目 ID
 */
export function listProjectPluginMounts(projectId) {
  return request({
    url: `/project/pluginHost/project/${projectId}/mounts`,
    method: 'get',
  })
}

/**
 * 拼插件 ui 静态资源 URL（同源，由前端带鉴权 fetch）。
 *
 * @param {string} pluginId
 * @param {string} entry 相对路径，如 ui/env-panel.js
 */
export function getEnvPluginUiAssetUrl(pluginId, entry) {
  const rel = String(entry || '').replace(/^\/+/, '')
  return `/project/pluginHost/ui/${encodeURIComponent(pluginId)}/${rel}`
}

/**
 * 在指定环境调用已启用插件的一项能力（如 list、archive.delete、seed.apply）。
 *
 * @param {string|number} envId 环境 ID
 * @param {{ pluginId: string, capability: string, args?: Record<string, unknown>, runId?: string|number }} data 调用参数
 */
export function invokeEnvPlugin(envId, data) {
  return request({
    url: `/project/pluginHost/env/${envId}/invoke`,
    method: 'post',
    data,
  })
}

/**
 * 探活当前环境执行代理。
 *
 * @param {string|number} envId 环境 ID
 */
export function pingSutPushAgent(envId) {
  return request({
    url: `/project/pluginHost/env/${envId}/sut-push/ping`,
    method: 'get',
  })
}

/**
 * 对照指定环境中某个插件的包版本和被测端 CLI 探活版本。
 * 只读取版本，不执行插件能力。插件未启用时也可以检查。
 * 返回对照状态、包版本、CLI 版本、通道种类、升级方式、可推送制品，以及配置或挂载提示。
 * 请求超时 60 秒，给被测端或执行代理探活留出等待时间。
 * 插件标识会编码后放入路径，避免标识中的特殊字符破坏地址。
 *
 * @param {string|number} envId 环境标识
 * @param {string} pluginId 插件标识
 */
export function checkPluginCliVersion(envId, pluginId) {
  return request({
    url: `/project/pluginHost/env/${envId}/plugins/${encodeURIComponent(pluginId)}/cli-version`,
    method: 'get',
    timeout: 60000,
  })
}

/**
 * 经执行代理推送安装业务 CLI（如 sdap）。
 *
 * @param {string|number} envId 环境 ID
 * @param {{ productId?: string, artifactPublicBaseUrl?: string }} [data]
 */
export function sutPushInstall(envId, data = {}) {
  return request({
    url: `/project/pluginHost/env/${envId}/sut-push/install`,
    method: 'post',
    data,
    timeout: 360000,
  })
}

/**
 * 经执行代理写入被测机 bind。
 *
 * @param {string|number} envId 环境 ID
 * @param {{ productId?: string, bindAlias?: string, body?: object }} [data]
 */
export function sutPushBind(envId, data = {}) {
  return request({
    url: `/project/pluginHost/env/${envId}/sut-push/bind`,
    method: 'post',
    data,
    timeout: 60000,
  })
}
