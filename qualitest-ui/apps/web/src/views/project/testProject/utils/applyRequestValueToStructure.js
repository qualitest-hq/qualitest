/**
 * 把一份试填值填进请求定义，供编辑草稿显示。
 * 试填值按位置分桶：headers、cookies、query、path、body。
 * headers 填进 headerParams，cookies 填进 cookieParams，query、path 填进对应参数行。
 * body 按当前 body.mode 填进行或 json.example。不改 mode。mode 为 none 时不写正文。
 * 只用于打开编辑，不参与写回接口。
 */
import { isRequestValueEmpty } from './requestValue'

/**
 * 把 requestValue 各桶填进 requestConfig 副本。
 * 测值为空时原样返回。会改传入对象上的参数行和 body。
 *
 * @param {object} requestConfig 请求结构
 * @param {object} requestValue 试填值
 * @returns {object} 叠层后的请求配置
 */
export function applyRequestValueToStructure(requestConfig, requestValue) {
  const request = asObject(requestConfig)
  if (!request || isRequestValueEmpty(requestValue)) return requestConfig

  const headers = asObject(requestValue.headers)
  if (headers && Object.keys(headers).length) {
    applyParamDefaultsToArray(ensureParamArray(request, 'headerParams'), headers)
  }
  const cookies = asObject(requestValue.cookies)
  if (cookies && Object.keys(cookies).length) {
    applyParamDefaultsToArray(ensureParamArray(request, 'cookieParams'), cookies)
  }
  const query = asObject(requestValue.query)
  if (query && Object.keys(query).length) {
    applyParamDefaultsToArray(ensureParamArray(request, 'queryParams'), query)
  }
  const path = asObject(requestValue.path)
  if (path && Object.keys(path).length) {
    applyParamDefaultsToArray(ensureParamArray(request, 'pathParams'), path)
  }
  if (Object.prototype.hasOwnProperty.call(requestValue, 'body') && requestValue.body != null) {
    applyBodyBucketToRequest(request, requestValue.body)
  }
  return request
}

function asObject(v) {
  return v && typeof v === 'object' && !Array.isArray(v) ? v : null
}

function ensureObj(parent, key) {
  if (!parent[key] || typeof parent[key] !== 'object' || Array.isArray(parent[key])) {
    parent[key] = {}
  }
  return parent[key]
}

function cloneJson(v) {
  try {
    return JSON.parse(JSON.stringify(v))
  } catch {
    return v
  }
}

function ensureParamArray(parent, key) {
  if (!Array.isArray(parent[key])) {
    parent[key] = []
  }
  return parent[key]
}

function upsertParamRow(rows, name, value) {
  const row = rows.find((r) => r && String(r.name || '').trim() === name)
  if (row) {
    row.value = value
    if (row._enabled === false) row._enabled = true
    return
  }
  rows.push({
    name,
    value,
    type: 'string',
    _enabled: true,
  })
}

function applyParamDefaultsToArray(rows, params) {
  if (!Array.isArray(rows) || !params) return
  for (const [name, value] of Object.entries(params)) {
    const key = String(name || '').trim()
    if (!key) continue
    upsertParamRow(rows, key, value)
  }
}

/** 按 body.mode 把 requestValue.body 测值回填到请求体结构（支持 urlencoded / form-data / text / xml / binary / json）。 */
function applyBodyBucketToRequest(request, bodyValue) {
  const body = ensureObj(request, 'body')
  const mode = String(body.mode || '').toLowerCase()
  if (mode === 'x-www-form-urlencoded' || mode === 'urlencoded') {
    applyBodyObjectToRows(body, 'urlencoded', bodyValue)
    return
  }
  if (mode === 'form-data' || mode === 'multipart/form-data') {
    applyBodyObjectToRows(body, 'formData', bodyValue)
    return
  }
  if (mode === 'text') {
    body.text = typeof bodyValue === 'string' ? bodyValue : String(bodyValue)
    return
  }
  if (mode === 'xml') {
    const raw = typeof bodyValue === 'string' ? bodyValue : String(bodyValue)
    body.xml = raw
    body.text = raw
    return
  }
  if (mode === 'binary') {
    const bin = ensureObj(body, 'binary')
    bin.value = typeof bodyValue === 'string' ? bodyValue : String(bodyValue)
    return
  }
  if (body.mode && body.mode !== 'json' && mode !== 'none') return
  if (mode === 'none') return
  const jsonPart = asObject(body.json) || {}
  jsonPart.example = cloneJson(bodyValue)
  body.json = jsonPart
}

function applyBodyObjectToRows(body, field, bodyValue) {
  if (!bodyValue || typeof bodyValue !== 'object' || Array.isArray(bodyValue)) return
  const rows = ensureParamArray(body, field)
  for (const [rawName, value] of Object.entries(bodyValue)) {
    const name = String(rawName || '').trim()
    if (!name) continue
    upsertParamRow(rows, name, value == null ? '' : value)
  }
}
