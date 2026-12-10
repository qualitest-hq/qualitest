/**
 * 覆盖 HTTP 节点写路径：commitHttpWorkbenchData 写入 requestValue 并清 requestConfig。
 * 单跑：pnpm test httpNodeCommit --run
 */
import { describe, expect, it } from 'vitest'

import {
  commitHttpWorkbenchData,
  prepareRequestConfigForAssetPersist,
  structureRequestConfigForAsset,
  type HttpWorkbenchDraft,
} from '@/views/project/testFlow/utils/httpWorkbenchUtils'

function sampleDraft(partial: Partial<HttpWorkbenchDraft> = {}): HttpWorkbenchDraft {
  return {
    testProjectApiId: 'api-1',
    apiName: '下单',
    apiPath: '/order',
    requestConfig: {
      method: 'POST',
      queryParams: [],
      pathParams: [],
      body: { mode: 'json', json: { example: '{}' } },
    },
    headerRows: [],
    cookieRows: [],
    ...partial,
  }
}

describe('httpNodeCommit', () => {
  it('commitHttpWorkbenchData 写入测值并去掉 requestConfig', () => {
    const data = commitHttpWorkbenchData(
      { requestConfig: { leftover: true } },
      sampleDraft({
        headerRows: [{ name: 'X-Trace', value: '1', _enabled: true }],
        requestConfig: {
          method: 'POST',
          queryParams: [{ name: 'q', value: '1', _enabled: true }],
          pathParams: [],
          body: { mode: 'json', json: { example: '{"a":1}' } },
        },
      }),
    )
    expect(data.testProjectApiId).toBe('api-1')
    expect(data.apiName).toBeUndefined()
    expect(data.httpMethod).toBeUndefined()
    expect(data.apiPath).toBeUndefined()
    expect(data.requestConfig).toBeUndefined()
    expect(data.requestValue).toBeTruthy()
  })

  it('写回接口的结构去掉测值，节点测值仍在 requestValue', () => {
    const draft = sampleDraft({
      requestConfig: {
        method: 'POST',
        queryParams: [{ name: 'q', value: 'node-only', type: 'string', _enabled: true }],
        pathParams: [],
        body: { mode: 'json', json: { schema: { type: 'object' }, example: { a: 1 } } },
      },
    })
    const structure = structureRequestConfigForAsset(draft.requestConfig)
    const node = commitHttpWorkbenchData({}, draft)

    expect(structure.queryParams[0].name).toBe('q')
    expect(structure.queryParams[0].value).toBeUndefined()
    expect(structure.body.json.example).toBeUndefined()
    expect(node.requestValue.query.q).toBe('node-only')
    expect(node.requestValue.body).toEqual({ a: 1 })
    expect(node.requestValue).not.toHaveProperty('preRequestScript')
    expect(node.preRequestScript).toBeUndefined()
  })

  it('写回结构负载不含 requestValue，且新头名进入 headerParams', () => {
    const draft = sampleDraft({
      headerRows: [{ name: 'X-New', value: 'v', _enabled: true }],
      requestConfig: {
        method: 'GET',
        queryParams: [],
        pathParams: [],
        headerParams: [],
        body: { mode: 'none' },
      },
    })
    const structure = structureRequestConfigForAsset(prepareRequestConfigForAssetPersist(draft))
    expect(structure.headerParams?.some((r: { name?: string }) => r.name === 'X-New')).toBe(true)
    expect(JSON.stringify(structure)).not.toMatch(/requestValue/)
  })

  it('保存节点时保留草稿上的 requestValue.auth', () => {
    const data = commitHttpWorkbenchData(
      {},
      sampleDraft({
        auth: { mode: 'none' },
        headerRows: [{ name: 'X-Trace', value: '1', _enabled: true }],
      }),
    )
    expect(data.requestValue.auth).toEqual({ mode: 'none' })
    expect(data.requestValue.headers['X-Trace']).toBe('1')
  })
})