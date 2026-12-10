/**
 * HTTP 请求测值工具。
 * 接口资产写在 request_value 列；流程图 HTTP 节点写在 data.requestValue。
 */

/** 测值桶字段名（与节点 data.requestValue 同形） */
export const REQUEST_VALUE_KEYS = ['headers', 'cookies', 'auth', 'query', 'path', 'body'] as const
export type RequestValueBucket = (typeof REQUEST_VALUE_KEYS)[number]

/** 一份完整请求测值 */
export interface RequestValue {
  headers?: Record<string, unknown>
  cookies?: Record<string, unknown>
  auth?: Record<string, unknown>
  query?: Record<string, unknown>
  path?: Record<string, unknown>
  body?: unknown
}

export const NODE_REQUEST_VALUE_KEY = 'requestValue'

function asObject(v: unknown): Record<string, unknown> | null {
  return v && typeof v === 'object' && !Array.isArray(v) ? (v as Record<string, unknown>) : null
}

function bucketNonEmpty(v: unknown): boolean {
  if (v == null) return false
  if (typeof v === 'string') return v.trim().length > 0
  if (Array.isArray(v)) return v.length > 0
  if (typeof v === 'object') return Object.keys(v as object).length > 0
  return true
}

export function isRequestValueEmpty(rv: RequestValue | null | undefined): boolean {
  if (!rv) return true
  return !REQUEST_VALUE_KEYS.some((k) => bucketNonEmpty(rv[k]))
}

export function copyRequestValue(rv: RequestValue | null | undefined): RequestValue {
  const out: RequestValue = {}
  if (!rv) return out
  for (const k of REQUEST_VALUE_KEYS) {
    if (bucketNonEmpty(rv[k])) {
      try {
        out[k] = JSON.parse(JSON.stringify(rv[k])) as never
      } catch {
        out[k] = rv[k] as never
      }
    }
  }
  return out
}

export function indexParamNames(requestConfig: Record<string, unknown> | null | undefined) {
  const headers = new Set<string>()
  const cookies = new Set<string>()
  const query = new Set<string>()
  const path = new Set<string>()
  const bodyFields = new Set<string>()
  const collect = (arr: unknown, set: Set<string>) => {
    if (!Array.isArray(arr)) return
    for (const row of arr) {
      const o = asObject(row)
      const name = o ? String(o.name || '').trim() : ''
      if (name) set.add(name)
    }
  }
  if (!requestConfig) return { headers, cookies, query, path, bodyFields }
  collect(requestConfig.headerParams, headers)
  collect(requestConfig.cookieParams, cookies)
  collect(requestConfig.queryParams, query)
  collect(requestConfig.pathParams, path)
  const body = asObject(requestConfig.body)
  if (body) {
    collect(body.formData, bodyFields)
    collect(body.urlencoded, bodyFields)
  }
  return { headers, cookies, query, path, bodyFields }
}

export function normalizeRequestValue(
  raw: Record<string, unknown> | null | undefined,
  requestConfig?: Record<string, unknown> | null,
): RequestValue {
  if (!raw || typeof raw !== 'object') return {}
  const out = copyRequestValue(raw as RequestValue)
  const idx = indexParamNames(requestConfig || null)
  const headers: Record<string, unknown> = { ...(out.headers || {}) }
  const cookies: Record<string, unknown> = { ...(out.cookies || {}) }
  const query: Record<string, unknown> = { ...(out.query || {}) }
  const path: Record<string, unknown> = { ...(out.path || {}) }
  const bodyFields: Record<string, unknown> = {}
  for (const [key, val] of Object.entries(raw)) {
    if (REQUEST_VALUE_KEYS.includes(key as RequestValueBucket)) continue
    const n = String(key || '').trim()
    if (!n) continue
    if (idx.headers.has(n)) headers[n] = val
    else if (idx.cookies.has(n)) cookies[n] = val
    else if (idx.query.has(n)) query[n] = val
    else if (idx.path.has(n)) path[n] = val
    else bodyFields[n] = val
  }
  if (Object.keys(headers).length) out.headers = headers
  else delete out.headers
  if (Object.keys(cookies).length) out.cookies = cookies
  else delete out.cookies
  if (Object.keys(query).length) out.query = query
  else delete out.query
  if (Object.keys(path).length) out.path = path
  else delete out.path
  if (Object.keys(bodyFields).length) {
    if (out.body && typeof out.body === 'object' && !Array.isArray(out.body)) {
      out.body = { ...(out.body as Record<string, unknown>), ...bodyFields }
    } else if (out.body == null) {
      out.body = bodyFields
    }
  }
  return out
}

/** 从接口 request_value 列解析测值 */
export function fromApiRequestValue(
  requestValue: unknown,
  requestConfig?: Record<string, unknown> | null,
): RequestValue {
  const root = asObject(typeof requestValue === 'string' ? safeParse(requestValue) : requestValue)
  if (!root) return {}
  const legacy = asObject(root.request)
  if (legacy) return normalizeRequestValue(legacy, requestConfig)
  return normalizeRequestValue(root, requestConfig)
}

function safeParse(text: string) {
  try {
    return JSON.parse(text)
  } catch {
    return null
  }
}

export function mergeRequestValues(base: RequestValue, overlay: RequestValue): RequestValue {
  const out = copyRequestValue(base)
  if (overlay.headers) out.headers = { ...(out.headers || {}), ...overlay.headers }
  if (overlay.cookies) out.cookies = { ...(out.cookies || {}), ...overlay.cookies }
  if (overlay.auth) out.auth = { ...(out.auth || {}), ...overlay.auth }
  if (overlay.query) out.query = { ...(out.query || {}), ...overlay.query }
  if (overlay.path) out.path = { ...(out.path || {}), ...overlay.path }
  if (overlay.body !== undefined) out.body = overlay.body
  return out
}

export function fromNodeData(
  nodeData: Record<string, unknown> | null | undefined,
  _apiRequestValue?: unknown,
  requestConfig?: Record<string, unknown> | null,
): RequestValue {
  if (!nodeData) return {}
  const rv = asObject(nodeData[NODE_REQUEST_VALUE_KEY])
  if (!rv) return {}
  return normalizeRequestValue(rv, requestConfig)
}

export function toPersistRequestValue(rv: RequestValue | null | undefined): RequestValue | null {
  const copy = copyRequestValue(rv)
  return isRequestValueEmpty(copy) ? null : copy
}