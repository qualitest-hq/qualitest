/**
 * HTTP 请求测值四桶工具。
 *
 * 四个部位：headers（请求头）、query、path、body（正文或表单字段）。
 * 接口资产写在 testValueConfig.request；流程图 HTTP 节点写在 data.requestValue。
 * 调试台用接口测值；跑流读节点测值（节点未写时回落接口测值）。
 * body.mode 决定是否发出正文；叠测值时不改 mode。
 */

/** 四桶字段名 */
export const REQUEST_VALUE_KEYS = ['headers', 'query', 'path', 'body'] as const
export type RequestValueBucket = (typeof REQUEST_VALUE_KEYS)[number]

/** 一份完整请求测值 */
export interface RequestValue {
  /** 请求头：header 名 → 值 */
  headers?: Record<string, unknown>
  /** Query：参数名 → 值 */
  query?: Record<string, unknown>
  /** Path：路径变量名 → 值 */
  path?: Record<string, unknown>
  /** 正文：JSON 对象/字符串，或 form/urlencoded 字段名→值 */
  body?: unknown
}

/** 节点 data 上存放整份测值的字段名 */
export const NODE_REQUEST_VALUE_KEY = 'requestValue'

function asObject(v: unknown): Record<string, unknown> | null {
  return v && typeof v === 'object' && !Array.isArray(v) ? (v as Record<string, unknown>) : null
}

/** 桶内容是否有有效值 */
function bucketNonEmpty(v: unknown): boolean {
  if (v == null) return false
  if (typeof v === 'string') return v.trim().length > 0
  if (Array.isArray(v)) return v.length > 0
  if (typeof v === 'object') return Object.keys(v as object).length > 0
  return true
}

/** 四桶是否皆空 */
export function isRequestValueEmpty(rv: RequestValue | null | undefined): boolean {
  if (!rv) return true
  return !REQUEST_VALUE_KEYS.some((k) => bucketNonEmpty(rv[k]))
}

/** 只拷贝非空四桶 */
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

/**
 * 从请求结构按部位收集已声明参数名。
 * 用于把写在测值根上的杂项抬进正确桶。
 */
export function indexParamNames(requestConfig: Record<string, unknown> | null | undefined) {
  const headers = new Set<string>()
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
  if (!requestConfig) return { headers, query, path, bodyFields }
  collect(requestConfig.declaredHeaders, headers)
  collect(requestConfig.queryParams, query)
  collect(requestConfig.pathParams, path)
  const body = asObject(requestConfig.body)
  if (body) {
    collect(body.formData, bodyFields)
    collect(body.urlencoded, bodyFields)
  }
  return { headers, query, path, bodyFields }
}

/**
 * 规范化四桶。
 * 已在四桶内的字段保留；写在根上的杂项按结构参数名抬进 headers/query/path，
 * 结构认不出的抬进 body。
 */
export function normalizeRequestValue(
  raw: Record<string, unknown> | null | undefined,
  requestConfig?: Record<string, unknown> | null,
): RequestValue {
  if (!raw || typeof raw !== 'object') return {}
  const out = copyRequestValue(raw as RequestValue)
  const idx = indexParamNames(requestConfig || null)
  const headers: Record<string, unknown> = { ...(out.headers || {}) }
  const query: Record<string, unknown> = { ...(out.query || {}) }
  const path: Record<string, unknown> = { ...(out.path || {}) }
  const bodyFields: Record<string, unknown> = {}
  for (const [key, val] of Object.entries(raw)) {
    if (REQUEST_VALUE_KEYS.includes(key as RequestValueBucket)) continue
    const n = String(key || '').trim()
    if (!n) continue
    if (idx.headers.has(n)) headers[n] = val
    else if (idx.query.has(n)) query[n] = val
    else if (idx.path.has(n)) path[n] = val
    else bodyFields[n] = val
  }
  if (Object.keys(headers).length) out.headers = headers
  else delete out.headers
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

/** 从接口 testValueConfig.request 解析四桶 */
export function fromTestValueRequest(
  testValueConfig: unknown,
  requestConfig?: Record<string, unknown> | null,
): RequestValue {
  const root = asObject(typeof testValueConfig === 'string' ? safeParse(testValueConfig) : testValueConfig)
  const request = asObject(root?.request)
  if (!request) return {}
  return normalizeRequestValue(request, requestConfig)
}

function safeParse(text: string) {
  try {
    return JSON.parse(text)
  } catch {
    return null
  }
}

/**
 * 合并两份测值：以 base 为底。
 * headers/query/path 按键覆盖；body 只要 overlay 带了就整段替换。
 */
export function mergeRequestValues(base: RequestValue, overlay: RequestValue): RequestValue {
  const out = copyRequestValue(base)
  if (overlay.headers) out.headers = { ...(out.headers || {}), ...overlay.headers }
  if (overlay.query) out.query = { ...(out.query || {}), ...overlay.query }
  if (overlay.path) out.path = { ...(out.path || {}), ...overlay.path }
  if (overlay.body !== undefined) out.body = overlay.body
  return out
}

/**
 * 从节点 data.requestValue 取测值。
 * 未写该字段返回空对象；有 requestConfig 时用于抬顶层杂项。
 */
export function fromNodeData(
  nodeData: Record<string, unknown> | null | undefined,
  _apiTestValueConfig?: unknown,
  requestConfig?: Record<string, unknown> | null,
): RequestValue {
  if (!nodeData) return {}
  const rv = asObject(nodeData[NODE_REQUEST_VALUE_KEY])
  if (!rv) return {}
  return normalizeRequestValue(rv, requestConfig)
}

/** 落盘用：四桶皆空返回 null（节点不写测值字段） */
export function toPersistRequestValue(rv: RequestValue | null | undefined): RequestValue | null {
  const copy = copyRequestValue(rv)
  return isRequestValueEmpty(copy) ? null : copy
}
