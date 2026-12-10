/**
 * 测 HTTP 节点鉴权标签 composable（读节点配置 + 项目鉴权 + 画布 issues）。
 * 覆盖：项目鉴权、显式 Profile 名、免登、本节点鉴权 error 标 conflict；不按 path 猜登录。
 * 单跑：pnpm test useNodeAuthScope --run
 */
import { computed, ref } from 'vue'
import { beforeEach, describe, expect, it, vi } from 'vitest'

import { setupFreshPinia } from '@/test/helpers/pinia'
import { useFlowCanvasStore } from '@/views/project/testFlow/stores/flowCanvasStore'

const issuesRef = ref<Array<{ level: 'error' | 'warning'; message: string; nodeIds: string[]; code?: string }>>([])

vi.mock('@/views/project/testFlow/composables/useFlowValidation', () => ({
  useFlowValidation: () => ({
    issues: computed(() => issuesRef.value),
    errorNodeIds: computed(() => new Set<string>()),
    warningNodeIds: computed(() => new Set<string>()),
    errorCount: computed(() => 0),
    serverIssues: ref([]),
  }),
  resetFlowValidationForTests: () => {
    issuesRef.value = []
  },
}))

import { useNodeAuthScope } from '@/views/project/testFlow/composables/useNodeAuthScope'

describe('useNodeAuthScope', () => {
  beforeEach(() => {
    setupFreshPinia()
    issuesRef.value = []
    const store = useFlowCanvasStore()
    store.projectAuthConfig = JSON.stringify({
      authProfiles: [{
        id: 'clientBearer',
        name: '客户端 Bearer',
        match: { pathPrefix: ['/api/'] },
        headerName: 'Authorization',
        headerValueTemplate: 'Bearer {{asset.clientAuth.token}}',
        apis: [],
      }],
    })
  })

  it('inherit 未绑 Profile 显示项目鉴权，不猜 path', () => {
    const node = ref({
      id: 'n1',
      data: {
        requestValue: { auth: { mode: 'inherit' } },
      },
    })

    const { authScope, authLabel } = useNodeAuthScope(node)

    expect(authScope.value.conflict).toBe(false)
    expect(authLabel.value).toBe('项目鉴权')
  })

  it('inherit + authProfileId 显示项目鉴权 · 名', () => {
    const node = ref({
      id: 'n1',
      data: {
        requestValue: { auth: { mode: 'inherit', authProfileId: 'clientBearer' } },
      },
    })
    const { authLabel } = useNodeAuthScope(node)
    expect(authLabel.value).toBe('项目鉴权 · 客户端 Bearer')
  })

  it('本节点 AUTH issue 时标 conflict', () => {
    issuesRef.value = [{
      level: 'error',
      code: 'RUN_READINESS_AUTH',
      message: 'AUTH_LOGIN_FLOWKEY_COLLISION: 登录键碰撞',
      nodeIds: ['n1'],
    }]
    const node = ref({
      id: 'n1',
      data: {
        requestValue: { auth: { mode: 'inherit' } },
      },
    })

    const { authScope, authLabel } = useNodeAuthScope(node)

    expect(authScope.value.conflict).toBe(true)
    expect(authScope.value.conflictReason).toContain('登录键碰撞')
    expect(authLabel.value).toBe('项目鉴权')
  })

  it('requestValue.auth.mode=none 显示免登', () => {
    const node = ref({
      id: 'n1',
      data: { requestValue: { auth: { mode: 'none' } } },
    })
    const { authLabel } = useNodeAuthScope(node)
    expect(authLabel.value).toBe('免登')
  })

  it('无 requestValue.auth 不显示默认鉴权标签', () => {
    const node = ref({ id: 'n1', data: {} })
    const { authLabel } = useNodeAuthScope(node)
    expect(authLabel.value).toBe('')
  })
})