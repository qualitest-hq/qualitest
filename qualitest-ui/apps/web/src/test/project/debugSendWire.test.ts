/**
 * 测调试发送：URL/头先走装箱接口，再做宽松占位替换。装箱、脚本、转发都会带上当前项目 id。
 * 边界：mock 装箱与发送；不启真实后端。
 * 单跑：pnpm test debugSendWire
 */
import { ref } from 'vue'
import { beforeEach, describe, expect, it, vi } from 'vitest'

const packHttpWire = vi.fn()
const executeDebugRequest = vi.fn()

vi.mock('@/api/test/httpWire', () => ({
  packHttpWire: (...args: unknown[]) => packHttpWire(...args),
}))

vi.mock('@/api/project/testProjectAsset', () => ({
  listTestProjectAsset: vi.fn(async () => ({ rows: [] })),
}))

vi.mock('@/transport/debugTransport', () => ({
  executeDebugRequest: (...args: unknown[]) => executeDebugRequest(...args),
}))

vi.mock('@/views/project/testProject/composables/useApiDebugScript', () => ({
  runPreScript: async (_script: string, built: unknown) => ({ built, result: { logs: [], tests: [] } }),
  runPostScript: async () => ({ result: { logs: [], tests: [] } }),
}))

import { useApiDebugSend } from '@/views/project/testProject/composables/useApiDebugSend'

function makeSend() {
  const draft = {
    draftApiPath: ref('/orders/{{env.id}}'),
    draftRequestConfig: ref({
      method: 'GET',
      pathParams: [{ name: 'id', value: '{{env.id}}', _enabled: true }],
      queryParams: [],
      body: { mode: 'none' },
    }),
    draftHeaderRows: ref([]),
    draftCookieRows: ref([]),
    binaryBodyFile: ref(null),
    draftPreRequestScript: ref(''),
    draftPostRequestScript: ref(''),
    debugResponse: ref({ scriptTests: [] as unknown[] }),
    debugSending: ref(false),
    createEmptyDebugResponse: () => ({ scriptTests: [] as unknown[] }),
  }
  const props = {
    testProjectEnvId: '1',
    httpTransportMode: 'browser',
    envList: [
      {
        testProjectEnvId: '1',
        envUrl: 'http://localhost:8801',
        envVariables: JSON.stringify([{ key: 'id', value: '42' }]),
      },
    ],
    apiDetail: { testProjectId: 1 },
  }
  const script = {
    scriptState: ref({ variables: {}, globals: {} }),
    buildEnvironmentMap: () => ({}),
    applyServerState: () => {},
  }
  const proxy = { $modal: { msgWarning() {}, msgError() {} } }
  return useApiDebugSend(props, draft, { buildJsonBodyDataForSend: () => ({ data: {} }) }, proxy, script)
}

describe('debugSendWire', () => {
  beforeEach(() => {
    packHttpWire.mockReset()
    executeDebugRequest.mockReset()
    executeDebugRequest.mockResolvedValue({ ok: true, status: 200, statusText: 'OK', headers: {}, bodyText: '' })
  })

  it('装箱结果里的占位符再按宽松规则替换', async () => {
    // 前提：接口属于项目 1；装箱接口原样返回带花括号的 URL 和头
    packHttpWire.mockResolvedValue({
      fullUrl: 'http://localhost:8801/orders/{{env.id}}',
      headers: { 'X-Missing': '{{env.missing}}' },
    })

    // 期望：装箱与发送都带 testProjectId=1；发出前已定义的换成环境值，未定义的换成空串
    await makeSend().handleDebugSend()
    expect(packHttpWire).toHaveBeenCalledWith(expect.objectContaining({ testProjectId: 1 }))
    expect(executeDebugRequest).toHaveBeenCalledWith(
      expect.objectContaining({
        fullUrl: 'http://localhost:8801/orders/42',
        headers: { 'X-Missing': '' },
      }),
      expect.objectContaining({ testProjectId: 1 }),
    )
  })
})
