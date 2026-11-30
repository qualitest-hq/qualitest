/**
 * 调试台 HTTP 装箱（URL path/query、Cookie 头）。
 * 与跑流 FlowHttpRequestBuilder 对齐：空格用 %20、空 query 不发出、Cookie 合成单头。
 */

/** 参与装箱的 name/value 行（path、query、cookie 共用） */
export interface PackNameValueRow {
  name?: string | null
  value?: unknown
  _enabled?: boolean | null
}

/** 装箱入参 */
export interface PackDebugHttpWireInput {
  /** 环境 baseUrl（已保证带 scheme 亦可；本函数不补 scheme） */
  baseUrl: string
  /** 接口 path，可无前导 / */
  apiPath: string
  pathParams?: PackNameValueRow[] | null
  queryParams?: PackNameValueRow[] | null
  /** 已挑选的普通请求头（不含待合成的 Cookie） */
  headers?: Record<string, string> | null
  cookieRows?: PackNameValueRow[] | null
}

/** 装箱结果 */
export interface PackDebugHttpWireResult {
  fullUrl: string
  headers: Record<string, string>
}

/**
 * path/query 百分号编码：空格为 %20（对齐 encodeURIComponent / 后端 encodePathQuery），
 * 不用表单编码里的 +。
 */
export function encodePathQuery(value: unknown): string {
  return encodeURIComponent(value == null ? '' : String(value))
}

/** 把 cookie 行收成 name=value; …；忽略空名与禁用行 */
export function packCookieHeader(rows: PackNameValueRow[] | null | undefined): string {
  if (!rows || !rows.length) return ''
  const parts: string[] = []
  for (const row of rows) {
    if (row?._enabled === false) continue
    const name = String(row?.name ?? '').trim()
    if (!name) continue
    parts.push(`${name}=${row?.value ?? ''}`)
  }
  return parts.join('; ')
}

/**
 * 组装调试发线 URL 与含 Cookie 的 headers。
 * query 自拼（不用 URLSearchParams），保证空格为 %20。
 */
export function packDebugHttpWire(input: PackDebugHttpWireInput): PackDebugHttpWireResult {
  let path = String(input.apiPath || '').trim()
  if (!path.startsWith('/')) path = `/${path}`

  let urlPath = path
  for (const row of input.pathParams || []) {
    if (row?._enabled === false) continue
    const n = String(row?.name ?? '').trim()
    if (!n) continue
    urlPath = urlPath.split(`{${n}}`).join(encodePathQuery(row?.value ?? ''))
  }

  const pairs: string[] = []
  for (const row of input.queryParams || []) {
    if (row?._enabled === false) continue
    const k = String(row?.name ?? '').trim()
    if (!k) continue
    const v = row?.value ?? ''
    if (String(v).trim() === '') continue
    pairs.push(`${encodePathQuery(k)}=${encodePathQuery(v)}`)
  }
  const qStr = pairs.join('&')
  const base = String(input.baseUrl || '').replace(/\/$/, '')
  const fullUrl = base + urlPath + (qStr ? `?${qStr}` : '')

  const headers: Record<string, string> = { ...(input.headers || {}) }
  const cookieStr = packCookieHeader(input.cookieRows)
  if (cookieStr) {
    headers.Cookie = [headers.Cookie, cookieStr].filter(Boolean).join('; ')
  }

  return { fullUrl, headers }
}
