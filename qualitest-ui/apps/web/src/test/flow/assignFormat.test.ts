/**
 * 测谁：assign 对象字面量规范化与卡片摘要
 * 边界：组出参 value 为对象时不可 String 成 [object Object]
 * 单跑：pnpm test assignFormat
 */
import { describe, expect, it } from 'vitest'

import {
  formatAssignAssignment,
  formatAssignValuePreview,
  getAssignAssignments,
  normalizeAssignNodeData,
  resolveAssignLiteral,
} from '@/utils/flow/assign'
import type { FlowRunContext } from '@/utils/flow/types'

describe('normalizeAssignNodeData / formatAssignAssignment', () => {
  it('对象 value 规范化后仍是对象，摘要为 JSON', () => {
    const data: Record<string, unknown> = {
      assignments: [
        {
          scope: 'flow',
          name: 'out',
          op: 'set',
          value: { body: { token: '{{asset.clientAuth.token}}' } },
        },
      ],
    }
    normalizeAssignNodeData(data)
    const row = (data.assignments as Array<Record<string, unknown>>)[0]
    expect(row.value).toEqual({ body: { token: '{{asset.clientAuth.token}}' } })
    expect(formatAssignAssignment(row)).toBe(
      'flow.out ← {"body":{"token":"{{asset.clientAuth.token}}"}}',
    )
  })

  it('getAssignAssignments 只读，不改写原 data.assignments 引用', () => {
    const value = { body: { token: '{{asset.clientAuth.token}}' } }
    const assignments = [{ scope: 'flow', name: 'out', op: 'set', value }]
    const data: Record<string, unknown> = { assignments }
    const view = getAssignAssignments(data)
    expect(data.assignments).toBe(assignments)
    expect(view[0].value).toEqual(value)
    expect(formatAssignAssignment(view[0])).toContain('{{asset.clientAuth.token}}')
  })

  it('字符串 value 摘要不变', () => {
    expect(
      formatAssignAssignment({ scope: 'flow', name: 'pollAttempt', op: 'set', value: '0' }),
    ).toBe('flow.pollAttempt ← 0')
  })

  it('formatAssignValuePreview 空对象仍可 stringify', () => {
    expect(formatAssignValuePreview({})).toBe('{}')
    expect(formatAssignValuePreview(null)).toBe('?')
  })
})

describe('resolveAssignLiteral', () => {
  it('递归解析对象内占位符', () => {
    const ctx = {
      flow: {},
      env: {},
      asset: { clientAuth: { token: 'tok-1' } },
    } as FlowRunContext
    const after = resolveAssignLiteral(
      { body: { token: '{{asset.clientAuth.token}}' } },
      ctx,
    )
    expect(after).toEqual({ body: { token: 'tok-1' } })
  })
})
