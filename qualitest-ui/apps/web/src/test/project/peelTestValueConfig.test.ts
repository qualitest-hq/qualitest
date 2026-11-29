/**
 * 测 peelTestValueConfig：结构 ↔ testValueConfig 四桶剥离与叠回。
 * 边界：空测值、mode 不升格。
 * 单跑：pnpm test peelTestValueConfig
 */
import { describe, expect, it } from 'vitest'
import {
  applyTestValuesToStructure,
  peelTestValuesFromStructure,
} from '@/views/project/testProject/utils/peelTestValueConfig'
import { buildRequestWorkbenchStateFromDetail } from '@/views/project/testProject/utils/apiDetailRequestWorkbench'

describe('peelTestValuesFromStructure', () => {
  it('剥离 query value 与 body example 到四桶', () => {
    // 前提：结构里带 query value 与 body.json.example
    // 期望：结构侧删掉测值；testValueConfig.request 为 query/body 四桶
    const { requestConfig, testValueConfig } = peelTestValuesFromStructure(
      {
        method: 'POST',
        queryParams: [{ name: 'q', value: 'x', type: 'string' }],
        body: { mode: 'json', json: { schema: { type: 'object' }, example: { a: 1 } } },
      },
      { configVersion: 1, responses: [] },
      null,
    )
    expect(requestConfig.queryParams[0].value).toBeUndefined()
    expect(requestConfig.body.json.example).toBeUndefined()
    expect(testValueConfig.request.query.q).toBe('x')
    expect(testValueConfig.request.body).toEqual({ a: 1 })
  })

  it('有 JSON 正文时 peel 写妥 mode=json', () => {
    // 前提：mode 为空，但有 json.example
    // 期望：peel 后结构 mode 为 json
    const { requestConfig } = peelTestValuesFromStructure(
      {
        method: 'POST',
        body: { mode: 'none', json: { example: { a: 1 } } },
      },
      { responses: [] },
      null,
    )
    expect(requestConfig.body.mode).toBe('json')
  })

  it('剥离响应 example 到 examplesById', () => {
    const { responseConfig, testValueConfig } = peelTestValuesFromStructure(
      {},
      {
        responses: [{ id: 'r1', example: { code: 0 }, schema: { type: 'object' } }],
      },
      null,
    )
    expect(responseConfig.responses[0].example).toBeUndefined()
    expect(testValueConfig.response.examplesById.r1).toEqual({ code: 0 })
  })
})

describe('applyTestValuesToStructure', () => {
  it('剥离开再叠回后 example 与 value 恢复', () => {
    const original = {
      method: 'POST',
      queryParams: [{ name: 'q', value: 'x', type: 'string' }],
      body: { mode: 'json', json: { schema: { type: 'object' }, example: { a: 1 } } },
    }
    const { requestConfig, testValueConfig } = peelTestValuesFromStructure(
      original,
      { configVersion: 1, responses: [] },
      null,
    )
    applyTestValuesToStructure(requestConfig, testValueConfig)
    expect(requestConfig.queryParams[0].value).toBe('x')
    expect(requestConfig.body.json.example).toEqual({ a: 1 })
  })

  it('mode=none 时不写入 body、不升格 mode', () => {
    // 前提：结构 mode=none，测值有 body
    // 期望：不升格、不写 example（发线以 mode 为准）
    const rc = { method: 'POST', queryParams: [], body: { mode: 'none' } }
    applyTestValuesToStructure(rc, {
      request: { body: { username: 'admin' } },
    })
    expect(rc.body.mode).toBe('none')
    expect(rc.body.json?.example).toBeUndefined()
  })

  it('urlencoded：body 按字段写入行并追加缺失名', () => {
    const rc = {
      method: 'POST',
      queryParams: [],
      body: {
        mode: 'x-www-form-urlencoded',
        urlencoded: [{ name: 'phone', value: '', type: 'string', _enabled: false }],
      },
    }
    applyTestValuesToStructure(rc, {
      request: { body: { phone: '13800001111', code: '1234' } },
    })
    expect(rc.body.urlencoded.find((r) => r.name === 'phone')).toMatchObject({
      value: '13800001111',
      _enabled: true,
    })
    expect(rc.body.urlencoded.find((r) => r.name === 'code')).toMatchObject({
      value: '1234',
      _enabled: true,
    })
  })

  it('query 桶：无结构行时追加并重开禁用行', () => {
    const rc = {
      method: 'GET',
      queryParams: [{ name: 'page', value: '', type: 'string', _enabled: false }],
      pathParams: [],
    }
    applyTestValuesToStructure(rc, {
      request: { query: { page: '2', extra: 'x' } },
    })
    expect(rc.queryParams.find((r) => r.name === 'page')).toMatchObject({
      value: '2',
      _enabled: true,
    })
    expect(rc.queryParams.find((r) => r.name === 'extra')).toMatchObject({
      value: 'x',
      _enabled: true,
    })
  })

})

describe('buildRequestWorkbenchStateFromDetail 合并测值', () => {
  it('加载时把 body 叠进草稿', () => {
    const { draftRequestConfig } = buildRequestWorkbenchStateFromDetail({
      apiPath: '/login',
      requestConfig: {
        configVersion: 1,
        method: 'POST',
        queryParams: [],
        pathParams: [],
        body: {
          mode: 'json',
          json: {
            schema: {
              type: 'object',
              properties: { username: { type: 'string' }, password: { type: 'string' } },
            },
          },
        },
      },
      testValueConfig: {
        request: { body: { username: 'admin', password: 'admin123' } },
      },
      headers: {},
      cookies: {},
    })
    expect(draftRequestConfig.body.json.example).toEqual({
      username: 'admin',
      password: 'admin123',
    })
  })
})
