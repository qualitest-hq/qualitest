/**
 * 覆盖 HTTP 节点写路径：
 * commitHttpWorkbenchData 写入 requestValue 并清 requestConfig；
 * buildHttpCallModeData 切外联时清 requestValue，切回项目接口时清临时 requestConfig。
 */
import { describe, expect, it } from 'vitest'

import {
  buildHttpCallModeData,
  commitHttpWorkbenchData,
  type HttpWorkbenchDraft,
} from '@/views/project/testFlow/utils/httpWorkbenchUtils'

function sampleDraft(partial: Partial<HttpWorkbenchDraft> = {}): HttpWorkbenchDraft {
  return {
    testProjectApiId: 'api-1',
    apiName: '下单',
    apiPath: '/order',
    apiAuthMode: 'inherit',
    authProfileId: '',
    requestConfig: {
      configVersion: 1,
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
      { callMode: 'project', requestConfig: { leftover: true }, requestBody: 'x' },
      sampleDraft({
        headerRows: [{ name: 'X-Trace', value: '1', _enabled: true }],
        requestConfig: {
          configVersion: 1,
          method: 'POST',
          queryParams: [{ name: 'q', value: '1', _enabled: true }],
          pathParams: [],
          body: { mode: 'json', json: { example: '{"a":1}' } },
        },
      }),
    )
    expect(data.callMode).toBe('project')
    expect(data.testProjectApiId).toBe('api-1')
    expect(data.httpMethod).toBe('POST')
    expect(data.requestConfig).toBeUndefined()
    expect(data.requestBody).toBeUndefined()
    expect(data.requestValue).toBeTruthy()
  })

  it('buildHttpCallModeData external 清掉项目绑定与 requestValue', () => {
    const data = buildHttpCallModeData(
      {
        callMode: 'project',
        testProjectApiId: 'api-1',
        requestValue: { body: 1 },
        httpMethod: 'GET',
      },
      'external',
    )
    expect(data.callMode).toBe('external')
    expect(data.testProjectApiId).toBe('')
    expect(data.requestValue).toBeUndefined()
    expect(data.httpMethod).toBe('GET')
  })
})
