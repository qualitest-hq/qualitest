/**
 * 预制接口与请求/响应工作台之间的适配（对象草稿，不依赖项目主键）。
 * 负责：预制接口 ↔ 工作台详情形状互转、请求鉴权（requestValue.auth）补丁、响应配置编辑文本。
 * 结构与测值分仓：打开时把 requestValue / responseValue 叠进结构副本供编辑；
 * 保存时从结构上拆出测值直写 requestValue / responseValue，结构不带参数值与示例。
 */

import { applyRequestValueToStructure } from '../../testProject/utils/applyRequestValueToStructure'
import { parseFlexibleJson } from '../../testProject/utils/apiDetailRequestWorkbench'
import {
  copyRequestValue,
  fromApiRequestValue,
  toPersistRequestValue,
} from '../../testProject/utils/requestValue'
import {
  buildRequestValueFromDraft,
  structureRequestConfigForAsset,
} from '../../testFlow/utils/httpWorkbenchUtils'

/** 工作台可编辑的测值桶；其余桶（cookies、auth）保存时原样保留 */
const WORKBENCH_REQUEST_BUCKETS = ['headers', 'query', 'path', 'body']

/** 把 JSON 字符串或对象解析成对象；失败返回 fallback */
export function parsePersistJsonColumn(raw, fallback = {}) {
  const parsed = parseFlexibleJson(raw)
  if (parsed && typeof parsed === 'object') return parsed
  return fallback
}

function cloneJson(value) {
  if (value == null) return value
  const parsed = parseFlexibleJson(value)
  const source = parsed && typeof parsed === 'object' ? parsed : value
  try {
    return JSON.parse(JSON.stringify(source))
  } catch {
    return source
  }
}

/** 预制口 responseConfig 副本：按 response id 把 responseValue.examples 填回 example，供编辑。 */
export function prefabResponseConfigForEdit(api) {
  const responseConfig = cloneJson(api?.responseConfig) || { responses: [] }
  const examples = parseFlexibleJson(api?.responseValue)?.examples
  const list = Array.isArray(responseConfig.responses) ? responseConfig.responses : []
  if (examples && typeof examples === 'object') {
    for (const entry of list) {
      if (!entry || typeof entry !== 'object' || entry.example != null) continue
      const id = entry.id != null ? String(entry.id).trim() : ''
      if (id && examples[id] != null) entry.example = cloneJson(examples[id])
    }
  }
  return responseConfig
}

/**
 * 把预制口已存的测值填进定义副本，供工作台编辑。
 * 只改副本，不改模板模型。
 */
function overlayPrefabForEdit(api) {
  const requestConfig = cloneJson(api.requestConfig) || {}
  applyRequestValueToStructure(requestConfig, fromApiRequestValue(api.requestValue, requestConfig))
  return { requestConfig, responseConfig: prefabResponseConfigForEdit(api) }
}

/** 预制接口对象转成工作台用的 apiDetail 形状（不造假主键） */
export function prefabToWorkbenchDetail(api) {
  if (!api || typeof api !== 'object') {
    return {
      apiPath: '',
      requestConfig: null,
      headers: {},
      cookies: {},
      preRequestScript: '',
      postRequestScript: '',
    }
  }
  const overlaid = overlayPrefabForEdit(api)
  return {
    apiName: api.apiName ?? '',
    apiPath: api.apiPath ?? '',
    apiGroup: api.apiGroup ?? '',
    apiDescription: api.apiDescription ?? '',
    protocolType: api.protocolType ?? 'http',
    apiStatus: api.apiStatus ?? 'normal',
    requestConfig: overlaid.requestConfig,
    headers: api.headers ?? {},
    cookies: api.cookies ?? {},
    responseConfig: overlaid.responseConfig,
    preRequestScript: api.preRequestScript ?? '',
    postRequestScript: api.postRequestScript ?? '',
    requestValue: api.requestValue ?? {},
    responseValue: api.responseValue ?? {},
  }
}

/**
 * 从工作台 requestConfig（参数行带值）拆出结构与测值。
 * headers / query / path / body 以工作台为准整桶替换；cookies、auth 等其它桶沿用 prevRequestValue。
 * @returns {{ requestConfig: object, requestValue: object | null }}
 */
export function peelPrefabRequestConfig(requestConfig, prevRequestValue) {
  const rc = cloneJson(requestConfig) || {}
  const fromRows = buildRequestValueFromDraft({ requestConfig: rc, headerRows: [], cookieRows: [] })
  const next = copyRequestValue(fromApiRequestValue(prevRequestValue, rc))
  for (const bucket of WORKBENCH_REQUEST_BUCKETS) {
    if (fromRows[bucket] !== undefined) next[bucket] = fromRows[bucket]
    else delete next[bucket]
  }
  return {
    requestConfig: structureRequestConfigForAsset(rc),
    requestValue: toPersistRequestValue(next),
  }
}

/**
 * 从响应配置（条目上带 example）拆出结构与 responseValue.examples（键 = response id）。
 * 无 id 的条目无法落进 examples，example 留在原处。
 * @returns {{ responseConfig: object, responseValue: object | null }}
 */
export function peelPrefabResponseConfig(responseConfig, prevResponseValue) {
  const rc = cloneJson(responseConfig) || {}
  const list = Array.isArray(rc.responses) ? rc.responses : []
  const examples = {}
  for (const entry of list) {
    if (!entry || typeof entry !== 'object' || !Object.prototype.hasOwnProperty.call(entry, 'example')) continue
    const id = entry.id != null ? String(entry.id).trim() : ''
    if (!id) continue
    if (entry.example != null) examples[id] = cloneJson(entry.example)
    delete entry.example
  }
  const prev = parseFlexibleJson(prevResponseValue)
  const base = prev && typeof prev === 'object' && !Array.isArray(prev) ? { ...prev } : {}
  delete base.examples
  if (Object.keys(examples).length) base.examples = examples
  return {
    responseConfig: rc,
    responseValue: Object.keys(base).length ? base : null,
  }
}

/**
 * 把工作台保存结果写回预制接口对象：结构与测值分仓直写。
 * requestConfig / responseConfig 只留声明；参数值、正文、响应示例进 requestValue / responseValue。
 * @returns {{ ok: true, api: object } | { ok: false, error: string }}
 */
export function applyWorkbenchPersistToPrefab(api, persistPart) {
  if (!api || typeof api !== 'object') {
    return { ok: false, error: '预制接口无效' }
  }
  if (!persistPart || typeof persistPart !== 'object') {
    return { ok: false, error: '请求草稿无效' }
  }
  if (persistPart.error) {
    return { ok: false, error: String(persistPart.error) }
  }
  if (persistPart.requestConfig == null) {
    return { ok: false, error: '缺少 requestConfig' }
  }

  const request = peelPrefabRequestConfig(
    parsePersistJsonColumn(persistPart.requestConfig, {}),
    api.requestValue,
  )
  const response = peelPrefabResponseConfig(
    persistPart.responseConfig != null
      ? parsePersistJsonColumn(persistPart.responseConfig, {})
      : prefabResponseConfigForEdit(api),
    api.responseValue,
  )
  return {
    ok: true,
    api: {
      ...api,
      apiPath: persistPart.apiPath != null ? String(persistPart.apiPath) : api.apiPath,
      requestConfig: request.requestConfig,
      responseConfig: response.responseConfig,
      requestValue: request.requestValue,
      responseValue: response.responseValue,
      headers: parsePersistJsonColumn(persistPart.headers, {}),
      cookies: parsePersistJsonColumn(persistPart.cookies, {}),
      preRequestScript: persistPart.preRequestScript ?? api.preRequestScript ?? null,
      postRequestScript: persistPart.postRequestScript ?? api.postRequestScript ?? null,
    },
  }
}

/** responseConfig 对象格式化为编辑器里的缩进 JSON 文本 */
export function responseConfigToEditorText(responseConfig) {
  const obj = parseFlexibleJson(responseConfig)
  if (!obj || typeof obj !== 'object') {
    return JSON.stringify({ responses: [] }, null, 2)
  }
  return JSON.stringify(obj, null, 2)
}

/**
 * 编辑器 JSON 文本解析成 responseConfig 对象。
 * @returns {{ ok: true, value: object } | { ok: false, error: string }}
 */
export function parseResponseConfigEditorText(text) {
  const trimmed = String(text || '').trim()
  if (!trimmed) {
    return { ok: true, value: { responses: [] } }
  }
  try {
    const parsed = JSON.parse(trimmed)
    if (!parsed || typeof parsed !== 'object' || Array.isArray(parsed)) {
      return { ok: false, error: '响应配置须为 JSON 对象' }
    }
    return { ok: true, value: parsed }
  } catch (e) {
    return { ok: false, error: String(e?.message || '响应配置 JSON 无效') }
  }
}

/** 读请求鉴权 mode=override 时的自定义头（name / valueTemplate）。 */
export function readAuthOverrideHeader(auth) {
  const cfg = parseFlexibleJson(auth) || {}
  const header = cfg.header && typeof cfg.header === 'object' ? cfg.header : {}
  return {
    headerName: header.name != null && String(header.name).trim()
      ? String(header.name).trim()
      : 'Authorization',
    valueTemplate: header.valueTemplate != null ? String(header.valueTemplate).trim() : '',
  }
}

/** 更新请求鉴权 mode；override 时写入自定义头，其它 mode 清掉头；预制接口不写 authProfileId（端 ID 在勾选进项目时才生成）。 */
export function patchAuthMode(auth, mode, overrideHeader) {
  const prev = parseFlexibleJson(auth) || {}
  const nextMode = String(mode || 'inherit').trim() || 'inherit'
  const next = { ...prev, mode: nextMode }
  if (nextMode === 'override' && overrideHeader) {
    const name = String(overrideHeader.headerName || '').trim() || 'Authorization'
    const valueTemplate = String(overrideHeader.valueTemplate || '').trim()
    next.header = { name, valueTemplate }
  } else if (nextMode !== 'override') {
    delete next.header
  }
  delete next.authProfileId
  return next
}

/**
 * 改写预制接口的 requestValue.auth，返回新接口对象（其它测值桶不动）。
 * @param {object} api 预制接口
 * @param {string} mode none / inherit / override
 * @param {{ headerName?: string, valueTemplate?: string }} [overrideHeader]
 */
export function patchPrefabAuth(api, mode, overrideHeader) {
  const rv = parsePersistJsonColumn(api?.requestValue, {})
  const auth = rv.auth && typeof rv.auth === 'object' ? rv.auth : {}
  return {
    ...api,
    requestValue: { ...rv, auth: patchAuthMode(auth, mode, overrideHeader) },
  }
}
