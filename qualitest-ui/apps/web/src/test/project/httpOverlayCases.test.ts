/**
 * 测 applyRequestValueToStructure：把 requestValue 叠进请求结构，含 cookieParams。
 * 边界：纯函数；用例来自 http-overlay-cases.json。
 * 单跑：pnpm test httpOverlay
 */
import { describe, expect, it } from 'vitest'
import { applyRequestValueToStructure } from '@/views/project/testProject/utils/applyRequestValueToStructure'
import fixture from '@flow-fixtures/http-overlay-cases.json'

type OverlayCase = (typeof fixture.overlayCases)[number]

describe('applyRequestValueToStructure', () => {
  it.each(fixture.overlayCases.map((c) => [c.id, c] as const))(
    '用例 %s 叠层后得到期望的 mode / 示例 / Cookie / 表单行',
    (_id, c: OverlayCase) => {
      // 前提：用例给出 requestConfig + requestValue
      // 期望：叠层后 body.mode、json.example、urlencoded 行、cookieParams 行等于该用例标明的期望值
      const rc = structuredClone(c.requestConfig) as Record<string, unknown>
      applyRequestValueToStructure(rc, c.requestValue)
      const body = rc.body as Record<string, unknown>
      const expectSpec = c.expect as {
        bodyMode: string
        hasJsonExample?: boolean
        jsonExample?: unknown
        urlencoded?: Array<{ name: string; value: string; _enabled?: boolean }>
        cookieParams?: Array<{ name: string; value: string; _enabled?: boolean }>
      }

      expect(body.mode).toBe(expectSpec.bodyMode)

      const json = body.json as Record<string, unknown> | undefined
      if (expectSpec.hasJsonExample !== undefined) {
        expect(json != null && 'example' in json).toBe(expectSpec.hasJsonExample)
      }
      if (expectSpec.jsonExample !== undefined) {
        expect(json?.example).toEqual(expectSpec.jsonExample)
      }
      if (expectSpec.urlencoded) {
        const rows = (body.urlencoded as Array<Record<string, unknown>>) || []
        for (const want of expectSpec.urlencoded) {
          const row = rows.find((r) => r.name === want.name)
          expect(row, `missing urlencoded row ${want.name}`).toBeTruthy()
          expect(row!.value).toBe(want.value)
          if (want._enabled !== undefined) {
            expect(row!._enabled).toBe(want._enabled)
          }
        }
      }
      if (expectSpec.cookieParams) {
        const rows = (rc.cookieParams as Array<Record<string, unknown>>) || []
        for (const want of expectSpec.cookieParams) {
          const row = rows.find((r) => r.name === want.name)
          expect(row, `missing cookieParams row ${want.name}`).toBeTruthy()
          expect(row!.value).toBe(want.value)
          if (want._enabled !== undefined) {
            expect(row!._enabled).toBe(want._enabled)
          }
        }
      }
    },
  )
})
