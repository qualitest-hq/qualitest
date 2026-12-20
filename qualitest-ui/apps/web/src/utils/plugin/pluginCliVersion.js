/**
 * 把环境页版本检查结果转成卡片上的提示样式、摘要和升级引导。
 */

/**
 * 对照状态对应的中文说明。
 * MATCH：探活读到的版本与插件包版本相同。
 * MISMATCH：探活读到的版本与插件包版本不同。
 * UNREACHABLE：CLI 或执行代理没有成功完成探活。
 * VERSION_UNKNOWN：探活成功，但输出里没有可供比对的 version。
 * NO_CLI：当前无法对该插件执行 CLI 探活。
 */
const STATUS_TEXT = {
  MATCH: 'CLI 版本与包版本一致',
  MISMATCH: 'CLI 版本与包版本不一致',
  UNREACHABLE: 'CLI 不可达',
  VERSION_UNKNOWN: 'CLI 可执行，但 ping 输出没有可供比对的 version',
  NO_CLI: '插件未声明 runtime.cli，无法检查 CLI 版本',
}

/**
 * 按对照状态选择提示条样式。
 * 两个版本相同时用成功样式。
 * 两个版本不同时用警告样式。
 * CLI 不可达时用错误样式。
 * 其余状态用普通信息样式。
 */
export function cliVersionAlertType(status) {
  if (status === 'MATCH') return 'success'
  if (status === 'MISMATCH') return 'warning'
  if (status === 'UNREACHABLE') return 'error'
  return 'info'
}

/**
 * 生成版本检查结果的主句。
 * 先写状态说明、包版本和 CLI 版本。CLI 没有回报版本时显示“未回报”。
 * 不可达或无法比对时，如果接口还给出了更具体的原因，就接在主句后面。
 * 检查过程中如果配置或挂载不合格，把这段提示放在主句末尾的括号里。
 */
export function cliVersionSummary(result) {
  if (!result) return ''
  const status = STATUS_TEXT[result.status] || result.message || '版本检查完成'
  const pkg = result.packageVersion || '-'
  const cli = result.cliVersion || '未回报'
  let text = `${status}：包版本 ${pkg}，CLI 版本 ${cli}`
  if ((result.status === 'UNREACHABLE' || result.status === 'VERSION_UNKNOWN') && result.message
      && result.message !== STATUS_TEXT[result.status]) {
    text = `${text}。${result.message}`
  }
  if (result.configWarning) {
    text = `${text}（${result.configWarning}）`
  }
  return text
}

/**
 * 版本不一致时生成升级引导。版本一致、不可达或其他状态不显示引导。
 * 升级方式为推送安装时，引导点击本卡片的推送安装；推送按钮当前不可见时，先提示启用插件。
 * 升级方式为本机安装时，引导在质衡同一台机器上执行插件包里的安装脚本。
 * 升级方式为人工升级且该插件是执行代理时，引导通过部署或人工安装升级执行代理。
 * 其余无法推送的情况，引导在被测机人工安装目标包版本的 CLI。
 *
 * @param {object} result 版本检查接口返回的数据
 * @param {{ pushVisible?: boolean, providesExecChannel?: boolean }} options 当前卡片是否显示推送按钮，以及是否为执行代理插件
 */
export function cliVersionUpgradeGuide(result, options = {}) {
  if (!result || result.status !== 'MISMATCH') return ''
  const target = result.packageVersion ? `登记版本 ${result.packageVersion}` : '登记版本'
  if (result.upgradeMode === 'PUSH') {
    const products = Array.isArray(result.pushProductIds) && result.pushProductIds.length
      ? ` ${result.pushProductIds.join('、')}`
      : ''
    if (options.pushVisible === false) {
      return `请先启用该插件，再点击本卡片的「推送安装${products}」升级到${target}。`
    }
    return `请点击本卡片的「推送安装${products}」，将经执行代理升级到${target}。`
  }
  if (result.upgradeMode === 'LOCAL_INSTALL') {
    return `当前为同机 local-exec，请在质衡同机执行该插件包中的 install.sh（Windows 为 install.ps1），安装与${target}一致的 CLI。`
  }
  if (options.providesExecChannel) {
    return `执行代理请通过 Compose 边车或人工安装，升级到${target}。`
  }
  return `请在被测机人工安装与${target}一致的 CLI。`
}
