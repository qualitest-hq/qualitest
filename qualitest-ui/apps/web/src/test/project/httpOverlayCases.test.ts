/**
 * 测 applyRequestValueToStructure：mode/body 叠层与后端 overlayRequestValue 同语义。
 * 边界：纯函数；用例来自 @flow-fixtures/http-overlay-cases.json。
 * 单跑：pnpm test httpOverlay
 */
import { describe, expect, it } from 'vitest'
import { applyRequestValueToStructure } from '@/views/project/testProject/utils/applyRequestValueToStructure'
import fixture from '@flow-fixtures/http-overlay-cases.json'

type OverlayCase = (typeof fixture.overlayCases)[number]

describe('applyRequestValueToStructure（共享夹具）', () => {
  it.each(fixture.overlayCases.map((c) => [c.id, c] as const))(
    'fixture %s 与 expect 一致',
    (_id, c: OverlayCase) => {
      // 前提：夹具给出 requestConfig + requestValue
      // 期望：叠层后 mode / example / urlencoded 行与 expect 一致
      const rc = structuredClone(c.requestConfig) as Record<string, unknown>
      applyRequestValueToStructure(rc, c.requestValue)
      const body = rc.body as Record<string, unknown>
      const expectSpec = c.expect as {
        bodyMode: string
        hasJsonExample?: boolean
        jsonExample?: unknown
        urlencoded?: Array<{ name: string; value: string; _enabled?: boolean }>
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
    },
  )
})
