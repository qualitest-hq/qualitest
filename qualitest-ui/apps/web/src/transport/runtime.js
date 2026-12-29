/**
 * 当前 HTTP 传输模式
 * - browser-java-forward：调试走同源 Java 转发（需后端）
 * - browser：默认 Web（治理走 Vite 代理 + axios）
 */

/** @typedef {'browser' | 'browser-java-forward'} HttpTransportMode */

/**
 * @param {HttpTransportMode} [override] 页面运行时覆盖（Web 调试页切换）
 * @returns {HttpTransportMode}
 */
export function getHttpTransportMode(override) {
  if (override === 'browser' || override === 'browser-java-forward') {
    return override
  }
  const v = import.meta.env.VITE_QUALITEST_HTTP_TRANSPORT
  if (v === 'browser-java-forward') {
    return 'browser-java-forward'
  }
  return 'browser'
}

/** Web 端是否可展示调试传输模式切换 */
export function isWebDebugTransportSwitchable() {
  return true
}

/**
 * Java 转发接口是否已配置（不探测网络）
 * @returns {{ available: boolean, forwardPath?: string, reason?: string }}
 */
export function getHttpForwardAvailability() {
  const forwardPath = import.meta.env.VITE_HTTP_FORWARD_API
  if (!forwardPath || String(forwardPath).trim() === '') {
    return {available: false, reason: '未配置 VITE_HTTP_FORWARD_API'}
  }
  return {available: true, forwardPath: String(forwardPath).trim()}
}
