/**
 * 测画布 HTTP 节点鉴权短文案。
 * 覆盖：免登、项目鉴权、显式 Profile 名、接口覆盖、鉴权 conflict 过滤、空作用域；
 * 不按 path 猜测凭证。
 * 单跑：pnpm test nodeAuthScope
 */
import { describe, expect, it } from 'vitest'

import {
  isProfileManagedRow,
  parseCredentialDisplayPath,
  parsePrimaryCredentialPlaceholder,
} from '@/views/project/testFlow/utils/authHeaderRow'
import {
  resolveNodeAuthScope,
  resolveProfileNameById,
} from '@/views/project/testFlow/utils/nodeAuthScope'

const PROJECT_AUTH = JSON.stringify({
  authProfiles: [
    {
      id: 'clientBearer',
      name: '客户端 Bearer',
      match: { pathPrefix: ['/api/'] },
      headerName: 'Authorization',
      headerValueTemplate: 'Bearer {{asset.clientAuth.token}}',
      apis: [],
    },
    {
      id: 'adminBearer',
      name: '管理端 Bearer',
      match: { pathPrefix: ['/admin/'] },
      headerName: 'Authorization',
      headerValueTemplate: 'Bearer {{asset.adminAuth.token}}',
      apis: [],
    },
  ],
})

describe('resolveNodeAuthScope', () => {
  it('inherit 未绑 Profile 只显示项目鉴权，不猜 path', () => {
    const scope = resolveNodeAuthScope({
      nodeId: 'n1',
      apiAuthMode: 'inherit',
      projectAuthConfig: PROJECT_AUTH,
    })
    expect(scope.label).toBe('项目鉴权')
    expect(scope.conflict).toBe(false)
  })

  it('inherit + 显式 authProfileId 显示项目鉴权 · 名', () => {
    const scope = resolveNodeAuthScope({
      nodeId: 'n1',
      apiAuthMode: 'inherit',
      authProfileId: 'adminBearer',
      projectAuthConfig: PROJECT_AUTH,
    })
    expect(scope.label).toBe('项目鉴权 · 管理端 Bearer')
    expect(scope.profileName).toBe('管理端 Bearer')
  })

  it('apiAuthMode=none 时为免登', () => {
    const scope = resolveNodeAuthScope({
      nodeId: 'n1',
      apiAuthMode: 'none',
      projectAuthConfig: PROJECT_AUTH,
    })
    expect(scope.label).toBe('免登')
  })

  it('override 显示接口覆盖', () => {
    const scope = resolveNodeAuthScope({
      nodeId: 'n1',
      apiAuthMode: 'override',
      projectAuthConfig: PROJECT_AUTH,
    })
    expect(scope.label).toBe('接口覆盖')
  })

  it('本节点 AUTH issue 时 conflict', () => {
    const scope = resolveNodeAuthScope({
      nodeId: 'n1',
      apiAuthMode: 'inherit',
      projectAuthConfig: PROJECT_AUTH,
      authIssues: [{
        level: 'error',
        code: 'RUN_READINESS_AUTH',
        message: 'AUTH_LOGIN_FLOWKEY_COLLISION: 登录键碰撞',
        nodeIds: ['n1'],
      }],
    })
    expect(scope.conflict).toBe(true)
    expect(scope.label).toBe('项目鉴权')
    expect(scope.conflictReason).toContain('登录键碰撞')
    expect(scope.conflictReason).not.toMatch(/^AUTH_LOGIN_FLOWKEY_COLLISION/)
  })

  it('本节点 AUTH WARNING 不标 conflict', () => {
    const scope = resolveNodeAuthScope({
      nodeId: 'n1',
      apiAuthMode: 'inherit',
      projectAuthConfig: PROJECT_AUTH,
      authIssues: [{
        level: 'warning',
        code: 'RUN_READINESS_AUTH',
        message: 'AUTH_LOGIN_FLOWKEY_COLLISION: 登录键碰撞',
        nodeIds: ['n1'],
      }],
    })
    expect(scope.conflict).toBe(false)
  })

  it('其它节点的 AUTH issue 不标本节点 conflict', () => {
    const scope = resolveNodeAuthScope({
      nodeId: 'n1',
      apiAuthMode: 'inherit',
      projectAuthConfig: PROJECT_AUTH,
      authIssues: [{
        level: 'error',
        code: 'RUN_READINESS_AUTH',
        message: 'AUTH_LOGIN_FLOWKEY_COLLISION: 碰撞',
        nodeIds: ['n2'],
      }],
    })
    expect(scope.conflict).toBe(false)
  })

  it('HTTP 必填码不标鉴权 conflict', () => {
    const scope = resolveNodeAuthScope({
      nodeId: 'n1',
      apiAuthMode: 'inherit',
      projectAuthConfig: PROJECT_AUTH,
      authIssues: [{
        level: 'error',
        code: 'RUN_READINESS_HTTP_PARAM',
        message: '缺必填测值',
        nodeIds: ['n1'],
      }],
    })
    expect(scope.conflict).toBe(false)
  })

  it('无 mode 时为空作用域', () => {
    const scope = resolveNodeAuthScope({ nodeId: 'n1' })
    expect(scope.label).toBe('')
  })
})

describe('resolveProfileNameById', () => {
  it('按 id 取名，不按 path', () => {
    expect(resolveProfileNameById(PROJECT_AUTH, 'clientBearer')).toBe('客户端 Bearer')
    expect(resolveProfileNameById(PROJECT_AUTH, 'missing')).toBe('missing')
    expect(resolveProfileNameById(PROJECT_AUTH, '')).toBe('')
  })
})

describe('authHeaderRow', () => {
  it('识别托管标记与 {{asset.*}} / {{flow.*}} 占位', () => {
    expect(isProfileManagedRow({ profileManaged: true })).toBe(true)
    expect(isProfileManagedRow({ profileManaged: 'true' })).toBe(true)
    expect(isProfileManagedRow({ name: 'Authorization' })).toBe(false)
    expect(parseCredentialDisplayPath('Bearer {{asset.adminAuth.token}}')).toBe('asset.adminAuth.token')
    expect(parsePrimaryCredentialPlaceholder('Bearer {{flow.adminToken}}')?.flowKey).toBe('adminToken')
    expect(parsePrimaryCredentialPlaceholder('Bearer {{asset.adminAuth.token}}')?.scope).toBe('asset')
    expect(parsePrimaryCredentialPlaceholder('static')).toBeNull()
  })
})
