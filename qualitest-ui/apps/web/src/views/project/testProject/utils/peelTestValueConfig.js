/**
 * 接口测值剥离与叠回。
 *
 * 保存时：把结构里的 value / json.example 拆到 testValueConfig.request 四桶
 * （headers/query/path/body），结构只留参数定义与 schema。
 * 打开/调试时：把四桶叠回结构行上的 value 与 body.json.example，供工作台编辑。
 * 叠回不修改 body.mode：mode=none 时不发正文。
 */
import { parseFlexibleJson } from './apiDetailRequestWorkbench'
import {
  fromTestValueRequest,
  normalizeRequestValue,
  isRequestValueEmpty,
} from './requestValue'

/**
 * 从 request/response 结构抽出测值，合并进已有 testValueConfig，返回三份对象。
 */
export function peelTestValuesFromStructure(requestConfig, responseConfig, existingTestValue) {
  const testRoot = asObject(parseFlexibleJson(existingTestValue)) || {}
  let testRequest = ensureObj(testRoot, 'request')
  testRoot.request = normalizeRequestValue(testRequest, asObject(parseFlexibleJson(requestConfig)))
  testRequest = testRoot.request
  const testResponse = ensureObj(testRoot, 'response')

  const request = asObject(parseFlexibleJson(requestConfig)) || {}
  peelRequest(request, testRequest)

  const response = asObject(parseFlexibleJson(responseConfig)) || {}
  peelResponse(response, testResponse)

  return {
    requestConfig: request,
    responseConfig: response,
    testValueConfig: testRoot,
  }
}

/**
 * 把接口 testValueConfig.request 四桶叠回 requestConfig（就地改结构行 value / example）。
 */
export function applyTestValuesToStructure(requestConfig, testValueConfig) {
  const request = asObject(requestConfig)
  if (!request) return requestConfig
  const rv = fromTestValueRequest(testValueConfig, request)
  return applyRequestValueToStructure(request, rv)
}

/**
 * 把任意四桶测值叠回请求结构（就地）。
 * headers→declaredHeaders；query/path→对应参数行；body 按 mode 写行或 json.example。
 * 不改 mode。
 */
export function applyRequestValueToStructure(requestConfig, requestValue) {
  const request = asObject(requestConfig)
  if (!request || isRequestValueEmpty(requestValue)) return requestConfig

  const headers = asObject(requestValue.headers)
  if (headers && Object.keys(headers).length) {
    applyParamDefaultsToArray(ensureParamArray(request, 'declaredHeaders'), headers)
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

/** 非数组普通对象，否则 null */
function asObject(v) {
  return v && typeof v === 'object' && !Array.isArray(v) ? v : null
}

function ensureObj(parent, key) {
  if (!parent[key] || typeof parent[key] !== 'object' || Array.isArray(parent[key])) {
    parent[key] = {}
  }
  return parent[key]
}

/**
 * 就地剥离请求测值到四桶。
 * 有 json.example 写入 body 且 mode 为空/none 时写妥 mode=json。
 */
function peelRequest(request, testRequest) {
  const headers = {}
  const query = {}
  const path = {}
  peelParamArray(request.declaredHeaders, headers)
  peelParamArray(request.queryParams, query)
  peelParamArray(request.pathParams, path)
  if (Object.keys(headers).length) testRequest.headers = { ...(asObject(testRequest.headers) || {}), ...headers }
  else if (asObject(testRequest.headers) && !Object.keys(testRequest.headers).length) delete testRequest.headers
  if (Object.keys(query).length) testRequest.query = { ...(asObject(testRequest.query) || {}), ...query }
  if (Object.keys(path).length) testRequest.path = { ...(asObject(testRequest.path) || {}), ...path }

  const body = asObject(request.body)
  if (body) {
    const bodyFields = {}
    peelParamArray(body.formData, bodyFields)
    peelParamArray(body.urlencoded, bodyFields)
    const jsonPart = asObject(body.json)
    if (jsonPart && jsonPart.example != null) {
      testRequest.body = cloneJson(jsonPart.example)
      delete jsonPart.example
      if (!body.mode || body.mode === 'none') {
        body.mode = 'json'
      }
    }
    if (Object.keys(bodyFields).length) {
      if (testRequest.body && typeof testRequest.body === 'object' && !Array.isArray(testRequest.body)) {
        testRequest.body = { ...testRequest.body, ...bodyFields }
      } else if (testRequest.body == null) {
        testRequest.body = bodyFields
      }
    }
  }

  if (asObject(testRequest.headers) && !Object.keys(testRequest.headers).length) delete testRequest.headers
  if (asObject(testRequest.query) && !Object.keys(testRequest.query).length) delete testRequest.query
  if (asObject(testRequest.path) && !Object.keys(testRequest.path).length) delete testRequest.path
}

/** 有 id 的响应条目：example 写入 examplesById，并从结构删除 */
function peelResponse(response, testResponse) {
  const examplesById = ensureObj(testResponse, 'examplesById')
  const list = Array.isArray(response.responses) ? response.responses : []
  for (const entry of list) {
    if (!entry || typeof entry !== 'object') continue
    const id = entry.id != null ? String(entry.id).trim() : ''
    if (id && entry.example != null) {
      examplesById[id] = cloneJson(entry.example)
      delete entry.example
    }
  }
  if (!Object.keys(examplesById).length) {
    delete testResponse.examplesById
  }
}

/** 非空 value 写入目标桶，并从参数行删除 value */
function peelParamArray(arr, bucket) {
  if (!Array.isArray(arr) || !bucket) return
  for (const row of arr) {
    if (!row || typeof row !== 'object') continue
    const name = String(row.name || '').trim()
    if (!name || row.value == null) continue
    const value = typeof row.value === 'string' ? row.value : JSON.stringify(row.value)
    if (String(value).trim()) {
      bucket[name] = row.value
    }
    delete row.value
  }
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

/** 按 name→value 写入参数行；无行则追加并启用 */
function applyParamDefaultsToArray(rows, params) {
  if (!Array.isArray(rows) || !params) return
  for (const [name, value] of Object.entries(params)) {
    const key = String(name || '').trim()
    if (!key) continue
    upsertParamRow(rows, key, value)
  }
}

/**
 * 叠正文测值：urlencoded/form-data 写对应行；其它写入 json.example。
 * mode=none 时不写入、也不升格为 json。
 */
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
  // 不升格 mode；none 不写；其它非 json 模式也不往 json.example 写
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
