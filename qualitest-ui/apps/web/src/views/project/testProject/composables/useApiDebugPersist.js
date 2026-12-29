/**
 * API 调试保存：结构只交参数声明，测值整份写入 requestValue。
 * headers / cookies / query / path / body / auth 都从当前草稿收集。
 */

import {updateTestProjectApi} from '@/api/project/testProjectApi'
import {sanitizeBodyJsonSchemaForPersist} from '@/views/project/testProject/utils/jsonSchemaTree'
import {sanitizeParamRowForPersist} from '@/views/project/testProject/utils/fieldTypeConstraints'
import {
  fromApiRequestValue,
  toPersistRequestValue
} from '@/views/project/testProject/utils/requestValue'

/** 保存前剥离 KV 行上的 UI 专用字段（_enabled、exampleValue 等），不入库 */
export function stripRowsInternal(rows) {
  if (!Array.isArray(rows)) return rows
  return rows.map((r) => {
    if (!r || typeof r !== 'object') return r
    const {_enabled, _file, exampleValue, examples, ...rest} = r
    return rest
  })
}

/** 按参数行约束清洗准备入库的声明字段 */
export function sanitizeParamRowsForSave(rows) {
  if (!Array.isArray(rows)) return rows
  return rows.map((r) => {
    if (!r || typeof r !== 'object') return r
    return sanitizeParamRowForPersist(r)
  })
}

/** 深拷贝 requestConfig，清洗 query/path/header/cookie 与表单参数数组，并整理 json schema */
export function cloneRequestConfigForSave(rc) {
  const o = JSON.parse(JSON.stringify(rc))
  o.queryParams = sanitizeParamRowsForSave(stripRowsInternal(o.queryParams))
  o.pathParams = sanitizeParamRowsForSave(stripRowsInternal(o.pathParams))
  o.headerParams = sanitizeParamRowsForSave(stripRowsInternal(o.headerParams || []))
  o.cookieParams = sanitizeParamRowsForSave(stripRowsInternal(o.cookieParams || []))
  if (o.body) {
    o.body.formData = sanitizeParamRowsForSave(stripRowsInternal(o.body.formData))
    o.body.urlencoded = sanitizeParamRowsForSave(stripRowsInternal(o.body.urlencoded))
    if (Array.isArray(o.body.urlencoded)) {
      o.body.urlencoded = o.body.urlencoded.map((r) => {
        if (!r || typeof r !== 'object') return r
        if (String(r.type || '').toLowerCase() === 'file') {
          return {...r, type: 'string'}
        }
        return r
      })
    }
    if (o.body.mode === 'json' && o.body.json && typeof o.body.json === 'object') {
      o.body.json = {
        ...o.body.json,
        schema: sanitizeBodyJsonSchemaForPersist(o.body.json.schema)
      }
    }
  }
  return o
}

/** 把启用中的 KV 行收成对象；托管鉴权行和空名行跳过 */
export function rowsToKeyValueObject(rows) {
  const out = {}
  for (const r of rows || []) {
    if (r._enabled === false || r._managed) continue
    const k = (r.name || '').trim()
    if (!k) continue
    out[k] = r.value ?? ''
  }
  return out
}

/**
 * API 调试持久化：组装保存载荷并调用更新接口。
 *
 * @param {object} props
 * @param {(event: string, ...args: any[]) => void} emit
 * @param {ReturnType<typeof import('./useApiDebugDraft').useApiDebugDraft>} draft
 * @param {object} proxy
 */
export function useApiDebugPersist(props, emit, draft, proxy) {
  const {
    draftApiPath,
    draftRequestConfig,
    draftHeaderRows,
    draftCookieRows,
    bodyJsonText,
    draftPreRequestScript,
    draftPostRequestScript,
    apiDebugSaving,
    initDraftFromApiDetail
  } = draft

  function applyBodyJsonToDraftBeforeSave() {
    if (draftRequestConfig.value.body.mode !== 'json') return
    const t = bodyJsonText.value.trim()
    draftRequestConfig.value.body.json = draftRequestConfig.value.body.json || {schema: null, example: null}
    if (!t) {
      draftRequestConfig.value.body.json.example = {}
      return
    }
    try {
      draftRequestConfig.value.body.json.example = JSON.parse(t)
    } catch {
      throw new Error('invalid-json')
    }
  }

  /** 调试台 KV 里新出现的名字补进声明行，不写试填值。 */
  function declareParamNames(paramRows, kvRows) {
    const kv = rowsToKeyValueObject(kvRows)
    const rows = Array.isArray(paramRows) ? paramRows.map((r) => ({...r})) : []
    for (const k of Object.keys(kv)) {
      if (rows.some((p) => String(p?.name || '').trim() === k)) continue
      rows.push({name: k, type: 'string', required: false, remark: ''})
    }
    return rows
  }

  /** 结构行只留声明，测值不入库。 */
  function dropRowValues(rows) {
    if (!Array.isArray(rows)) return rows
    for (const row of rows) {
      if (row && typeof row === 'object') delete row.value
    }
    return rows
  }

  /** 结构只留声明：去掉 query/path/header/cookie 与表单行上的 value，并去掉 json.example。 */
  function dropStructureTestValues(rc) {
    dropRowValues(rc.queryParams)
    dropRowValues(rc.pathParams)
    dropRowValues(rc.headerParams)
    dropRowValues(rc.cookieParams)
    if (rc.body) {
      dropRowValues(rc.body.formData)
      dropRowValues(rc.body.urlencoded)
      if (rc.body.json && typeof rc.body.json === 'object') delete rc.body.json.example
    }
    return rc
  }

  /** 从参数行收集已填写的 name→value；禁用行和空值跳过。 */
  function collectFilledParamValues(paramRows) {
    const out = {}
    for (const r of paramRows || []) {
      if (r?._enabled === false) continue
      const k = String(r?.name || '').trim()
      if (!k) continue
      if (r.value == null || String(r.value).trim() === '') continue
      out[k] = r.value
    }
    return out
  }

  /**
   * 按当前 body.mode 从草稿抽出正文测值。
   * json 取 example；表单取已填字段；text/xml/binary 取正文。空正文返回 undefined。
   */
  function collectDraftBody(rc) {
    const body = rc?.body
    if (!body || typeof body !== 'object') return undefined
    const mode = String(body.mode || '').toLowerCase()
    if (mode === 'json') {
      const example = body.json?.example
      return example == null ? undefined : example
    }
    if (mode === 'urlencoded' || mode === 'x-www-form-urlencoded') {
      const fields = collectFilledParamValues(body.urlencoded)
      return Object.keys(fields).length ? fields : undefined
    }
    if (mode === 'form-data' || mode === 'formdata' || mode === 'multipart') {
      const fields = collectFilledParamValues(body.formData)
      return Object.keys(fields).length ? fields : undefined
    }
    if (mode === 'text') {
      const text = body.text != null ? String(body.text) : ''
      return text.trim() ? text : undefined
    }
    if (mode === 'xml') {
      const xml = body.xml != null ? String(body.xml) : body.text != null ? String(body.text) : ''
      return xml.trim() ? xml : undefined
    }
    if (mode === 'binary') {
      const bin = body.binary && typeof body.binary === 'object' ? body.binary : {}
      const path = bin.value != null ? String(bin.value) : bin.filePath != null ? String(bin.filePath) : body.text != null ? String(body.text) : ''
      return path.trim() ? path : undefined
    }
    return undefined
  }

  /**
   * 按调试台托管鉴权行勾选写入 requestValue.auth。
   * 取消勾选写成 { mode: 'none' }；勾选时按行 source 写成 override 或 inherit。
   * 没有托管行时不改 auth。
   */
  function applyManagedAuth(rv, managed) {
    if (!managed) return rv
    if (managed._enabled === false) {
      rv.auth = { mode: 'none' }
    } else if (managed.source === 'override') {
      const name = String(managed.name || '').trim()
      const valueTemplate = managed.value != null ? String(managed.value) : ''
      rv.auth = {
        mode: 'override',
        header: { name, valueTemplate }
      }
    } else {
      const auth = { mode: 'inherit' }
      const profileId = String(managed.authProfileId || '').trim()
      if (profileId) {
        auth.authProfileId = profileId
      }
      rv.auth = auth
    }
    return rv
  }

  /**
   * 从当前调试草稿组装入库测值：headers/cookies 取 KV 行，query/path 取参数行，body 按 mode 抽取，再按托管行写 auth。
   */
  function buildRequestValueForPersist(managed) {
    const rc = draftRequestConfig.value
    const rv = fromApiRequestValue(props.apiDetail?.requestValue, rc)
    const headers = rowsToKeyValueObject(draftHeaderRows.value)
    const cookies = rowsToKeyValueObject(draftCookieRows.value)
    if (Object.keys(headers).length) rv.headers = headers
    else delete rv.headers
    if (Object.keys(cookies).length) rv.cookies = cookies
    else delete rv.cookies
    const query = collectFilledParamValues(rc?.queryParams)
    const path = collectFilledParamValues(rc?.pathParams)
    if (Object.keys(query).length) rv.query = query
    else delete rv.query
    if (Object.keys(path).length) rv.path = path
    else delete rv.path
    const body = collectDraftBody(rc)
    if (body !== undefined) rv.body = body
    else delete rv.body
    applyManagedAuth(rv, managed)
    return toPersistRequestValue(rv)
  }

  /**
   * 收集当前调试草稿。结构只留声明；测值整份写入 requestValue（含 headers/cookies/auth/query/path/body）。
   * @param responseConfigOverride 可选；设计页或预制口传入当前响应稿，否则用详情里的 responseConfig
   */
  function buildPersistPayload(responseConfigOverride) {
    try {
      applyBodyJsonToDraftBeforeSave()
    } catch {
      return {error: '请求体 JSON 格式无效'}
    }
    const rcDraft = {
      ...draftRequestConfig.value,
      headerParams: declareParamNames(draftRequestConfig.value.headerParams, draftHeaderRows.value),
      cookieParams: declareParamNames(draftRequestConfig.value.cookieParams, draftCookieRows.value)
    }
    const rc = dropStructureTestValues(cloneRequestConfigForSave(rcDraft))
    const responseRaw = responseConfigOverride !== undefined
        ? responseConfigOverride
        : props.apiDetail?.responseConfig
    const managed = (draftHeaderRows.value || []).find((r) => r?._managed)
    const persistedRv = buildRequestValueForPersist(managed)
    const payload = {
      apiPath: draftApiPath.value,
      requestConfig: JSON.stringify(rc),
      responseConfig: responseRaw == null
          ? undefined
          : (typeof responseRaw === 'string' ? responseRaw : JSON.stringify(responseRaw)),
      requestValue: persistedRv == null ? '{}' : JSON.stringify(persistedRv),
      preRequestScript: draftPreRequestScript.value ?? '',
      postRequestScript: draftPostRequestScript.value ?? ''
    }
    return payload
  }

  /** 保存调试草稿：结构只交声明，测值只交 requestValue，成功后按返回载荷重载草稿。 */
  function handleSaveApiDebug() {
    if (!props.apiDetail?.testProjectApiId) {
      proxy.$modal.msgError('缺少 API 信息')
      return
    }
    const part = buildPersistPayload()
    if (part.error) {
      proxy.$modal.msgError(part.error)
      return
    }
    apiDebugSaving.value = true
    // 测值只交 requestValue；结构行已去掉试填值。
    const payload = {
      testProjectApiId: props.apiDetail.testProjectApiId,
      testProjectId: props.apiDetail.testProjectId,
      apiGroupId: props.apiDetail.apiGroupId,
      apiStatus: props.apiDetail.apiStatus,
      apiGroup: props.apiDetail.apiGroup,
      apiName: props.apiDetail.apiName,
      apiDescription: props.apiDetail.apiDescription,
      apiPath: part.apiPath,
      protocolType: props.apiDetail.protocolType,
      requestConfig: part.requestConfig,
      requestValue: part.requestValue,
      responseConfig: part.responseConfig ?? props.apiDetail.responseConfig,
      preRequestScript:
          part.preRequestScript !== undefined ? part.preRequestScript : props.apiDetail.preRequestScript,
      postRequestScript:
          part.postRequestScript !== undefined ? part.postRequestScript : props.apiDetail.postRequestScript
    }
    updateTestProjectApi(payload)
        .then((res) => {
          if (res.code === 200) {
            proxy.$modal.msgSuccess('保存成功')
            const merged = {...props.apiDetail, ...payload}
            initDraftFromApiDetail(merged)
            emit('saved', merged)
          } else {
            proxy.$modal.msgError(res.msg || '保存失败')
          }
        })
        .catch(() => {})
        .finally(() => {
          apiDebugSaving.value = false
        })
  }

  return {
    stripRowsInternal,
    sanitizeParamRowsForSave,
    cloneRequestConfigForSave,
    rowsToKeyValueObject,
    applyBodyJsonToDraftBeforeSave,
    buildPersistPayload,
    handleSaveApiDebug
  }
}
