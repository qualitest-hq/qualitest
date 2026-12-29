/**
 * 测谁：prefabApiWorkbench——预制接口 ↔ 工作台 detail、保存时结构 / 测值分仓、请求鉴权（requestValue.auth）补丁。
 * 边界：纯函数，无 UI / Pinia；请求鉴权写在 requestValue.auth；headers/cookies 也在 requestValue；结构上不留参数值与示例。
 * 单跑：pnpm test prefabApiWorkbench   （在 qualitest-ui 或 apps/web 下）
 */
import { describe, expect, it } from 'vitest'

import { buildLoginApi } from '@/test/project/helpers/buildTemplateRow'
import {
  applyWorkbenchPersistToPrefab,
  parsePersistJsonColumn,
  parseResponseConfigEditorText,
  patchAuthMode,
  patchPrefabAuth,
  peelPrefabResponseConfig,
  prefabResponseConfigForEdit,
  prefabToWorkbenchDetail,
  readAuthOverrideHeader,
  responseConfigToEditorText,
} from '@/views/project/testProjectTemplate/utils/prefabApiWorkbench'

describe('prefabToWorkbenchDetail', () => {
  it('不造假项目主键，保留对象列与脚本', () => {
    // 前提：一条带 requestValue.headers / cookies 的登录口
    const api = buildLoginApi({
      requestValue: { auth: { mode: 'none' }, headers: { 'X-Demo': '1' }, cookies: { sid: 'abc' } },
      preRequestScript: 'console.log(1)',
    })

    const detail = prefabToWorkbenchDetail(api)

    // 期望：无 testProjectId，配置仍为对象；测值在 requestValue
    expect(detail.testProjectId).toBeUndefined()
    expect(detail.apiPath).toBe('/login')
    expect(detail.requestConfig.method).toBe('POST')
    expect(detail.requestValue.headers).toEqual({ 'X-Demo': '1' })
    expect(detail.requestValue.cookies).toEqual({ sid: 'abc' })
    expect(detail.preRequestScript).toBe('console.log(1)')
  })

  it('打开时把 responseValue.examples 按 id 叠回响应示例', () => {
    // 前提：结构上无示例，示例存在 responseValue
    const api = buildLoginApi({
      responseConfig: { responses: [{ id: 'r200', name: '成功' }] },
      responseValue: { examples: { r200: { code: 200 } } },
    })

    const detail = prefabToWorkbenchDetail(api)

    // 期望：编辑副本带 example，原对象不被改
    expect(detail.responseConfig.responses[0].example).toEqual({ code: 200 })
    expect(api.responseConfig.responses[0]).not.toHaveProperty('example')
  })
})

describe('applyWorkbenchPersistToPrefab', () => {
  it('请求体示例拆进 requestValue.body，结构不留示例，auth 原样保留', () => {
    // 前提：工作台草稿的正文示例还在结构上；预制口已是免登
    const api = buildLoginApi()
    const persistPart = {
      apiPath: '/api/login',
      requestConfig: JSON.stringify({
        method: 'PUT',
        headerParams: [{ name: 'Authorization', value: 'Bearer x' }],
        body: { mode: 'json', json: { schema: { type: 'object' }, example: { a: 1 } } },
      }),
      responseConfig: JSON.stringify({ responses: [] }),
      preRequestScript: '',
      postRequestScript: 'return true',
    }

    const result = applyWorkbenchPersistToPrefab(api, persistPart)

    // 期望：路径与结构写回；测值进 requestValue.auth 等桶
    expect(result.ok).toBe(true)
    if (result.ok) {
      expect(result.api.apiPath).toBe('/api/login')
      expect(result.api.requestConfig.method).toBe('PUT')
      expect(result.api.requestConfig.body?.json?.example).toBeUndefined()
      expect(result.api.requestValue.body).toEqual({ a: 1 })
      expect(result.api.requestValue.headers).toEqual({ Authorization: 'Bearer x' })
      expect(result.api.requestValue.auth).toEqual({ mode: 'none' })
      expect(result.api).not.toHaveProperty('headers')
      expect(result.api.postRequestScript).toBe('return true')
      expect(result.api.apiName).toBe('登录')
    }
  })

  it('query 行的值拆进 requestValue.query，结构只留声明', () => {
    // 前提：工作台 query 行带值
    const result = applyWorkbenchPersistToPrefab(buildLoginApi(), {
      apiPath: '/login',
      requestConfig: { method: 'GET', queryParams: [{ name: 'page', value: '1' }] },
    })

    // 期望：结构行无 value；测值在 query 桶
    expect(result.ok).toBe(true)
    if (result.ok) {
      expect(result.api.requestConfig.queryParams[0]).not.toHaveProperty('value')
      expect(result.api.requestValue.query).toEqual({ page: '1' })
      expect(result.api.requestValue.auth).toEqual({ mode: 'none' })
    }
  })

  it('响应示例按 id 拆进 responseValue.examples', () => {
    // 前提：工作台响应条目带 example
    const result = applyWorkbenchPersistToPrefab(buildLoginApi(), {
      apiPath: '/login',
      requestConfig: { method: 'POST' },
      responseConfig: { responses: [{ id: 'r200', example: { code: 200 } }] },
    })

    // 期望：结构无 example；示例在 responseValue
    expect(result.ok).toBe(true)
    if (result.ok) {
      expect(result.api.responseConfig.responses[0]).not.toHaveProperty('example')
      expect(result.api.responseValue).toEqual({ examples: { r200: { code: 200 } } })
    }
  })

  it('persistPart.error 时拒绝', () => {
    // 前提：工作台报请求体 JSON 非法
    const result = applyWorkbenchPersistToPrefab(buildLoginApi(), {
      error: '请求体 JSON 格式无效',
    })

    // 期望：不覆盖预制口
    expect(result.ok).toBe(false)
    if (!result.ok) expect(result.error).toMatch(/请求体/)
  })

  it('缺少 requestConfig 时拒绝', () => {
    // 前提：保存载荷没有请求结构
    const result = applyWorkbenchPersistToPrefab(buildLoginApi(), {
      apiPath: '/login',
    })

    // 期望：不写回预制口
    expect(result.ok).toBe(false)
    if (!result.ok) expect(result.error).toMatch(/requestConfig/)
  })

  it('非法 requestConfig JSON 回退为空结构仍合并成功', () => {
    // 前提：requestConfig 不是合法 JSON
    const result = applyWorkbenchPersistToPrefab(buildLoginApi(), {
      apiPath: '/login',
      requestConfig: '{',
      responseConfig: '{}',
    })

    // 期望：parse 失败用空结构，整次合并仍 ok，auth 不丢
    expect(result.ok).toBe(true)
    if (result.ok) {
      expect(result.api.requestConfig.method).toBeUndefined()
      expect(result.api.requestValue).toEqual({ auth: { mode: 'none' } })
    }
  })
})

describe('peelPrefabResponseConfig / prefabResponseConfigForEdit', () => {
  it('无 id 的条目示例留在原处，有 id 的拆出', () => {
    // 前提：两条响应，一条无 id
    const peeled = peelPrefabResponseConfig(
      { responses: [{ id: 'ok', example: 1 }, { example: 2 }] },
      { examples: { stale: 0 } },
    )

    // 期望：旧 examples 被整体替换
    expect(peeled.responseConfig.responses).toEqual([{ id: 'ok' }, { example: 2 }])
    expect(peeled.responseValue).toEqual({ examples: { ok: 1 } })
  })

  it('拆完再叠回得到原编辑内容', () => {
    // 前提：编辑器里的响应配置
    const edited = { responses: [{ id: 'ok', name: '成功', example: { code: 200 } }] }

    const peeled = peelPrefabResponseConfig(edited, null)
    const back = prefabResponseConfigForEdit({ ...peeled })

    // 期望：拆完再叠回，得到原来的编辑内容
    expect(back).toEqual(edited)
  })
})

describe('parsePersistJsonColumn', () => {
  it('对象原样可读、非法串回 fallback', () => {
    // 前提：对象与非法字符串
    // 期望：对象可读；非法串用 fallback
    expect(parsePersistJsonColumn({ a: 1 })).toEqual({ a: 1 })
    expect(parsePersistJsonColumn('{', { x: 1 })).toEqual({ x: 1 })
  })
})

describe('responseConfig 文本互转', () => {
  it('空值得到默认 responses 结构', () => {
    // 前提：无 responseConfig
    const parsed = JSON.parse(responseConfigToEditorText(null))

    // 期望：可被面板消费
    expect(parsed.responses).toEqual([])
  })

  it('非法 JSON 解析失败', () => {
    // 前提：响应 Tab 粘贴坏 JSON
    const result = parseResponseConfigEditorText('{')

    // 期望：拒绝写回
    expect(result.ok).toBe(false)
  })
})

describe('请求鉴权补丁', () => {
  it('override 写入 header 且去掉 authProfileId', () => {
    // 前提：从跟随端鉴权切到自定义鉴权头
    const next = patchAuthMode(
      { mode: 'inherit', authProfileId: 'adminBearer' },
      'override',
      { headerName: 'X-Token', valueTemplate: '{{flow.token}}' },
    )

    // 期望：无端 ID，有自定义头
    expect(next.mode).toBe('override')
    expect(next.authProfileId).toBeUndefined()
    expect(next.header).toEqual({ name: 'X-Token', valueTemplate: '{{flow.token}}' })
    expect(readAuthOverrideHeader(next).headerName).toBe('X-Token')
  })

  it('patchPrefabAuth 只改 requestValue.auth，其它测值桶不动', () => {
    // 前提：预制口已有 body 测值与自定义头
    const api = buildLoginApi({
      requestValue: { body: { u: 1 }, auth: { mode: 'override', header: { name: 'X', valueTemplate: 'v' } } },
    })

    const next = patchPrefabAuth(api, 'none')

    // 期望：auth 变免登且清掉头；body 保留；原对象不变
    expect(next.requestValue).toEqual({ body: { u: 1 }, auth: { mode: 'none' } })
    expect(next.requestValue.auth).toEqual({ mode: 'none' })
    expect(api.requestValue.auth.mode).toBe('override')
  })

  it('requestValue 缺失时补出 auth 桶', () => {
    // 前提：预制口没有 requestValue
    const next = patchPrefabAuth({ apiPath: '/x' }, 'inherit')

    // 期望：只含 auth
    expect(next.requestValue).toEqual({ auth: { mode: 'inherit' } })
  })
})
