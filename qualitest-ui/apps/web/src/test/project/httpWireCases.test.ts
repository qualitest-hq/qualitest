/**
 * 测调试发送把 path、query、Cookie 行交给服务端装箱接口。
 * 边界：mock 装箱与发送；不启真实后端。核对入参含项目 id。
 * 单跑：pnpm test httpWireCases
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
import fixture from '@flow-fixtures/http-wire-cases.json'

type WireCase = (typeof fixture.wireCases)[number]

function makeSend(c: WireCase) {
  const draft = {
    draftApiPath: ref(c.apiPath),
    draftRequestConfig: ref({
      method: 'GET',
      pathParams: c.pathParams || [],
      queryParams: c.queryParams || [],
      body: { mode: 'none' },
    }),
    draftHeaderRows: ref([]),
    draftCookieRows: ref(c.cookieRows || []),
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
        envUrl: c.baseUrl,
        envVariables: '[]',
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

describe('http-wire-cases 调试台装箱入参', () => {
  beforeEach(() => {
    packHttpWire.mockReset()
    executeDebugRequest.mockReset()
    packHttpWire.mockResolvedValue({
      fullUrl: 'http://localhost:8801/',
      headers: {},
    })
    executeDebugRequest.mockResolvedValue({ ok: true, status: 200, statusText: 'OK', headers: {}, bodyText: '' })
  })

  it.each(fixture.wireCases.map((c) => [c.id, c] as const))(
    '用例 %s 把同一 path/query/Cookie 交给装箱接口',
    async (_id, c: WireCase) => {
      // 前提：用例给出 baseUrl / path / query / Cookie 行，接口属于项目 1
      // 期望：调试发送把同一 path/query/Cookie 和 testProjectId=1 交给装箱接口
      await makeSend(c).handleDebugSend()
      expect(packHttpWire).toHaveBeenCalled()
      const payload = packHttpWire.mock.calls[0][0] as Record<string, unknown>
      expect(payload.testProjectId).toBe(1)
      expect(payload.baseUrl).toBe(c.baseUrl.replace(/\/$/, ''))
      expect(payload.apiPath).toBe(c.apiPath)
      expect(payload.pathParams).toEqual(c.pathParams)
      expect(payload.queryParams).toEqual(c.queryParams)
      expect(payload.cookieRows).toEqual(c.cookieRows)
    },
  )
})
