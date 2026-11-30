/**
 * 测 packDebugHttpWire：Cookie / path / query 装箱与跑流规则一致。
 * 边界：纯函数；用例来自 @flow-fixtures/http-wire-cases.json。
 * 单跑：pnpm test packDebugHttpWire
 */
import { describe, expect, it } from 'vitest'
import {
  packCookieHeader,
  packDebugHttpWire,
} from '@/views/project/testProject/utils/packDebugHttpWire'
import fixture from '@flow-fixtures/http-wire-cases.json'

type WireCase = (typeof fixture.wireCases)[number]

describe('packDebugHttpWire（共享夹具）', () => {
  it.each(fixture.wireCases.map((c) => [c.id, c] as const))(
    'fixture %s 与 expect 一致',
    (_id, c: WireCase) => {
      // 前提：夹具给出 baseUrl / path / 参数行 / cookies
      // 期望：fullUrl 与 Cookie 头形态与 expect 一致
      const packed = packDebugHttpWire({
        baseUrl: c.baseUrl,
        apiPath: c.apiPath,
        pathParams: c.pathParams,
        queryParams: c.queryParams,
        headers: { ...(c.headers || {}) },
        cookieRows: c.cookieRows,
      })
      const expectSpec = c.expect as {
        urlContains?: string[]
        urlNotContains?: string[]
        cookieHeaderContains?: string[]
        headerKeysAbsent?: string[]
      }

      for (const frag of expectSpec.urlContains || []) {
        expect(packed.fullUrl, `url should contain ${frag}`).toContain(frag)
      }
      for (const frag of expectSpec.urlNotContains || []) {
        expect(packed.fullUrl, `url should not contain ${frag}`).not.toContain(frag)
      }
      if (expectSpec.cookieHeaderContains) {
        const cookie = packed.headers.Cookie || ''
        for (const part of expectSpec.cookieHeaderContains) {
          expect(cookie).toContain(part)
        }
      }
      for (const key of expectSpec.headerKeysAbsent || []) {
        expect(packed.headers[key]).toBeUndefined()
      }
    },
  )

  it('packCookieHeader 忽略禁用行与空名', () => {
    // 前提：一行禁用、一行空名、一行有效
    // 期望：只留下有效 cookie
    expect(
      packCookieHeader([
        { name: 'a', value: '1', _enabled: false },
        { name: '', value: 'x', _enabled: true },
        { name: 'b', value: '2', _enabled: true },
      ]),
    ).toBe('b=2')
  })
})
