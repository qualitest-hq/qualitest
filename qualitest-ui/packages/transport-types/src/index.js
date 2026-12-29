/** 与 Java 转发对齐的稳定错误分类（设计 §10.7） */
export const TransportErrorCode = {
  TIMEOUT: 'TIMEOUT',
  DNS: 'DNS',
  TLS: 'TLS',
  CORS: 'CORS',
  NETWORK: 'NETWORK',
  HTTP: 'HTTP',
  POLICY: 'POLICY',
  FORWARD_NOT_READY: 'FORWARD_NOT_READY',
  UNKNOWN: 'UNKNOWN'
}

/**
 * @param {unknown} err
 * @returns {{ code: string, message: string, corsHint?: boolean }}
 */
export function classifyAxiosOrNetworkError(err) {
  const msg = err && typeof err === 'object' && 'message' in err ? String(err.message) : String(err || '')
  const lower = msg.toLowerCase()

  if (lower.includes('timeout') || lower.includes('timed out')) {
    return {code: TransportErrorCode.TIMEOUT, message: msg}
  }
  if (lower.includes('network error') || lower.includes('err_network')) {
    return {code: TransportErrorCode.NETWORK, message: msg}
  }
  if (lower.includes('cors') || lower.includes('cross-origin') || lower.includes('access-control')) {
    return {code: TransportErrorCode.CORS, message: msg, corsHint: true}
  }
  if (lower.includes('certificate') || lower.includes('ssl') || lower.includes('tls')) {
    return {code: TransportErrorCode.TLS, message: msg}
  }
  if (lower.includes('getaddrinfo') || lower.includes('enotfound') || lower.includes('nxdomain')) {
    return {code: TransportErrorCode.DNS, message: msg}
  }
  return {code: TransportErrorCode.UNKNOWN, message: msg}
}

/**
 * 判断 Content-Type 是否为可预览媒体，并返回规范化 MIME（去掉 charset 等）。
 * 支持 image/*、video/*、audio/*、application/pdf；否则返回 null。
 *
 * @param {string|null|undefined} contentType
 * @returns {string|null}
 */
export function mediaMimeFromContentType(contentType) {
  const mime = String(contentType || '')
    .split(';')[0]
    .trim()
    .toLowerCase()
  if (
    mime.startsWith('image/') ||
    mime.startsWith('video/') ||
    mime.startsWith('audio/') ||
    mime === 'application/pdf'
  ) {
    return mime
  }
  return null
}
