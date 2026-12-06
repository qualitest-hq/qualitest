/**
 * 测横幅占位符替换：已知 token 替换、未知 {{…}} 换成破折号。
 * 边界：空文案、无 values 时仍清掉未知占位符。
 * 单跑：pnpm test bannerPlaceholders（在 qualitest-ui 或 apps/web 下）
 */
import { describe, expect, it } from 'vitest'

import { applyBannerPlaceholders } from '@/utils/plugin/bannerPlaceholders'

describe('bannerPlaceholders', () => {
  it('用已知 token 替换 clock.now，未知占位符变为破折号', () => {
    expect(
      applyBannerPlaceholders('系统时间 {{clock.now}}', {
        '{{clock.now}}': '2026-12-06T10:00:00+08:00',
      }),
    ).toBe('系统时间 2026-12-06T10:00:00+08:00')
    expect(applyBannerPlaceholders('状态 {{foo.bar}}', {})).toBe('状态 —')
  })

  it('空文案与无 values 时安全', () => {
    expect(applyBannerPlaceholders('', {})).toBe('')
    expect(applyBannerPlaceholders(null, {})).toBe('')
  })
})
