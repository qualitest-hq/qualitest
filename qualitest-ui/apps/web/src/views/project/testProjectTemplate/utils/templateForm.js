/**
 * 项目模板表单工具：解析、校验并组装提交体。
 * 端鉴权 authProfiles 至少 1 行、可多行：路径前缀、托管头名称与值模板、业务响应约定；
 * 多行时每行必须填端名称，单行且名称为空时提交时用模板名。
 * 托管头可留空；勾选进项目时若仍缺头，再由登录流 extracts 或 credential 捷径派生。
 * 另覆盖预制接口、素材、环境、测试流、预制插件挂载（pluginId + mountJson）的解析与校验。
 */

import {
  conventionFieldsFromRaw,
  conventionFieldsToObject,
  formatAuthModeLabel,
  joinPathLines,
  parseJsonMaybe,
  splitPathLines,
  validatePathPrefixText,
} from '../../testProject/utils/projectAuthProfiles'
import { HTTP_METHODS } from '../../testProject/utils/httpMethodMeta'
import { ensureTemplateApiIds, newTemplateApiId } from './templateApiId'
import { normalizeTemplateAssets, persistEnvVariableEntries } from './templateParamUtils'
import { LOGIN_FLOW_NODE_LAYOUT, LOGIN_FLOW_EDGES, hydrateTemplateFlowsGraphs } from './templateCanvasHydrate'
import { synthesizeTemplateApiCatalog } from './synthesizeTemplateApiTree'

/** 请求鉴权合法 mode */
export const AUTH_MODES = ['none', 'inherit', 'override']

/** 深拷贝 JSON 可序列化对象，避免表单与提交互相污染。 */
function cloneJson(value) {
  return JSON.parse(JSON.stringify(value))
}

/** 读模板 authProfiles 为对象数组；空或非数组返回 []。 */
function listAuthProfileObjects(authProfiles) {
  const list = parseJsonMaybe(authProfiles)
  if (!Array.isArray(list)) return []
  return list.filter((p) => p && typeof p === 'object' && !Array.isArray(p))
}

/** 汇总全部端的路径前缀（保序去重）。 */
function listPathPrefixes(authProfiles) {
  const seen = new Set()
  const out = []
  for (const p of listAuthProfileObjects(authProfiles)) {
    const prefixes = Array.isArray(p.match?.pathPrefix) ? p.match.pathPrefix : []
    for (const raw of prefixes) {
      const s = String(raw || '').trim()
      if (!s || seen.has(s)) continue
      seen.add(s)
      out.push(s)
    }
  }
  return out
}

/** 空端鉴权表单块（新建模板默认一行）。 */
export function emptyTemplateAuthProfileForm() {
  return {
    name: '',
    pathPrefixText: '',
    headerName: '',
    headerValueTemplate: '',
    ...conventionFieldsFromRaw(null),
  }
}

/** 单条 authProfiles 对象 → 表单行。 */
function authProfileObjectToForm(p) {
  if (!p || typeof p !== 'object') return emptyTemplateAuthProfileForm()
  const form = {
    name: p.name != null ? String(p.name) : '',
    pathPrefixText: joinPathLines(p.match?.pathPrefix),
    headerName: p.headerName != null ? String(p.headerName) : '',
    headerValueTemplate: p.headerValueTemplate != null ? String(p.headerValueTemplate) : '',
    ...conventionFieldsFromRaw(p.responseConvention),
  }
  if (p.credential && typeof p.credential === 'object') {
    form.credential = cloneJson(p.credential)
  }
  return form
}

/**
 * 模板 authProfiles 数组 → 端鉴权表单行数组。
 * credential 捷径不在界面编辑，有则原样挂在表单上随提交带回。
 */
export function authProfilesToForm(authProfiles) {
  const list = listAuthProfileObjects(authProfiles).map(authProfileObjectToForm)
  return list.length ? list : [emptyTemplateAuthProfileForm()]
}

/**
 * 单行表单 → 一条 authProfiles 对象。
 * 路径前缀禁止单独 "/"；托管头名称与值模板须同时填写或同时留空。
 */
function formRowToAuthProfile(src, templateName = '', requireName = false) {
  const row = src || emptyTemplateAuthProfileForm()
  const prefixErr = validatePathPrefixText(row.pathPrefixText)
  if (prefixErr) throw new Error(prefixErr)
  const headerName = String(row.headerName || '').trim()
  const headerValueTemplate = String(row.headerValueTemplate || '').trim()
  if (!!headerName !== !!headerValueTemplate) {
    throw new Error('托管头名称与托管头值模板须同时填写或同时留空')
  }
  const profile = {}
  const name = String(row.name || '').trim() || (!requireName ? String(templateName || '').trim() : '')
  if (requireName && !name) {
    throw new Error('多端时每条须填写端名称')
  }
  if (name) profile.name = name
  const prefixes = splitPathLines(row.pathPrefixText)
  if (prefixes.length) profile.match = { pathPrefix: prefixes }
  if (headerName) {
    profile.headerName = headerName
    profile.headerValueTemplate = headerValueTemplate
  }
  profile.responseConvention = conventionFieldsToObject(row)
  if (row.credential && typeof row.credential === 'object') {
    profile.credential = cloneJson(row.credential)
  }
  return profile
}

/**
 * 端鉴权表单行数组 → authProfiles 数组（至少 1 条；多行时每行强制端名称）。
 * @param {object[]} rows 表单行数组
 * @param {string} templateName 仅一行且端名称缺省时用作 name
 */
export function formToAuthProfiles(rows, templateName = '') {
  const list = Array.isArray(rows) ? rows : []
  if (!list.length) {
    throw new Error('须至少配置一个端')
  }
  const requireName = list.length > 1
  return list.map((row) => formRowToAuthProfile(row, templateName, requireName))
}

/**
 * 新建一条预制接口的默认结构（带新合成 id）。
 * 默认 POST + requestValue.auth.mode=none（登录口免登常见默认）。
 */
export function emptyPrefabricatedApi() {
  return {
    testProjectApiId: newTemplateApiId(),
    apiName: '',
    apiPath: '',
    apiGroup: '',
    protocolType: 'http',
    apiStatus: 'normal',
    requestConfig: {
      method: 'POST',
      body: { mode: 'json', json: {} },
      pathParams: [],
      queryParams: [],
      headerParams: [],
    },
    responseConfig: {
      responses: [],
    },
    requestValue: { auth: { mode: 'none' } },
    syncProtected: 0,
    preRequestScript: null,
    postRequestScript: null,
  }
}

/**
 * 新建一条「探活再登录」预制测试流默认行。
 * 登录 / 探活接口须显式传合成 id；不按方法和路径猜绑定。
 */
export function emptyPrefabFlow(options = {}) {
  return {
    flowName: '',
    description: '',
    graphJson: buildLoginGraphJson({
      from: 'body',
      expr: '$.token',
      entryKey: 'adminAuth',
      fieldPath: 'token',
      ...options,
    }),
  }
}

/**
 * 正式 http 节点 data：接口 id、完整测值（四个空桶 + body + 必填 auth）、空脚本、超时、
 * 两层成功判定、抽取、失败不抽取、单次请求。
 */
function buildHttpNodeData({ apiId, auth, body, status, bizMode, extracts, timeoutMs }) {
  const requestValue = { headers: {}, cookies: {}, query: {}, path: {} }
  if (body !== undefined) requestValue.body = body
  requestValue.auth = auth
  const id = String(apiId || '').trim()
  return {
    ...(id ? { testProjectApiId: id } : {}),
    requestValue,
    preRequestScript: '',
    postRequestScript: '',
    timeoutMs,
    successCheck: {
      status,
      bizCode: { mode: bizMode },
    },
    extracts,
    extractsOnFailure: 'skip',
    retryUntil: { maxAttempts: 1, intervalMs: 1000 },
  }
}

/**
 * 组装「探活再登录」画布 graphJson。
 * Condition(凭证 exists) → 探活(跟随端鉴权；状态码白名单 200/401/403，业务码关) →
 * Condition(status=200 且 expectedMatch) 否则登录(免登；2xx + 业务码按 successCheckMode)。
 * 默认 extracts name 为 asset.adminAuth.token（可用参数拼出完整路径）。
 * HTTP 节点 data 只写 testProjectApiId 与测值等运行字段，不在节点上再存方法和路径。
 */
export function buildLoginGraphJson({
  extracts,
  from,
  expr,
  entryKey,
  fieldPath,
  timeoutMs = 30000,
  successCheckMode = 'inherit',
  nodeName = '登录',
  /** 预制登录 API 合成 id */
  loginApiId,
  /** 预制探活 API 合成 id */
  probeApiId,
}) {
  const assetEntry = String(entryKey || 'adminAuth').trim() || 'adminAuth'
  const assetField = String(fieldPath || 'token').trim() || 'token'
  const assetLeft = `asset.${assetEntry}.${assetField}`
  let extractList = Array.isArray(extracts)
    ? extracts.filter((e) => e && (e.expr || e.name))
    : null
  if (!extractList || !extractList.length) {
    extractList = [
      {
        from: from || 'body',
        expr: String(expr || '').trim() || '$.token',
        name: assetLeft,
      },
    ]
  } else {
    extractList = extractList.map((e) => ({
      from: e.from || 'body',
      expr: String(e.expr || '').trim(),
      name: String(e.name || '').trim(),
      ...(e.persist !== undefined ? { persist: e.persist } : {}),
    }))
  }
  const scenarioId = `sc_${Date.now()}`
  const entryId = `scn_entry_${scenarioId}`
  const timeout = Number(timeoutMs) > 0 ? Number(timeoutMs) : 30000
  const loginBody =
    assetEntry === 'clientAuth'
      ? {
          mobile: '{{asset.clientAuth.mobile}}',
          password: '{{asset.clientAuth.password}}',
        }
      : {
          username: `{{asset.${assetEntry}.username}}`,
          password: `{{asset.${assetEntry}.password}}`,
        }
  return {
    nodes: [
      {
        id: entryId,
        type: 'scenario-entry',
        name: '默认场景入口',
        position: { x: 0, y: 0 },
        data: {
          doc: '',
          scenarios: [
            {
              id: scenarioId,
              name: '默认（冒烟）',
              envId: '',
              inSeed: {},
              remark: '',
            },
          ],
        },
      },
      {
        id: 'cond_token',
        type: 'condition',
        name: '凭证是否存在',
        position: { ...LOGIN_FLOW_NODE_LAYOUT.cond_token },
        data: {
          branches: [
            {
              id: 'b_token_if',
              kind: 'if',
              target: 'probe_http',
              conditions: [{ left: assetLeft, operator: 'exists', right: '' }],
            },
            { id: 'b_token_else', kind: 'else', target: 'login_http', conditions: [] },
          ],
        },
      },
      {
        id: 'probe_http',
        type: 'http',
        name: '探活',
        position: { ...LOGIN_FLOW_NODE_LAYOUT.probe_http },
        // 探活：200 活着，401/403 去登录；其它码步骤失败
        data: buildHttpNodeData({
          apiId: probeApiId,
          auth: { mode: 'inherit' },
          status: { mode: 'whitelist', successValues: [200, 401, 403] },
          bizMode: 'off',
          extracts: [],
          timeoutMs: timeout,
        }),
      },
      {
        id: 'cond_alive',
        type: 'condition',
        name: '凭证是否有效',
        position: { ...LOGIN_FLOW_NODE_LAYOUT.cond_alive },
        data: {
          branches: [
            {
              id: 'b_alive_if',
              kind: 'if',
              // 已登录：HTTP 200 且响应符合接口期望形态
              conditions: [
                { left: 'http.status', operator: 'eq', right: '200' },
                { left: 'http.expectedMatch', operator: 'eq', right: 'true' },
              ],
            },
            { id: 'b_alive_else', kind: 'else', target: 'login_http', conditions: [] },
          ],
        },
      },
      {
        id: 'login_http',
        type: 'http',
        name: nodeName || '登录',
        position: { ...LOGIN_FLOW_NODE_LAYOUT.login_http },
        data: buildHttpNodeData({
          apiId: loginApiId,
          auth: { mode: 'none' },
          body: loginBody,
          status: { mode: '2xx' },
          bizMode: successCheckMode === 'off' ? 'off' : 'inherit',
          extracts: extractList,
          timeoutMs: timeout,
        }),
      },
    ],
    edges: [
      { id: 'e_entry', source: entryId, target: 'cond_token' },
      ...LOGIN_FLOW_EDGES.map((e) => ({ ...e })),
    ],
    meta: {
      schemaVersion: 2,
      // 预制登录流记为默认排版。坐标用上面写好的位置，这里不重排
      layout: 'default',
      viewport: { x: 0, y: 0, zoom: 0.85 },
    },
  }
}

/**
 * 把 JSON 字符串或数组解析成对象数组。
 * 非数组 / 非法 JSON 返回 []；非对象元素落成 {}。
 */
export function parseJsonObjectArray(raw) {
  if (Array.isArray(raw)) {
    return raw.map((item) => (item && typeof item === 'object' ? { ...item } : {}))
  }
  const parsed = parseJsonMaybe(raw)
  if (!Array.isArray(parsed)) return []
  return parsed.map((item) => (item && typeof item === 'object' ? { ...item } : {}))
}

/** 解析预制接口字段。 */
export function parseApis(apis) {
  return parseJsonObjectArray(apis)
}

/** 解析预制素材字段。 */
export function parseAssets(assets) {
  return parseJsonObjectArray(assets)
}

/** 解析预制环境字段。 */
export function parseEnvs(envs) {
  return parseJsonObjectArray(envs)
}

/** 解析预制测试流字段。 */
export function parseFlows(flows) {
  return parseJsonObjectArray(flows)
}

/**
 * 解析预制插件挂载字段为对象数组。
 * 空或非数组返回 []；元素原样保留（提交前再走 validatePluginMounts）。
 */
export function parsePluginMounts(mounts) {
  return parseJsonObjectArray(mounts)
}

/** 读预制接口 requestValue.auth；无则 null。 */
export function readApiAuth(api) {
  const rv = parseJsonMaybe(api?.requestValue)
  const auth = rv && typeof rv === 'object' ? rv.auth : null
  return auth && typeof auth === 'object' && !Array.isArray(auth) ? auth : null
}

/** 读预制接口请求鉴权 mode；缺或非法返回空串。 */
export function readApiAuthMode(api) {
  const mode = String(readApiAuth(api)?.mode || '').trim().toLowerCase()
  return AUTH_MODES.includes(mode) ? mode : ''
}

/** 预制接口展示名：名称 > METHOD path > 第 n 条。 */
function apiLabel(api, index) {
  const name = String(api?.apiName || '').trim()
  if (name) return name
  const path = String(api?.apiPath || '').trim()
  return path ? `${resolveApiMethod(api)} ${path}` : `第 ${index + 1} 条`
}

/**
 * 校验预制接口：必须非空数组；须有 requestValue.auth.mode。
 * 只读不发号：缺 testProjectApiId 的行原样带出。返回深拷贝。
 */
export function validateApis(apis) {
  const list = parseApis(apis)
  if (!list.length) {
    throw new Error('预制接口须为非空数组')
  }
  list.forEach((api, index) => {
    if (!readApiAuthMode(api)) {
      throw new Error(`预制接口「${apiLabel(api, index)}」须选择请求鉴权（免登 / 跟随端鉴权 / 自定义鉴权头）`)
    }
  })
  return list.map((api) => cloneJson(api))
}

/** 素材 value 若是 JSON 对象 / 数组文本则解析，否则原样。 */
function normalizeAssetValue(raw) {
  const value = raw != null ? raw : ''
  if (typeof value !== 'string') return value
  const text = value.trim()
  if ((text.startsWith('{') && text.endsWith('}')) || (text.startsWith('[') && text.endsWith(']'))) {
    try {
      return JSON.parse(text)
    } catch {
      /* 保持原串 */
    }
  }
  return value
}

/**
 * 校验预制素材：条目为 { key, value, remark }；丢掉无 key 的残行。
 */
export function validateAssets(assets) {
  const list = parseAssets(assets)
  return normalizeTemplateAssets(list.map((row) => cloneJson(row))).map((row) => ({
    key: row.key,
    value: normalizeAssetValue(row.value),
    remark: row.remark || '',
  }))
}

/** 校验预制测试流：可空；丢掉没有 flowName 的行；返回深拷贝。 */
export function validateFlows(flows) {
  return parseFlows(flows)
    .filter((row) => String(row?.flowName || '').trim())
    .map((row) => cloneJson(row))
}

/** 校验预制环境：可空；丢掉名称、URL、变量都空的行。 */
export function validateEnvs(envs) {
  return parseEnvs(envs)
    .map((row) => cloneJson(row))
    .map((row) => {
      const envName = String(row?.envName || '').trim()
      const envUrl = String(row?.envUrl || '').trim()
      const envVariables = persistEnvVariableEntries(row?.envVariables)
      return { envName, envUrl, envVariables }
    })
    .filter((row) => row.envName || row.envUrl || row.envVariables.length)
}

/**
 * 校验并规范化预制插件挂载，供提交入库。
 * 可空；无 pluginId 的行丢弃；同数组内 pluginId 须唯一；
 * mountJson 缺省为空对象，字符串则尝试 JSON 解析，最终须为普通对象。
 */
export function validatePluginMounts(mounts) {
  const list = parsePluginMounts(mounts)
  const seen = new Set()
  const out = []
  list.forEach((row, index) => {
    const pluginId = String(row?.pluginId || '').trim()
    if (!pluginId) return
    if (seen.has(pluginId)) {
      throw new Error(`预制插件挂载 pluginId 重复: ${pluginId}`)
    }
    seen.add(pluginId)
    let mountJson = row?.mountJson
    if (mountJson == null) {
      mountJson = {}
    } else if (typeof mountJson === 'string') {
      try {
        mountJson = JSON.parse(mountJson)
      } catch {
        throw new Error(`预制插件挂载第 ${index + 1} 条 mountJson 不是合法 JSON 对象`)
      }
    }
    if (!mountJson || typeof mountJson !== 'object' || Array.isArray(mountJson)) {
      throw new Error(`预制插件挂载「${pluginId}」的 mountJson 须为对象`)
    }
    out.push({ pluginId, mountJson: cloneJson(mountJson) })
  })
  return out
}

/** 从 requestConfig 读取 HTTP 方法；非法则 GET。 */
export function resolveApiMethod(api) {
  const cfg = parseJsonMaybe(api?.requestConfig)
  const method = String(cfg?.method || 'GET').trim().toUpperCase()
  return HTTP_METHODS.includes(method) ? method : 'GET'
}

/** 写入 requestConfig.method，返回新对象。 */
export function setApiMethod(api, method) {
  const nextMethod = String(method || 'GET').trim().toUpperCase()
  const cfg = parseJsonMaybe(api?.requestConfig) || {}
  return {
    ...api,
    requestConfig: {
      ...cfg,
      method: HTTP_METHODS.includes(nextMethod) ? nextMethod : 'GET',
    },
  }
}

/** requestConfig 编辑后若含合法 method，同步回接口对象。 */
export function syncMethodFromRequestConfig(api, requestConfig) {
  const cfg = parseJsonMaybe(requestConfig)
  if (!cfg || typeof cfg !== 'object') return api
  const method = String(cfg.method || '').trim().toUpperCase()
  if (!method || !HTTP_METHODS.includes(method)) return { ...api, requestConfig: cfg }
  return { ...api, requestConfig: { ...cfg, method } }
}

/** 用整条对象替换预制接口数组中指定下标（不校验其它行）。 */
export function replaceApiAtIndex(apis, index, nextApi) {
  const list = parseApis(apis)
  if (index < 0 || index >= list.length) {
    throw new Error('接口索引无效')
  }
  if (!nextApi || typeof nextApi !== 'object' || Array.isArray(nextApi)) {
    throw new Error('预制接口须为 JSON 对象')
  }
  const cloned = list.map((api) => cloneJson(api))
  cloned[index] = cloneJson(nextApi)
  return cloned
}

/** 预制接口 → 列表预览行（方法、路径、名称、请求鉴权标签；鉴权读 requestValue.auth.mode）。 */
export function apisToPreviewRows(apis) {
  const list = parseApis(apis)
  return list.map((api) => {
    const authMode = readApiAuthMode(api)
    return {
      method: resolveApiMethod(api),
      apiPath: String(api?.apiPath || '').trim(),
      apiName: String(api?.apiName || '').trim(),
      apiGroup: String(api?.apiGroup || '').trim(),
      authMode,
      authModeLabel: formatAuthModeLabel(authMode) || '未设置',
    }
  })
}

/** 模板列表：路径前缀摘要（汇总全部端）；过长截断。 */
export function formatPathPrefixSummary(authProfiles) {
  const list = listPathPrefixes(authProfiles)
  if (!list.length) return '—'
  const text = list.join('、')
  return text.length > 48 ? text.slice(0, 48) + '…' : text
}

/** 勾选列表副标题：有路径前缀时显示「匹配 xxx」（汇总全部端）。 */
export function formatPathPrefixHint(authProfiles) {
  const list = listPathPrefixes(authProfiles)
  if (!list.length) return ''
  return '匹配 ' + list.join('、')
}

/** 空模板表单（新增抽屉初始值；含空的预制插件挂载数组）。 */
export function emptyTemplateForm() {
  return {
    testProjectTemplateId: undefined,
    templateName: '',
    authProfiles: [emptyTemplateAuthProfileForm()],
    templateApis: [],
    templateAssets: [],
    templateEnvs: [],
    templateFlows: [],
    templatePluginMounts: [],
    enableStatus: 1,
    sortNum: 0,
    remark: '',
  }
}

/**
 * 详情接口行 → 编辑表单（JSON 字段解析成数组）。
 * 含 authProfiles、预制接口/素材/环境/流/插件挂载；
 * 合成 id 只在这里补发一次：缺 testProjectApiId 的预制口在打开表单时拿到稳定 id，之后校验与目录只读不发号。
 */
export function templateToForm(row) {
  const { apis } = ensureTemplateApiIds(parseApis(row?.templateApis))
  const { catalog } = synthesizeTemplateApiCatalog(apis)
  const { flows: hydratedFlows } = hydrateTemplateFlowsGraphs(parseFlows(row?.templateFlows), catalog)
  return {
    testProjectTemplateId: row?.testProjectTemplateId,
    templateName: row?.templateName || '',
    authProfiles: authProfilesToForm(row?.authProfiles),
    templateApis: apis,
    templateAssets: parseAssets(row?.templateAssets),
    templateEnvs: parseEnvs(row?.templateEnvs),
    templateFlows: hydratedFlows,
    templatePluginMounts: parsePluginMounts(row?.templatePluginMounts),
    enableStatus: row?.enableStatus ?? 1,
    sortNum: row?.sortNum ?? 0,
    remark: row?.remark || '',
  }
}

/**
 * 模板画布保存：project HTTP 节点的合成 id 必须落在当前 templateApis catalog。
 * @returns {{ ok: true } | { ok: false, message: string }}
 */
export function validateTemplateGraphApiBindings(graph, catalog) {
  const allowed = new Set(
    (Array.isArray(catalog) ? catalog : [])
      .map((e) => String(e?.syntheticId ?? '').trim())
      .filter(Boolean),
  )
  const nodes = Array.isArray(graph?.nodes) ? graph.nodes : []
  for (const node of nodes) {
    if (!node || String(node.type || '').toLowerCase() !== 'http') continue
    const data = node.data || {}
    const id = String(data.testProjectApiId ?? '').trim()
    const label = String(node.name || node.id || 'HTTP').trim()
    if (!id) {
      return { ok: false, message: `节点「${label}」未绑定预制接口` }
    }
    if (!allowed.has(id)) {
      return { ok: false, message: `节点「${label}」绑定的接口不在当前预制接口列表中` }
    }
  }
  return { ok: true }
}

/**
 * 编辑表单 → 提交体。
 * 写出 authProfiles / templateApis / templateAssets / templateEnvs / templateFlows /
 * templatePluginMounts 的 JSON 字符串；雪花 id 保持字符串。
 */
export function formToPayload(form) {
  const templateName = String(form.templateName || '').trim()
  const payload = {
    templateName,
    authProfiles: JSON.stringify(formToAuthProfiles(form.authProfiles, templateName)),
    templateApis: JSON.stringify(validateApis(form.templateApis)),
    templateAssets: JSON.stringify(validateAssets(form.templateAssets)),
    templateEnvs: JSON.stringify(validateEnvs(form.templateEnvs)),
    templateFlows: JSON.stringify(validateFlows(form.templateFlows)),
    templatePluginMounts: JSON.stringify(validatePluginMounts(form.templatePluginMounts)),
    enableStatus: form.enableStatus ?? 1,
    sortNum: form.sortNum ?? 0,
    remark: form.remark || '',
  }
  if (form.testProjectTemplateId != null && form.testProjectTemplateId !== '') {
    payload.testProjectTemplateId = String(form.testProjectTemplateId)
  }
  return payload
}

export { HTTP_METHODS, parseJsonMaybe }
