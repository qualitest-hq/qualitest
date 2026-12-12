/**
 * 项目多端鉴权表单工具：解析 / 组装 / 轻量校验。
 *
 * 库列 auth_profiles 存 Profile JSON 数组；本模块在设置页把它拆成多行表单，
 * 再组装回可提交的数组字符串。
 * 表单每一行对应一端：端 ID、端名称、路径前缀文本、托管头名称与值模板、
 * 以及业务响应约定四字段（codePath、successValuesText、messagePath、dataPath；
 * 成功业务码文本支持整数与 SUCCESS 这类字符串）。
 * 端上不维护接口清单；接口只在项目接口库维护。
 */

/** 空表单：无端，且不提示「缺模板」 */
export function emptyAuthForm() {
  return {
    profiles: [],
    needsAuthTemplateHint: false,
  }
}

/**
 * 表单用的缺省业务响应约定字段。
 * codePath=code，成功业务码文本=200（可改为 SUCCESS 等字符串），messagePath=msg，dataPath=data。
 */
export function emptyConventionFields() {
  return {
    codePath: 'code',
    successValuesText: '200',
    messagePath: 'msg',
    dataPath: 'data',
  }
}

/**
 * 新建一条空白端行（设置页「手动添加端」）。
 * 托管头为空字符串，业务响应约定带缺省四字段。
 */
export function emptyProfileRow() {
  return {
    id: '',
    name: '',
    pathPrefixText: '',
    headerName: '',
    valueTemplate: '',
    ...emptyConventionFields(),
  }
}

function str(v, fallback = '') {
  return v != null && String(v).trim() !== '' ? String(v) : fallback
}

/** 路径前缀多行/逗号文本 → 非空列表 */
export function splitPathLines(text) {
  return String(text || '')
    .split(/[\n,，]+/)
    .map((s) => s.trim())
    .filter(Boolean)
}

/** 路径前缀列表 → 多行文本 */
export function joinPathLines(list) {
  if (!Array.isArray(list) || !list.length) return ''
  return list.map((s) => String(s).trim()).filter(Boolean).join('\n')
}

/** JSON 字符串或对象；非法则 null */
export function parseJsonMaybe(raw) {
  if (raw == null || raw === '') return null
  if (typeof raw === 'object') return raw
  if (typeof raw === 'string') {
    try {
      return JSON.parse(raw)
    } catch {
      return null
    }
  }
  return null
}

/**
 * 解析成功业务码输入框文本。
 * 按逗号或空白分词；纯整数写成 number，非数字（如 SUCCESS）保留字符串；全空回落为 [200]。
 *
 * @param {unknown} text 输入框原文
 * @returns {Array<number|string>} 成功码列表
 */
export function parseSuccessValuesText(text) {
  const values = String(text || '')
    .split(/[,，\s]+/)
    .map((s) => s.trim())
    .filter(Boolean)
    .map((s) => {
      if (/^-?\d+$/.test(s)) {
        const n = Number(s)
        return Number.isSafeInteger(n) ? n : s
      }
      return s
    })
  return values.length ? values : [200]
}

/**
 * 把库中 responseConvention 对象拆成表单字段。
 * 缺字段时分别回落为 code / [200] / msg / data。
 */
export function conventionFieldsFromRaw(raw) {
  const obj = raw && typeof raw === 'object' ? raw : null
  const values = Array.isArray(obj?.successValues) ? obj.successValues : [200]
  return {
    codePath: str(obj?.codePath, 'code'),
    successValuesText: values.join(','),
    messagePath: str(obj?.messagePath, 'msg'),
    dataPath: str(obj?.dataPath, 'data'),
  }
}

/** 表单四字段 → responseConvention 对象（空字段回落缺省）。 */
export function conventionFieldsToObject(fields) {
  return {
    codePath: String(fields?.codePath || 'code').trim() || 'code',
    successValues: parseSuccessValuesText(fields?.successValuesText),
    messagePath: String(fields?.messagePath || 'msg').trim() || 'msg',
    dataPath: String(fields?.dataPath || 'data').trim() || 'data',
  }
}

/**
 * 校验路径前缀文本；禁止单独 "/"。
 * @returns {string|null} 失败文案
 */
export function validatePathPrefixText(text) {
  if (splitPathLines(text).some((x) => x === '/')) {
    return '路径前缀禁止使用 "/"'
  }
  return null
}

/**
 * 库中一条 authProfiles 项 → 设置页表单行。
 * 展开 responseConvention 为 codePath / successValuesText / messagePath / dataPath。
 */
function profileToRow(p) {
  return {
    id: str(p?.id),
    name: str(p?.name),
    pathPrefixText: joinPathLines(p?.match?.pathPrefix),
    headerName: str(p?.headerName, 'Authorization'),
    valueTemplate: str(p?.headerValueTemplate),
    ...conventionFieldsFromRaw(p?.responseConvention),
  }
}

/**
 * 把项目 auth_profiles（JSON 数组字符串或已解析数组）填入设置页表单。
 * 非数组输入得到空表单。是否提示「请先添加项目模板」只认 options.needsAuthTemplateHint
 * （由后端按「已有端但尚无接口」等条件给出）。
 */
export function parseAuthProfiles(raw, options = {}) {
  const form = emptyAuthForm()
  form.needsAuthTemplateHint = !!options.needsAuthTemplateHint

  const parsed = parseJsonMaybe(raw)
  if (!Array.isArray(parsed)) {
    return form
  }
  form.profiles = parsed.map(profileToRow)
  return form
}

/**
 * 轻量校验；通过返回 null，失败返回可读文案。
 */
export function validateAuthForm(form) {
  const profiles = form?.profiles || []
  const ids = new Set()
  for (let i = 0; i < profiles.length; i++) {
    const p = profiles[i]
    const id = String(p?.id || '').trim()
    if (!id) {
      return `第 ${i + 1} 个端的端 ID 不能为空`
    }
    if (ids.has(id)) {
      return `端 ID 重复: ${id}`
    }
    ids.add(id)
    const headerName = String(p?.headerName || '').trim()
    const valueTemplate = String(p?.valueTemplate || '').trim()
    if (!headerName || !valueTemplate) {
      return `端「${id}」须填写托管头名称与托管头值模板`
    }
    const prefixErr = validatePathPrefixText(p?.pathPrefixText)
    if (prefixErr) {
      return `端「${id}」的${prefixErr}`
    }
  }
  return null
}

/**
 * 表单一行 → 写出 authProfiles 单项。
 * 把约定四字段收成 responseConvention 对象；有路径前缀时写 match。
 */
function rowToProfile(p) {
  const name = String(p.name || '').trim()
  const prefixes = splitPathLines(p.pathPrefixText)
  const row = {
    id: String(p.id || '').trim(),
    headerName: String(p.headerName || '').trim(),
    headerValueTemplate: String(p.valueTemplate || '').trim(),
    responseConvention: conventionFieldsToObject(p),
  }
  if (name) row.name = name
  if (prefixes.length) {
    row.match = { pathPrefix: prefixes }
  }
  return row
}

/**
 * 表单 → 可落库的 Profile 对象数组。
 * 先跑校验，失败抛 Error；没有任何有效端时返回 null。
 */
export function buildAuthProfiles(form) {
  const err = validateAuthForm(form)
  if (err) {
    throw new Error(err)
  }
  const profiles = (form?.profiles || [])
    .map(rowToProfile)
    .filter((p) => p.id)

  if (!profiles.length) {
    return null
  }

  return profiles
}

/**
 * 表单 → 可提交给 updateTestProject.authProfiles 的 JSON 数组字符串。
 * 无端时返回 "[]"。
 */
export function buildAuthProfilesPayload(form) {
  const profiles = buildAuthProfiles(form)
  return profiles == null ? '[]' : JSON.stringify(profiles)
}

/** 预览用：美化 JSON；非法时返回错误文案 */
export function formatAuthProfilesPreview(form) {
  try {
    const profiles = buildAuthProfiles(form)
    return JSON.stringify(profiles == null ? [] : profiles, null, 2)
  } catch (e) {
    return String(e?.message || e)
  }
}

/**
 * 请求鉴权 mode 短文案：none→免登，inherit→跟随端鉴权，override→自定义鉴权头。
 * 空或未识别值返回空串，不默认写成「跟随端鉴权」。
 */
export function formatAuthModeLabel(mode) {
  const m = String(mode || '').trim().toLowerCase()
  if (m === 'none') return '免登'
  if (m === 'override') return '自定义鉴权头'
  if (m === 'inherit') return '跟随端鉴权'
  return ''
}
